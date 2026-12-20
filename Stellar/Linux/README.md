# Stellar live desktop

Experimental amd64 Debian 13 build with KDE Plasma, a read-only live filesystem and an unprivileged temporary session. This is a VM preview. There is no installer, persistence, drive formatting or operating system migration. Never give the guest access to host drives, hardware or private files. Shut down to discard changes.

The Stellar menu opens Dolphin, System Monitor and Settings. Pick a wallpaper for this session or dismiss the welcome panel with Escape. Use the flower menu to reopen Stellar. The build uses no personal data or proprietary games.

| With Stellar open | Action |
| --- | --- |
| Alt+F | Open Files |
| Alt+M | Open System Monitor |
| Alt+S | Open Settings |
| Alt+B / Alt+N | Choose Blossom / Moonlight |
| Escape | Dismiss the welcome window |

System Monitor opens with an overview for diskless sessions. It shows CPU, physical memory, system versions and running applications. The standard Processes and History pages remain available. No process monitor is launched at startup.

For a manual test use a new disposable virtual machine with 2 CPUs and 4 GiB of memory. Select the built ISO as the only optical drive with no hard disks, network, shared folders or device passthrough. Leave the physical computer's boot and firmware settings alone. Start the guest and select the live desktop. The guest session starts automatically and has no configured password or administrator account for interactive use. Close the VM to discard the entire session.

## Building in isolation

The Stellar-Linux branch runs the build on a disposable public Linux runner. It tests the ISO with a networkless QEMU guest and checks the read-only optical drive. No operating system image is published or deployed. Only synthetic guest screenshots and build diagnostics go to the job log.

On a fresh disposable amd64 Ubuntu 24.04 builder with Docker and sudo, use the following commands in this directory. Keep any needed output before discarding the entire builder. Package versions track signed Debian trixie updates. Image hashes are per build.

```sh
sudo apt-get update
sudo apt-get install --no-install-recommends squashfs-tools xorriso grub-pc-bin grub-efi-amd64-bin mtools dosfstools qemu-system-x86 ovmf python3-pil
PATH="/usr/bin:$PATH" bash build.sh
(cd out && sha256sum -c SHA256SUMS)
/usr/bin/python3 verify.py
/usr/bin/python3 verify.py --uefi
```

The ISO is `out/Stellar.iso`. The package inventory is `out/packages.list`. These tests use QEMU acceleration where available and software emulation otherwise. They check the 1280 × 800 guest screen, send keyboard shortcuts, and output JPEG previews of the synthetic session in the test log. Never use the tests on an existing personal installation.

The firmware boot catalog alone does not prove boot success. A VM pass does not validate Secure Boot, hardware support, gaming performance, compatibility layers, audio, VR tracking, suspend, updates or recovery. Preserve the existing OS and files.
