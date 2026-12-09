# TERRAVOX — Decision Log, Risk Register & Changelog

## Decision Log
| ID | Decision | Rationale |
| :--- | :--- | :--- |
| **DEC-001** | Adopt `16 × 16 × 16` cubic sub-chunks | Balances ARM L1/L2 cache fit, fast single-edit remeshing, and frustum culling granularity (aligned with Luanti/Minecraft). |
| **DEC-002** | Neighbor-aware Face Culling + Vertex AO over Greedy Meshing for initial mobile pass | Eliminates T-junction cracks on lower-precision mobile GPUs and simplifies atlas UVs; faster CPU meshing per edit. |
| **DEC-003** | Target Godot 4 + `godot_voxel` (C++) for final native Android `.aab`, validated via Three.js + Web Workers prototype | Zero royalties (MIT), low memory footprint, immediate cross-platform verification of world-gen math and touch UX in current workspace. |
| **DEC-004** | Delta-only incremental chunk persistence | Prevents multi-megabyte save bloat and guarantees unmodified terrain updates cleanly across generator improvements while preserving all player builds. |

## Risk Register
* **RSK-001 (Toolchain Gap):** Current container is Node/Vite web rather than Android NDK/Godot. *Mitigation:* Keep all world-gen, chunk, registry, and delta serialization modules pure TypeScript with zero browser globals for clean C++/C# porting.
* **RSK-002 (Mobile Frame Drops on Chunk Upload):** Uploading many chunk meshes in one frame stalls GPU driver. *Mitigation:* Cap uploads to 3 chunks/frame, prioritize nearest chunks in camera forward cone.
* **RSK-003 (IP Overlap):** Avoid copying Minecraft names, textures, sounds, or UI layouts. *Mitigation:* Original branding (`TERRAVOX`), original mineral (`Aetherite`), procedural canvas textures & Web Audio SFX.

## Changelog
* **v0.1.0-phase1:** Completed repository audit, competitor analysis, engine evaluation, and architecture specs.
* **v0.2.0-proto:** Implemented Phase 2+3 deterministic `16³` voxel engine, 10-biome multi-noise generator, 3D caves, mineral veins, ruins, wildlife, crafting, and IndexedDB delta persistence.
* **v0.3.0-native:** Full 1:1 Kotlin + OpenGL ES 3.0 Android port (no Godot; DEC-003 superseded by native-first decision). All prototype systems ported; Gradle/AGP CI with world-gen determinism tests.
* **v0.4.0-minecraft-parity:** Minecraft-style game feel without copying any Mojang assets: vertical sky light + radial lantern voxel lighting (dark caves), sun/moon/stars/clouds sky, progressive block-crack mining overlay, item drop entities with magnet pickup, falling sand/gravel, passive wildlife meat drops (cow/pig/chicken added), zombies alongside Crag Stalkers, shovels, and Minecraft third-person camera (exact 1P rotation, 4.0-block clipped arm).
