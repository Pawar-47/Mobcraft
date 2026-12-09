# Mobcraft (TERRAVOX)

Native **Android** port of the TERRAVOX procedural voxel sandbox (Kotlin + OpenGL ES 3.0, zero external
dependencies). The original web validation prototype lives in [`web-prototype/`](web-prototype).

## Feature parity with the prototype
- Deterministic seeded world generation: 12-biome multi-noise climate, warped continentalness /
  erosion / ridged peaks splines, carved drainage rivers, dual-frequency 3D caves.
- 16x16x16 sub-chunk streaming & face-culled mesher with per-vertex ambient occlusion on a
  background worker thread, 3 uploads-per-frame budget.
- Mineral registry (coal, copper, iron, gold, emerald, aetherite, diamond) as depth-bounded
  deterministic vein ellipsoids.
- Procedural villages (paths, well, cottages, smithy, irrigated farm), standalone ancient ruins,
  biome trees (oak / pine / acacia / jungle).
- Procedural 256x256 texture atlas, day/night cycle, weather-free atmospheric fog, underwater tint.
- Wildlife (stag, sheep, boar), hostile Crag Stalkers at night, settler NPCs with professions.
- Survival: health, hunger, fall damage, mining speeds & tool tiers, durability, 27-slot inventory,
  crafting/smelting recipes, creative flight mode, 1P/3P cameras, settler barter trading.
- Delta-only incremental persistence (block edits + player state) with checksum, auto-save.
- Procedural synthesized SFX (footsteps, mining, breaking, placing, crafting).
- Touch HUD: virtual thumbstick, look-drag, MINE/PLACE/JUMP/CRAFT/SNEAK/TALK buttons, hotbar.

## Build
Requires JDK 17. `./gradlew assembleDebug` (wrapper included) or `gradle assembleDebug`.
CI builds APK artifacts and runs the world-generation determinism tests on every push.
