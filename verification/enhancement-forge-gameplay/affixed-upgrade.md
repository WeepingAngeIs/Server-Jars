# Already-affixed upgrade: one missing combined boundary

This disposable fixture checks the existing packaged Enhancement Forge JAR against Minecraft 1.21.1,
NeoForge 21.1.249, Java 21.0.13.1+2-LTS and the same six approved dependency hashes, including
Apotheosis 8.9.0. Production source and all enhancement costs, odds, damage and cosmetics remain unchanged.
Only the nonshipping harness is compiled, on the standard free GitHub-hosted ubuntu-24.04 runner.

## Why this case is new

Run 46534826416 passed real Apotheosis affix preservation through upgrades, downgrade and reroll.
Its charging/replay assertions used a separate weapon. Run 46833746711 passed native affixed-bow
cosmetic reroll and restart; that was not an enhancement input charge. This single case combines
an already-affixed weapon with the actual player-facing Enhance action and a consumed-quote replay.
Those existing green cases are retained, not rerun.

## One case and its entry point

The approved loopback fixture creates a common Violent diamond sword with official Apotheosis
commands before the non-OP Survival player uses the station. The sword has Unbreaking II,
seven durability damage, a name, unrelated custom data and persisted cosmetic metadata.
Controlled setup and aiming are disclosed; no real player world or data is used.

The rendered client presses the ordinary use key on the real station, then performs ten native
screen mouse clicks to move five stacks from inventory into its slots. The five stacks are the
weapon, 64 iron, 64 lapis, four quartz catalysts and two relics. It captures the displayed quote,
then clicks the real Enhance button once. Existing +0 to +1 odds are 100%, so the case needs no
RNG injection or configuration override. The existing approved cost is one iron, one lapis,
one XP point and one optional quartz catalyst; the unused relics must remain two.

The server compares all Apotheosis data components and every non-Enhancement-Forge attribute
modifier before and after. Existing enchantments cannot decrease. Unrelated item components,
durability, foreign custom data, cosmetic choice/seed and unlock state must remain intact.
The total additive attack modifier must increase by exactly the existing +1 bonus of 0.1.

After that one normal click, the harness explicitly sends one duplicate of the consumed quote
through the real client network. This is a protocol boundary stimulus, not a second mouse click.
The client must receive the actual server stale-quote rejection message. While another upgrade
is otherwise affordable, all five complete input stacks, XP and the current quote must remain
unchanged for at least 80 server ticks. The fixture never calls the transaction handler or an
upgrade, unlock or reroll engine method directly. Its server-side engine calls read previews and XP.

## Original images and reused evidence

The named artifact is `Enhancement-Forge-249-affixed-upgrade-evidence`. Its manifest identifies
each original PNG, scenario, exact unchanged candidate, source commit, harness commit and run.
New captures show the normal-size forge before and after the one enhancement, then the native
weapon tooltip after duplicate rejection. All are original 1280x800 framebuffers, without editing.
The fixture clears its own vanilla join/recipe toast queue and positions the pointer through the
native MouseHandler callback under Xvfb. Production rendering is not modified.

The complete clean compact artifact from run 46946150503 is copied under `reused/46946150503/`,
including its original Full/Reduced/world captures and prior native-input evidence. Those images
keep their actual originating runs and are not claimed as screenshots of the new boundary.
The original Apotheosis headless report/log from run 46534826416 is also retained and has no screenshot.

This is one common Violent sword case, not all affixes/items, nor a repeat of high-tier randomness,
ranged checks, restart, Loyalty return/pickup or full-inventory recovery. Those green results remain
valid for the same JAR. Non-vanilla projectile parity still needs an exact already-approved artifact.
No worlds, player saves, secrets, third-party JARs or private assets enter the artifact.
