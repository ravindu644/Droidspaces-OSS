"""Commands that need no container: version, help, mode, check, scan, argument validation."""

import os
import re
import shutil
import subprocess
import unittest

from dstest import CACHE, DS, Container, DsTest, ds, ds_json, require_daemon, tree_version


def setUpModule():
    require_daemon()


class Cli(DsTest):
    def test_version_matches_tree(self):
        # The daemon serves every command with the installed binary, so a stale install fails here first.
        self.assertEqual(ds("version", check=True).stdout.strip(), "v" + tree_version())
        self.assertEqual(ds("--version", check=True).stdout.strip(), "v" + tree_version())

    def test_help_lists_every_command(self):
        out = ds("help", check=True).stdout
        self.assertTrue(out.startswith("Droidspaces v"), out[:80])
        self.assertIn("Usage: droidspaces [options] <command> [args]", out)
        for cmd in ("start", "stop", "restart", "enter", "console", "run", "info", "pid", "show", "scan", "check", "help", "version", "daemon", "mode"):
            self.assertRegex(out, re.compile(rf"^\s+{cmd}\b", re.M), f"{cmd} missing from help")
        for flag in ("--rootfs", "--rootfs-img", "--name", "--hostname", "--conf", "--net", "--gateway", "--macvlan-parent",
                     "--nat-ip", "--upstream", "--port", "--dns", "--disable-ipv6", "--hw-access", "--gpu", "--zygone",
                     "--memory", "--allow-swap", "--cpus", "--cpuset-cpus", "--pids-limit", "--privileged", "--allow-sandboxing",
                     "--allow-vts", "--foreground", "--init", "--user", "--stdin", "--env", "--bind", "--reset", "--json", "--version"):
            self.assertIn(flag, out, f"{flag} missing from help")

    def test_mode_is_daemon(self):
        self.assertEqual(ds("mode", check=True).stdout.strip(), "daemon")

    def test_check_json(self):
        # check is never proxied, so it runs as us: root=0 is right and requirements_met follows it.
        d = ds_json("check")
        self.assertEqual(d["kernel_version"], 1)
        self.assertIn("requirements_met", d)
        self.assertIn(tree_version(), d["version"])
        for probe in ("pid_ns", "mnt_ns", "net_ns", "cgroup2", "veth", "bridge", "seccomp", "overlayfs", "cpu_pinning", "idmapped_binds"):
            self.assertIn(d[probe], (0, 1), probe)
        # The probe asks for a real filter; every kernel this suite runs on has seccomp filters
        self.assertEqual(d["seccomp"], 1)

    def test_check_human(self):
        # The JSON always exits 0, the report exits 1 with a required feature missing (we are not root)
        p = ds("check")
        self.assertEqual(p.returncode, 1 - ds_json("check")["requirements_met"], p.stderr)
        self.assertIn("Summary:", p.stdout)

    def test_show_json_shape(self):
        d = ds_json("show")
        self.assertIsInstance(d["total"], int)
        self.assertIsInstance(d["ram_total_kb"], int)
        self.assertIsInstance(d["running"], list)

    def test_show_human_with_nothing_running(self):
        p = ds("show", check=True)
        self.assertTrue(p.stdout.strip())

    def test_unknown_command(self):
        p = ds("frobnicate")
        self.assertEqual(p.returncode, 2)
        self.assertIn("Unknown command: 'frobnicate'", p.stderr)
        self.assertIn("help", p.stderr)
        self.assertEqual(p.stdout, "")

    def test_typo_suggests_the_real_spelling(self):
        self.assertIn("Did you mean 'start'?", ds("strat").stderr)
        self.assertIn("Did you mean --name?", ds("--nmae=x", "start").stderr)

    def test_option_mistakes_are_named(self):
        # Each case once printed "Unknown or incomplete option", --memory with
        # a raw byte where the letter should be
        for args, msg in ((["--v"], "Ambiguous option: --v could be --volatile, --version"),
                          (["--memory"], "--memory needs a value"),
                          (["-n"], "--name (-n) needs a value"),
                          (["--json=1", "show"], "--json takes no value"),
                          (["-v"], "Unknown option: -v"),
                          (["-:"], "Unknown option: -:")):
            p = ds(*args)
            self.assertEqual(p.returncode, 2, args)
            self.assertIn(msg, p.stderr, args)

    def test_all_goes_with_stop_only(self):
        for args in (["--all", "start"], ["--all", "show"], ["--name=x", "--all", "stop"], ["--all"]):
            p = ds(*args)
            self.assertEqual(p.returncode, 2, args)
        self.assertIn("--all goes with 'stop' alone", ds("--all", "restart").stderr)

    def test_no_command_and_help_need_no_root(self):
        # Without the daemon, a user who is not root hit the root gate before these
        env = dict(os.environ, DS_NO_PROXY="1")
        p = subprocess.run([DS], capture_output=True, text=True, env=env, timeout=60)
        self.assertEqual(p.returncode, 2)
        self.assertIn("Missing command", p.stderr)
        p = subprocess.run([DS, "--help"], capture_output=True, text=True, env=env, timeout=60)
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertIn("Usage: droidspaces", p.stdout)
        p = subprocess.run([DS, "--version"], capture_output=True, text=True, env=env, timeout=60)
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertTrue(p.stdout.startswith("v"), p.stdout)

    def test_cpuset_cpus_takes_only_a_cpu_list(self):
        # The value goes into container.config, so a newline must never get through
        for value in ("0\nnet_mode=host", "1 2", "a"):
            self.assertNotEqual(ds(f"--cpuset-cpus={value}", "version").returncode, 0, value)

    def test_unknown_option_is_rejected(self):
        # A misspelt flag must not be dropped on the floor.
        p = ds("--bogus-option", "version")
        self.assertEqual(p.returncode, 2)

    def test_daemon_needs_root(self):
        p = ds("daemon")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Root privileges required", p.stdout + p.stderr)

    def test_direct_mode_check_works_without_daemon(self):
        env = dict(os.environ, DS_NO_PROXY="1")
        p = subprocess.run([DS, "check"], capture_output=True, text=True, env=env, timeout=60)
        self.assertIn("Summary:", p.stdout, p.stderr)

    def test_long_argv0_is_not_truncated(self):
        # A build in a nested checkout runs by a path past 64 bytes; prog_name must hold all of it
        link = CACHE / ("x" * 80) / "droidspaces"
        link.parent.mkdir(parents=True, exist_ok=True)
        link.unlink(missing_ok=True)
        link.symlink_to(shutil.which(DS) or DS)
        p = subprocess.run([str(link), "version"], capture_output=True, text=True, timeout=60)
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertNotIn("String truncation", p.stdout + p.stderr)

    def test_scan_runs_without_containers(self):
        p = ds("scan", check=True)
        self.assertIn("Scanning system for untracked Droidspaces containers", p.stdout)


