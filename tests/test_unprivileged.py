"""Unprivileged containers: --unprivileged boots a rootfs in a user namespace, where root inside is an
ordinary uid outside (ids 0..65535 inside are IDMAP_BASE.. outside).

The runtime only starts a rootfs whose files are already owned by that range and shifts nothing itself,
and these tests run without sudo. So the shifting is done by a normal privileged test container, whose
root is the host's root: it binds the unprivileged work directory and chowns inside it. The same helper
deletes those trees afterwards, which nobody else out here may.

The work directory is under /var/tmp, not the usual cache: the container's root is a stranger on the
host and has to be able to walk to its rootfs, and a home directory is often 0700. It is made with
mkdtemp, because a root helper chowns and deletes in it and /var/tmp is everybody's: a name anyone
could guess could be put there first and aimed somewhere else.
"""

import fcntl
import glob
import os
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

from dstest import (WORKSPACE, Container, DsTest, base_rootfs, ds, pty_session, require_daemon,
                    wrong_readonly_mounts)

IDMAP_BASE = 1024000000
IDMAP_RANGE = 65536
WORK = None
helper = None


def setUpModule():
    global WORK, helper
    require_daemon()
    if "--unprivileged" not in ds("--help").stdout:
        raise unittest.SkipTest("the installed droidspaces has no --unprivileged")
    WORK = Path(tempfile.mkdtemp(prefix="droidspaces-tests-", dir="/var/tmp"))
    WORK.chmod(0o755)
    helper = Container("unpriv-helper")
    try:
        helper.prepare().start("-B", f"{WORK}:/work")
    except BaseException:
        # unittest does not call tearDownModule when setUpModule raises.
        helper.cleanup()
        shutil.rmtree(WORK, ignore_errors=True)
        raise


def tearDownModule():
    if helper is None:
        return
    # Whatever a failed test left behind is owned by the mapped range, so it goes from in here.
    helper.sh("rm -rf /work/* /work/.[!.]* 2>/dev/null; true", check=False)
    helper.cleanup()
    shutil.rmtree(WORK, ignore_errors=True)


class Unpriv(Container):
    """A test container whose rootfs is shifted into the mapped range."""

    def __init__(self, tag):
        super().__init__(tag)
        self.work = WORK / self.name
        self.rootfs = self.work / "rootfs"

    def prepare(self, shifted=True):
        self._wipe()
        self.work.mkdir(parents=True)
        self.work.chmod(0o755)  # whatever the umask: the container's root has to walk through here
        subprocess.run(["cp", "-a", "--reflink=auto", str(base_rootfs()), str(self.rootfs)], check=True)
        if shifted:
            self.shift()
        return self

    def shift(self):
        # The base rootfs was unpacked without root, so every file in it belongs to whoever ran the
        # tests. Inside the container that has to read as root, and tester's home as tester.
        inside = f"/work/{self.name}/rootfs"
        helper.sh(f"chown -R -h {IDMAP_BASE}:{IDMAP_BASE} {inside} && "
                  f"chown -R -h {IDMAP_BASE + 1000}:{IDMAP_BASE + 1000} {inside}/home/tester")

    def _wipe(self):
        # The helper deletes what only root may. No moving aside as the base class does: its
        # .stale directory is in the cache, which can be another filesystem than /var/tmp.
        if helper is not None and self.work.exists():
            helper.sh(f"rm -rf /work/{self.name}", check=False)
        shutil.rmtree(self.work, ignore_errors=True)


class UnprivTest(DsTest):
    def container(self, tag, *flags, start=True, shifted=True, **kw):
        c = Unpriv(tag).prepare(shifted=shifted)
        self.addCleanup(c.cleanup)
        if start:
            c.start("--unprivileged", *flags, **kw)
        return c

    @classmethod
    def shared_container(cls, tag, *flags, **kw):
        c = Unpriv(tag).prepare()
        cls.addClassCleanup(c.cleanup)
        c.start("--unprivileged", *flags, **kw)
        return c


def host_uid(pid):
    with open(f"/proc/{pid}/status") as f:
        for line in f:
            if line.startswith("Uid:"):
                return int(line.split()[1])
    return None


