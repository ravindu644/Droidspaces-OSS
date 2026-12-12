#!/bin/sh
# debian-musl-cross.sh - static musl cross compilers out of Debian 13 packages
# Copyright (C) 2026 ravindu644 <droidcasts@protonmail.com>
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Run as root on an amd64 Debian 13 (trixie), the base of F-Droid's build server
# and of CI. Installs Debian's musl and cross gcc for every arch and writes a
# <triplet>-gcc for each into /usr/local/bin, which the Makefile finds on PATH.
# No toolchain is downloaded or built.
set -e
dir=/usr/local/bin

# The cross gcc package names below exist only on an amd64 host
[ "$(dpkg --print-architecture)" = amd64 ] || { echo "Error: needs an amd64 Debian host" >&2; exit 1; }

for a in arm64 armhf i386 riscv64; do dpkg --add-architecture $a; done
apt-get update
# bzip2 packs BusyBox's applet help text
apt-get install -y --no-install-recommends gcc libc6-dev make git bzip2 musl-tools \
	musl-dev:arm64 musl-dev:armhf musl-dev:i386 musl-dev:riscv64 \
	gcc-aarch64-linux-gnu gcc-arm-linux-gnueabihf gcc-i686-linux-gnu gcc-riscv64-linux-gnu \
	linux-libc-dev:arm64 linux-libc-dev:armhf linux-libc-dev:i386 linux-libc-dev:riscv64

# $1 our triplet, $2 Debian's gcc prefix, $3 Debian's musl lib dir, $4 Debian's
# multiarch include dir when it is not $2 (i386 headers for the i686 gcc)
mk() {
	# musl ships no kernel headers. Give it the arch-independent ones plus this
	# arch's asm/, and never glibc's /usr/include, whose headers clash with musl's
	k=/usr/local/lib/ds-kernel-headers/$1
	mkdir -p "$k"
	for d in linux asm-generic mtd rdma scsi sound video xen drm misc; do
		[ -d "/usr/include/$d" ] && ln -sfn "/usr/include/$d" "$k/$d"
	done
	ln -sfn "/usr/include/${4:-$2}/asm" "$k/asm"
	printf '#!/bin/sh\nexec %s-gcc -specs /usr/lib/%s/musl-gcc.specs -idirafter %s "$@"\n' "$2" "$3" "$k" >"$dir/$1-gcc"
	for t in gcc-ar strip; do
		printf '#!/bin/sh\nexec %s-%s "$@"\n' "$2" "$t" >"$dir/$1-$t"
	done
	chmod 755 "$dir/$1-gcc" "$dir/$1-gcc-ar" "$dir/$1-strip"
}
mk x86_64-linux-musl x86_64-linux-gnu x86_64-linux-musl
mk aarch64-linux-musl aarch64-linux-gnu aarch64-linux-musl
mk arm-linux-musleabihf arm-linux-gnueabihf arm-linux-musleabihf
mk i686-linux-musl i686-linux-gnu i386-linux-musl i386-linux-gnu
mk riscv64-linux-musl riscv64-linux-gnu riscv64-linux-musl
