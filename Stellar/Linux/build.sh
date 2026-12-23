#!/usr/bin/env bash
# Run on a fresh, disposable amd64 Linux builder. No disk devices are used.
set -euo pipefail
cd -- "$(dirname -- "$0")"
test "$(uname -m)" = x86_64
test ! -e out/Stellar.iso || { echo 'Move the previous image first.'; exit 1; }
umask 022
mkdir -p out
base=$(mktemp -d)
iso="$base/iso"
mkdir -p "$iso/live" "$iso/boot/grub" "$base/root"
# The build context includes only the named source files and generated art.
cp Dockerfile configure.sh packages.txt "$base/"
cp -r desktop "$base/"
python3 art.py "$base/generated"
docker build --progress=plain --iidfile "$base/image" "$base" > "$base/build.log" 2>&1 || { tail -85 "$base/build.log"; exit 1; }
docker run --rm -i --user 1000:1000 --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
    --tmpfs /tmp:rw,nosuid,nodev,noexec -e QT_QPA_PLATFORM=offscreen -w /usr/share/stellar \
    "$(cat "$base/image")" /usr/bin/python3 -B - < test_panel.py
container=$(docker create "$(cat "$base/image")" /bin/true)
trap 'docker rm -v "$container" >/dev/null' EXIT
docker export "$container" | sudo tar --numeric-owner --exclude=.dockerenv -C "$base/root" -xf -
root="$base/root"
# Do not import the builder's DNS, network or machine identity.
for name in hostname hosts resolv.conf; do test ! -L "$root/etc/$name"; done
printf 'stellar\n' | sudo tee "$root/etc/hostname" >/dev/null
printf '127.0.0.1 localhost\n127.0.1.1 stellar\n::1 localhost ip6-localhost\n' | sudo tee "$root/etc/hosts" >/dev/null
sudo truncate -s 0 "$root/etc/resolv.conf"
test ! -s "$root/etc/machine-id"
test ! -f "$root/.dockerenv"
sudo install -m 644 "$root"/boot/vmlinuz-* "$iso/live/vmlinuz"
sudo install -m 644 "$root"/boot/initrd.img-* "$iso/live/initrd.img"
cp "$root/usr/share/stellar/packages.list" out/
wc -l out/packages.list
grep -E 'CONFIG_(INTEL_TCC_COOLING|INTEL_TCC|INT340X_THERMAL|SENSORS_CORETEMP)=' "$root"/boot/config-*
grep -E 'CONFIG_SENSORS_CORETEMP=[my]' "$root"/boot/config-*
grep -iE 'intel_tcc_cooling|processor_thermal_device_pci$' "$root"/usr/lib/modules/*/modules.alias || true
grep -iE '0000ad03.*processor_thermal_device_pci$|model:00c6:.*intel_tcc_cooling$' "$root"/usr/lib/modules/*/modules.alias
echo 'PASS packaged thermal driver match for Arrow Lake family (device support still required)'
grep -E '^(linux-image-[0-9]|plasma-desktop |plasma-workspace |dolphin |kwin-x11 )' out/packages.list
sudo mksquashfs "$root" "$iso/live/filesystem.squashfs" -noappend -no-progress -comp zstd -Xcompression-level 6 -e boot
cp grub.cfg "$iso/boot/grub/"
cp "$base/generated/boot.png" "$iso/boot/grub/"
grub-mkrescue -o out/Stellar.iso -V STELLAR "$iso"
xorriso -indev out/Stellar.iso -report_el_torito plain 2>&1 | tee "$base/catalog"
grep -Eq 'El Torito boot img.*BIOS' "$base/catalog"
grep -Eq 'El Torito boot img.*UEFI' "$base/catalog"
(cd out && sha256sum Stellar.iso packages.list | tee SHA256SUMS)
stat --format='Stellar live image %s bytes' out/Stellar.iso