class Identity(UnprivTest):
    @classmethod
    def setUpClass(cls):
        cls.c = cls.shared_container("unpriv")

    def test_root_inside_is_a_stranger_outside(self):
        self.assertEqual(self.c.sh("id -u"), "0")
        self.assertEqual(self.c.sh("cat /proc/1/uid_map").split(), ["0", str(IDMAP_BASE), str(IDMAP_RANGE)])
        self.assertEqual(self.c.sh("cat /proc/1/gid_map").split(), ["0", str(IDMAP_BASE), str(IDMAP_RANGE)])
        self.assertEqual(host_uid(self.c.pid()), IDMAP_BASE)

    def test_run_on_a_terminal_gets_a_pty_of_the_container(self):
        # This root is not trusted with the caller's terminal, see the same test in test_lifecycle.
        text, code = pty_session(["-n", self.c.name, "run", "--", "tty; exit 7"], None)
        self.assertRegex(text, r"/dev/pts/\d+")
        self.assertEqual(code, 7)

    def test_a_user_inside_is_the_base_plus_its_uid(self):
        self.assertEqual(self.c.sh("id -u", user="tester"), "1000")
        self.c.sh("touch /home/tester/made-inside", user="tester")
        self.assertEqual((self.c.rootfs / "home/tester/made-inside").stat().st_uid, IDMAP_BASE + 1000)

    def test_info_reports_it(self):
        self.assertEqual(self.c.info()["unprivileged"], 1)

    def test_reset_keeps_it(self):
        # The rootfs is still shifted after a reset, so a config that forgot would never start again.
        c = self.container("unpriv-reset", "--dns=9.9.9.9")
        c.stop()
        c.start(rootfs=False, reset=True)
        self.assertEqual(c.info()["unprivileged"], 1)
        self.assertNotIn("9.9.9.9", c.sh("cat /etc/resolv.conf"))

    def test_enter(self):
        text, code = self.c.enter("echo MARK-$(id -u)-$(id -un)")
        self.assertIn("MARK-0-root", text)
        self.assertEqual(code, 0)
        text, _ = self.c.enter("echo MARK-$(id -u)", user="tester")
        self.assertIn("MARK-1000", text)

    def test_a_getty_gets_the_console(self):
        # It has to become the console's controlling process. Taking that from another session needs
        # root on the host, so nobody may hold it before.
        c = self.container("unpriv-getty", start=False, shifted=False)
        with open(c.rootfs / "etc/inittab", "a") as f:
            f.write("console::respawn:/sbin/getty 38400 console\n")
        c.shift()
        c.start("--unprivileged")
        tty = c.sh("""
            for i in 1 2 3 4 5 6 7 8 9 10; do
                p=$(pgrep -f '[g]etty 38400 console') && tty=$(cut -d' ' -f7 /proc/$p/stat) && [ "$tty" != 0 ] && break
                sleep 0.5
            done
            echo "$tty" """)
        self.assertNotIn(tty, ("", "0"))

    def test_the_hostname_is_ours_to_set(self):
        # Only true when the UTS namespace was born inside the user namespace.
        self.assertEqual(self.c.sh("hostname renamed && hostname"), "renamed")
        self.c.sh(f"hostname {self.c.name}")

    def test_our_own_mounts_work(self):
        self.assertEqual(self.c.sh("mount -t tmpfs none /mnt && echo ok && umount /mnt"), "ok")

    def test_device_nodes_cannot_be_made(self):
        p = self.c.run("mknod", "/tmp/sda", "b", "8", "0", check=False)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Operation not permitted", p.stderr)

    def test_a_device_node_in_the_rootfs_cannot_be_opened(self):
        # One the guest could not make, brought in the way a tarball or a privileged past does.
        # 1:3 is /dev/null: harmless if it ever opens, and a regular file would take the write too.
        c = self.container("unpriv-node", start=False)
        node = f"/work/{c.name}/rootfs/root/planted"
        helper.sh(f"mknod {node} c 1 3 && chown {IDMAP_BASE}:{IDMAP_BASE} {node} && chmod 600 {node}")
        c.start("--unprivileged")
        p = c.run("sh", "-c", "echo x > /root/planted", check=False)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Permission denied", p.stderr)
        self.assertIn("nodev", c.sh("grep ' / ' /proc/mounts"))

    def test_the_host_kernel_log_is_out_of_reach(self):
        # syslog(2) is refused by seccomp in this mode, whatever kernel.dmesg_restrict says: the host's
        # log carries other processes' details. There is no /dev/kmsg node to read it through either.
        p = self.c.run("dmesg", check=False)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Operation not permitted", p.stderr)

    def test_host_sysctls_are_out_of_reach_even_without_the_mask(self):
        # Writes back the value that is already there, so a hole in the confinement changes nothing.
        # The mask is lifted first: what has to refuse is the kernel, on ownership alone.
        p = self.c.run("sh", "-c", "v=$(cat /proc/sys/kernel/panic) && mount -o remount,bind,rw /proc/sys && "
                       "echo $v > /proc/sys/kernel/panic", check=False)
        self.c.sh("mount -o remount,bind,ro /proc/sys", check=False)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("Permission denied", p.stderr)

    def test_ping_range_covers_the_mapped_gids(self):
        self.assertEqual(self.c.sh("cat /proc/sys/net/ipv4/ping_group_range").split(), ["0", str(IDMAP_RANGE - 1)])


