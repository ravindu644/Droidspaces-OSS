"""start, stop, restart, pid, show, info, enter, run, config persistence, init, env, binds, volatile, images, logs."""

import fcntl
import os
import pty
import re
import select
import shutil
import struct
import subprocess
import termios
import time
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from dstest import (DS, WORKSPACE, Container, DsTest, ds, ds_json, foreign_running, pty_session, require_daemon,
                    running_names, strip_ansi, wrong_readonly_mounts)


def setUpModule():
    require_daemon()


def sig_masks(status):
    """The blocked and ignored signal masks out of /proc/<pid>/status text."""
    return {k: int(v, 16) for k, v in re.findall(r"(SigBlk|SigIgn):\s+([0-9a-f]+)", status)}


# Ignored signals and the blocked mask survive execve, so ours must not reach guest code.
DEFAULT_SIGNALS = {"SigBlk": 0, "SigIgn": 0}


class Lifecycle(DsTest):
    def test_start_stop_pid_show(self):
        c = self.container("life")
        pid = c.pid()
        self.assertTrue(Path(f"/proc/{pid}").exists())
        entry = [e for e in ds_json("show")["running"] if e["name"] == c.name]
        self.assertEqual(len(entry), 1)
        self.assertEqual(entry[0]["pid"], pid)
        self.assertEqual(entry[0]["hostname"], c.name)
        self.assertTrue(entry[0]["os"])
        self.assertIn(c.name, ds("show", check=True).stdout)
        c.stop(expect=0)
        self.assertIsNone(c.pid())
        p = ds("-n", c.name, "pid")
        self.assertEqual(p.stdout.strip(), "NONE")
        self.assertNotEqual(p.returncode, 0)
        p = c.stop()
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("is not running or invalid", p.stdout + p.stderr)

    def test_second_start_is_refused(self):
        c = self.container("twice")
        p = c.start(reset=False, rootfs=False, expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("already in use", p.stdout + p.stderr)

    def test_restart_changes_pid_and_applies_cli_overrides(self):
        c = self.container("restart")
        before = c.pid()
        c.restart("--hostname=after-restart")
        self.assertNotEqual(c.pid(), before)
        self.assertEqual(c.sh("hostname"), "after-restart")

    def test_a_reboot_from_inside_keeps_its_config(self):
        # Like LXC: the new init boots the config the container started with. Editing the
        # saved config in between needs root, so that case is checked on a phone; this
        # guards the reboot itself and that it keeps the limits and hostname.
        c = self.container("reboot", "--memory=64M", "--hostname=before")
        old = c.pid()
        c.run("reboot", check=False)
        # The new init is listed before its pivot_root, and run says "try again" until
        # then, so wait for a command to go through, not only for the new pid
        end = time.time() + 30
        while time.time() < end:
            if c.pid() not in (None, old) and c.run("true", check=False).returncode == 0:
                break
            time.sleep(0.5)
        else:
            self.fail("the rebooted container never took a command")
        self.assertEqual(c.sh("hostname"), "before")
        self.assertEqual(c.cgroup("memory.max"), "67108864")

    def test_stop_several_with_a_comma_list(self):
        a, b = self.container("multi-a"), self.container("multi-b")
        ds("-n", f"{a.name},{b.name}", "stop", check=True)
        self.assertIsNone(a.pid())
        self.assertIsNone(b.pid())

    def test_stop_all_stops_every_running_container(self):
        # It would take the user's own containers down with ours
        if foreign_running():
            self.skipTest(f"other containers running: {foreign_running()}")
        a, b = self.container("all-a"), self.container("all-b")
        ds("stop", "--all", check=True)
        self.assertIsNone(a.pid())
        self.assertIsNone(b.pid())
        self.assertEqual(running_names(), [])
        # Nothing left to stop is not a failure: the shutdown hook runs this every time
        ds("stop", "--all", check=True)

    def test_name_can_be_left_out_with_one_container_running(self):
        if foreign_running():
            self.skipTest(f"other containers running: {foreign_running()}")
        c = self.container("solo")
        self.assertEqual(ds("run", "--", "hostname", check=True).stdout.strip(), c.name)
        self.assertEqual(int(ds("pid", check=True).stdout), c.pid())
        self.assertEqual(ds_json("info")["name"], c.name)

    def test_name_with_a_space(self):
        # The real name keeps its space; host-side folders use the sanitized form the app expects.
        c = self.container("sp ace")
        self.assertEqual(c.sh("hostname"), c.name)
        self.assertEqual(c.info()["name"], c.name)
        self.assertTrue((WORKSPACE / "Containers" / "dstest-sp-ace" / "container.config").exists())

    def test_hostname_defaults_to_name_and_flag_overrides(self):
        c = self.container("hostname")
        self.assertEqual(c.sh("hostname"), c.name)
        c.stop()
        c.start("-h", "custom-host")
        self.assertEqual(c.sh("hostname"), "custom-host")
        self.assertEqual(c.sh("cat /etc/hostname"), "custom-host")
        self.assertIn("custom-host", c.sh("cat /etc/hosts"))
        self.assertEqual(c.info()["hostname"], "custom-host")

    def test_saved_config_is_reused_by_a_bare_start(self):
        c = self.container("saved", start=False)
        (c.work / "share").mkdir()
        (c.work / "share/f").write_text("hi\n")
        c.start("-h", "saved-host", "-B", f"{c.work}/share:/mnt/share:ro", "--dns=9.9.9.9")
        self.assertTrue((c.work / "container.config").exists(), "a -r start writes the config next to the rootfs")
        c.stop()
        c.start(rootfs=False, reset=False)
        self.assertEqual(c.sh("hostname; cat /mnt/share/f; cat /etc/resolv.conf"), "saved-host\nhi\nnameserver 9.9.9.9")

    def test_reset_restores_defaults(self):
        c = self.container("reset", "-h", "custom", "--dns=9.9.9.9")
        c.stop()
        c.start(rootfs=False, reset=True)
        self.assertEqual(c.sh("hostname"), c.name)
        self.assertNotIn("9.9.9.9", c.sh("cat /etc/resolv.conf"))
        self.assertEqual(c.saved_config()["hostname"], c.name)

    def test_config_file_flag(self):
        c = Container("conf").prepare()
        self.addCleanup(c.cleanup)
        conf = c.work / "x.conf"
        conf.write_text(f"# comment\nname={c.name}\nrootfs_path={c.rootfs}\nhostname=from-conf\n")
        ds("-C", str(conf), "start", check=True)
        self.assertEqual(c.sh("hostname"), "from-conf")
        self.assertIn(f"name={c.name}", conf.read_text())

    def test_config_is_visible_inside(self):
        c = self.container("inside")
        self.assertIn(f"name={c.name}", c.sh("cat /run/droidspaces/container.config"))
        self.assertIn(ds("version", check=True).stdout.strip().lstrip("v"), c.sh("cat /run/droidspaces/version"))


class Run(DsTest):
    @classmethod
    def setUpClass(cls):
        cls.c = cls.shared_container("run")

    def test_exit_code_passes_through(self):
        self.assertEqual(self.c.run("sh", "-c", "exit 7", check=False).returncode, 7)
        self.assertEqual(self.c.run("/no/such/binary", check=False).returncode, 127)

    def test_single_argument_goes_to_sh(self):
        self.assertEqual(self.c.run("echo a | tr a b", check=True).stdout.strip(), "b")

    def test_stdin_only_with_flag(self):
        self.assertEqual(self.c.run("cat", stdin="piped\n").stdout, "piped\n")
        self.assertEqual(self.c.run("cat").stdout, "")

    def test_stdout_and_stderr_are_separate(self):
        p = self.c.run("sh", "-c", "echo out; echo err >&2")
        self.assertEqual((p.stdout.strip(), p.stderr.strip()), ("out", "err"))

    def test_as_user(self):
        self.assertEqual(self.c.run("id", "-un", user="tester").stdout.strip(), "tester")
        self.assertEqual(self.c.sh("echo $HOME; pwd", user="tester"), "/home/tester\n/home/tester")

    def test_environment_defaults(self):
        self.assertEqual(self.c.sh("echo $container; echo $HOME; pwd"), "droidspaces\n/root\n/")

    def test_caller_umask_reaches_the_command(self):
        # The daemon used to hand every command its own umask 0, so everything
        # created through run was world-writable.
        for mask in (0o022, 0o077):
            old = os.umask(mask)
            try:
                self.assertEqual(self.c.sh("umask"), f"{mask:04o}")
            finally:
                os.umask(old)

    def test_command_arguments_are_opaque(self):
        # "Anything after run belongs to the command", the daemon's recursion guard included.
        self.assertEqual(self.c.run("echo", "daemon", "client").stdout.strip(), "daemon client")
        # Our path options mean nothing to the command: `ffmpeg -i x` once
        # reached the container as `ffmpeg -i //x`.
        self.assertEqual(self.c.run("printf", "%s ", "-i", "x", "-E", "y", "-C", "z").stdout,
                         "-i x -E y -C z ")
        # The same without the -- fence, and the =value and bind forms.
        p = ds("-n", self.c.name, "run", "printf", "%s ", "-B", "/a:/b", "--rootfs=x", check=True)
        self.assertEqual(p.stdout, "-B /a:/b --rootfs=x ")

    def test_command_starts_with_default_signals(self):
        # Several arguments, so no shell sits between us and grep to change them.
        self.assertEqual(sig_masks(self.c.run("grep", "Sig", "/proc/self/status").stdout), DEFAULT_SIGNALS)

    def test_missing_command(self):
        p = ds("-n", self.c.name, "run")
        self.assertNotEqual(p.returncode, 0)


class StartUmask(DsTest):
    def test_strict_caller_umask_does_not_reach_the_container(self):
        # A container's setup and init get 022 whoever starts it: a 077 shell
        # would leave / and /run/droidspaces 0700 for non-root users.
        c = self.container("umask", start=False)  # not the cached base rootfs
        old = os.umask(0o077)
        try:
            c.start()
        finally:
            os.umask(old)
        self.assertEqual(c.sh("grep Umask /proc/1/status | cut -f2"), "0022")
        self.assertEqual(c.sh("stat -c %a /run/droidspaces"), "755")


class Enter(DsTest):
    @classmethod
    def setUpClass(cls):
        cls.c = cls.shared_container("enter")

    def test_enter_as_root(self):
        text, code = self.c.enter("echo MARK-$(id -un)-$(hostname)")
        self.assertIn(f"MARK-root-{self.c.name}", text)
        self.assertEqual(code, 0)

    def test_enter_as_user(self):
        text, code = self.c.enter("echo MARK-$(id -un)", user="tester")
        self.assertIn("MARK-tester", text)
        self.assertEqual(code, 0)

    def test_shell_starts_with_default_signals(self):
        text, _ = self.c.enter("grep Sig /proc/self/status")
        self.assertEqual(sig_masks(text), DEFAULT_SIGNALS)

    def test_a_stopped_shell_is_resumed(self):
        """su stops itself along with its shell; left like that it holds up a shutdown for 90 seconds."""
        text, code = self.c.enter("kill -STOP $$; echo MARK-$((40 + 2))")
        self.assertIn("MARK-42", text)
        self.assertEqual(code, 0)
        self.assertEqual(self.c.sh("kill -STOP $$; echo resumed", user="tester"), "resumed")

    def test_enter_does_not_wait_for_a_background_job(self):
        # One that a hangup does not end keeps the terminal open after the shell is gone
        began = time.time()
        text, code = self.c.enter("(trap '' HUP; exec sleep 25) & echo MARK-$((40 + 2))")
        self.assertIn("MARK-42", text)
        self.assertEqual(code, 0)
        self.assertLess(time.time() - began, 15)

    def test_enter_needs_a_tty(self):
        p = ds("-n", self.c.name, "enter")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Interactive terminal is required", p.stdout + p.stderr)

    def test_run_on_a_terminal_gets_a_pty_of_the_container(self):
        # Never the caller's own terminal: a command holding that could type into the caller's shell.
        text, code = pty_session(["-n", self.c.name, "run", "--", "tty; exit 7"], None)
        self.assertRegex(text, r"/dev/pts/\d+")
        self.assertEqual(code, 7)

    def test_a_user_can_open_its_terminal_again(self):
        # su leaves the terminal with root, and /dev/stderr opens it by name
        text, code = pty_session(["-n", self.c.name, "-u", "tester", "run", "--",
                                  "echo MARK-$((40 + 2)) > /dev/stderr; stat -L -c OWNER-%U /dev/stdin"], None)
        self.assertIn("MARK-42", text)
        self.assertIn("OWNER-tester", text)
        self.assertEqual(code, 0)
        text, code = self.c.enter("echo MARK-$((40 + 2)) > /dev/stderr", user="tester")
        self.assertIn("MARK-42", text)
        self.assertEqual(code, 0)
        # root's own terminal stays root's
        text, _ = pty_session(["-n", self.c.name, "run", "--", "stat -L -c OWNER-%U /dev/stdin"], None)
        self.assertIn("OWNER-root", text)

    def test_without_su_the_root_shell_keeps_its_terminal(self):
        # The shell enter falls back to runs as root, whoever was named
        self.c.run("mv", "/bin/su", "/bin/su.off")
        try:
            text, _ = self.c.enter("echo OWNER-$(stat -L -c %U /dev/stdin)-$(id -un)", user="tester")
        finally:
            self.c.run("mv", "/bin/su.off", "/bin/su")
        self.assertIn("OWNER-root-root", text)

    def test_run_on_a_terminal_does_not_wait_for_a_background_job(self):
        began = time.time()
        text, code = pty_session(["-n", self.c.name, "run", "--", "sleep 30 & echo started"], None)
        self.assertIn("started", text)
        self.assertEqual(code, 0)
        self.assertLess(time.time() - began, 15)

    def test_run_returns_while_a_background_job_keeps_printing(self):
        text, code = pty_session(["-n", self.c.name, "run", "--", "yes & sleep 1; exit 7"], None)
        self.assertIn("y", text)
        self.assertEqual(code, 7)

        # With stdin a pipe the output comes through one too, and no hangup ends the job
        master, slave = pty.openpty()
        p = subprocess.Popen([DS, "-n", self.c.name, "run", "yes & sleep 1; exit 7"], stdin=subprocess.DEVNULL, stdout=slave, stderr=slave)
        os.close(slave)
        end = time.time() + 15
        try:
            while p.poll() is None and time.time() < end:
                if select.select([master], [], [], 0.2)[0]:
                    os.read(master, 65536)
        except OSError:
            pass  # EIO: everyone on the other side has closed it
        finally:
            os.close(master)
        self.addCleanup(p.kill)
        self.assertEqual(p.wait(timeout=5), 7)


class Foreground(DsTest):
    def test_foreground_start_stays_attached_until_stop(self):
        c = Container("fg").prepare()
        self.addCleanup(c.cleanup)
        pid, fd = pty.fork()
        if pid == 0:  # pragma: no cover
            os.execvp(DS, [DS, "-n", c.name, "-r", str(c.rootfs), "--reset", "-f", "start"])
        out, stopped, deadline = b"", False, time.time() + 60
        try:
            while time.time() < deadline:
                r, _, _ = select.select([fd], [], [], 0.5)
                if r:
                    try:
                        chunk = os.read(fd, 65536)
                    except OSError:
                        break
                    if not chunk:
                        break
                    out += chunk
                if not stopped and c.pid() is not None:
                    time.sleep(2)
                    c.stop()
                    stopped = True
            else:
                os.kill(pid, 9)
        finally:
            os.close(fd)
        _, status = os.waitpid(pid, 0)
        self.assertTrue(stopped, "container never came up")
        self.assertEqual(os.waitstatus_to_exitcode(status), 0, strip_ansi(out.decode(errors="replace"))[-500:])
        self.assertIsNone(c.pid())


class ConsoleClient:
    """`console`, or another command that shows the console, on a pseudo-terminal of its own."""

    DETACH = b"\x1b\x11"  # Ctrl+Alt+Q
    PING = (b"\x1b[5n", b"\x1b[0n")  # asked behind the old output, and what a terminal answers

    def __init__(self, name, *args, size=(24, 80), answers=(PING,)):
        """`answers` is what this terminal is asked and sends back, in the order it answers."""
        self.out, self.status, self.answers = b"", None, answers
        self.pid, self.fd = pty.fork()
        if self.pid == 0:  # pragma: no cover
            fcntl.ioctl(0, termios.TIOCSWINSZ, struct.pack("4H", *size, 0, 0))
            os.execvp(DS, [DS, "-n", name, *(args or ("console",))])

    def type(self, data):
        os.write(self.fd, data)

    def wait_for(self, text, timeout=20):
        """Read until `text` shows, or with None until the command exits. Returns what came since the last call."""
        end = time.time() + timeout
        while text is None or text not in self.out:
            if time.time() > end:
                raise AssertionError(f"no {text!r} within {timeout}s:\n{self.out[-800:]!r}")
            if select.select([self.fd], [], [], 0.5)[0]:
                try:
                    chunk = os.read(self.fd, 65536)
                except OSError:
                    chunk = b""
                if not chunk:
                    self.status = os.waitstatus_to_exitcode(os.waitpid(self.pid, 0)[1])
                    if text is None:
                        break
                    raise AssertionError(f"exited {self.status} with no {text!r}:\n{self.out[-800:]!r}")
                self.out += chunk
                for asked, answer in self.answers:
                    os.write(self.fd, answer * chunk.count(asked))
        got, self.out = self.out, b""
        return got

    def close(self):
        if self.status is None:
            os.kill(self.pid, 9)
            os.waitpid(self.pid, 0)
            self.status = -9
        if self.fd is not None:
            os.close(self.fd)
            self.fd = None


class Console(DsTest):
    def echo_container(self, tag, start=True, answer="while read -r x; do echo \"GOT-$x\"; done"):
        """A container whose console answers every line typed on it with GOT-<line>."""
        c = self.container(tag, start=False)
        script = c.rootfs / "answer"
        script.write_text(f"#!/bin/sh\n{answer}\n")
        script.chmod(0o755)
        (c.rootfs / "etc/inittab").write_text("::sysinit:/bin/echo CONSOLE-UP\nconsole::respawn:/answer\n::ctrlaltdel:/sbin/reboot\n")
        if start:
            c.start()
        return c

    def attach(self, c, **kw):
        con = ConsoleClient(c.name, **kw)
        self.addCleanup(con.close)
        # The ping comes last. What is typed ahead of its answer counts as an answer too, and is dropped
        self.assertIn(b"press CTRL+ALT+Q)", con.wait_for(con.PING[0]))
        return con

    def ask(self, con, word):
        con.type(word + b"\r")
        con.wait_for(b"GOT-" + word)

    def test_attach_detach_and_attach_again(self):
        c = self.echo_container("console", answer="while printf 'login: ' && read -r x; do echo \"GOT-$x\"; done")
        pid = c.pid()
        for word in (b"one", b"two"):
            con = self.attach(c)
            self.ask(con, word)
            con.type(con.DETACH)
            # A full-screen program left on the console must not leave us in the alternate screen
            self.assertIn(b"\x1b[?1049l", con.wait_for(None))
            self.assertEqual(con.status, 0)
            self.assertEqual(c.pid(), pid)
        # What was printed before an attach is shown on it, behind how to leave
        con = ConsoleClient(c.name)
        self.addCleanup(con.close)
        out = con.wait_for(con.PING[0])
        con.type(con.DETACH)
        out += con.wait_for(None)
        self.assertRegex(out, rb"(?s)^\S+\(to detach from the console mode, press CTRL\+ALT\+Q\)\r\n\r\n.*CONSOLE-UP")
        # Detaching puts the terminal back and says nothing
        self.assertRegex(out, rb"GOT-two\r\nlogin: \x1b\S+\r\n$")

    def test_a_cleared_console_stays_cleared(self):
        c = self.echo_container("console-clear")
        self.ask(self.attach(c), b"before")
        for printed, shown in (
            ("old\\n\\033[H\\033[Jbusybox", b"busybox"),
            ("old\\n\\033[H\\033[2J\\033[3Jncurses", b"ncurses"),
            # vim and less clear a screen of their own, not the one they were started on
            ("\\033[?1049h\\033[H\\033[2Jvim\\033[?1049l", b"ncurses"),
        ):
            c.sh(f"printf '{printed}' > /dev/console")
            con = ConsoleClient(c.name)
            self.addCleanup(con.close)
            self.assertRegex(con.wait_for(shown), rb"CTRL\+ALT\+Q\)\r\n\r\n\x1b\[0m" + shown)

    def test_answers_to_old_output_are_not_typed(self):
        # A new systemd asks the terminal for its size on every boot, and the question is shown again
        c = self.echo_container("console-query")
        c.sh("printf '\\033[6n' > /dev/console")
        self.ask(self.attach(c, answers=((b"\x1b[6n", b"\x1b[24;80R"), ConsoleClient.PING)), b"clean")
        # One that answers nothing loses no keys, they come once the wait for its answer is over
        mute = ConsoleClient(c.name, answers=())
        self.addCleanup(mute.close)
        mute.wait_for(ConsoleClient.PING[0])
        self.ask(mute, b"kept")

    def test_two_clients_see_the_same_console(self):
        c = self.echo_container("console-two")
        first, second = self.attach(c), self.attach(c)
        self.ask(first, b"hello")
        second.wait_for(b"GOT-hello")
        first.type(first.DETACH)
        first.wait_for(None)
        self.ask(second, b"still-here")

    def test_it_mirrors_a_foreground_start_both_ways(self):
        c = self.echo_container("console-fg", start=False)
        fg = ConsoleClient(c.name, "-r", str(c.rootfs), "--reset", "-f", "start")
        self.addCleanup(fg.close)
        fg.wait_for(b"CONSOLE-UP", timeout=40)
        con = self.attach(c)
        # With no newline yet nothing in there answers: what the other one sees is the typing itself
        for word, one, other in ((b"here", con, fg), (b"there", fg, con)):
            one.type(word)
            other.wait_for(word)
            one.type(b"\r")
            other.wait_for(b"GOT-" + word)
        c.sh("echo from-inside > /dev/console")
        for client in (con, fg):
            client.wait_for(b"from-inside")
        con.type(con.DETACH)
        con.wait_for(None)
        self.ask(fg, b"still-here")
        # In a foreground start the same keys stop the container
        self.attach(c)
        fg.type(fg.DETACH)
        fg.wait_for(None, timeout=40)
        self.assertIsNone(c.pid())

    def test_leaving_does_not_leave_the_console_stopped(self):
        c = self.echo_container("console-xoff")
        con = self.attach(c)
        con.type(b"\x13")  # Ctrl+S, after which a write to the console waits for a Ctrl+Q
        time.sleep(1)
        con.type(con.DETACH)
        con.wait_for(None)
        self.assertEqual(c.sh("timeout 5 sh -c 'echo x > /dev/console'; echo $?"), "0")

    def test_a_dead_or_stuck_client_does_not_hold_the_container_up(self):
        c = self.echo_container("console-stuck")
        os.kill(self.attach(c).pid, 9)
        # Nobody reads this one's terminal, and the console prints far more than fits on the way to it
        self.attach(c)
        c.sh("yes 0123456789012345678901234567890123456789 | timeout 30 head -n 100000 > /dev/console")
        self.ask(self.attach(c), b"alive")

    def test_it_survives_a_reboot_and_ends_with_the_container(self):
        c = self.echo_container("console-reboot")
        con = self.attach(c)
        self.ask(con, b"booted")  # past the replay, which has a CONSOLE-UP of its own
        pid = c.pid()
        c.sh("reboot", check=False)
        con.wait_for(b"CONSOLE-UP", timeout=40)
        self.ask(con, b"rebooted")
        self.assertNotEqual(c.pid(), pid)
        c.stop()
        self.assertIn(b"which has stopped", con.wait_for(None))

    def test_window_size(self):
        c = self.echo_container("console-size")
        con = self.attach(c)
        fcntl.ioctl(con.fd, termios.TIOCSWINSZ, struct.pack("4H", 41, 123, 0, 0))
        end = time.time() + 10
        while time.time() < end and c.sh("stty size < /dev/console") != "41 123":
            time.sleep(0.2)
        self.assertEqual(c.sh("stty size < /dev/console"), "41 123")
        # A smaller one sets its own size, and gives the first one's back when it leaves
        small = self.attach(c, size=(20, 60))
        time.sleep(1)
        self.assertEqual(c.sh("stty size < /dev/console"), "20 60")
        small.type(small.DETACH)
        small.wait_for(None)
        time.sleep(1)
        self.assertEqual(c.sh("stty size < /dev/console"), "41 123")

    def test_attaching_makes_a_full_screen_program_draw_itself(self):
        c = self.echo_container("console-draw", answer="trap 'echo DRAW' WINCH; while :; do sleep 60 & wait; done")
        self.attach(c).close()
        time.sleep(1)
        c.sh("echo REPLAYED > /dev/console")
        con = ConsoleClient(c.name)  # same size as the last one, so nothing else would say so
        self.addCleanup(con.close)
        con.wait_for(b"REPLAYED")
        con.wait_for(b"DRAW")

    def test_refusals(self):
        c = self.container("console-off")
        p = ds("-n", c.name, "console")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Interactive terminal is required", p.stdout + p.stderr)
        c.stop()
        con = ConsoleClient(c.name)
        self.addCleanup(con.close)
        self.assertIn(b"is not running", con.wait_for(None))
        self.assertNotEqual(con.status, 0)


class Init(DsTest):
    def test_custom_init(self):
        c = self.container("init", start=False)
        (c.rootfs / "test-init").write_text("#!/bin/sh\necho INIT-MARK > /run/init-mark\nexec /sbin/init\n")
        (c.rootfs / "test-init").chmod(0o755)
        c.start("--init=/test-init")
        self.assertEqual(c.sh("cat /run/init-mark"), "INIT-MARK")
        self.assertEqual(c.saved_config()["custom_init"], "/test-init")

    def test_only_a_custom_init_owns_the_console(self):
        # Field 7 is the controlling terminal. The normal init leaves the console to a getty, a
        # custom one may be a shell that needs it for Ctrl+C.
        c = self.container("init-tty")
        self.assertEqual(c.sh("cut -d' ' -f7 /proc/1/stat"), "0")
        c.stop(expect=0)
        (c.rootfs / "test-init").write_text("#!/bin/sh\nexec sleep 1000\n")
        (c.rootfs / "test-init").chmod(0o755)
        c.start("--init=/test-init")
        self.assertNotEqual(c.sh("cut -d' ' -f7 /proc/1/stat"), "0")

    def test_init_starts_with_default_signals(self):
        c = self.container("init-signals", start=False)
        (c.rootfs / "test-init").write_text("#!/bin/sh\ngrep Sig /proc/self/status > /run/init-signals\nexec /sbin/init\n")
        (c.rootfs / "test-init").chmod(0o755)
        c.start("--init=/test-init")
        self.assertEqual(sig_masks(c.sh("cat /run/init-signals")), DEFAULT_SIGNALS)

    def test_init_that_exits_takes_the_container_down(self):
        c = self.container("init-dies", "--init=/bin/false", expect=None)
        self.assertTrue(c.wait_dead(20), "monitor did not reap a dead init")

    def test_missing_init_is_refused(self):
        c = self.container("init-missing", start=False)
        p = c.start("--init=/no/such/init", expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Init binary not found", p.stdout + p.stderr)
        self.assertIsNone(c.pid())


class Environment(DsTest):
    def test_env_file(self):
        c = self.container("env", start=False)
        env = c.work / "env"
        env.write_text('# comment\nFOO=bar\nQUOTED="q v"\nexport EXP=1\nSINGLE=\'s\'\n')
        c.start("-E", str(env))
        init_env = c.sh("tr '\\0' '\\n' < /proc/1/environ")
        for line in ("FOO=bar", "QUOTED=q v", "EXP=1", "SINGLE=s"):
            self.assertIn(line, init_env.splitlines())
        # login shells get the same variables through /etc/profile.d
        self.assertEqual(c.sh(". /etc/profile.d/droidspaces_env.sh; echo $FOO-$QUOTED"), "bar-q v")
        self.assertEqual(c.sh("echo $FOO-$QUOTED", env_file=env), "bar-q v")
        self.assertEqual(c.saved_config()["env_file"], str(env))
        # The file sits outside the workspace; a bare start must still load it from the saved config
        c.stop()
        c.start(rootfs=False, reset=False)
        self.assertIn("FOO=bar", c.sh("tr '\\0' '\\n' < /proc/1/environ").splitlines())
        self.assertEqual(c.saved_config()["env_file"], str(env))

    def test_env_file_with_dotdot_is_refused(self):
        # The loader drops such a path, so -E refuses it up front instead of losing it on the next start
        c = self.container("env-dotdot", start=False)
        (c.work / "env").write_text("FOO=bar\n")
        p = c.start("-E", f"{c.rootfs}/../env", expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("--env needs an absolute path", p.stdout + p.stderr)


class Binds(DsTest):
    def test_bind_mounts(self):
        c = self.container("bind", start=False)
        (c.work / "share").mkdir()
        (c.work / "share/f").write_text("hello\n")
        c.start("-B", f"{c.work}/share:/mnt/ro:ro", "-B", f"{c.work}/share:/mnt/rw,{c.work}/share:/deep/er/path")
        self.assertEqual(c.sh("cat /mnt/ro/f; cat /mnt/rw/f; cat /deep/er/path/f"), "hello\nhello\nhello")
        p = c.run("touch", "/mnt/ro/x", check=False)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Read-only file system", p.stderr)
        c.run("touch", "/mnt/rw/x")
        self.assertTrue((c.work / "share/x").exists())
        self.assertEqual(c.info()["bind_mount_count"], 3)
        self.assertIn(f"{c.work}/share:/mnt/ro:ro", c.saved_config()["bind_mounts"])

    def test_read_only_covers_the_mounts_below(self):
        self.assertEqual(wrong_readonly_mounts(self.container("ro-sub", "-B", "/run:/mnt/run:ro")), [])

    def test_bind_flag_overrides_the_saved_one(self):
        # The saved config loads first and -B lands on top, so a saved pair passed again takes the new flag
        c = self.container("bind-reflag", start=False)
        (c.work / "share").mkdir()
        c.start("-B", f"{c.work}/share:/mnt/s:ro")
        c.stop(expect=0)
        c.start("-B", f"{c.work}/share:/mnt/s", reset=False)
        c.run("touch", "/mnt/s/x")
        self.assertEqual(c.saved_config()["bind_mounts"], f"{c.work}/share:/mnt/s")

    def test_list_flags_add_up_and_an_empty_one_clears(self):
        c = self.container("list-clear", start=False)
        for d in "ab":
            (c.work / d).mkdir()
        lists = lambda: tuple(c.saved_config().get(k) for k in ("upstream_interfaces", "port_forwards", "bind_mounts"))
        c.start("--upstream=eth0", "--port=18191:80", "-B", f"{c.work}/a:/mnt/a")
        c.stop(expect=0)
        c.start("--upstream=wlan0", "--port=18192:81", "-B", f"{c.work}/b:/mnt/b", reset=False)
        self.assertEqual(lists(), ("eth0,wlan0", "18191:80/tcp,18192:81/tcp", f"{c.work}/a:/mnt/a,{c.work}/b:/mnt/b"))
        c.stop(expect=0)
        c.start("--upstream=", "--upstream=wlan0", "--port=", "--port=18193:80", "-B", "", "-B", f"{c.work}/b:/mnt/b",
                reset=False)
        self.assertEqual(lists(), ("wlan0", "18193:80/tcp", f"{c.work}/b:/mnt/b"))
        self.assertEqual(c.info()["bind_mount_count"], 1)
        c.stop(expect=0)
        c.start("--upstream=", "--port=", "-B", "", reset=False)
        self.assertEqual(lists(), (None, None, None))

    def test_an_empty_list_key_in_the_config_clears(self):
        c = self.container("list-key", start=False)
        (c.work / "a").mkdir()
        conf = c.work / "lists.config"
        conf.write_text(f"name={c.name}\nrootfs_path={c.rootfs}\n"
                        f"upstream_interfaces=eth0\nupstream_interfaces=\nupstream_interfaces=wlan0\n"
                        f"port_forwards=18194:80\nport_forwards=\n"
                        f"bind_mounts={c.work}/a:/mnt/a\nbind_mounts=\n")
        c.start(f"--conf={conf}", rootfs=False, reset=False)
        saved = c.saved_config()
        self.assertEqual(saved["upstream_interfaces"], "wlan0")
        self.assertNotIn("port_forwards", saved)
        self.assertNotIn("bind_mounts", saved)

    def test_unknown_option_in_the_config_refuses_the_start(self):
        # As on the command line. Started without the folder, the container would write into an empty one,
        # and the next save would drop the line.
        c = self.container("bind-badopt", start=False)
        (c.work / "share").mkdir()
        c.start("-B", f"{c.work}/share:/mnt/s")
        c.stop(expect=0)
        conf = c.work / "container.config"
        new = conf.with_name("new.config")
        new.write_text(conf.read_text().replace("share:/mnt/s", "share:/mnt/s:z"))
        new.replace(conf)
        p = c.start(reset=False, expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Unknown bind mount option 'z'", p.stdout + p.stderr)
        self.assertIsNone(c.pid())
        self.assertIn("share:/mnt/s:z", conf.read_text())
        # A new set of options is the way out, as ever
        c.start()

    def test_a_restart_into_a_bad_config_leaves_it_running(self):
        c = Container("bind-badrestart").prepare()
        self.addCleanup(c.cleanup)
        (c.work / "share").mkdir()
        conf = c.work / "x.conf"
        good = f"name={c.name}\nrootfs_path={c.rootfs}\nbind_mounts={c.work}/share:/mnt/s\n"
        conf.write_text(good)
        ds("-C", str(conf), "start", check=True)
        pid = c.pid()
        bad = conf.with_name("bad.conf")
        bad.write_text(good.replace(":/mnt/s", ":/mnt/s:z"))
        p = ds("-C", str(bad), "restart")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Unknown bind mount option 'z'", p.stdout + p.stderr)
        self.assertEqual(c.pid(), pid)

    def test_rw_is_the_default_spelled_out(self):
        c = self.container("bind-rw", start=False)
        (c.work / "share").mkdir()
        c.start("-B", f"{c.work}/share:/mnt/s:rw")
        c.run("touch", "/mnt/s/x")
        self.assertEqual(c.saved_config()["bind_mounts"], f"{c.work}/share:/mnt/s")
        c.stop(expect=0)
        c.start("-B", f"{c.work}/share:/mnt/s:ro:rw")
        self.assertIn("Read-only file system", c.run("touch", "/mnt/s/y", check=False).stderr)

    def test_missing_source_warns_but_starts(self):
        c = self.container("bind-missing", start=False)
        p = c.start("-B", f"{c.work}/nope:/mnt/nope")
        self.assertIn("Failed to bind mount", p.stdout + p.stderr)
        self.assertIsNotNone(c.pid())


class Volatile(DsTest):
    def test_volatile_discards_changes_and_is_saved(self):
        c = self.container("volatile", "-V")
        c.run("touch", "/mark-one")
        self.assertEqual(c.info()["volatile_mode"], 1)
        c.stop()
        self.assertFalse((c.rootfs / "mark-one").exists())
        c.start(rootfs=False, reset=False)
        self.assertEqual(c.saved_config()["volatile_mode"], "1")
        c.run("touch", "/mark-two")
        c.stop()
        self.assertFalse((c.rootfs / "mark-two").exists())
        self.assertFalse((WORKSPACE / "Volatile" / c.name).exists(), "stop left the overlay's directory behind")

    def test_changes_persist_without_volatile(self):
        c = self.container("persist")
        c.run("touch", "/mark")
        c.stop()
        self.assertTrue((c.rootfs / "mark").exists())


class Image(DsTest):
    def test_rootfs_image(self):
        if shutil.which("mkfs.ext4") is None:
            self.skipTest("mkfs.ext4 not installed")
        c = self.container("img", start=False)
        img = c.work / "root.img"
        subprocess.run(["truncate", "-s", "96M", str(img)], check=True)
        subprocess.run(["mkfs.ext4", "-q", "-F", "-d", str(c.rootfs), str(img)], check=True)
        c.start("-i", str(img), rootfs=False)
        mounts = Path("/proc/self/mountinfo").read_text()
        self.assertIn(f" /mnt/Droidspaces/{c.name} ", mounts)
        self.assertTrue(c.sh("cat /etc/passwd"))
        self.assertEqual(c.saved_config()["rootfs_path"], str(img))

        # A second container on the same image would write over the first one's filesystem
        other = self.container("img2", start=False)
        p = other.start("-i", str(img), rootfs=False, expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn(f"is already mounted at /mnt/Droidspaces/{c.name}.", p.stdout + p.stderr)
        self.assertIsNone(other.pid())
        self.assertIsNotNone(c.pid())

        c.stop()
        self.assertNotIn(f" /mnt/Droidspaces/{c.name} ", Path("/proc/self/mountinfo").read_text())
        other.start("-i", str(img), rootfs=False)


class SeveralAtOnce(DsTest):
    """What containers share on the host, while several of them start, stop and restart at the same time."""

    def at_once(self, *commands):
        """Run every command at the same moment, check that each worked, and return what they printed."""
        with ThreadPoolExecutor(len(commands)) as pool:
            results = list(pool.map(lambda args: ds(*args), commands))
        for args, p in zip(commands, results):
            self.assertEqual(p.returncode, 0, f"droidspaces {' '.join(args)}\n{p.stdout}{p.stderr}")
        return [p.stdout + p.stderr for p in results]

    def test_start_restart_and_stop(self):
        every = [self.container(f"many{i}", start=False) for i in range(6)]
        for c in every:
            (c.rootfs / "id").write_text(c.name + "\n")
        self.at_once(*(["-n", c.name, "-r", str(c.rootfs), "--reset", "start"] for c in every))
        before = [c.pid() for c in every]
        up, down = every[:4], every[4:]
        self.at_once(*(["-n", c.name, "restart"] for c in up[:2]), *(["-n", c.name, "stop"] for c in down))
        self.assertEqual({n for n in running_names() if n.startswith("dstest-many")}, {c.name for c in up})
        for c, old in zip(up, before):
            self.assertEqual(c.sh("cat /id; hostname").split(), [c.name, c.name])
            self.assertIn("eth0", c.links())
            self.assertEqual(c.pid() == old, c not in up[:2])
        self.at_once(*(["-n", c.name, "stop"] for c in up), *(["-n", c.name, "start"] for c in down))
        self.assertEqual({n for n in running_names() if n.startswith("dstest-many")}, {c.name for c in down})

    def test_first_starts_never_share_an_address(self):
        # These two names hash to the same address, so both starts look at it first
        pair = [self.container(tag, start=False) for tag in ("same29", "same2584")]
        for _ in range(3):
            self.at_once(*(["-n", c.name, "-r", str(c.rootfs), "--reset", "start"] for c in pair))
            self.assertNotEqual(*(c.info()["nat_ip"] for c in pair))
            self.at_once(*(["-n", c.name, "stop"] for c in pair))

    def test_images_never_race_for_a_loop_device(self):
        if shutil.which("mkfs.ext4") is None:
            self.skipTest("mkfs.ext4 not installed")
        every = [self.container(f"loop{i}", start=False) for i in range(8)]
        for c in every:
            subprocess.run(["truncate", "-s", "96M", str(c.work / "root.img")], check=True)
            subprocess.run(["mkfs.ext4", "-q", "-F", "-d", str(c.rootfs), str(c.work / "root.img")], check=True)
        for _ in range(3):
            for out in self.at_once(*(["-n", c.name, "-i", str(c.work / "root.img"), "--net=none", "--reset", "start"]
                                      for c in every)):
                self.assertNotIn("LOOP_SET_FD", out)
            self.at_once(*(["-n", c.name, "stop"] for c in every))


class Records(DsTest):
    def test_scan_keeps_a_running_container(self):
        c = self.container("scan")
        p = ds("scan", check=True)
        self.assertIn("Scanning system for untracked Droidspaces containers", p.stdout)
        self.assertIsNotNone(c.pid())
        self.assertIn(c.name, [e["name"] for e in ds_json("show")["running"]])

    def test_logs_are_written_and_readable(self):
        c = self.container("logs")
        c.stop()
        self.assertIn(c.name, c.log())
        self.assertIn("stop", c.log().lower())
        self.assertTrue((WORKSPACE / "Logs" / c.name / "console").exists())

    def test_info_json_keys(self):
        c = self.container("infokeys")
        d = c.info()
        for key in ("host_platform", "host_arch", "name", "pid", "os", "hostname", "ip", "ip6", "uptime_sec", "uptime",
                    "ram_used_kb", "cpu_permill", "ram_limit_kb", "cpu_limit_permill", "swap_allowed", "ram_total_kb",
                    "networking_mode", "nat_ip", "disable_ipv6", "hw_access", "volatile_mode", "force_cgroup_v1",
                    "memory_limit", "cpu_quota", "cpu_period", "pids_limit", "sandboxing_allowed", "vts_allowed",
                    "foreground_mode", "dns_servers", "port_forwards", "bind_mount_count", "env_var_count"):
            self.assertIn(key, d)
        self.assertEqual((d["host_platform"], d["pid"]), ("Linux", c.pid()))
        self.assertIn(c.name, ds("-n", c.name, "info", check=True).stdout)
