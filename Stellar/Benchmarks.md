# Stellar performance and compatibility checklist

Aim for the least measured background work that preserves normal use. This is a validation checklist for supported Windows, not a removal list.

## Keep working

- [ ] Check the supported Windows build, servicing, security updates, firewall, antivirus, sign-in, encryption, recovery environment and a tested independent restore. Keep recovery keys private.
- [ ] Verify desktop, folders, Recycle Bin, Settings, network, battery, sound, mic, sleep, wake, remote access and input. Preserve Explorer, device drivers, vendor power and thermal controls, Bluetooth, USB and networking.
- [ ] Keep shared runtimes, WebView2, graphics and audio components, game services, anti-cheat, controllers and VR runtimes. Verify existing libraries, saves, normal games, creative tools and headset tracking individually. A sample pass covers only the tested cases.

## Compare under matching conditions

1. Record power source, display or headset refresh, render scale, resolution, scene, graphics settings and background workload privately. Warm up first. Alternate the order of at least three paired runs. Keep the route and duration equal.
2. Measure Windows with Stellar closed, then normal, minimized and Quiet. Separate total system and per-core CPU, memory pressure and disk traffic from Stellar host CPU time, private bytes and timer callbacks. A callback count cannot measure hardware wakeups. A loaded window can retain memory when paused.
3. For games, record median and 95th/99th percentile frame time. For VR, compare application CPU and GPU times separately, compositor timing, missed frames and reprojection. The display interval in milliseconds is 1000 divided by refresh in Hz. Do not add overlapping stages or infer a bottleneck from aggregate CPU. See [Valve compositor timing](https://github.com/ValveSoftware/openvr/wiki/Compositor_FrameTiming).
4. Report run ranges and regressions, including controls, audio, reconnect and resume. If differences are within run variation, call the result inconclusive. Revert any change that breaks a required feature. Hosted synthetic tests cannot certify hardware, savings on another PC or upgrade retention.

Use [Windows recovery guidance](https://support.microsoft.com/en-us/windows/recovery-options-in-windows-31ce2444-7de3-818c-d626-e3b5a3024da5) when assessing recovery separately. The desktop tests never change recovery or Windows configuration.
