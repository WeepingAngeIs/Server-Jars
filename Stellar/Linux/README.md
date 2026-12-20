# Stellar live desktop

Experimental amd64 Debian 13 build with KDE Plasma, a read-only live filesystem and an unprivileged temporary session. This is a VM preview. There is no installer, persistence, drive formatting or operating system migration. Never give the guest access to host drives, hardware or private files. Shut down to discard changes.

The Stellar menu opens Dolphin, System Monitor and Settings. Pick a wallpaper for this session or dismiss the welcome panel with Escape. Use the application menu to reopen Stellar. The build uses no personal data or proprietary games.

## Building in isolation

The Stellar-Linux branch runs the build on a disposable public Linux runner. It tests the ISO with a networkless QEMU guest and checks the read-only optical drive. No operating system image is published or deployed. Only synthetic guest screenshots and build diagnostics go to the job log.

On a fresh disposable amd64 Ubuntu 24.04 builder with Docker, sudo and the packages listed in the workflow, use `bash build.sh` in this directory followed by `/usr/bin/python3 verify.py`. See `out/Stellar.iso`, `out/packages.list` and `out/SHA256SUMS` on that builder. Discard the entire builder after the test. Package versions track signed Debian trixie updates. Image hashes are per build.

The firmware boot catalog alone does not prove boot success. A VM pass does not validate Secure Boot, hardware support, gaming performance, compatibility layers, audio, VR tracking, suspend, updates or recovery. Preserve the existing OS and files.
