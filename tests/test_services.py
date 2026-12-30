"""The scripts behind the app's services screens, against made-up systemctl and rc-status output."""

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from dstest import REPO

ASSETS = REPO / "Android/app/src/main/assets"

SYSTEMCTL = r"""#!/bin/sh
case "$1" in
list-unit-files) printf '%s\n' 'ssh.service enabled enabled' 'sshd.service alias -' 'getty@.service enabled enabled' 'docker.service disabled enabled' ;;
list-units) echo 'ssh.service loaded active running x'; echo 'user@0.service loaded active running x' ;;
show)
    while [ "$1" != -- ]; do shift; done
    shift
    for unit in "$@"; do
        case "$unit" in
        *@.service) exit 1 ;; # show gives up at a bare template
        docker.service) printf '%s\n' "Id=$unit" 'Description=Containers' SubState=dead UnitFileState=disabled '' ;;
        *) printf '%s\n' UnitFileState=enabled "Id=$unit" 'Description=A=B | C' SubState=running '' ;;
        esac
    done ;;
esac
"""

RC_STATUS = r"""#!/bin/sh
printf 'hostname =  started \ncrond =  stopped \nsshd =  started 00:12:01 (0)\nacpid =  crashed \n'
"""


class ServiceScripts(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name)
        (self.tmp / "bin").mkdir()

    def query(self, script, command, fake):
        (self.tmp / "bin" / command).write_text(fake)
        (self.tmp / "bin" / command).chmod(0o755)
        text = (ASSETS / script).read_text().replace("/etc/", f"{self.tmp}/etc/")
        env = {**os.environ, "PATH": f"{self.tmp}/bin:{os.environ['PATH']}"}
        out = subprocess.run(["sh", "-s", "--"], input=text, env=env, capture_output=True, text=True, check=True).stdout
        # As the app reads it: four parts, and a later line about a service wins
        return {name: rest for name, *rest in (line.split("|", 3) for line in out.splitlines())}

    def test_systemd(self):
        self.assertEqual(self.query("chksystemd.sh", "systemctl", SYSTEMCTL), {
            "ssh.service": ["enabled", "running", "A=B | C"],
            "user@0.service": ["enabled", "running", "A=B | C"],
            "docker.service": ["disabled", "dead", "Containers"],
            "getty@.service": ["enabled", "", ""],
        })

    def test_openrc(self):
        init = self.tmp / "etc/init.d"
        default = self.tmp / "etc/runlevels/default"
        init.mkdir(parents=True)
        default.mkdir(parents=True)
        for name, text in {"crond": 'description="cron: daemon | x"\n', "hostname": "description='Sets a/b.'\n", "acpid": "", "sshd": ""}.items():
            (init / name).write_text("#!/sbin/openrc-run\n" + text)
        for name in ("crond", "hostname"):
            (default / name).symlink_to(init / name)
        self.assertEqual(self.query("chkopenrc.sh", "rc-status", RC_STATUS), {
            "acpid": ["disabled", "stopped", ""],
            "crond": ["enabled", "stopped", "cron: daemon | x"],
            "hostname": ["enabled", "running", "Sets a/b."],
            "sshd": ["disabled", "running", ""],
        })