class Lifecycle(UnprivTest):
    def test_stop_and_start_again(self):
        c = self.container("unpriv-life")
        first = c.pid()
        c.stop(expect=0)
        self.assertIsNone(c.pid())
        c.start("--unprivileged")
        self.assertNotEqual(c.pid(), first)
        self.assertEqual(c.sh("id -u"), "0")

    def test_restart(self):
        c = self.container("unpriv-restart")
        first = c.pid()
        c.restart()
        self.assertNotEqual(c.pid(), first)
        self.assertEqual(host_uid(c.pid()), IDMAP_BASE)

    def test_a_session_stays_in_the_cgroup_when_its_leaf_refuses(self):
        c = self.container("unpriv-leaf", "--pids-limit=200")
        self.assertEqual(c.sh("grep ^0:: /proc/self/cgroup"), "0::/ds-enter")
        # One threaded cgroup beside it, and the leaf takes no process any more
        c.sh("(echo 0 > /sys/fs/cgroup/cgroup.procs; sleep 1; mkdir /sys/fs/cgroup/t; "
             "echo threaded > /sys/fs/cgroup/t/cgroup.type) > /dev/null 2>&1 &")
        time.sleep(2)
        self.assertEqual(c.sh("cat /sys/fs/cgroup/ds-enter/cgroup.type; grep ^0:: /proc/self/cgroup"),
                         "domain invalid\n0::/")

    def test_it_can_limit_cgroups_of_its_own(self):
        self.assert_own_limits_work(self.container("unpriv-cgown"))

    def test_cgroups_it_left_behind_do_not_stop_the_next_start(self):
        # As deep as it likes, and with a leading dot
        c = self.container("unpriv-cgtree")
        c.sh("cd /sys/fs/cgroup && mkdir .hidden && i=0 && "
             "while [ $i -lt 1000 ]; do mkdir d && cd d || exit 1; i=$((i + 1)); done")
        c.stop(expect=0)
        self.assertFalse(Path(f"/sys/fs/cgroup/droidspaces/{c.name}").exists())
        c.start("--unprivileged")
        self.assertIsNotNone(c.pid())

    def test_volatile(self):
        c = self.container("unpriv-vol", "--volatile")
        self.assertEqual(c.fstype("/"), "overlay")
        # In / and not in /root, which is 0700 and now the mapped root's: we could not look in there.
        c.sh("echo gone > /volatile-marker")
        self.assertEqual(c.sh("cat /volatile-marker"), "gone")
        c.stop(expect=0)
        self.assertTrue((c.rootfs / "etc").exists())
        self.assertFalse((c.rootfs / "volatile-marker").exists())
        self.assertFalse((WORKSPACE / "Volatile" / c.name).exists())


