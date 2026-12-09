# Mobcraft (TERRAVOX)

Native **Android** voxel sandbox (Kotlin + OpenGL ES 3.0, zero external dependencies) built to
feel like Minecraft while using entirely original branding, textures, sounds and names — no
Mojang assets. The original web validation prototype lives in [`web-prototype/`](web-prototype).

## Minecraft-style gameplay & feel (original assets)
- Voxel lighting: vertical sky light with depth falloff (dark caves) + radial lantern light,
  baked into mesher vertex colors; day/night cycle drives global brightness.
- Sky: sun and moon billboards, rotating star field, and a Vanilla-style cloud layer:
  clustered square cells with real thickness that dim at night, drifting slowly (0.9 blocks/s)
  in one direction, drawn in a single dynamic buffer.
- Shader packs (switchable at runtime, no restart): Vanilla, Enhanced, Lumen (warm BSL-inspired)
  and Aurora (cool/vivid). Each grades the whole image (exposure, contrast, saturation, warmth),
  tints the sky, adjusts water clarity, cloud brightness and night darkness.
- Progressive block-crack overlay while mining (4 stages), wireframe target highlight.
- Item drop entities: blocks broken and mobs killed drop spinning/bobbing mini-cubes with
  magnet pickup ("pop" SFX); falling sand & gravel with support checks.
- Passive wildlife (stag, sheep, boar, cow, pig, chicken) that flee when hit and drop meat;
  hostile night mobs: Crag Stalkers and Minecraft-style Zombies with raised arms.
- Tools: pickaxes, axes, spades (shovels), swords across wood/stone/iron/aetherite tiers with
  mining speeds and durability; food items with hunger restore (berries, bread, raw meats...).
- Minecraft third-person camera: exact first-person pitch/yaw, 4.0-block arm with wall clip
  (front camera looks back at the player); sprint FOV kick; walk bob.
- Touch controls follow Pocket Edition: visible virtual joystick (bottom-left), drag anywhere
  else to look, TAP the world to act (talk to a settler, attack, place/use) and HOLD it to mine —
  plus a dedicated hold-to-MINE button; round JUMP bottom-right (hold = jump, and ▲ = fly up in
  creative) with a SNEAK toggle and a dedicated ▼ descend button while flying; INV opens the
  inventory; camera view and graphics live in the pause settings.
- Survival: health, hunger drain & regen, fall damage, red damage flash, death/respawn,
  27-slot inventory with slot swapping, crafting/smelting recipes, creative flight mode.
- Settings panel: render distance (3-8 chunks), device tier, and an Enhanced shader preset
  (ambient warmth, sky tone, clearer water) that switches at runtime without a restart.
- Delta-only incremental persistence (block edits + player state) with checksum, auto-save.
- Procedural synthesized SFX (footsteps, mining, breaking, placing, crafting, pickup pop).

## Rendering invariants (do not break these)
- **Atlas orientation:** tiles are addressed logically (row 0 = top) but the prototype's UVs
  were written for a THREE.js texture uploaded with `flipY`. `GLUtils.texImage2D` uploads Android
  bitmaps unflipped, so the atlas canvas is painted **vertically mirrored** (row order and pixels
  inside each tile). `AtlasMapping` is the single source of truth for tile -> bitmap row -> UV;
  `AtlasMappingTest` asserts that every sampled tile is really painted and carries its hue.
- **Fog:** chunk vertices are column-local, so fog distance must come from the projected vertex
  (`clip.w`), never from `distance(aPos, worldCamPos)`.
- **Blending:** translucent passes (sky billboards, cracks, water) must enable `GL_BLEND`
  themselves; the opaque pass leaves it disabled.

## Original world identity
12-biome multi-noise climate, warped continentalness/erosion/ridged-peaks splines, drainage
rivers, dual-frequency 3D caves, mineral registry (coal/copper/iron/gold/emerald/aetherite/
diamond), procedural villages (paths, well, cottages, smithy, irrigated farm), ancient ruins,
oak/pine/acacia/jungle trees, Aetherite as the signature original mineral.

## Build
Requires JDK 17. `./gradlew assembleDebug` (wrapper included) or `gradle assembleDebug`.
CI builds APK artifacts and runs the world-generation determinism tests on every push.
