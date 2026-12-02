# Enchanted weapon: native Full / Reduced / Off cosmetic boundary

This is one missing combination for the unchanged 80,655-byte production package:
`Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`, SHA-256
`819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`.
It runs only on standard free GitHub-hosted ubuntu-24.04, with Minecraft 1.21.1,
NeoForge 21.1.249, Java 21.0.13.1+2-LTS and the existing approved six dependency pins,
including Apotheosis 8.9.0. Only the nonshipping fixture is compiled.

## Evidence reused first

Run 46534826416 already recorded actual Full/Reduced/Off particles for this exact package.
Those rendered weapons were unenchanted synthetic items, and Apotheosis was absent in that
rendered process. Its separate headless Apotheosis checks are not visual evidence.
Run 46940855523 tested native Effects controls with Apotheosis loaded while the weapon was
inside the forge; it did not show held-weapon emissions stopping. Both remain passing.
The complete prior combined affixed-upgrade/UI artifact from run 46959916602 is retained
unchanged. None of those cases runs again here.

## One new rendered case

An ordinary non-OP Survival client holds one synthetic diamond sword with Sharpness III,
Unbreaking II, seven durability damage, unrelated custom data and persisted +13 Aurora
enhancement metadata. The tier is fixture setup, not a claimed random upgrade success.
The weapon stays equipped throughout, and the forge tray stays empty.

The client first observes Full mode for 240 ticks. It opens the actual station with the
ordinary use key, selects Reduced by native screen mouse hit testing, then closes with
native Escape. It observes Reduced for 240 ticks, repeats the same player-facing path to
select Off, and observes Off for 120 ticks. No mode is changed by a direct configuration setter.
No enhancement, unlock, reroll or affix command is performed.

The fixture reads the production renderer's existing diagnostic counters; it never emits
particles, resets those counters or invokes production effect handlers itself. Full and
Reduced must emit particles and submit connected arc geometry. Reduced must emit less than
half the Full count over the same duration. Observed per-tick emissions must stay within
24 for this single weapon in Full and 12 in Reduced. Off must emit zero particles and draw
zero arc segments for all 120 ticks, and must not force shine despite the retained enchantments.
Its original Off capture is taken after 100 observed ticks, beyond existing particle lifetimes.

Both client and dedicated server compare the complete weapon data and every item attribute
modifier. Equipped attack damage and attack speed must remain unchanged. The server also
checks unchanged XP, selected slot and inventory. These are data/attribute checks, not another
combat damage test or an Apotheosis affix-preservation rerun.

## Original captures and scope

One named artifact, `Enhancement-Forge-249-cosmetic-modes-evidence`, contains five new original
1280x800 PNGs: Full particles, native Reduced setting, Reduced particles, native Off setting,
and the held enchanted weapon with effects Off. The manifest records the actual run, fixture
commit, exact candidate and SHA-256 of every capture. No images are edited or composited.
Disposable vanilla toasts are cleared and the native pointer callback positions the mouse
off-panel under Xvfb. The production renderer is unchanged.

Original standalone comparison captures retain run 46534826416 and its narrower scope.
All prior UI/affixed evidence retains its originating manifest and run under `reused/`.
Dedicated-server observations have logs/results and no screenshot. World/player saves,
private pack assets, secrets and third-party JARs are excluded.

This verifies one supported enchanted weapon with the approved dependency fixture, not every
modded weapon model. Existing combat, restart, trident and UI layout results are not repeated.
Non-vanilla projectile parity still needs an exact already-approved artifact.