class Image(UnprivTest):
    def image(self, c):
        """The rootfs as an ext4 image, owned by the mapped root: mkfs runs where our own uid reads as that one."""
        img = c.work / "root.img"
        subprocess.run(["truncate", "-s", "96M", str(img)], check=True)
        subprocess.run(["unshare", f"--map-user={IDMAP_BASE}", f"--map-group={IDMAP_BASE}",
                        "mkfs.ext4", "-q", "-F", "-E", f"root_owner={IDMAP_BASE}:{IDMAP_BASE}",
                        "-d", str(c.rootfs), str(img)], check=True)
        return str(img)

    def check(self, tag, *flags):
        if shutil.which("mkfs.ext4") is None:
            self.skipTest("mkfs.ext4 not installed")
        c = self.container(tag, start=False, shifted=False)
        c.start("--unprivileged", "-i", self.image(c), *flags, rootfs=False)
        # Inside, setuid still works: a user reads a file that is root's alone. Not with BusyBox, it
        # gives the privilege up by itself.
        setup = ("cp /usr/bin/scanelf /suid-scanelf && chmod 4755 /suid-scanelf && "
                 "cp /bin/busybox /root-only && chmod 600 /root-only")
        for again in (False, True):
            if again:
                c.restart()  # keeps the image mounted
            # The host's side of the image gives nobody there a setuid program or a device
            host = [line.split()[5].split(",") for line in Path("/proc/self/mountinfo").read_text().splitlines()
                    if line.split()[4] == f"/mnt/Droidspaces/{c.name}"]
            self.assertEqual(len(host), 1)
            self.assertIn("nosuid", host[0])
            self.assertIn("nodev", host[0])
            c.sh(setup)
            self.assertIn("/root-only", c.run("/suid-scanelf", "-BF", "%F", "/root-only", user="tester").stdout)
            self.assertNotIn("/root-only", c.run("scanelf", "-BF", "%F", "/root-only", user="tester", check=False).stdout)

    def test_setuid_works_inside_and_not_on_the_host(self):
        self.check("unpriv-img")

    def test_the_same_for_a_volatile_one(self):
        self.check("unpriv-img-vol", "--volatile")


class Binds(UnprivTest):
    def share(self, c):
        share = c.work / "share"
        share.mkdir()
        share.chmod(0o777)
        (share / "file").write_text("hello\n")
        return share

    def test_a_read_only_bind_is_locked(self):
        c = self.container("unpriv-bind", start=False)
        share = self.share(c)
        c.start("--unprivileged", "-B", f"{share}:/mnt/ro:ro", "-B", f"{share}:/mnt/rw")
        self.assertEqual(c.sh("cat /mnt/ro/file"), "hello")
        self.assertIn("Read-only file system", c.run("touch", "/mnt/ro/x", check=False).stderr)
        # A bind the guest's own root had made from nothing could be flipped back. This one is its copy
        # of what the host parked read-only (sorted by destination, so /mnt/ro is the first), and the
        # flag came along locked.
        self.assertNotEqual(c.run("mount", "-o", "remount,bind,rw", "/mnt/ro", check=False).returncode, 0)
        self.assertIn("Read-only file system", c.run("touch", "/mnt/ro/x", check=False).stderr)
        park = "/dev/.droidspaces/bind0"
        self.assertNotEqual(c.run("mount", "-o", "remount,bind,rw", park, check=False).returncode, 0)
        self.assertIn("Read-only file system", c.run("touch", f"{park}/x", check=False).stderr)
        self.assertEqual(c.sh("touch /mnt/rw/from-inside && echo ok"), "ok")
        self.assertEqual((share / "from-inside").stat().st_uid, IDMAP_BASE)
        # Only root in there walks the parking place: a bind behind a closed directory stays closed.
        self.assertNotEqual(c.run("ls", park, user="tester", check=False).returncode, 0)

    def test_read_only_covers_the_mounts_below(self):
        self.assertEqual(wrong_readonly_mounts(self.container("unpriv-ro-sub", "-B", "/run:/mnt/run:ro")), [])

    def test_its_mounts_are_its_own_to_take_down(self):
        # What the host mounted for it arrives locked, and an init fails to unmount that at every
        # shutdown. So the container's root makes them itself: /tmp, /run, and its copy of each bind.
        c = self.container("unpriv-own", start=False)
        share = self.share(c)
        c.start("--unprivileged", "-B", f"{share}:/mnt/ro:ro")
        for mnt in ("/mnt/ro", "/tmp"):
            self.assertEqual(c.run("umount", "-l", mnt, check=False).returncode, 0, mnt)

    def test_a_file_bound_over_resolv_conf_stays(self):
        # The guest's network files are written after the binds, so the runtime finds this one mounted
        # and leaves it. Written first, its own resolv.conf is a symlink, and a bind onto one is refused.
        c = self.container("unpriv-resolv", start=False)
        share = self.share(c)
        (share / "resolv").write_text("nameserver 192.0.2.53\n")
        c.start("--unprivileged", "-B", f"{share}/resolv:/etc/resolv.conf")
        self.assertEqual(c.sh("cat /etc/resolv.conf"), "nameserver 192.0.2.53")

    def test_a_destination_behind_a_planted_symlink_stays_inside(self):
        c = self.container("unpriv-link")
        share = self.share(c)
        victim = c.work / "victim"
        victim.mkdir()
        # The guest aims the next boot's bind at a directory outside its rootfs. The same path has to
        # exist inside too, or the link dangles in there and the bind is only skipped.
        c.sh(f"mkdir -p {victim} && ln -s {victim} /mnt/link")
        c.stop(expect=0)
        c.start("--unprivileged", "-B", f"{share}/file:/mnt/link/bound")
        self.assertEqual(list(victim.iterdir()), [])
        self.assertEqual(c.sh(f"cat {victim}/bound"), "hello")

    def test_the_host_root_is_not_a_source(self):
        c = self.container("unpriv-root", "-B", "/:/mnt/host")
        self.assertEqual(c.sh("ls /mnt/host 2>/dev/null | wc -l"), "0")


