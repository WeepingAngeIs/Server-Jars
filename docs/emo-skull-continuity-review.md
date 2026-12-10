# Emo skull continuity review

## Scope and baseline

Repair the white skull covering of Emo Ponyta and Emo Rapidash only. The input is
the cumulative Teams build of Unyielding 1.2.3, not an unverified same-version
public download:

- Source baseline: `faff14bee4559fb8e43c275810c0940e25af30d2`.
- Original build: [46296357715](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46296357715), artifact `team-claims-build`.
- Original JAR: 17,681,458 bytes, SHA-256 `e4009dc1fbdc049980a3f37a529cf6f274650fae3fa8b78db6b364b564db3559`.
- Review branch: `codex/emo-skull-continuity-review`.
- Target runtime: Minecraft 1.21.1, NeoForge 21.1.249, Java 21, Cobblemon 1.8.4.

The private reference files are not part of this repository or the client
fixture. All runtime inputs come from the existing public fixture and its
verified public artifacts.

## Diagnosis

The four skull cubes have fractional physical dimensions, but their painted box
UV nets use whole texels. Two Ponyta horn segments also use fractional dimensions
with authored UV strips of zero width. Exact Cobblemon 1.8.4 (`xsVHrAsY`, SHA-256
`89306baca7b4332fc4dcc448507b45ca0133254c70f77990a63c500ed9a7b863`)
parses `Cube.uv` as integer offsets and passes `Cube.size` as floats to
`CubeListBuilder.addBox`. Consequently the runtime box faces extend into
transparent portions of the atlas. The authored skull-top faces are opaque;
their undersides and eye/jaw openings intentionally contain transparency.

| Model | Parent cube index (zero-based) | Physical dimensions | UV net dimensions |
| --- | --- | --- | --- |
| Ponyta Emo | `head_angle[1]` | 6 × 6.5 × 6.5 | 6 × 6 × 6 |
| Ponyta Emo | `snout[1]` | 3.75 × 2.5 × 4.5 | 3 × 2 × 4 |
| Rapidash Emo | `head_angle[1]` | 9.6 × 10.4 × 9.75 | 9 × 10 × 9 |
| Rapidash Emo | `snout[3]` | 6.25 × 5 × 5.625 | 6 × 5 × 5 |

The ten archived texture files match the supplied reference textures exactly,
including normal, shiny, emissive and alpha variants. The relevant cubes have
all six faces and sit outside the inner head. Missing geometric faces or
coplanar inner-head overlap do not explain this UV mismatch.

## Narrow repair

`combined-unyielding/models/skull_continuity.py` verifies the complete baseline
hash and targets only the four skull cubes above and two white Ponyta horn continuation
cubes (`head_angle[3]` and `[4]`). It uses the existing `box_uv.py`
conversion to give those meshes integer UV dimensions, with independent child
part scaling that preserves their inflated physical bounds, pivots and
rotations. It appends those transforms to standing, walking and airborne poses.

For the two narrow Ponyta horn segments, the original UV strips sample uniform
opaque white. Their fractional runtime nets instead sample a gray stripe and
transparent pixels at the rear. An existing integer atlas net at `[50, 41]` with
texel dimensions `[1, 2, 1]` is exactly color-equivalent across every face in
normal, shiny, emissive and alpha textures. Only those two mappings are corrected;
Ponyta horn1 and every Rapidash horn mapping already match the source.

The candidate changes four ZIP entries:

- `assets/cobblemon/bedrock/pokemon/models/0077_ponyta/ponyta_emo.geo.json`
- `assets/cobblemon/bedrock/pokemon/models/0078_rapidash/rapidash_emo.geo.json`
- `assets/cobblemon/bedrock/pokemon/posers/ponyta_emo.json`
- `assets/cobblemon/bedrock/pokemon/posers/rapidash_emo.json`

All other 1,813 entries remain byte-identical. This includes all Java classes,
textures, animations, resolvers, abilities, stats, manifest/module metadata,
winged-horse riding assets and the Teams/OPAC integration. All horn silhouettes, pivots and rotations are retained. Existing Rapidash
horn child parts and transforms and Ponyta horn1 are unchanged. No texture pixels are repainted.

## Candidate

- Filename for review: `Unyielding-1.2.3-skull-review.jar`.
- Internal version remains 1.2.3.
- Size: 17,681,780 bytes.
- SHA-256: `104dc67004a1d528b36a4a8e6b943e81e3c2929706ae6ff46a495fff8a27045a`.
- Repeated assembly from the exact original produces identical candidate bytes.

