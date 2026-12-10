# Native Pasture breeding review

## Status and isolation

Native client/server gameplay and final visual review passed for the exact
candidate recorded below. This is an isolated review build, not a release or
live installation. The skull-only artifact remains separate and frozen.

Review branch: `codex/unyielding-native-pasture-breeding-review`.
The starting JAR is the separately verified skull-only repair, SHA-256
`104dc67004a1d528b36a4a8e6b943e81e3c2929706ae6ff46a495fff8a27045a`.
That repair starts from the exact Teams build, SHA-256
`e4009dc1fbdc049980a3f37a529cf6f274650fae3fa8b78db6b364b564db3559`.
The skull-only branch and artifact remain frozen and contain no breeding code.

The new module is compiled independently and added inside the cumulative
Unyielding JAR. The assembler permits only additive breeding classes/resources
and an appended module/mixin metadata section. Every pre-existing Java class and
Cobblemon asset remains byte-identical to the skull-only baseline. Internal
Unyielding version 1.2.3 is retained; commits and SHA-256 identify review builds.
No existing world, profile, live installation, release or main branch is changed.

## Gameplay reference and ordinary player flow

The creator's [Cobbreeding documentation](https://modrinth.com/mod/cobbreeding)
is the reference for using the existing Pasture screen to keep a compatible
pair, activate breeding, collect an inventory egg and incubate it while carried.
This implementation uses independently written code, native Cobblemon data,
events and storage. It does not install, bundle or depend on Cobbreeding and does
not copy its assets or IV inheritance behavior.

The ordinary player flow is:

1. Right-click Cobblemon's existing Pasture Block and use its normal PC interface
   to keep exactly two eligible Pokemon of your own in that pasture.
2. Select **Breed pair** in that same screen. Keep the pair eligible and tethered.
   **Pause** saves the current cycle; **Breed pair** resumes the same parents.
3. Select **Collect egg** when ready, with an empty inventory slot available.
4. Carry the egg until its native species egg-cycle timer completes. Incubation
   pauses while the item is outside player inventory or the player is offline.
   The level-1 hatchling joins the native party, or the PC if the party is full.
5. Select **Breed pair** again for another cycle. The parents remain in the
   original pasture. At compact GUI sizes the buttons can read Pair / Egg / Stop.

Existing selection/unpasture behavior remains available. The new actions
recheck current ownership, tether/link identity, pasture permission and claim
interaction permission on the server. No command is required for this flow.
Background progress pauses while the owner is offline, the station is unloaded,
the original pair is unavailable, or current permissions no longer allow it.
It does not force-load chunks. With OPAC present, background checks honor the
public block-interaction exceptions API. Access based solely on a full protection
pass can conservatively pause background breeding, because that simulation API
excludes full passes; actual player actions still use the normal protection event.
Eligibility uses native egg groups: compatible opposite-gender parents, or one
Ditto and an eligible other parent. Two Ditto, Undiscovered parents, fainted or
unavailable parents, and battle clones are refused. The female or non-Ditto
parent supplies the native pre-evolution/form lineage. Special offspring rules
for the Nidoran families, Volbeat/Illumise and Manaphy are not implemented in
this minimal flow and are explicitly refused. Mega, primal and gmax parents
must first return to an ordinary form. Unsupported or ambiguous persistent form
features are also refused rather than guessed.

Default timing is five minutes (6000 eligible loaded ticks) per pasture egg and
30 seconds (600 ticks) per native species egg cycle while in inventory. Timing
settings live under `[breeding]` in `unyielding-breeding-common.toml`, using
`pairTicks` and `hatchCycleTicks`. Accelerated fixture timing must be disclosed
separately and does not change IV bounds or eligibility.

## IV policy from the exact Teams build

The archived repository imports UwU IV Rebalance without its original Java
sources. The exact baseline's `com/uwustudio/ivrebalance/IvTools.class` is the
authoritative implementation: `randomizeAll(Pokemon)` independently calls
`ThreadLocalRandom.nextInt(32)` for HP, Attack, Defence, Special Attack, Special
Defence and Speed. The result is six independent integers, each from 0 through
31 inclusive, with no species, parent or held-item exception in that routine.

The new ordinary egg flow calls that existing routine when finalizing its child.
Parent IVs are never read for inheritance. Destiny Knot and Power items do not
force any inherited IV. No raid reward hook or raid configuration is modified.
The separate raid `NORMAL_IV_MAX` setting is not an egg bound.

The existing generic egg hooks clear IV properties before hatch and reroll after
hatch when `RebalanceConfig.RANDOMIZE_EGG_IVS` is enabled (default true). The new
module scopes a bypass to its own authoritative saved egg event instances so an
already displayed hatchling is not rerolled. Unrelated generic hatch events keep
their original configurable behavior. The fixture reads the actual config
value rather than relying on the unconditional startup log.

## Operator egg command

Permission level 2 is required. The target must resolve to one online player and
the species must exist in the current Cobblemon species registry.

```text
/givepokemonegg <player> <species> [key=value ...]
/pokegiveegg <player> <species> [key=value ...]
```