class OwnerBinds(UnprivTest):
    """-B SRC:DEST:owner[=UID]: an idmapped bind where only the folder's owner on the host is mapped, to
    the container's root (or to UID), and every other host id stays nobody (systemd-nspawn's rootidmap).
    The share is ours, so ours is the owner: what the container writes there is ours on the host."""

    def start_owner(self, c, *binds):
        flags = ["--unprivileged"]
        for b in binds:
            flags += ["-B", b]
        p = c.start(*flags)
        if "Cannot map the owner" in c.log() and "host's root" not in c.log():
            self.skipTest("this kernel or filesystem cannot make idmapped mounts")
        return p

    def share(self, c):
        share = c.work / "share"
        share.mkdir()
        share.chmod(0o777)
        (share / "file").write_text("hello\n")
        return share

    def test_the_folder_owner_is_root_inside(self):
        c = self.container("unpriv-owner", start=False)
        share = self.share(c)
        # One more file, of a host user that is in no map at all
        helper.sh(f"touch /work/{c.name}/share/stranger && chown 4242:4242 /work/{c.name}/share/stranger")
        self.start_owner(c, f"{share}:/mnt/own:owner", f"{share}:/mnt/plain")
        self.assertEqual(c.sh("stat -c %u /mnt/own/file"), "0")
        self.assertEqual(c.sh("stat -c %u /mnt/own/stranger"), "65534")
        self.assertEqual(c.sh("stat -c %u /mnt/plain/file"), "65534")
        c.sh("echo x > /mnt/own/by-root")
        self.assertEqual((share / "by-root").stat().st_uid, os.getuid())
        opts = c.sh("grep ' /mnt/own ' /proc/mounts").split()[3].split(",")
        self.assertIn("nosuid", opts)
        self.assertIn("nodev", opts)
        self.assertIn(f"{share}:/mnt/own:owner", c.saved_config()["bind_mounts"])

    def test_the_folder_owner_can_be_a_user_inside(self):
        c = self.container("unpriv-owner-uid", start=False)
        share = self.share(c)
        self.start_owner(c, f"{share}:/mnt/own:ro:owner=1000")
        self.assertEqual(c.sh("stat -c %u /mnt/own/file"), "1000")
        self.assertIn("Read-only file system", c.run("touch", "/mnt/own/x", user="tester", check=False).stderr)
        self.assertIn(f"{share}:/mnt/own:ro:owner=1000", c.saved_config()["bind_mounts"])

    def test_a_user_inside_writes_as_the_folder_owner_and_root_cannot(self):
        c = self.container("unpriv-owner-w", start=False)
        share = self.share(c)
        self.start_owner(c, f"{share}:/mnt/own:owner=1000")
        c.run("sh", "-c", "echo x > /mnt/own/by-tester", user="tester")
        self.assertEqual((share / "by-tester").stat().st_uid, os.getuid())
        # Root inside is not the owner here, and has no id on this mount to write with
        self.assertNotEqual(c.run("touch", "/mnt/own/by-root", check=False).returncode, 0)
        self.assertFalse((share / "by-root").exists())

    def test_its_flags_are_locked_inside(self):
        c = self.container("unpriv-owner-lock", start=False)
        share = self.share(c)
        self.start_owner(c, f"{share}:/mnt/own:ro:owner")
        for opts in ("remount,bind,rw", "remount,bind,suid", "remount,bind,dev"):
            c.run("mount", "-o", opts, "/mnt/own", check=False)
        mounted = c.sh("grep ' /mnt/own ' /proc/mounts").split()[3].split(",")
        for flag in ("ro", "nosuid", "nodev"):
            self.assertIn(flag, mounted)
        self.assertIn("Read-only file system", c.run("touch", "/mnt/own/x", check=False).stderr)

    def test_a_symlink_in_the_source_path_is_not_followed(self):
        # Whoever can write a directory above the source could aim it at another folder, and the
        # container's root would then write as that folder's owner. So a link anywhere in the path
        # means no mapping, only the usual bind.
        c = self.container("unpriv-owner-link", start=False)
        share = self.share(c)
        (c.work / "via").symlink_to(c.work)
        c.start("--unprivileged", "-B", f"{c.work}/via/share:/mnt/own:owner")
        self.assertIn("a symlink in its path", c.log())
        self.assertEqual(c.sh("stat -c %u /mnt/own/file"), "65534")

    def test_a_folder_of_the_host_root_is_not_mapped(self):
        c = self.container("unpriv-owner-root", start=False)
        helper.sh(f"mkdir /work/{c.name}/rootdir && echo hi > /work/{c.name}/rootdir/f && chmod 755 /work/{c.name}/rootdir")
        c.start("--unprivileged", "-B", f"{c.work}/rootdir:/mnt/own:owner")
        self.assertIn("belongs to the host's root", c.log())
        self.assertEqual(c.sh("stat -c %u /mnt/own/f"), "65534")
        self.assertNotEqual(c.run("touch", "/mnt/own/x", check=False).returncode, 0)

    def test_a_privileged_container_ignores_it(self):
        # Its root is the host's own: there is no user namespace to map an owner into
        c = Container("owner-priv").prepare()
        self.addCleanup(c.cleanup)
        share = c.work / "share"
        share.mkdir()
        (share / "file").write_text("hello\n")
        c.start("-B", f"{share}:/mnt/own:owner")
        self.assertIn("owner mapping needs an unprivileged container", c.log())
        self.assertEqual(c.sh("cat /mnt/own/file"), "hello")

    def test_unknown_options_are_refused(self):
        c = self.container("unpriv-owner-bad", start=False)
        share = self.share(c)
        for opt in ("rox", "owner=65536", "owner=12a", "owner="):
            p = c.start("--unprivileged", "-B", f"{share}:/mnt/x:{opt}", expect=None)
            self.assertNotEqual(p.returncode, 0, opt)
            self.assertIn("Unknown bind mount option", p.stdout + p.stderr, opt)


