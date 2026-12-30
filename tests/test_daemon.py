"""The daemon's SIGUSR2: after an update it replaces itself with the binary on disk.
And how a session ends.

Each test runs a daemon of its own in throwaway namespaces, from a copy of the installed binary,
so the host's daemon is never signalled."""

import os
import shutil
import subprocess
import tempfile
import unittest

from dstest import DS

PRELUDE = """
mount -t tmpfs tmpfs /var/lib/Droidspaces && cp "$0" ds && cp ds ds.real || exit 99
up() { i=0; until [ "$(./ds.real mode)" = daemon ]; do i=$((i + 1)); [ $i -lt 50 ] || return 1; sleep 0.1; done; }
# The name ends in " (deleted)" while the daemon runs a file that has been replaced
current() { [ "$(readlink /proc/$P/exe)" = "$PWD/$1" ]; }
reloaded() { i=0; until current "$1"; do i=$((i + 1)); [ $i -lt 50 ] || return 1; sleep 0.1; done; up; }
./ds daemon --foreground > log 2>&1 & P=$!
up || { echo "daemon did not start"; cat log; exit 1; }
"""


class Daemon(unittest.TestCase):
    def daemon(self, script):
        work = tempfile.mkdtemp(prefix="dstest-daemon-")
        self.addCleanup(shutil.rmtree, work, ignore_errors=True)
        p = subprocess.run(
            ["unshare", "-Urmn", "sh", "-c", PRELUDE + script + "\nkill $P", os.path.realpath(shutil.which(DS))],
            cwd=work, capture_output=True, text=True, timeout=60)
        if p.returncode == 99 or p.stderr.startswith("unshare:"):
            self.skipTest(f"no user namespace to run a daemon in: {p.stderr.strip()}")
        return p.stdout + p.stderr


class Update(Daemon):
    def test_it_runs_the_new_binary_and_still_answers(self):
        out = self.daemon("""
            cp ds.real ds.new && mv ds.new ds
            current ds && echo "already current"
            kill -USR2 $P; reloaded ds && echo "same pid, new binary"
            ./ds.real show""")
        self.assertNotIn("already current", out)
        self.assertIn("same pid, new binary", out)
        self.assertIn("No containers running", out)

    def test_a_binary_that_does_not_run_is_not_taken(self):
        out = self.daemon("""
            echo "not a program" > ds.new && chmod 755 ds.new && mv ds.new ds
            kill -USR2 $P; sleep 1
            kill -0 $P && up && echo "old daemon still answers"; cat log""")
        self.assertIn("old daemon still answers", out)
        self.assertIn("keeping the daemon", out)

    def test_repeated_signals_do_not_kill_it(self):
        out = self.daemon("""
            for n in 1 2 3 4 5 6 7 8 9 10; do kill -USR2 $P; done
            sleep 1; kill -0 $P && up && echo "still there" """)
        self.assertIn("still there", out)

    def test_no_command_is_lost_without_a_word(self):
        # Four clients that never pause, so some always land in the middle of a switch
        out = self.daemon("""
            for c in 1 2 3 4; do
                ( while [ ! -e stop ]; do
                    ./ds.real show > out.$c 2>&1; rc=$?
                    [ $rc = 0 ] && ! grep -q "No containers running" out.$c && echo "silently lost"
                done ) &
            done
            for n in 1 2 3 4 5 6 7 8; do cp ds.real ds.new; mv ds.new ds; kill -USR2 $P; sleep 0.2; done
            touch stop; sleep 0.5; current ds && echo "switched"; grep -c "Binary updated" log""")
        self.assertNotIn("silently lost", out)
        self.assertIn("switched", out)

    def test_an_open_session_survives(self):
        # The new binary is a script, so the daemon has a command to serve that takes a while
        out = self.daemon("""
            printf '#!/bin/sh\\ncase "$*" in version) ;; *daemon*) exec ./ds.real "$@" ;; *) sleep 2; echo session done ;; esac\\n' > ds.new
            sed -i "s,\\./ds.real,$PWD/ds.real," ds.new; chmod 755 ds.new && mv ds.new ds
            ./ds.real show & C=$!
            sleep 0.5; kill -USR2 $P; reloaded ds.real && echo reloaded
            wait $C""")
        self.assertLess(out.index("reloaded"), out.index("session done"))


class Session(Daemon):
    def test_it_ends_when_the_command_and_the_client_go_together(self):
        # Stopped while both happen, the session reaps the command first and has nobody left to signal.
        # What the command leaves behind holds its output open, like the monitor of a start
        out = self.daemon("""
            printf '#!/bin/sh\\nsetsid sleep 9 &\\nsleep 1\\n' > ds.new; chmod 755 ds.new && mv ds.new ds
            ./ds.real show & C=$!
            sleep 0.5; S=$(pgrep -P $P); kill -STOP $S || echo "no session"
            sleep 1; kill -9 $C; kill -CONT $S
            sleep 1; kill -9 $S 2>/dev/null && echo "still running"
            grep "Session finished" log""")
        self.assertNotIn("no session", out)
        self.assertNotIn("still running", out)
        self.assertIn("Session finished", out)


if __name__ == "__main__":
    unittest.main()
