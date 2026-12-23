# Assembly environment for the read-only live system, never the runtime.
FROM debian:trixie-slim@sha256:353279db7fe205451ab3aaf24621c31ce51c344b72fc8a1e9e8003dc03833747
COPY packages.txt /tmp/packages.txt
RUN set -eux; export DEBIAN_FRONTEND=noninteractive; \
    echo 'Acquire::Retries "4";' > /etc/apt/apt.conf.d/80stellar; \
    echo 'deb [signed-by=/usr/share/keyrings/debian-archive-keyring.gpg] http://deb.debian.org/debian trixie-backports main' > /etc/apt/sources.list.d/stellar-kernel.list; \
    apt-get update -qq; \
    apt-get -y --no-install-recommends -o Dpkg::Use-Pty=0 install $(cat /tmp/packages.txt) >/tmp/install.log || { tail -80 /tmp/install.log; exit 1; }; \
    rm /etc/apt/sources.list.d/stellar-kernel.list; \
    rm -f /tmp/install.log /tmp/packages.txt /usr/sbin/policy-rc.d /etc/apt/apt.conf.d/docker-*; \
    rm -rf /var/lib/apt/lists/*; \
    update-initramfs -u -k all; \
    lsinitramfs /boot/initrd.img-* | grep -x scripts/live; \
    test -f /usr/share/xsessions/plasmax11.desktop; \
    test -x /usr/bin/plasma-apply-wallpaperimage; \
    test -x /usr/bin/plasma-systemmonitor; \
    test -x /usr/bin/systemsettings; \
    test -x /usr/bin/qdbus6 -o -x /usr/lib/qt6/bin/qdbus; \
    test -f /usr/share/color-schemes/BreezeDark.colors
COPY desktop/ /usr/share/stellar/
COPY generated/ /usr/share/stellar/
COPY configure.sh /tmp/configure.sh
RUN sh /tmp/configure.sh && rm /tmp/configure.sh