class StartValidation(DsTest):
    """start must refuse bad input before anything is created."""

    def setUp(self):
        self.c = Container("validation").prepare()
        self.addCleanup(self.c.cleanup)

    def test_name_is_mandatory(self):
        p = ds("-r", str(self.c.rootfs), "start")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Container name is mandatory", p.stdout + p.stderr)

    def test_invalid_name(self):
        for bad in ("../x", "a/b", "..", "x\ty"):
            p = ds("-n", bad, "-r", str(self.c.rootfs), "start")
            self.assertNotEqual(p.returncode, 0, bad)
            self.assertIn("Invalid container name", p.stdout + p.stderr)

    def test_missing_rootfs(self):
        p = ds("-n", self.c.name, "-r", "/nonexistent/rootfs", "start")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Rootfs directory not found", p.stdout + p.stderr)

    def test_rootfs_is_required(self):
        p = ds("-n", self.c.name, "start")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("No rootfs target specified", p.stdout + p.stderr)

    def test_init_path_must_be_absolute(self):
        p = self.c.start("--init=sbin/init", expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIsNone(self.c.pid())

    def test_bind_dest_must_be_absolute(self):
        p = self.c.start("-B", f"{self.c.work}:relative", expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIsNone(self.c.pid())

    def test_start_rejects_a_name_list(self):
        p = ds("-n", "a,b", "-r", str(self.c.rootfs), "start")
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("does not support multiple containers", p.stdout + p.stderr)
