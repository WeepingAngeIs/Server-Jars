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
UV nets use whole texels. Exact Cobblemon 1.8.4 (`xsVHrAsY`, SHA-256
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
hash and targets only the four cubes above. It uses the existing `box_uv.py`
conversion to give those meshes integer UV dimensions, with independent child
part scaling that preserves their inflated physical bounds, pivots and
rotations. It appends those transforms to standing, walking and airborne poses.

The candidate changes four ZIP entries:

- `assets/cobblemon/bedrock/pokemon/models/0077_ponyta/ponyta_emo.geo.json`
- `assets/cobblemon/bedrock/pokemon/models/0078_rapidash/rapidash_emo.geo.json`
- `assets/cobblemon/bedrock/pokemon/posers/ponyta_emo.json`
- `assets/cobblemon/bedrock/pokemon/posers/rapidash_emo.json`

All other 1,813 entries remain byte-identical. This includes all Java classes,
textures, animations, resolvers, abilities, stats, manifest/module metadata,
winged-horse riding assets and the Teams/OPAC integration. Existing Rapidash
horn child parts and transforms are unchanged. No texture pixels are repainted.

## Candidate

- Filename for review: `Unyielding-1.2.3-skull-review.jar`.
- Internal version remains 1.2.3.
- Size: 17,681,714 bytes.
- SHA-256: `0aedbca403f27b2f52a21001222a0410ed325a9010cdeac2d6ab040f5435dfa0`.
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
face rectangles match the supplied source. It compared all eight inflated
corners of each skull through the loader coordinate conversion, rotations,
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
matched front, side and oblique close-ups with the original and candidate JARs.
The candidate views must be repeated after an explicit resource reload. Actual
client images require visual review before marking skull coverage verified.
No merge, release, deployment or changes to user profiles are included.
