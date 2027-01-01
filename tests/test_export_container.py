"""What an export does to the archive it was pointed at, with a made-up BusyBox and backend."""

import subprocess
import tempfile
import unittest
from pathlib import Path

from dstest import REPO

ASSETS = REPO / "Android/app/src/main/assets"

# gzip fails when the file next to it says so, after it wrote something
BUSYBOX = """#!/bin/sh
here=$(dirname "$0")
case "$1" in
    blkid) echo "$2: UUID=\\"1-2\\" TYPE=\\"f2fs\\"" ;;
    readlink) case "$3" in /sys/*) echo /sys/none ;; *) exec "$@" ;; esac ;;
    grep) case "$*" in *"/proc/"*mounts) exit 1 ;; *) exec "$@" ;; esac ;;
    gzip) [ ! -e "$here/gzip.fails" ] || { echo half; exit 1; }; exec "$@" ;;
    *) exec "$@" ;;
esac
"""


class ExportContainer(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        self.bin = self.tmp / "bin"
        self.bin.mkdir()
        for name, text in (("busybox", BUSYBOX), ("droidspaces", "#!/bin/sh\necho NONE\n")):
            (self.bin / name).write_text(text)
            (self.bin / name).chmod(0o755)
        shared = (ASSETS / "operation.sh").read_text()
        self.assertIn("/data/local/Droidspaces", shared)
        (self.tmp / "operation.sh").write_text(shared.replace("/data/local/Droidspaces", str(self.tmp)))
        (self.tmp / "export_container.sh").write_text((ASSETS / "export_container.sh").read_text())
        self.dir = self.tmp / "Containers/web"
        self.rootfs = self.dir / "rootfs"
        (self.rootfs / "etc").mkdir(parents=True)
        (self.rootfs / "etc/hostname").write_text("web\n")
        self.archive = self.tmp / "backup.tar.gz"

    def export(self, rootfs=None):
        """The reason it failed for, or ""."""
        (self.dir / "container.config").write_text(f"name=web\nrootfs_path={rootfs or self.rootfs}\n")
        # Not sh: that is dash on Debian and Ubuntu, and an older one has no pipefail, which mksh has
        out = subprocess.run(
            ["bash", self.tmp / "export_container.sh", "web", self.archive],
            capture_output=True, text=True, env={"PATH": f"{self.bin}:/usr/bin:/bin:/usr/sbin:/sbin"}).stdout
        reason = out.partition("[FAILED] ")[2].strip()
        self.assertEqual(reason == "", "Export complete" in out, out)
        self.assertEqual(sorted(p.name for p in self.dir.iterdir()), ["container.config", "rootfs"], out)
        return reason

    def test_it_works(self):
        self.assertEqual(self.export(), "")
        names = subprocess.run(["tar", "-tzf", self.archive], capture_output=True, text=True).stdout.split()
        self.assertEqual(names[0], "container.config")
        self.assertIn("./etc/hostname", names)

    def test_an_older_archive_stays_when_nothing_was_written(self):
        self.archive.write_text("the backup from last month")
        self.assertIn("There is no rootfs", self.export(self.tmp / "gone"))
        self.assertEqual(self.archive.read_text(), "the backup from last month")

    def test_the_empty_file_of_a_save_dialog_goes_when_nothing_was_written(self):
        self.archive.touch()
        self.assertIn("There is no rootfs", self.export(self.tmp / "gone"))
        self.assertFalse(self.archive.exists())

    def test_a_half_written_archive_is_removed(self):
        self.archive.write_text("the backup from last month")
        (self.bin / "gzip.fails").touch()
        self.assertIn("could not be finished", self.export())
        self.assertFalse(self.archive.exists())

    def test_a_partition_of_another_filesystem_is_not_repaired(self):
        # e2fsck would write an old ext4's backup over what is there now
        found = [p for p in Path("/dev").iterdir() if p.is_block_device() and not p.is_symlink()]
        if not found:
            self.skipTest("no block device here")
        (self.bin / "e2fsck").write_text('#!/bin/sh\ntouch "$(dirname "$0")/repaired"\n')
        (self.bin / "e2fsck").chmod(0o755)
        self.assertIn("could not be mounted", self.export(found[0]))
        self.assertFalse((self.bin / "repaired").exists())


if __name__ == "__main__":
    unittest.main()
