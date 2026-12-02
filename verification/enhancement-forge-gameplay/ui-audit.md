# Enhancement Forge station visibility audit

## Clean capture follow-up

The compact native input case passed in
[run 46940855523](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46940855523)
at harness commit `a1b386ccde3e6863e89e5e2cb32a6c6a2030032e`.
Inspection of its original images found that vanilla join/recipe toasts covered
part of the panel. The native cycle, item return, and Escape/reopen results remain
green and are reused. The current workflow selects a separate `ui-visual`
capture mode, which does not repeat that complete native case.

Only this non-shipping capture fixture dismisses vanilla toast notifications and
places its cursor off-panel through the native MouseHandler move callback; Xvfb
did not deliver GLFW cursor-warp events in the first run. No production UI or
vanilla renderer is patched, and no image is edited. Three new original renders
show the world before opening, the existing compact forge and Reduced effects
with a live world landmark changing color. The complete prior UI evidence is
preserved unchanged under `reused/46940855523/`, including the normal-size
captures with their original run IDs.

The follow-up artifact is `Enhancement-Forge-249-ui-visibility-evidence`.
`ui-visibility-evidence.json` separates its exact run/commit and visual scope
from the reused native-input checks. This does not certify coexistence with
unrelated toasts, shaders or third-party overlays.

The production candidate remains byte-for-byte unchanged:
`Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`, 80,655 bytes, SHA-256
`819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`.
Its source commit is `61bc53697fb25a9907040115037981438b69522f`, built in
[run 46534826416](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46534826416).
Only the disposable verification harness and its existing workflow are extended.

## Audit finding and retained evidence

The owned station screen is `ForgeScreen`. Its opaque readable backing is a
centered 270 by 238 GUI-unit panel. The actual world remains visible outside it.
The existing Full / Reduced / Off Effects button is on that panel. The candidate
does not contain a separate owned settings screen, and this audit adds none.
Server odds and costs continue to use the existing synchronized configuration.

Original captures already show the station at both scales:

| Retained run | Size | Evidence and input scope |
| --- | --- | --- |
| 46833746711 / harness 57bd32276e3024926ee8703f0e4f26575fc36fb5 | 1280 by 800, GUI scale 2 | Actual non-OP multiplayer client, ordinary station use, slot-transfer packets and a native screen mouse hit on Reroll style |
| 46534826416 / source 61bc53697fb25a9907040115037981438b69522f | 1280 by 800, GUI scale 3 | Existing locked/ready forge preview and visible button callbacks; this old run did not establish compact native mouse hit testing |

Three original images are copied byte-for-byte into `reused/<original-run>/`,
checked against their original provenance hashes. They are not relabeled as
new-run screenshots. No passing ranged, restart, Loyalty or full-inventory case
is repeated.

## One new compact native-input case

The existing approved disposable fixture starts one real dedicated server and
one rendered client. Both verify the physical production JAR, Minecraft 1.21.1,
NeoForge 21.1.249, Java 21.0.13.1+2-LTS, Apotheosis 8.9.0 and the unchanged six
SHA-pinned dependency files. Only standard free GitHub-hosted ubuntu-24.04 is
allowed; there is no local build or launch.

At GUI scale 3 the actual 1280 by 800 framebuffer has a 427 by 267 logical
screen. An ordinary non-OP Survival player opens the real placed forge using the
normal use key. Native screen mouse hit testing moves four controlled starting
inputs into the production station: a +11 weapon, Fluorite, lapis and a Nether
Star. No direct server menu insertion follows fixture setup.

The client checks the unchanged +12 quote, active/disabled controls, control and
slot bounds, text widths, and absence of overlapping controls. The native Effects
button cycles Full -> Reduced -> Off -> Full. The server checks the same quote
revision, all item components/counts and XP throughout. A vanilla landmark changes
pink to lime while the menu stays open, making continued live-world rendering
visible in the original captures.

Native Escape closes the station. Every input must return exactly once with an
empty cursor and no dropped items. Ordinary use reopens a new empty station
screen. This check makes no enhancement attempt or cosmetic reroll and changes no
production behavior, costs, odds, server configuration, or weapon effects.

## Evidence and limitations

The named artifact is `Enhancement-Forge-249-ui-audit-evidence`. It contains the
exact candidate, four new original native PNGs, three reused original PNGs with
their own provenance, client/server reports and logs, dependency pins and hashes
for every included file. `ui-audit-evidence.json` identifies the exact new
verification commit, run and attempt. The dedicated server is headless and has
no screenshot. New screenshots belong to its actual connected graphical client.
Geometry assertions supplement inspection of the original rendered images for
readability and recognizable world margins.

The fixture uses controlled setup and aiming. It does not certify every display,
translation, full-pack overlay, shader, or arbitrary custom projectile. Non-vanilla
projectile parity still requires an exact separately approved artifact. World and
player saves, secrets, private assets and third-party JARs are excluded. There is
no installation, merge, release, visibility change or TEST/live/PC access.
