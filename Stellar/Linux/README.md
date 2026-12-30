# Stellar live desktop

Experimental amd64 Debian 13 build with KDE Plasma, a read-only live filesystem and an unprivileged temporary session. This is a VM preview. There is no installer, persistence, drive formatting or operating system migration. Never give the guest access to host drives, hardware or private files. Shut down to discard changes.

The Stellar menu opens Dolphin, System Monitor and Settings. Pick a wallpaper for this session or dismiss the welcome panel with Escape. Use the flower menu to reopen Stellar. The build uses no personal data or proprietary games.

| With Stellar open | Action |
| --- | --- |
| Alt+F | Open Files |
| Alt+M | Open System Monitor |
| Alt+T | Show temperatures and CPU throttle controls |
| Alt+G | Check desktop audio, display, memory and session space |
| Alt+S | Open Settings |
| Alt+B / Alt+N | Choose Blossom / Moonlight |
| Escape | Dismiss the welcome window |

System Monitor opens with an overview for diskless sessions. It shows CPU, physical memory, system versions and running applications. The standard Processes and History pages remain available. No process monitor is launched at startup.

For a manual test use a new disposable virtual machine with 2 CPUs and 4 GiB of memory. Select the built ISO as the only optical drive with no hard disks, network, shared folders or device passthrough. Leave the physical computer's boot and firmware settings alone. Start the guest and select the live desktop. The guest session starts automatically and has no configured password or administrator account for interactive use. Close the VM to discard the entire session.

## Gear check

Press **Alt+G** to take a snapshot, then **Ctrl+R** to refresh after switching devices. The two volume readings come from [WirePlumber](https://pipewire.pages.freedesktop.org/wireplumber/man/wpctl.html). They describe default system audio settings. No audio stream opens. A physical mute switch or an app-specific route can differ. **Show names** requests local device descriptions for this view. Close the window to clear them. Missing readings stay unavailable. The display rate is the primary desktop rate reported by Qt. Game FPS and headset refresh are separate. Free session space belongs to the temporary home filesystem. No drive is scanned.

## Temperatures

Read available Linux hardware sensors on demand. Live samples every six seconds only in the foreground. Peak means the highest observed sample since opening or resetting. Use °F or °C without rereading the sensors. Closing the panel clears the samples. ACPI zones are separate from CPU readings.

Select **Pin sample** before playing and **Refresh** when you return. Change compares the new reading with the pinned one. GPU load changes use percentage points (pp). Hover over Peak for its sample time. Reset peaks keeps the pin. Unpin clears it and disconnected channels lose their comparisons. Live pauses when the panel loses focus, so the comparison cannot capture spikes that happen while you are away.

On a supported Intel system the optional **CPU throttle target** uses the [kernel TCC Offset cooling device](https://github.com/torvalds/linux/blob/v6.12/drivers/thermal/intel/intel_tcc_cooling.c) and one package with a valid coretemp critical temperature. Selecting a lower target can reduce game performance and cannot prevent transient spikes. Stellar limits the offset to the smaller of the kernel maximum and 25 °C and never selects a target below 70 °C. Only a confirmed action asks for administrator approval. The helper checks the target again and verifies the resulting offset. Restore returns to the original setting if the last change still matches during this boot. No startup service or automatic reapplication.

The offline guest has no administrator account or physical sensors. Expect unavailable controls there. The synthetic tests exercise simulated devices, bounds, failures and restoration. They cannot establish firmware support or cooling performance. Run them with `python3 -B test_thermals.py -v`. The build also exercises the panel with an unprivileged, offline simulated device in a separate read-only container. No test driver or simulated values enter the live image.

When the cooling device is absent, the panel checks for one Intel device bound to the kernel's [processor thermal PCI driver](https://github.com/torvalds/linux/blob/v7.3/drivers/thermal/intel/int340x_thermal/processor_thermal_device.c) with a readable `tcc_offset_degree_celsius` control. This interface can expose a readable target even when the firmware forbids a change. The kernel enforces hardware limits and a refused write never counts as success. Stellar never tries a second write path after rejection.

The kernel comes from [Debian trixie-backports](https://backports.debian.org/Instructions/) for newer CPU families. The build checks for coretemp and an Arrow Lake family thermal module alias. The kernel still requires programmable, unlocked firmware. A listed processor family alone does not establish a usable control.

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
