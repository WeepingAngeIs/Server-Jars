# Exact 0.1.0 native safe-tier insufficient-XP check

## Evidence reconciliation

No equivalent active run existed before this change. The existing branch head was
`2e79106a24bf5886737ade83135a7ff7f08c2cb3`.
Run 46534826416 already passed `invalid_and_unfunded_requests_do_not_charge` with
exact Apotheosis 8.9.0, using a headless dedicated-server fake-player adapter.
That result is retained with its original scope; it is not native-screen proof.
Run 46959916602 already passed a native paid +0 to +1 upgrade through the real
rendered client's use key, slot clicks and Enhance click. Its sufficient control
is reused rather than rerun. Later cosmetics and UI evidence is retained too.

## One new ordinary gameplay case

Use the exact same approved synthetic common Violent diamond-sword template and
inputs as that sufficient control: +0, seven durability damage, Unbreaking II,
Aurora seed 271828182, 64 iron, 64 lapis, four quartz and two Nether Stars.
Only the resource condition differs: the ordinary non-OP Survival player has
zero XP rather than 1000. Dependency commands are used solely during synthetic
fixture preparation, before native interaction; the player never receives OP.

The existing documented +1 default is 100% success with no downgrade, costing
one iron, one lapis, one XP point and one optional quartz, for +0.1 damage.
The server preview must identify `Not enough XP points.` as the blocking reason.
No configuration, odds, damage, costs or production behavior is changed.

The rendered client opens the actual forge with the use key and transfers all
five stacks using ten ordinary screen mouse clicks. It captures the real quote
with the Enhance control disabled, then mouse-clicks that disabled control once.
The fixture never enables the control, invokes its button callback, calls the
upgrade engine, forces an outcome, or sends an injected enhancement packet.
The screen's submitted-quote field remains at its untouched value of -1, while
server and client quote revisions, result state, complete input components and
counts, and zero XP remain unchanged. The authoritative observation lasts 80
server ticks after the attempted click. Two original 1280 by 800 captures show
the native screen before and after that observation.

This is the ordinary player-facing affordability gate. No transaction is
submitted from a correctly disabled button. It does not claim a new network or
server-refusal test; that headless exact-candidate case already passed. The paid
control's matching tier, costs, item counts, existing affix data and modifiers
are reconciled from its original reports, without executing the affix upgrade,
replay, ranged, persistence, cosmetics or earlier UI cases again.

## Exact package and runtime

Candidate: `Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`, 80,655 bytes.
SHA-256: `819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`.
Source commit: `61bc53697fb25a9907040115037981438b69522f`, build run 46534826416.
Both actual processes must load that physical JAR and verify Minecraft 1.21.1,
NeoForge 21.1.249, Temurin Java 21.0.13.1+2-LTS, Apotheosis 8.9.0 and the existing
six SHA-pinned author-published dependency artifacts. Only the non-shipping
harness compiles, on the existing standard free GitHub-hosted ubuntu-24.04 job.

## Original evidence and limits

The named artifact is `Enhancement-Forge-249-safe-tier-guard-evidence`.
`safe-tier-guard-evidence.json` records the exact new run, commit, candidate,
original captures and reused control provenance. `SHA256SUMS.txt` covers every
included file. The preceding cosmetic evidence bundle is copied unchanged under
`reused/46991430395/`; it contains the original affix/UI bundles with their own
run IDs. Original headless refusal results have logs, not screenshots.

Screenshots are unedited native framebuffers. Only disposable vanilla toasts
are dismissed and the native pointer callback positions the cursor off-panel
under Xvfb. The production renderer is unchanged. No player/world saves,
secrets, private assets or third-party JARs are included. No TEST/live/PC run,
installation, paid runner, visibility change, merge or release occurs.
