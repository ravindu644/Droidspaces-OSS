"""What a job on a container does about another one that runs, with a made-up job that only sleeps."""

import re
import subprocess
import tempfile
import unittest
from pathlib import Path

from dstest import REPO

ASSETS = REPO / "Android/app/src/main/assets"


class JobCheck(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        self.scripts = self.tmp / "files/scripts"
        self.scripts.mkdir(parents=True)
        (self.tmp / "bin").mkdir()
        busybox = self.tmp / "bin/busybox"
        busybox.write_text('#!/bin/sh\nexec "$@"\n')
        busybox.chmod(0o755)
        shared = (ASSETS / "operation.sh").read_text()
        self.assertIn("/data/local/Droidspaces", shared)
        (self.scripts / "operation.sh").write_text(shared.replace("/data/local/Droidspaces", str(self.tmp)))
        (self.scripts / "next.sh").write_text('. "$(dirname "$0")/operation.sh"\nuse_container "$1"\necho went on\n')

    def running(self, script, *args):
        """A job that runs until the test is over."""
        (self.scripts / script).write_text("echo up\nread end\n")
        job = subprocess.Popen(["sh", self.scripts / script, *args],
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
        self.addCleanup(job.communicate, "\n")
        self.assertEqual(job.stdout.readline(), "up\n")
        return job.pid

    def goes_on(self, name):
        out = subprocess.run(["sh", self.scripts / "next.sh", name], capture_output=True, text=True).stdout
        self.assertNotEqual("went on" in out, f"[FAILED] Another job on {name} is still running." in out, out)
        return "went on" in out

    def test_only_the_name_of_a_running_job_counts(self):
        self.running("sparsemgr.sh", "resize", "My Box", "8")
        self.running("export_container.sh", "web", "/sdcard/web.tar.gz", "--with-env")
        for name in "8", "resize", "--with-env", "My", "Box":
            self.assertTrue(self.goes_on(name), name)
        for name in "My Box", "web":
            self.assertFalse(self.goes_on(name), name)

    def test_the_name_is_found_in_every_script(self):
        # Each script says where its name is when it calls use_container, and operation.sh has to agree
        found = 0
        for script in sorted(ASSETS.glob("*.sh")):
            place = re.search(r'^use_container "\$(\d)"', script.read_text(), re.M)
            if not place:
                continue
            found += 1
            with self.subTest(script.name):
                name = f"box{found}"
                self.running(script.name, *["x"] * (int(place[1]) - 1), name)
                self.assertFalse(self.goes_on(name))
        self.assertGreaterEqual(found, 6)

    def test_tidying_leaves_the_scratch_file_of_a_running_job(self):
        (self.scripts / "tidy_container.sh").write_text((ASSETS / "tidy_container.sh").read_text())
        gone = subprocess.Popen(["true"])
        gone.wait()
        kept, left = [
            {self.scripts / f"export_container.sh.{pid}.out{end}" for end in ("", ".new")}
            for pid in (self.running("export_container.sh", "web"), gone.pid)]
        for file in kept | left:
            file.write_text("rootfs_path=/x\n")
        subprocess.run(["sh", self.scripts / "tidy_container.sh", "db"], check=True, capture_output=True)
        self.assertEqual(set(self.scripts.glob("*.out*")), kept)


if __name__ == "__main__":
    unittest.main()
