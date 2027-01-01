"""What a conversion leaves behind when it cannot be done, with a made-up BusyBox and backend."""

import re
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

from dstest import REPO

ASSETS = REPO / "Android/app/src/main/assets"

# mount, idshift and blkid answer from the files next to it. With "full" there, nothing can be written
# any more once the mount was tried, and with "config.full" the configuration cannot be written at all.
BUSYBOX = r"""#!/bin/sh
here=$(dirname "$0")
case "$1" in
    --list) echo idshift ;;
    blkid) echo "$2: LABEL=\"a TYPE=\"xfs\"\" UUID=\"1-2\" TYPE=\"$(cat "$here/type")\"" ;;
    mountpoint) [ "$2" != -x ] || { echo 7:1; exit; }; exit 1 ;;
    sleep) ;;
    mount) echo "$*" >> "$here/mounts"; [ ! -e "$here/full" ] || touch "$here/full.now"; exit "$(cat "$here/mount.exit")" ;;
    idshift) echo "$*" >> "$here/shifts"; [ "$2" = -r ] || exit "$(cat "$here/up.exit")" ;;
    sync) ;;
    cp)
        [ ! -e "$here/full.now" ] || exit 1
        case "$3" in */container.config.new) [ ! -e "$here/config.full" ] || exit 1 ;; esac
        exec "$@" ;;
    *) exec "$@" ;;
esac
"""


