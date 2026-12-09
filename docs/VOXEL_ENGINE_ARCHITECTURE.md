# TERRAVOX — Voxel Engine Architecture (Native Android Target)

## 1. Core Architectural Principle
TERRAVOX separates **deterministic world simulation**, **background chunk generation/meshing**, and **platform rendering** so that the exact same chunk math, registries, and delta-save formats used in the TypeScript/WebGL validation prototype port 1:1 to **Godot 4 + `godot_voxel` (C++ GDExtension)** or **Native C++ / Vulkan / OpenGL ES 3.0** on Android.

## 2. World Partitioning & Chunk Dimensions
* **Sub-Chunk (Render & Mesh Unit):** `16 × 16 × 16` voxels (`4,096` cells).
  * Fits cleanly inside L1/L2 CPU caches on ARM Cortex-A53/A55 cores.
  * Keeps single-block edit remeshing under `~0.5–1.5 ms` on a background thread.
  * Aligns with Luanti (`16³` MapBlock) and Minecraft sub-chunk benchmarks.
* **Terrain Column (Streaming & Biome Unit):** `16 × 128 × 16` (`8` stacked sub-chunks in prototype; `16 × 256 × 16` = `16` sub-chunks in native C++ build).
* **Generation Window:** Neighbor border padding (`1` voxel apron on all 6 faces) copied prior to meshing so chunk boundaries require zero cross-thread locks during mesh construction.

## 3. Meshing Pipeline
1. **Neighbor-Aware Face Culling:** Emits quads only when an adjacent voxel is air or translucent (water/foliage).
2. **Per-Vertex Ambient Occlusion (AO):** Evaluates the 3 corner neighbor voxels at each quad vertex (`side1`, `side2`, `corner`) to compute a 4-level AO factor (`0.45`, `0.65`, `0.85`, `1.0`) and flips quad diagonal triangulation to avoid anisotropy artifacts.
3. **Why Face Culling First on Mobile:** Avoids greedy-meshing T-junction cracks on medium-precision mobile GPUs (`mediump`) and simplifies UV atlas sampling. Optional Greedy Meshing can be layered per-opaque pass with vertex snapping.

## 4. Threading Model (Native Android & Prototype Mirror)
* **Main Thread:** Input, camera/physics tick (`dt` clamped to `<= 0.05s`), GPU draw submission, capped mesh buffer upload budget (`<= 3` sub-chunk uploads per frame).
* **Worker Pool (`N-1` cores on native; Web Worker in prototype):** Deterministic terrain/cave/ore generation + face-culled `BufferGeometry` extraction.
* **I/O Thread:** Async delta-chunk compression (`LZ4` / `Zstd` on native; `IndexedDB` delta map in prototype).

## 5. Native Android Port Mapping
| Subsystem | Current Validation Prototype | Native Android Target (Godot 4 C++ / Unity Burst) |
| :--- | :--- | :--- |
| Voxel Storage | `Uint8Array(4096)` per `16³` sub-chunk | Palette-compressed `uint16_t` `VoxelBuffer` |
| Worker Pool | Web Worker (`worldWorker.ts`) | `std::thread` / `godot_voxel` `VoxelThreadPool` |
| Renderer | Three.js WebGL2 (`MeshStandardMaterial` + Atlas) | Godot 4 Mobile Vulkan/GLES3 (`ShaderMaterial` + ASTC Atlas) |
| Persistence | IndexedDB Dirty-Chunk Deltas | SQLite / Region Files + LZ4 + Atomic WAL Swap |
| Controls | PointerLock + Virtual Touch HUD | Native Android MotionEvent Multi-Touch + Controller |
