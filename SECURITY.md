# Security Policy

Droidspaces has two container types, and they make different promises:

| Type | Root inside the container is | Meant to contain a hostile root |
|---|---|---|
| **Privileged**, the default | root on the device | No |
| **Unprivileged**, `--unprivileged` | an ordinary user on the device, through a user namespace | Yes |

What counts as a vulnerability depends on the type. Find yours below, then read
[Both types](#both-types), which always applies.

## Privileged containers

The masks, seccomp filter, and dropped capabilities are there to stop accidents and to keep a
container from breaking the host by mistake. They do not contain a root user who wants out.

**A vulnerability:**

- Root inside takes over a host process that Droidspaces runs, such as the daemon or the
  Anland broker, through a flaw in how that process talks to the container.

**Not a vulnerability:**

- **Root doing root things.** Creating a block device node with `mknod`, mounting the host's
  partitions, and `chroot`ing into them. Root inside is already root on the device; this is
  the design, not an escape.
- **Privileged Mode and Hardware Access.** They remove isolation on purpose, and what they
  expose is documented.

## Unprivileged containers

The user namespace is a security boundary. Root inside is treated as hostile and must not get
out.

**A vulnerability**, when it works without a kernel bug:

- Root inside runs code as a host user outside the container's id range.
- Root inside reads or changes host files it was not given.
- Root inside controls a host process or another container.
- A hostile rootfs tarball or image runs code or writes files on the host while it is
  installed or converted as an unprivileged container.

**Not a vulnerability:**

- **What you shared with the container.** A bind mount gives the container the access its
  files allow, and `:owner` gives it the owner's access to that folder.

## Both types

**A vulnerability:**

- A non-root user inside a container becomes root through something Droidspaces put there: a
  socket, a mount, a device node, a file, or a helper daemon.
- A non-root user or Android app on the host gets root through the Droidspaces daemon, the
  CLI, the app, or anything they expose.

**Not a vulnerability:**

- **Kernel bugs.** A Linux kernel local privilege escalation compromises everything on the
  device, Droidspaces or not. Report those to the kernel or your device vendor.
- **Other options that remove isolation on purpose.** `--allow-sandboxing`, SELinux
  permissive, and similar settings do what they say. What they expose is documented.
- **Root on the host.** Anyone who already has root on the device can do anything to
  Droidspaces and its containers.

## Reporting

Do not open a public issue. Report it privately through
[GitHub's private vulnerability reporting](https://github.com/ravindu644/Droidspaces-OSS/security/advisories/new).

Include the Droidspaces version, your device and kernel version, the container type and
configuration, and the steps to reproduce. A working proof of concept gets the fastest fix.

Only the latest release is supported. Fixes land on `main` and ship in the next release.