| Named key | Accepted value |
| --- | --- |
| `form` | `standard` or a registered named form of the selected species |
| `nature` | A registered nature, with optional namespace |
| `gender` | `male`, `female`, or `genderless`, valid for the selected form |
| `shiny` | `true` or `false` |
| `hp_iv` | Integer 0–31 |
| `attack_iv` | Integer 0–31 |
| `defence_iv` | Integer 0–31; `defense_iv` is an alias |
| `special_attack_iv` | Integer 0–31 |
| `special_defence_iv` | Integer 0–31; `special_defense_iv` is an alias |
| `speed_iv` | Integer 0–31 |

Examples, subject to the server's registered forms. Replace PlayerName with an
online player's name:

```text
/pokegiveegg PlayerName eevee
/givepokemonegg PlayerName vulpix form=alola nature=timid gender=female shiny=true hp_iv=0 attack_iv=1 defence_iv=7 special_attack_iv=15 special_defence_iv=23 speed_iv=31
```

Unspecified IVs still use the existing six-random-IV routine. Explicit supported
overrides apply only to the authenticated command-created egg. The pasture
network request does not accept them. Eggs hatch at level 1. Unknown keys,
duplicate keys (including alias duplicates), unknown species/forms/natures,
invalid form/gender combinations, malformed booleans and IVs outside 0–31 are
rejected before any child, item or ledger record is created. Suggestions use
registered data and supported key/value lists.

Named forms use the selected species' registered native feature providers. In
Cobblemon 1.8.4, `PokemonProperties.setAspects` changes a cached rendering/matching
field; it does not apply persistent species features during creation. The form
helper instead resolves required aspects to native custom properties, such as
the `alolan=true` flag, while preserving explicitly selected gender and shiny
values. It checks the resulting form and underlying feature values through a
strict native NBT round trip before saving an egg. Required aspects that have
no supported persistent property mapping, or an ambiguous mapping, are refused
with an explanation. The helper does not force cosmetic aspects or infer
unrelated features, IVs, abilities, moves or parent inheritance.

## Saved inventory item and restart contract

Both sources use the real, unstackable inventory item
`unyieldingbreeding:pokemon_egg`, rendered with Minecraft's existing egg texture.
Hover text shows all six final IVs, nature, gender and form. A saved shiny child
gives the egg an enchantment-style glint; a non-shiny child does not.

The server finalizes a complete native Pokemon payload and stable UUID once,
then persists it with an egg ID and payload digest before issuing the token.
Tooltip rendering, glint, inventory movement, reload and hatch never create a
replacement Pokemon. The item is a display mirror plus entitlement token; the
server journal is authoritative.

Native party/PC saves are asynchronous. A successful `add` or a queued task is
not a durable hatch receipt. The implementation uses the exact native file
backend, its save executor and strict primary-file readback, plus a durable
terminal egg record before retiring the item. Unknown, corrupt, mismatched or
ambiguous states remain pending instead of rerolling or blindly inserting a
second child. Process-restart recovery is the required fixture claim; this is
not a physical storage power-loss guarantee.

The receipt reader supports Cobblemon's default native NBT file adapter and its
optional JSON file adapter without changing the world's configured format.
Native NBT is retained as NBT through strict UUID and Pokemon decoding; it is
not converted to JSON. Other storage adapters remain unsupported and pause
delivery rather than claim a receipt that cannot be verified.

The breeding journal keeps complete immutable birth payloads and state
transitions. Incubation-only updates use small progress records with an exact
prior-timer requirement; unchanged records do not append. Existing full-record
history remains readable. No automatic history compaction is performed.

## Native verification gate

Target: Minecraft 1.21.1, NeoForge 21.1.249, Java 21, Cobblemon 1.8.4.
Use a separate dedicated server and actual client on loopback in the existing
authorized standard free disposable GitHub fixture. Only synthetic worlds,
inputs, players and allowlisted receipts/screenshots may be uploaded.

Required proof includes ordinary non-op Pasture selection/activation/collection,
normal and shiny native inventory tooltips/glint versus actual hatch payload,
command syntax/suggestions/validation and permission denial, no breeding add-on,
current ownership/claim checks, inventory movement, resource reload, native
storage routing, and restart/duplicate-delivery boundaries. Startup and pure
service assertions alone cannot certify the requested gameplay entry point.

## Final native result

[Run 48494283487](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/48494283487)
passed at tested commit `6f20e9345f2c9d1448d3e803994690b4205395cd`.
The candidate was downloaded, its complete SHA-256 checked, and its archive
independently compared with the frozen skull build.

| Artifact | Exact result |
| --- | --- |
| Review filename | `Unyielding-1.2.3-native-pasture-breeding-review.jar` |
| Candidate bytes | 17,810,811 |
| Candidate SHA-256 | `e3145b7493c5b7ab4d4778cd51127059643ad9ab8dd7f68267d3e7d6d2f3bc6c` |
| Candidate Actions artifact | `16375763319` |
| Evidence Actions artifact | `16375743265` |
| Evidence ZIP SHA-256 | `eb6f5458a2b6738e3e0ddf20cca64722836228a6a5094ea7abd37091d0f44c2f` |
| Runtime | Minecraft 1.21.1 / NeoForge 21.1.249 / Java 21 / Cobblemon 1.8.4 |
| Native checks | 67 first phase + 15 restart phase, all passing |
| Native screenshots | 18 full-resolution client captures, plus two review sheets |

