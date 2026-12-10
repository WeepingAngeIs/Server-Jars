# Native Pasture breeding review

## Status and isolation

Implementation and native gameplay verification are in progress. This document
does not certify a playable candidate until the result section records an exact
JAR hash and completed client/server proof.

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

The planned ordinary player flow is:

1. Right-click Cobblemon's existing Pasture Block and use its normal PC interface
   to keep exactly two eligible Pokemon of your own in that pasture.
2. Activate breeding in that same screen. Keep the pair eligible and tethered.
3. Collect the ready egg into an empty inventory slot.
4. Carry the egg until its native species egg-cycle timer completes. Incubation
   pauses while the item is outside player inventory.

Existing selection/unpasture behavior remains available. The new actions must
recheck current ownership, tether/link identity, pasture permission and claim
interaction permission on the server. No command is required for this flow.
Background progress pauses while the owner is offline, the station is unloaded,
the original pair is unavailable, or current permissions no longer allow it.
It does not force-load chunks. With OPAC present, background checks honor the
public block-interaction exceptions API. Access based solely on a full protection
pass can conservatively pause background breeding, because that simulation API
excludes full passes; actual player actions still use the normal protection event.
Species-specific offspring exceptions not resolved by the supported native
lineage rules are rejected with an explanation rather than guessed.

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
their original configurable behavior. The fixture must read the actual config
value rather than rely on the unconditional startup log.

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

Examples, subject to the server's registered forms:

```text
/givepokemonegg Player eevee
/givepokemonegg Player vulpix form=alola nature=timid gender=female shiny=true hp_iv=31 speed_iv=31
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
not a durable hatch receipt. The implementation must use the exact native file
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

## Result

Pending implementation completion and native fixture results.