class Refusals(UnprivTest):
    def test_a_rootfs_that_is_not_shifted(self):
        c = self.container("unpriv-plain", start=False, shifted=False)
        p = c.start("--unprivileged", expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("not shifted", p.stdout + p.stderr)
        self.assertIsNone(c.pid())

    def test_a_shifted_rootfs_without_the_option(self):
        c = self.container("unpriv-noflag", start=False)
        p = c.start(expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("shifted for unprivileged mode", p.stdout + p.stderr)
        self.assertIsNone(c.pid())

    def test_a_shifted_rootfs_whose_root_gave_its_top_away(self):
        # chown 5:7 / inside is the guest's to do, and must not be a way around the refusal
        c = self.container("unpriv-top", start=False)
        for owner in (f"{IDMAP_BASE + 5}:{IDMAP_BASE + 7}", f"0:{IDMAP_BASE + 7}"):
            helper.sh(f"chown {owner} /work/{c.name}/rootfs")
            p = c.start(expect=None)
            self.assertNotEqual(p.returncode, 0, owner)
            self.assertIn("shifted for unprivileged mode", p.stdout + p.stderr)
            self.assertIsNone(c.pid())

    def test_a_rootfs_its_root_cannot_walk_to(self):
        c = self.container("unpriv-closed", start=False)
        c.work.chmod(0o700)
        self.addCleanup(c.work.chmod, 0o755)
        p = c.start("--unprivileged", expect=None)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn(f"cannot enter {c.work}", p.stdout + p.stderr)
        self.assertIsNone(c.pid())


class Symlinks(UnprivTest):
    """The rootfs is the guest's to prepare, and while it boots the host's files are at /.old_root."""

    def refused(self, c, name, *flags):
        p = c.start(*flags, expect=None)
        self.assertIsNone(c.pid(), name)
        self.assertNotEqual(p.returncode, 0, name)
        self.assertIn(f"/{name} in the rootfs is not a directory", p.stdout + p.stderr + c.log())

    def test_a_mountpoint_that_is_one_stops_the_boot(self):
        c = self.container("unpriv-links", start=False)
        root = f"/work/{c.name}/rootfs"
        helper.sh(f"mkdir {root}/elsewhere && chown {IDMAP_BASE}:{IDMAP_BASE} {root}/elsewhere")
        for name in ("run", "tmp", "proc", "sys", ".old_root"):
            helper.sh(f"rm -rf {root}/{name} && ln -s elsewhere {root}/{name}")
            self.refused(c, name, "--unprivileged")
            helper.sh(f"rm {root}/{name} && mkdir {root}/{name} && chown {IDMAP_BASE}:{IDMAP_BASE} {root}/{name}")
        c.start("--unprivileged")
        self.assertIsNotNone(c.pid())

    def test_old_root_in_a_privileged_container(self):
        c = Container("links").prepare()
        self.addCleanup(c.cleanup)
        (c.rootfs / ".old_root").symlink_to("mnt")
        self.refused(c, ".old_root")

    def test_etc_group_does_not_pick_up_a_file_of_the_host(self):
        c = self.container("unpriv-group", start=False)
        (c.work / "outside").write_text("outside:x:4242:\n")
        helper.sh(f"ln -sf /.old_root{c.work}/outside /work/{c.name}/rootfs/etc/group")
        c.start("--unprivileged", "--gpu")
        self.assertNotIn("outside", c.sh("cat /etc/group 2>/dev/null; true"))
        self.assertEqual(c.sh("ls -d /.old_root 2>/dev/null; true"), "")

    def test_the_x11_socket_still_gets_in(self):
        if not os.path.exists("/tmp/.X11-unix/X0"):
            self.skipTest("host has no X11 socket at /tmp/.X11-unix/X0")
        c = self.container("unpriv-x11", "-X")
        self.assertEqual(c.sh("[ -S /tmp/.X11-unix/X0 ] && stat -c %a /tmp/.X11-unix"), "1777")


class Fallbacks(UnprivTest):
    def test_what_a_user_namespace_cannot_have_goes_back_to_the_default(self):
        c = self.container("unpriv-fallback", start=False)
        p = c.start("--unprivileged", "--net=host", "--hw-access", "--force-cgroupv1", "--privileged=noseccomp")
        out = p.stdout + p.stderr
        for what in ("Host networking", "Hardware access", "Cgroup v1", "--privileged"):
            self.assertIn(f"{what} is not available in unprivileged mode", out)
        info = c.info()
        self.assertEqual(info["networking_mode"], "NAT")
        self.assertEqual(info["hw_access"], "none")
        self.assertEqual(info["force_cgroup_v1"], 0)
        self.assertNotIn("privileged_mode", info)
        # A network namespace of its own, not the host's
        self.assertIn("eth0", c.sh("ls /sys/class/net"))
        self.assertEqual(c.sh("grep Seccomp: /proc/1/status").split()[1], "2")
        # And saved that way: the next start has nothing left to correct
        c.stop(expect=0)
        p = c.start(reset=False)
        self.assertNotIn("not available in unprivileged mode", p.stdout + p.stderr)
        self.assertEqual(c.info()["networking_mode"], "NAT")

    def test_gpu_access_does_not_bring_the_cameras(self):
        # `sudo modprobe -a vivid vim2m` gives a host a fake camera and a fake codec
        cameras, codecs = [], []
        for node in glob.glob("/dev/video*"):
            cap = bytearray(104)  # struct v4l2_capability, device_caps at 88
            with open(node, "rb", buffering=0) as f:
                fcntl.ioctl(f, 0x80685600, cap)  # VIDIOC_QUERYCAP
            caps = int.from_bytes(cap[88:92], sys.byteorder)
            (codecs if caps & 0xC000 else cameras).append(node)  # V4L2_CAP_VIDEO_M2M, _MPLANE
        if not cameras:
            self.skipTest("host has no camera at /dev/video*")
        inside = self.container("unpriv-gpu", "--gpu").sh("ls /dev/video* 2>/dev/null; true").split()
        for node in cameras:
            self.assertNotIn(node, inside)
        for node in codecs:
            self.assertIn(node, inside)


if __name__ == "__main__":
    unittest.main()