The assembler and independent archive readback agree: 1,816 pre-existing
entries are byte-identical to the frozen skull candidate. Only the existing
`META-INF/neoforge.mods.toml` entry changes, to register the independent module
and mixins. There are 51 new breeding-only class/resource entries, no removed
entries, no fixture classes in the candidate, and no Cobbreeding code, assets
or dependency. Existing Java classes, Cobblemon assets, raid rules and the
frozen skull repair are preserved. The review JARs are alternatives; do not load
the skull-only and cumulative breeding candidates together.

### What ran through the native player interface

The fixture used a separate dedicated server and real client on loopback, with
OPAC present and no breeding add-on. It right-clicked the actual Pasture Block,
selected the parents through the native PC slots, and used the new visible
Breed pair / Pause / Collect egg controls. The player remained non-operator
through the entire pasture egg, natural hatch and native PC preview. Operator
permission was granted only afterward for the separate command cases.

Passing checks include zero/one-parent refusals, pause/resume, a full-inventory
collection refusal, foreign-claim access revocation and restoration, actual
inventory/chest movement with incubation paused in the chest, resource reload,
and retained normal pasture selection after restart. Parents carried actual
Destiny Knot/Power Bracer items and had all-31 IVs; the child's six random IVs
came from the existing UwU routine. This sample supports the runtime flow;
independence and bounds are established by the exact routine and its call site.

The command tests used the real chat input, Enter and Tab. They verified the
non-operator denial, operator success, alias, usage syntax, eight completion
cases and nine invalid-input refusals. The saved shiny Alolan Vulpix tests
exercise persistent form, nature, gender, shiny and every IV override, including
both bounds. Invalid commands create no child, item or egg-journal entry.

### Tooltip, glint and hatch identity

Native inventory tooltips were captured only after confirming the actual
hovered slot and same-frame tooltip rendering. Normal eggs had no glint;
the shiny egg had the native enchantment-style glint. Resource reload and
process restart retained the saved child, with only incubation time advancing.

| Egg source | Native result | IVs: HP / Atk / Def / SpA / SpD / Spe |
| --- | --- | --- |
| Ordinary pasture | Normal Eevee, Lonely, male, Run Away, level 1 | 29 / 7 / 15 / 18 / 24 / 7 |
| Default operator command | Normal Eevee, Relaxed, male, Run Away, level 1 | 15 / 22 / 12 / 4 / 10 / 7 |
| Explicit operator command | Shiny Alolan Vulpix, Timid, female, Snow Cloak, level 1 | 0 / 1 / 7 / 15 / 23 / 31 |

Five saved-summary/native-child comparisons had zero differences in UUID,
species, form, nature, gender, ability, shiny, level or six IVs. The fixture
also compared actual saved move-set NBT. Full-resolution captures and two
contact sheets were visually reviewed. The final capture confirms that native
PC icons no longer obscure the breeding controls' help text: only those help
tooltips are repainted above the PC icon layer, with their existing native
position, focus behavior and narration retained.

### Persistence and duplicate boundary

The first normal command hatch was actually saved through Cobblemon's native
NBT backend and read back. The fixture deliberately held completion before the
terminal egg-journal acknowledgement, then stopped and restarted its owned
processes normally. Recovery found exactly one native child and retired the
stale item without adding another. A separate shiny egg remained unhatched
across that restart, retaining its payload and glint. A deliberate copy of that
real token plus a full party produced exactly one shiny child in the native PC;
both item copies were retired.

The strict NBT reader also passed native write/read equality for all twelve
NBT value tag types, including modified-UTF strings. Duplicate compound keys,
truncated GZIP and trailing raw NBT were refused. An isolated copy of a real
egg record verified old full-record/new progress-record replay and no-op
no-growth behavior without altering the live fixture journal.

### Scope and limits

Fixture timers were 200 pair ticks (10 seconds) and 40 ticks (2 seconds) per
native egg cycle so the complete flow fit a bounded free job. Production
defaults remain 6000 and 600 ticks. Every claimed hatch still completed through
the normal carried-item timer and production delivery code.

The native storage test used the default NBT backend. Optional JSON support was
inspected but is not certified by this native run. Recovery proof covers an
owned normal process stop/restart and the explicit acknowledgement boundary;
physical power loss, every possible crash point, different-player item
transfer, and a complete production-modpack regression were not tested.
Supported offspring exceptions and form limitations are documented above.
The journal is append-only with progress deltas and no automatic compaction.

Only the approved standard free disposable GitHub fixture was used. Existing
worlds, Main/TEST/live, user computers, main branches and the separate skull
artifact were untouched. No merge, release, paid runner or live install was
performed. Private source/reference inputs were not uploaded to the repository
or fixture. See [the bounded native acceptance receipt](unyielding-native-pasture-breeding-native-review.json).
