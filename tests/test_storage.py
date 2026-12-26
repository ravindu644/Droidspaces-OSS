"""What the app says a folder can hold, against a made-up mount table."""

import os
import signal
import subprocess
import tempfile
import unittest
from pathlib import Path

from dstest import REPO

ASSETS = REPO / "Android/app/src/main/assets"


class CheckStorage(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        (self.tmp / "bin").mkdir()
        busybox = self.tmp / "bin/busybox"
        busybox.write_text('#!/bin/sh\nexec "$@"\n')
        busybox.chmod(0o755)
        (self.tmp / "my card").mkdir()

    def check(self, *mounts, folder="my card", unprivileged=False):
        """The answer for a folder, on a phone with "<mount point> <type> <options>" mounts under the test's folder."""
        rows = ["/dev/root / ext4 rw 0 0"] + [f"x {self.tmp}/{m} 0 0" for m in mounts]
        (self.tmp / "mounts").write_text("\n".join(rows) + "\n")
        shared = (ASSETS / "operation.sh").read_text()
        for real, ours in ("/data/local/Droidspaces", self.tmp), ("/proc/mounts", self.tmp / "mounts"):
            self.assertIn(real, shared)
            shared = shared.replace(real, str(ours))
        (self.tmp / "operation.sh").write_text(shared)
        (self.tmp / "check_storage.sh").write_text((ASSETS / "check_storage.sh").read_text())
        out = subprocess.run(
            ["sh", self.tmp / "check_storage.sh", self.tmp / folder, "1" if unprivileged else "0"],
            capture_output=True, text=True, check=True).stdout
        answer = dict(line.split(" ", 1) for line in out.splitlines())
        self.assertRegex(answer["[FREE]"], r"^\d+$")
        self.assertEqual(answer["[NEEDED]"], "4")
        self.assertEqual(answer["[SUPPORT]"] == "full", answer["[WHY]"] == "")
        return answer["[SUPPORT]"], answer["[FS]"], answer["[WHY]"]

    def test_by_filesystem(self):
        for row, support, why in (
            ("f2fs rw,nodev", "full", ""),
            ("ext4 rw,errors=remount-ro", "full", ""),
            ("ext4 ro,nodev", "none", "read-only"),
            ("ext4 rw,noexec", "image", "noexec"),
            ("exfat rw,noexec", "image", "ownership"),
            ("vfat rw", "none", "FAT32"),
            ("tmpfs rw", "none", "in-memory"),
            ("sysfs ro", "none", "kernel interface"),
        ):
            with self.subTest(row):
                got = self.check(r"my\040card " + row)
                self.assertEqual(got[:2], (support, row.split()[0]))
                self.assertIn(why, got[2])

    def test_which_mount_counts(self):
        # The later of two on one folder is the one on top, and a name that only starts the same is another folder
        self.assertEqual(self.check(r"my\040card ext4 rw", r"my\040card vfat rw", "my tmpfs rw")[1], "vfat")
        self.assertEqual(self.check(r"my\040card exfat rw", folder="my card/new/folder")[1], "exfat")

    def test_a_stuck_free_space_lookup_keeps_the_answer(self):
        self.check(r"my\040card exfat rw")
        (self.tmp / "bin/busybox").write_text('#!/bin/sh\n[ "$1 $2" != "stat -f" ] || exec sleep 60\nexec "$@"\n')
        with subprocess.Popen(["sh", self.tmp / "check_storage.sh", self.tmp / "my card", "0"],
                              stdout=subprocess.PIPE, text=True, start_new_session=True) as p:
            try:
                out = [p.stdout.readline().strip() for _ in range(5)]
                self.assertIsNone(p.poll())
            finally:
                os.killpg(p.pid, signal.SIGKILL)
        self.assertIn("[SUPPORT] image", out)
        self.assertIn("[NEEDED] 4", out)

    def test_a_folder_an_unprivileged_root_cannot_enter(self):
        (self.tmp / "my card").chmod(0o700)
        support, _, why = self.check(r"my\040card ext4 rw", unprivileged=True)
        self.assertEqual(support, "image")
        # The topmost closed one, and a temporary folder is private already
        self.assertIn(f"cannot enter {self.tmp},", why)


if __name__ == "__main__":
    unittest.main()