Reproduce in a disposable checkout:

```bash
python3 combined-unyielding/models/skull_continuity.py \
  /path/to/exact-teams/Unyielding-1.2.3.jar \
  /path/to/new-output/Unyielding-1.2.3-skull-review.jar \
  --receipt /path/to/new-output/package.json
```

Existing inputs and outputs are refused as overwrite targets. The assembler
checks archive integrity, entry order and the exact changed-entry allowlist.

## Independent static verification

The separate checker does not import the repair implementation. All 24 UV
face rectangles match the supplied source. The twelve repaired horn-face mappings
are color-equivalent across all seven source textures. It compared all eight inflated
corners of each of the six repaired meshes through the loader coordinate conversion, rotations,
child scaling and parent chain in all three poses. Maximum double-precision
corner-coordinate difference was 2.345e-10 model units; the float32 calculation
differed by at most 3.815e-6 model units (2.385e-7 block before species scaling).
See [the bounded static result](emo-skull-static-verification.json). The existing
ancestor animations are unchanged and no animation targets the added children.

## Acceptance gate

Static geometry and archive checks establish the scope and a plausible repair;
they do not establish in-game appearance. Prior run
[46199660326](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46199660326)
only showed whole-model renders at one angle and cannot close this issue.

The dedicated disposable client fixture must spawn both species with the
ordinary `/pokespawn` command, resolve normal and shiny resources, and capture
matched front, side, elevated oblique, overhead and both rear-quarter close-ups
with the original and final candidate JARs.
The candidate views must be repeated after an explicit resource reload. Actual
client images require visual review before marking skull coverage verified.
No merge, release, deployment or changes to user profiles are included.

## First native capture and clarification

[Run 48472515410](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/48472515410)
produced 64 native world frames for the initial four-skull-cube candidate. All
selected resource hashes, camera/scale controls, standing poses, image dimensions
and initial-to-reload comparisons passed independent readback. The workflow
failed afterward because its image checker required over 100 colors; legitimate
crisp pixel-art close-ups contained only 52–187 colors. That threshold is not a
valid visual acceptance test.

The later clarification specifically calls out the top of the skull and the back
of the horn, including stray stripes. Source comparison established the two
additional Ponyta horn UV errors described above. The final candidate therefore
has a new hash. The first run's 32 original Teams baseline frames are reusable;
its old candidate frames do not certify the final JAR. The final fixture adds
only the three missing baseline views and captures all seven final-candidate
views before and after reload. Private reference inputs remain private.

## Final native result

[Run 48474678939](https://github.com/WeepingAngeIs/Server-Jars/actions/runs/48474678939)
completed successfully at commit `f5d27cc31ec6f4e828137329a0f10e2987b32284`.
The downloaded candidate has exactly the SHA-256 and size recorded above.
Candidate artifact: `16367327311`; native evidence artifact: `16366264379`.

The evidence contains 112 full-resolution native client frames: 56 baseline and
56 final-candidate images. Each phase covers two species, normal and shiny,
seven angles, and initial/reloaded resources. Thirty-two original baseline
frames retain their first-run hashes; 80 images were newly captured. Selected
model, poser, normal/shiny texture and layer hashes match each exact phase JAR.
The camera, scale and standing-pose controls match before and after repair.

Visual review of all eight comparison sheets establishes:

- Ponyta's unintended narrow skull-top gap, displaced muzzle patches and rear
  horn separation are closed; the two repaired horn segments remain connected.
- Rapidash's forehead and muzzle top surfaces are continuous, with the approved
  shading and intentional cutouts retained.
- Both species retain their deliberate eyes, nostrils and jaw openings.
- Normal and shiny variants show the same coverage repair, retained after the
  explicit resource reload.
- Overhead and both rear-quarter views supplement the front, elevated oblique
  and two side views. The rear-right view exposes Rapidash's horn, which its mane
  partly occludes from the rear-left. Original close-up framing clips the horn
  tip, while the supplemental rear framing contains the complete horn.

This is actual Cobblemon world rendering through its native resolver and
PokemonRenderer, not a Blockbench preview or startup-only claim. Verification
uses the isolated exact-runtime fixture; it is not a full production-modpack
regression test. The byte-identity audit establishes preservation of unrelated
features. No production profile, world or user computer was changed.

The skull-only candidate is frozen. Breeding is a separate follow-up branch and
review artifact and is not included in this JAR. See
[the native review receipt](emo-skull-native-review.json).
