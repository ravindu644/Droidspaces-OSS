#!/bin/sh
# Builds the Debian 13 build-environment rootfs as a Droidspaces tarball.
#
#   container/build.sh [ref]     ref: the commit or branch the image clones (default main)
#
# Output: Debian-13-build-Droidspaces-rootfs-x86_64.tar.xz in the repo root.
# Works with docker or podman.
set -eu
cd "$(dirname "$0")/.."

TAR=Debian-13-build-Droidspaces-rootfs-x86_64.tar
docker build \
	--platform linux/amd64 \
	--target export \
	--build-arg "DS_REF=${1:-main}" \
	--output "type=tar,dest=$TAR" \
	-f container/Debian-13-build.Dockerfile \
	scripts

echo "Compressing (xz -T0 -9e)..."
xz -T0 -9e -f "$TAR"
echo "Done: $TAR.xz"
