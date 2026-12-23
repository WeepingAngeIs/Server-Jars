#!/bin/sh
# This script runs only inside the disposable build container.
set -eu
test -f /usr/share/stellar/welcome.py
test -f /usr/share/stellar/night.png
test -f /usr/share/stellar/bloom.png
test -f /usr/share/stellar/stellar.svg
python3 -m py_compile /usr/share/stellar/*.py
chown root:root /usr/share/stellar /usr/share/stellar/target.py
chmod 755 /usr/share/stellar /usr/share/stellar/target.py
test -x /usr/bin/pkexec
install -m 644 /usr/share/stellar/stellar.desktop /usr/share/applications/stellar.desktop
for entry in stellar org.kde.dolphin org.kde.plasma-systemmonitor systemsettings org.kde.konsole; do
    test -r "/usr/share/applications/$entry.desktop"
done
install -Dm644 /usr/share/stellar/stellar.svg /usr/share/icons/hicolor/scalable/apps/stellar.svg
# The stock overview assumes a fixed drive and a network interface. The live
# session has neither. Keep the other Plasma pages and all sensors available.
test -f /usr/share/plasma-systemmonitor/overview.page
install -m 644 /usr/share/stellar/live.page /usr/share/plasma-systemmonitor/overview.page
# A locked, unprivileged live account. It has no administrative group or stored password.
useradd --create-home --user-group --shell /bin/bash --comment Stellar stellar
test "$(id -u stellar)" = 1000
install -d /etc/sddm.conf.d
cat > /etc/sddm.conf.d/stellar.conf <<'CONF'
[Autologin]
Session=plasmax11.desktop
User=stellar
Relogin=false

[Theme]
Current=breeze
CONF
mkdir -p /etc/systemd/system
ln -sf /lib/systemd/system/sddm.service /etc/systemd/system/display-manager.service
ln -sf /lib/systemd/system/graphical.target /etc/systemd/system/default.target
printf '%s\n' /usr/bin/sddm >/etc/X11/default-display-manager
cd /home/stellar
mkdir -p .config/autostart .local/share/color-schemes Desktop Documents Pictures Downloads
cp /usr/share/stellar/stellar.desktop .config/autostart/
sed -e 's/^Name=.*/Name=Stellar/' -e 's/^ColorScheme=.*/ColorScheme=Stellar/' \
    -e 's/61,174,233/244,135,193/g' -e 's/49,54,59/50,35,65/g' \
    -e 's/35,38,41/34,24,48/g' -e 's/42,46,50/41,29,56/g' \
    /usr/share/color-schemes/BreezeDark.colors > .local/share/color-schemes/Stellar.colors
cp .local/share/color-schemes/Stellar.colors .config/kdeglobals
printf '\n[KDE]\nLookAndFeelPackage=org.kde.breezedark.desktop\nwidgetStyle=Breeze\n\n[Icons]\nTheme=breeze-dark\n' >> .config/kdeglobals
printf '[Theme]\nname=breeze-dark\n' >.config/plasmarc
printf '[Basic Settings]\nIndexing-Enabled=false\n' >.config/baloofilerc
printf '[KSplash]\nTheme=None\n' >.config/ksplashrc
chown -R stellar:stellar .config .local Desktop Documents Pictures Downloads
cd /
# The builder owns /etc/hosts and /etc/hostname until export.
printf '' > /etc/machine-id
rm -f /var/lib/dbus/machine-id /var/lib/systemd/random-seed /root/.bash_history
ln -s /etc/machine-id /var/lib/dbus/machine-id
sed -e 's/^PRETTY_NAME=.*/PRETTY_NAME="Stellar (Debian GNU\/Linux 13)"/' \
    -e 's/^NAME=.*/NAME="Stellar"/' -e 's/^ID=.*/ID=stellar\nID_LIKE=debian/' \
    /usr/lib/os-release > /tmp/stellar-release
mv -f /tmp/stellar-release /etc/os-release
dpkg-query -W -f='${binary:Package} ${Version}\n' > /usr/share/stellar/packages.list
