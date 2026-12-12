# Dockerfile (build environment)
# Stage 1: Debian 13 with everything the backend and the APK build need, the
# toolchains CI and F-Droid build releases with. Boots as a Droidspaces container.
FROM debian:trixie AS customizer

ENV DEBIAN_FRONTEND=noninteractive
ENV ANDROID_HOME=/opt/android-sdk

ARG DS_REPO=https://github.com/ravindu644/Droidspaces-OSS.git
ARG DS_REF=main

RUN apt-get update && apt-get upgrade -y

# The musl cross compilers, from the same script CI runs. The build context is
# scripts/ alone, so nothing else in a working tree (a keystore) can reach it.
COPY debian-musl-cross.sh /tmp/
RUN sh /tmp/debian-musl-cross.sh && rm /tmp/debian-musl-cross.sh

# An init, a DHCP client for Droidspaces' NAT mode, a login, and the APK's JDK and SDK
RUN apt-get install -y --no-install-recommends \
    systemd-sysv \
    dbus \
    sudo \
    curl \
    ca-certificates \
    openjdk-21-jdk-headless \
    sdkmanager && \
    sdkmanager --install "platforms;android-36" "build-tools;35.0.0" && \
    rm -rf /root/.cache/sdkmanager && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/*

# NAT mode leaves IPv4 to the guest's own DHCP client
RUN mkdir -p /etc/systemd/network && \
    printf '[Match]\nName=eth*\n\n[Network]\nDHCP=yes\nIPv6AcceptRA=yes\n' > /etc/systemd/network/10-eth-dhcp.network && \
    ln -sf /lib/systemd/system/systemd-networkd.service /etc/systemd/system/multi-user.target.wants/systemd-networkd.service && \
    ln -sf /dev/null /etc/systemd/system/systemd-networkd-wait-online.service && \
    echo 'export ANDROID_HOME=/opt/android-sdk' > /etc/profile.d/android.sh

# The user builds run as; uid 1000, so a host tree bound in stays owned by its owner
RUN useradd -m -u 1000 -s /bin/bash debian && \
    echo 'debian ALL=(ALL) NOPASSWD:ALL' > /etc/sudoers.d/debian && \
    chmod 440 /etc/sudoers.d/debian

# One debug and one release build, so gradle and every dependency the APK
# needs are already in ~/.gradle. Only the clone's build outputs go.
USER debian
WORKDIR /home/debian
RUN git clone --recurse-submodules "$DS_REPO" Droidspaces-OSS && \
    cd Droidspaces-OSS && \
    git checkout "$DS_REF" && \
    git submodule update --init && \
    cd Android && \
    GRADLE_OPTS=-Dorg.gradle.daemon=false ./build.sh debug && \
    GRADLE_OPTS=-Dorg.gradle.daemon=false ./build.sh release && \
    cd .. && \
    make clean && \
    rm -rf Android/.gradle Android/build Android/app/build \
           /home/debian/.gradle/daemon /home/debian/.gradle/.tmp /home/debian/.android/cache
USER root

# Stage 2: Export to scratch for extraction
FROM scratch AS export
LABEL droidspaces.name="Debian GNU/Linux 13 (Trixie) - Droidspaces build" \
      droidspaces.distro="Debian" \
      droidspaces.description="Debian 13 with the musl cross compilers, JDK 21, the Android SDK and a warm gradle cache, to build the Droidspaces backend and APK." \
      droidspaces.author="Droidspaces developers"

COPY --from=customizer / /
