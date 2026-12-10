# Mobcraft (TERRAVOX)

Native **Android** voxel sandbox (Kotlin + OpenGL ES 3.0, zero external dependencies) built to
feel like Minecraft while using entirely original branding, textures, sounds and names — no
Mojang assets. The original web validation prototype lives in [`web-prototype/`](web-prototype).

## Minecraft-style gameplay & feel (original assets)
- Voxel lighting: vertical sky light with depth falloff (dark caves) + radial lantern light,
  baked into mesher vertex colors; day/night cycle drives global brightness.
- Sky: the Java day/night cycle over a **20-minute** day (`SunCycle.DAY_SECONDS` = 1200 s): the
  clock starts at 06:00 with the sun on the east horizon, 12:00 puts it overhead, 18:00 sets it in the
  west and 00:00 puts the moon (the sun's exact opposite, running the eight Java phases) overhead, so
  the stars turn once per day with it. The sun is a bright white-hot core inside a soft halo, not a
  flat disc, and both celestial bodies are drawn on a stable celestial billboard so they never spin as
  they cross the zenith.
- Clouds: an organic field of blocky cells (two-octave value noise) with real gaps between banks,
  per-cell altitude and thickness so the layer has depth, and a slow 0.9 blocks/s eastward drift in
  one dynamic buffer. A wall shared with a neighbour that already covers it is not emitted twice, so
  merged banks read as one body instead of a doubled face along every seam.
- Sunlight: directional sun light with a warm colour near the horizon fading to white at noon, a
  hemisphere ambient term (sky above, bounced ground below) so canopy tops are lit and undersides stay
  dark, a soft-penumbra sun shadow map (smooth compare, not a hard step) and per-face normals on every
  terrain, tree and figure surface.
- Weather: a deterministic cycle of long clear stretches and rain, with the occasional thunderstorm
  (lightning flash + thunder). Rain streaks over temperate biomes, snow over the cold ones, and
  nothing falls in the deserts; overcast skies grey out the horizon and soften the sun.
- Shader packs (switchable at runtime, no restart): Vanilla, Enhanced, Lumen (warm BSL-inspired),
  Aurora (cool/vivid), Noir Ultra (filmic, vignette, dither, flowing water, strong bloom) and **Nova**
  (natural colour, unsharp-mask sharpening, split-toned shadows/highlights, and a real water surface:
  fresnel sky reflection, moving ripples and a sun glint, never a saturation filter).
- Customizable Split Controls: movement on the visible stick, the camera on the drag region, and a
  dedicated button for every gameplay action (attack, mine, place, interact, jump, sneak, sprint, fly
  down, inventory, equip lantern). Any button can be moved, resized, faded, reshaped, relabelled and
  bound to any action — a custom button labelled TORCH can fire Equip Lantern — because a button is
  only a binding, dispatched through one action dispatcher the way Java Edition key bindings work.
  Layouts are saved as profiles (save, switch, duplicate, reset one button or the whole layout,
  import/export) and buttons are placed as fractions of the screen, so one layout fits phones,
  tablets and any aspect ratio. Nothing is ever dispatched while a layout is being edited.
- Progressive block-crack overlay while mining (4 stages), wireframe target highlight.
- Item drop entities: blocks broken and mobs killed drop spinning/bobbing mini-cubes with
  magnet pickup ("pop" SFX); falling sand & gravel with support checks.
- Passive wildlife (stag, sheep, cow, pig, chicken, boar, hare, wolf) that flee when hit and drop
  meat — sheep now shear into white wool, the wolf hits harder and takes more to bring down;
  hostile night mobs: Crag Stalkers and Minecraft-style Zombies with raised arms.
- Tools: pickaxes, axes, spades (shovels), swords across timber/cobble/gilded/forged iron/prism
  diamond/aetherite tiers with mining speeds and durability; food with hunger restore (berries,
  bread, raw and seared meats...). Gold mines fastest but breaks soonest and cannot harvest iron.
- Palette: 68 blocks — granite, basalt slate, loam, meadow turf, dune sand, sandstone, snowpack,
  glacial ice, clay, gravel, water, birch/spruce/umbra/oak/cedar/savanna/rainforest timber and
  canopies, ten ore seams (coal, copper, iron, gold, emerald, prism diamond, aetherite, azurite,
  emberdust, quartz), milled planks, hewn cobble, cut stone brick, mossy stone brick, kiln brick,
  smooth stone, polished granite/andesite/diorite, mossy cobble, pressed azurite/emberdust/copper/
  iron/gold/prism-diamond/emerald/quartz/prismarine blocks, artisan bench, ore smelter, village
  light, ruin masonry, terracotta, woven shingles, settlement pavers, and all 16 dye hues as wool,
  concrete and stained glass (pigments come from the ore shards and mix like the reference).
- Minecraft third-person camera: exact first-person pitch/yaw, 4.0-block arm with wall clip
  (front camera looks back at the player); sprint FOV kick; walk bob.
- Block climbing: a one-block lip is stepped over with the body, while the camera glides up over
  ~0.2 s (`StepClimb`) and the legs take a stride impulse, so stairs flow instead of snapping.
- Touch controls follow Pocket Edition: visible virtual joystick (bottom-left), drag anywhere
  else to look, TAP the world to act (talk to a settler, attack, place/use) and HOLD it to mine —
  plus a dedicated hold-to-MINE button; round JUMP bottom-right (hold = jump, and ▲ = fly up in
  creative) with a SNEAK toggle and a dedicated ▼ descend button while flying; INV opens the
  inventory; camera view and graphics live in the pause settings.
- Survival: health, hunger drain & regen, fall damage, red damage flash, death/respawn,
  27-slot inventory with slot swapping, crafting/smelting recipes, creative flight mode, a woven
  bedroll that sleeps a survival night through to sunrise, and blasting charges: light the fuse and
  the blast drops every block that its falloff can break (bedrock never gives way) while the player
  takes distance falloff damage.
- Settings panel: render distance (2-16 chunks), device tier, and the five shader packs above,
  all of which switch at runtime without a restart.
- Per-biome water: the mesher bakes each biome's own water tint (deep sapphire oceans, murky green
  swamps, vivid lagoons) and the underwater fog/sky follow the tint of the water you dive into.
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
diamond/azurite/emberdust/quartz), procedural villages (paths, well, cottages, smithy, irrigated
farm), ancient ruins, mixed oak/birch/umbra woodland, cedar taiga, acacia steppe and rainforest
jungle trees, Aetherite as the signature original mineral.

## Content scale
118 blocks, 168 items, 130 recipes, 10 mineral families — all original names, colours and procedural
textures. The reference app ships roughly 310 blocks, 400 items and 439 recipes, so the palette is
still the main gap (`ContentRegistryTest` pins the current floor so it cannot silently shrink).

## Build
Requires JDK 17. `./gradlew assembleDebug` (wrapper included) or `gradle assembleDebug`.
CI builds APK artifacts and runs the world-generation determinism tests on every push.
