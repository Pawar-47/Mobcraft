# Mobcraft (TERRAVOX)

Native **Android** voxel sandbox (Kotlin + OpenGL ES 3.0, zero external dependencies) built to
feel like Minecraft while using entirely original branding, textures, sounds and names — no
Mojang assets. The original web validation prototype lives in [`web-prototype/`](web-prototype).

## Minecraft-style gameplay & feel (original assets)
- Voxel lighting: vertical sky light with depth falloff (dark caves) + radial lantern light,
  baked into mesher vertex colors; day/night cycle drives global brightness.
- Sky: sun and moon billboards, rotating star field, drifting cloud layer.
- Progressive block-crack overlay while mining (4 stages), wireframe target highlight.
- Item drop entities: blocks broken and mobs killed drop spinning/bobbing mini-cubes with
  magnet pickup ("pop" SFX); falling sand & gravel with support checks.
- Passive wildlife (stag, sheep, boar, cow, pig, chicken) that flee when hit and drop meat;
  hostile night mobs: Crag Stalkers and Minecraft-style Zombies with raised arms.
- Tools: pickaxes, axes, spades (shovels), swords across wood/stone/iron/aetherite tiers with
  mining speeds and durability; food items with hunger restore (berries, bread, raw meats...).
- Minecraft third-person camera: exact first-person pitch/yaw, 4.0-block arm with wall clip
  (front camera looks back at the player); sprint FOV kick; walk bob.
- Touch HUD: virtual thumbstick, drag-look, MINE (hold)/PLACE/JUMP/CRAFT/SNEAK/TALK, hotbar.
- Survival: health, hunger drain & regen, fall damage, red damage flash, death/respawn,
  27-slot inventory with slot swapping, crafting/smelting recipes, creative flight mode.
- Delta-only incremental persistence (block edits + player state) with checksum, auto-save.
- Procedural synthesized SFX (footsteps, mining, breaking, placing, crafting, pickup pop).

## Original world identity
12-biome multi-noise climate, warped continentalness/erosion/ridged-peaks splines, drainage
rivers, dual-frequency 3D caves, mineral registry (coal/copper/iron/gold/emerald/aetherite/
diamond), procedural villages (paths, well, cottages, smithy, irrigated farm), ancient ruins,
oak/pine/acacia/jungle trees, Aetherite as the signature original mineral.

## Build
Requires JDK 17. `./gradlew assembleDebug` (wrapper included) or `gradle assembleDebug`.
CI builds APK artifacts and runs the world-generation determinism tests on every push.
