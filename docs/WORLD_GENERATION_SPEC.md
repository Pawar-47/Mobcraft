# TERRAVOX — World Generation, Biome & Mineral Specification

## 1. Deterministic Seed Streams
All world layers derive from `(worldSeed, generatorVersion)` via a 64-bit mixing hash (`splitmix64` / `imul` avalanche) generating independent PRNG and Simplex noise seeds per layer:
1. `continentalness` — Ocean basins, coastlines, inland plains, high plateaus.
2. `erosion` — Smoothness vs. jagged mountain relief.
3. `peaks` (ridged multifractal) — Mountain crests and deep drainage valleys.
4. `temperature` — Latitudinal + noise-warped thermal bands.
5. `humidity` — Moisture gradient coupled with coastal proximity.
6. `drainage` — River channels carved strictly along continuous valley basins (`|riverField| < width` where elevation is near sea/valley floor) so rivers never terminate abruptly at chunk boundaries.
7. `caves` — Dual-frequency 3D Simplex noise (`spaghetti` tunnels + `cheese` caverns).
8. `ores` — Depth-stratified deterministic 3D vein ellipsoids.
9. `vegetation` & `structures` — Strictly downstream; modifying foliage or ruins never alters terrain, rivers, caves, or mineral deposits.

## 2. Biome Matrix (10 Initial Biomes)
| Biome | Temp | Humidity | Continentalness | Surface / Subsurface | Signature Flora & Fauna |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Ocean** | Any | Any | `< -0.18` | Sand / Gravel floor, Water (`y <= 32`) | Sea-floor gravel/clay |
| **Coastal Beach** | `> -0.35` | Any | `-0.18 .. -0.05` | Dry Sand / Sandstone | Driftwood / open shore |
| **Lush Plains** | `-0.1 .. 0.45` | `-0.15 .. 0.35` | `> -0.05` | Meadow Turf / Dirt | Sparse Oak, Deer & Sheep |
| **Whispering Forest** | `-0.15 .. 0.4` | `> 0.35` | `> -0.05` | Meadow Turf / Rich Soil | Dense Oak groves, Deer |
| **Alpine Taiga** | `-0.55 .. -0.1` | `> 0.0` | `> 0.0` | Mossy Turf / Podzol | Tall Pine conifers, Sheep |
| **Snowy Tundra** | `< -0.55` | Any | `> -0.05` | Snowpack / Glacial Ice | Sparse frosted Pine |
| **Sunbaked Desert** | `> 0.45` | `< -0.15` | `> -0.05` | Dry Sand / Sandstone | Cacti/Desert scrub, Ruins |
| **Golden Savanna** | `> 0.4` | `-0.15 .. 0.3` | `> -0.05` | Warm Turf / Dirt | Flat-top Acacia, Deer |
| **Misty Swamp** | `0.0 .. 0.55` | `> 0.55` | `-0.05 .. 0.2` | Dark Turf / Clay / Shallow Water | Willow/Oak, Clay deposits |
| **Jagged Peaks** | Any | Any | `> 0.35` (low erosion) | Stone / Snow cap (`y > 74`) | Exposed veins, Mountain passes |

## 3. Mineral Registry Rules
| Mineral | Block ID | Depth Range (`y`) | Vein Size | Biome / Host Rule | Required Tool Tier |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Coal** | `COAL_ORE` | `4 .. 88` | 6–14 | All Stone | Tier 0 (Wood+) |
| **Copper** | `COPPER_ORE` | `8 .. 68` | 5–10 | All Stone (enriched in Mountains) | Tier 1 (Stone+) |
| **Iron** | `IRON_ORE` | `0 .. 54` | 4–9 | All Stone | Tier 1 (Stone+) |
| **Gold** | `GOLD_ORE` | `-12 .. 28` | 3–6 | Deep Stone / Mountains | Tier 2 (Iron+) |
| **Aetherite** | `AETHERITE_ORE` | `-16 .. 22` | 3–6 | Original luminescent conductive crystal | Tier 2 (Iron+) |
| **Diamond** | `DIAMOND_ORE` | `-16 .. 12` | 2–4 | Deep Slate & Cavern walls | Tier 2 (Iron+) |
