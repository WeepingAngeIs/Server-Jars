# Weapon cosmetics

Cosmetics are local visual effects derived from the style saved on each weapon.
They never modify enhancement odds, tier, damage, enchantments, durability, or the
weapon's original data. The server assigns the initial style when the weapon first
reaches +7. A Style Prism in the forge's catalyst slot performs a separate cosmetic
reroll. The same style can roll again; a rare result is never guaranteed.

## Default rarity pool

| Style | Weight / default chance | Appearance |
| --- | ---: | --- |
| Pearl | 40 / 40% | Soft ivory and pale blue pinpoints |
| Rose | 30 / 30% | Blush pink and pearl highlights |
| Moonstone | 20 / 20% | Powder blue and lavender highlights |
| Starlight | 8 / 8% | Champagne gold, extra points and a denser high-tier arc |
| Aurora | 2 / 2% | Mint and lavender, a fuller small aura and denser high-tier arc |

These are proposed defaults. Server pool weights are configurable. The style and
its animation seed persist with the item; changing its style does not reset its
upgrade state or permanent unlock.

## Tier effects

- **+0 to +6:** no enhancement particles or shine override.
- **+7 to +11:** a half-second sweep of the vanilla glint shader approximately
  every 12 seconds, plus one to three small style-coloured pinpoints at the start.
- **+12:** the same subtle sweep, with a small burst of visible electrical sparks
  approximately every three seconds.
- **+13:** the sweep and sparks, plus a small persistent-looking aura around the
  held weapon and short, connected electrical zigzag lines along its nearby axis. Rare
  styles have a fuller pattern within exactly the same hard particle ceiling.

The shine follows the actual rendered item mesh, including ordinary modded item
renderers. At +7 and above it deliberately replaces constant enchantment glint
with the intermittent sweep. It does this only while rendering on the client;
the underlying enchantments and glint-related item components remain intact.
Custom renderers which bypass `ItemStack.hasFoil` can omit this shine.

Particles use a hand-relative anchor so no modded weapon model or renderer is
replaced. They are a tasteful nearby accent, not an exact mesh-surface tracing
system: unusually positioned, very long, or animated custom weapons may not align
perfectly. Both hands, first person and nearby third-person players are supported.
The effect does not come from dropped items, inventory contents, mobs, or players
hidden by invisibility. There are no real lightning entities or damage effects.

## Reduced / Off

The forge's **Effects** button cycles **Full → Reduced → Off** and saves the
client preference. `config/enhancementforge-client.toml` contains the same setting.
Reduced mode shortens the shine, spaces it farther apart, and substantially lowers
the particle frequency and count. Off suppresses both enhancement particles and
the +7-and-higher shine override. Ordinary items and +0-to-+6 weapons retain vanilla
rendering. Minecraft's Decreased particles setting also uses Reduced particle
scheduling, while Minimal suppresses enhancement particles entirely.

The accent sprites are deliberately tiny in the first-person camera. World-view
sprites are four times larger, with twice the aura radius, so their colours remain
visible on a nearby player's weapon. The +13 electrical silhouette comes from
thin connected line geometry. Each flash holds its brightness for four ticks and
fades over its final two ticks. Resting third-person sword accents extend outward
along the blade instead of rising toward the player's shoulder.

The default global cap is **32 emitted particles per client tick**, shared by all
weapons and players, with a hard configurable ceiling of 64. Every weapon has an
additional immutable **24-per-tick** ceiling. Reduced mode is capped at 12 per
client tick. Only the nearest four visible players within 16 blocks are considered
by default. Particles live for at most nine ticks and stop spawning in menus or
while paused. Connected arcs live for at most **six ticks**. At most **eight arcs**
exist at once, each with no more than **17 line segments**, and the global drawing
cap is **96 segments per frame** (**24 in Reduced mode**). The line geometry uses
the same tier, cadence, visibility and Off gates as the particles. First-person
effects are hidden with the weapon when Minecraft's Hide GUI/F1 option is active.
Changing the local preference never sends a gameplay action.

## Verification boundaries

`EffectSchedule` is deterministic and has no client dependencies. Hosted tests can
check tier gates, Full/Reduced/Off, stable seed phase, and per-weapon limits directly.
`WeaponEffects.diagnostics()` exposes actual client emission totals by effect type
and the maximum seen in one tick, plus actually submitted connected arc segments,
for the hosted graphical smoke test. Captures retain the native first-person
weapon and HUD. The separate actual graphical-client stage loads the production
JAR, captures the forge before/after a real server cosmetic reroll, and captures
+7 shine, +12 sparks, and +13 Full/Reduced/Off and third-person effects. Original
1280×800 captures are hashed and mapped to their scenario, exact JAR, commit and
GitHub Actions run in `delivery/screenshot-provenance.json`. A reroll can retain the
same style; its report records the actual result. Controlled tier/style fixtures
make rare effects observable without claiming they were earned by random upgrades.
Headless schedule checks have no screenshots. The graphical run is standalone;
it does not establish full modpack, shader, custom-model, or Apotheosis client
rendering compatibility.