class ConvertRootfs(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        self.bin = self.tmp / "bin"
        self.bin.mkdir()
        # The script falls back to the system's mount, so that one is made up too
        for name, text in (("busybox", BUSYBOX), ("droidspaces", "#!/bin/sh\necho NONE\n"),
                           ("mount", '#!/bin/sh\nexec "$(dirname "$0")/busybox" mount\n')):
            (self.bin / name).write_text(text)
            (self.bin / name).chmod(0o755)
        shared = (ASSETS / "operation.sh").read_text()
        for real, ours in (("/data/local/Droidspaces", self.tmp), ("/sys/", f"{self.tmp}/sys/"),
                           ("/proc/[0-9]", f"{self.tmp}/proc/[0-9]")):
            self.assertIn(real, shared)
            shared = shared.replace(real, str(ours))
        (self.tmp / "operation.sh").write_text(shared)
        (self.tmp / "convert_rootfs.sh").write_text((ASSETS / "convert_rootfs.sh").read_text())
        self.dir = self.tmp / "Containers/web"
        self.dir.mkdir(parents=True)
        self.image = self.dir / "rootfs.img"
        self.image.write_text("ext4")
        self.marker = self.dir / ".converting"
        (self.bin / "type").write_text("ext4")

    def convert(self, to, unprivileged, mount=0, up=0):
        """The reason it failed for, or "", and the unprivileged key it left in the config."""
        (self.bin / "mount.exit").write_text(str(mount))
        (self.bin / "up.exit").write_text(str(up))
        config = self.dir / "container.config"
        config.write_text(f"name=web\nunprivileged={unprivileged}\nrootfs_path={self.image}\n")
        (self.tmp / "new.config").write_text(config.read_text().replace("unprivileged=0", "unprivileged=1"))
        # Not sh: that is dash on Debian and Ubuntu, and an older one has no pipefail, which mksh has
        out = subprocess.run(
            ["bash", self.tmp / "convert_rootfs.sh", to, "web", self.tmp / "new.config"],
            capture_output=True, text=True, env={"PATH": f"{self.bin}:/usr/bin:/bin:/usr/sbin:/sbin"}).stdout
        reason = out.partition("[FAILED] ")[2].strip()
        self.assertEqual(reason == "", "Conversion completed successfully!" in out, out)
        return reason, config.read_text().split("unprivileged=")[1][0]

    def test_it_works(self):
        self.assertEqual(self.convert("up", 0), ("", "1"))
        self.assertEqual(self.convert("down", 1), ("", "0"))
        self.assertFalse(self.marker.exists())

    def test_an_image_that_does_not_mount_changes_nothing(self):
        for to, before in ("up", 0), ("down", 1):
            with self.subTest(to):
                reason, after = self.convert(to, before, mount=1)
                self.assertIn("nothing was changed", reason)
                self.assertEqual(after, str(before))
                self.assertFalse(self.marker.exists())
        self.assertFalse((self.bin / "shifts").exists())

    def test_what_was_half_converted_before_stays_on_record(self):
        self.marker.write_text("down\n")
        reason, after = self.convert("down", 0, mount=1)
        self.assertIn("convert once more", reason)
        self.assertEqual((after, self.marker.read_text()), ("0", "down\n"))

    def test_a_config_that_cannot_be_put_back_stays_on_record(self):
        (self.bin / "full").touch()
        reason, after = self.convert("down", 1, mount=1)
        self.assertIn("convert once more", reason)
        self.assertEqual((after, self.marker.read_text()), ("0", "down\n"))

    def test_a_config_that_cannot_be_saved_changes_nothing(self):
        (self.bin / "config.full").touch()
        reason, after = self.convert("down", 1)
        self.assertIn("Nothing was changed", reason)
        self.assertEqual((after, self.marker.exists()), ("1", False))

    def test_a_config_that_cannot_be_saved_keeps_the_record_of_an_earlier_run(self):
        self.marker.write_text("down\n")
        (self.bin / "config.full").touch()
        reason, after = self.convert("down", 0)
        self.assertIn("convert once more", reason)
        self.assertEqual((after, self.marker.read_text()), ("0", "down\n"))
        self.assertFalse((self.bin / "shifts").exists())

    def test_a_note_that_cannot_be_written_is_not_left_empty(self):
        (self.bin / "full.now").touch()
        reason, after = self.convert("up", 0)
        self.assertIn("Nothing was changed", reason)
        self.assertEqual((after, list(self.dir.glob(".converting*"))), ("0", []))

    def test_a_shift_that_stops_halfway_is_undone(self):
        reason, after = self.convert("up", 0, up=1)
        self.assertIn("Some files could not be changed", reason)
        self.assertEqual(after, "0")
        self.assertFalse(self.marker.exists())
        self.assertIn("idshift -r", (self.bin / "shifts").read_text())

    def mounts(self):
        """How the image was mounted: its type and its options."""
        return {tuple(line.split()[2:5:2]) for line in (self.bin / "mounts").read_text().splitlines()}

    def use_partition(self, held=""):
        """Any block device of this machine, which the made-up tools only ever name."""
        found = [p for p in Path("/dev").iterdir() if stat.S_ISBLK(p.lstat().st_mode)]
        if not found:
            self.skipTest("no block device here")
        self.image = found[0]
        # 7:1, which is what the made-up BusyBox says it is, has another name in the kernel
        kernel = self.tmp / "sys/devices/sda20"
        kernel.mkdir(parents=True)
        (self.tmp / "sys/dev/block").mkdir(parents=True)
        (self.tmp / "sys/dev/block/7:1").symlink_to(kernel)
        (self.tmp / "sys/fs" / (held or "btrfs/features")).mkdir(parents=True)

    def test_it_mounts_what_the_backend_does(self):
        # A filesystem the backend learns has to be one the scripts know as well
        detect = (REPO / "src/rootfs/image.c").read_text().partition("*detect_fs_type(")[2].partition("\n}")[0]
        known = set(re.findall(r'result = "(\w+)"', detect))
        self.assertIn("ext4", known)
        for fs in known:
            with self.subTest(fs):
                (self.bin / "mounts").unlink(missing_ok=True)
                (self.bin / "type").write_text(fs)
                self.assertEqual(self.convert("up", 0), ("", "1"))
                self.assertEqual(self.mounts(), {(fs, "loop,nosuid,nodev,rw")})
        shared = (ASSETS / "operation.sh").read_text()
        answers = shared.partition("fs_type() {")[2].partition("\n}")[0]
        self.assertEqual(set(re.findall(r"echo (\w+)", answers)), known)

    def test_an_unknown_filesystem_is_not_mounted(self):
        (self.bin / "type").write_text("f2fs")
        reason, after = self.convert("up", 0)
        self.assertIn("nothing was changed", reason)
        self.assertEqual((after, (self.bin / "mounts").exists()), ("0", False))

    def test_a_partition_is_mounted_without_a_loop_device(self):
        self.use_partition()
        self.assertEqual(self.convert("up", 0), ("", "1"))
        self.assertEqual(self.mounts(), {("ext4", "nosuid,nodev,rw")})

    def test_a_partition_that_is_still_mounted_is_left_alone(self):
        for held in "ext4/sda20", "btrfs/some-uuid/devices/sda20", "ext4/only-in-proc":
            with self.subTest(held):
                self.setUp()
                self.use_partition(held)
                if held == "ext4/only-in-proc":
                    (self.tmp / "proc/42").mkdir(parents=True)
                    (self.tmp / "proc/42/mounts").write_text(f"{self.image} /mnt btrfs rw 0 0\n")
                reason, after = self.convert("up", 0)
                self.assertIn("still in use", reason)
                self.assertEqual((after, (self.bin / "mounts").exists()), ("0", False))


if __name__ == "__main__":
    unittest.main()
