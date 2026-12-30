"""When the app's scripts take a container for stopped, with a made-up backend."""

import subprocess
import tempfile
import unittest
from pathlib import Path

from dstest import REPO

ASSETS = REPO / "Android/app/src/main/assets"

# pid answers from the files next to it, and stop is written down
BACKEND = """#!/bin/sh
here=$(dirname "$0")
case "$*" in
    *" pid") cat "$here/pid.says"; exit "$(cat "$here/pid.exit")" ;;
    *" stop") echo stop >> "$here/calls"; exit "$(cat "$here/stop.exit")" ;;
esac
"""


class StopContainer(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name).resolve()
        self.bin = self.tmp / "bin"
        self.bin.mkdir()
        for name, text in ("busybox", '#!/bin/sh\nexec "$@"\n'), ("droidspaces", BACKEND):
            (self.bin / name).write_text(text)
            (self.bin / name).chmod(0o755)
        shared = (ASSETS / "operation.sh").read_text()
        self.assertIn("/data/local/Droidspaces", shared)
        (self.tmp / "operation.sh").write_text(shared.replace("/data/local/Droidspaces", str(self.tmp)))
        (self.tmp / "job.sh").write_text(
            '. "$(dirname "$0")/operation.sh"\nNAME=web CONFIG="$1"\nstop_container\necho went on\n')

    def stop(self, says, code, config=True, stop_code=0):
        """Whether the job went on, and whether it asked the backend to stop the container first."""
        (self.bin / "pid.says").write_text(says)
        (self.bin / "pid.exit").write_text(str(code))
        (self.bin / "stop.exit").write_text(str(stop_code))
        (self.bin / "calls").write_text("")
        config_file = self.tmp / "container.config"
        config_file.write_text("name=web\n") if config else config_file.unlink(missing_ok=True)
        out = subprocess.run(["sh", self.tmp / "job.sh", config_file], capture_output=True, text=True).stdout
        return "went on" in out, (self.bin / "calls").read_text() == "stop\n"

    def test_stopped(self):
        self.assertEqual(self.stop("NONE\n", 1), (True, False))
        self.assertEqual(self.stop("NONE\n", 0), (True, False))

    def test_no_config_and_no_answer_is_nothing_to_stop(self):
        self.assertEqual(self.stop("", 1, config=False), (True, False))

    def test_running_is_stopped_first(self):
        self.assertEqual(self.stop("4242\n", 0), (True, True))

    def test_an_error_is_not_stopped(self):
        # The rootfs is deleted or packed after this, so the stop decides, and it finds nothing to stop
        self.assertEqual(self.stop("", 1, stop_code=255), (False, True))
        self.assertEqual(self.stop("", 137, stop_code=255), (False, True))
        self.assertEqual(self.stop("garbage\n", 1, stop_code=255), (False, True))


if __name__ == "__main__":
    unittest.main()
