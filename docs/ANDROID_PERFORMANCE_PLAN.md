# TERRAVOX — Android Performance, Persistence, Roadmap & Testing Plan

## 1. Android TBDR GPU & Memory Budget Plan
* **Low-End Tier (2–3 GB RAM, Mali-G52 / Adreno 610):** Target **30 FPS**, render radius `4` chunks (`9×9` columns), shadows off, pixel ratio `1.0`, heap `< 350 MB`.
* **Mid-Range Tier (4–6 GB RAM, Adreno 619 / Mali-G68):** Target **60 FPS**, render radius `6` chunks (`13×13` columns), nearby PCF shadows, pixel ratio `<= 1.5`.
* **Flagship Tier (8+ GB RAM, Adreno 7xx):** Target **60+ FPS**, render radius `8–12` chunks, full shadows + atmospheric fog, pixel ratio `<= 2.0`.
* **Bandwidth Discipline:** Single `256×256` procedural texture atlas (`ASTC 4x4` / `ETC2` on native; `SRGBColorSpace` nearest-filtered with `maxAnisotropy` in WebGL), zero `backdrop-filter` overlays over active 3D canvas, object-pooled geometry/entity buffers.

## 2. Incremental Persistence & Recovery Spec
* **Delta-Only Storage:** Base procedural terrain is **never** persisted. Only `(worldSeed, generatorVersion)`, player state (position, inventory, durability, health, hunger, timeOfDay), and a **Dirty Chunk Delta Map** (`cx,cy,cz -> [localIdx, blockId]`) are serialized.
* **Native Format Target:** `32×32` region buckets compressed with **LZ4** (fast decompression) or **Zstd**, guarded by CRC32 checksum and atomic `.tmp` -> `.bak` -> `.region` swap to survive OS background kills.

## 3. Phased Development Roadmap
* **Phase 1 (Complete):** Research, competitor audit, engine comparison, native Android architecture.
* **Phase 2 (Active Prototype):** `16³` chunk streaming, worker meshing, deterministic seed, collision physics, break/place, delta persistence.
* **Phase 3 (Active Prototype):** 10 multi-noise biomes, drainage rivers, 3D caves, Mineral Registry, procedural trees & ruins.
* **Phase 4 (Prototype Wildlife + Full Native):** Composite passive/neutral/hostile creatures with spatial AI rings, day/night, weather.
* **Phase 5:** Terrain-fit procedural villages, NPC professions, schedules & trading.
* **Phase 6:** Full survival progression, workstations, containers, equipment.
* **Phase 7–10:** Original audio/VFX polish, physical Adreno/Mali soak profiling, closed playtest, Play Store `.aab` release.

## 4. Required Automated Verification
1. **Seed Determinism:** Generating the same chunk across independent runs yields bit-identical voxel arrays.
2. **Chunk Boundary Consistency:** Adjacent chunks evaluate identical global coordinates at shared borders; no river or cave seam breaks.
3. **Mineral Rules:** Ores spawn exclusively within configured `y` bounds and never overwrite air/water.
4. **Delta Persistence:** Applying block edits, unloading/reloading chunks, and rehydrating from delta storage preserves 100% of player changes.
