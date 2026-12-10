# Teardown: "Craft World Block Building 3D" (Patane Global)

Reference app: `com.good.boy.education.craft.best.building.sun` — a Play Store block-builder in the
same genre as Mobcraft. Everything below is information gathered from its public listing pages (Play
Store description, the APKPure and APKCombo mirrors, and the two sibling apps by the same publisher)
and from its store screenshots. **Nothing here is copied**: no assets, names, code or data files are
taken from it. It is used only to find out what players expect, what this app gets wrong, and where
Mobcraft can do better with its own original content.

## How it is positioned

| Signal | Value |
| --- | --- |
| Installs | 10M+ |
| Rating | 4.4 with ~153K reviews |
| Price | Free, **contains ads** (no paid tier on the listing) |
| Size | 220-273 MB (XAPK, `arm64-v8a`, Android 7.0+) |
| Modes | Single player, **offline**, creative sandbox, "life/town building simulation" |
| Store tags | Simulation, Sandbox, Single player, Stylized, Pixelated, Imaginative, Offline |
| Positioning | "No story, no missions, no linear progression": freeform building only |

Sibling titles from the same publisher say the same thing with a longer feature list: creative +
survival modes, exploration with forests/deserts/caves/oceans, mining and crafting, "unlimited blocks",
custom skins and a "robo" theme, and **advertised multiplayer** (which user feedback says does not
work). The store copy therefore sells breadth (mobs, dimensions, multiplayer) while the actual
experience is a relaxed builder.

## What the screenshots show

The five store images are all clean renders of finished builds — no HUD, no menus — which is itself a
lesson: the marketing sells the *build*, not the interface.

1. **Fantasy castle island** — a crag-style castle on a terraced hill, with farmland stepping down the
   slope in horizontal rows, a wooden path/stair spine, spruce canopy clusters, and a moored galleon in
   the water. Sells: terraced terrain, water, ships, crowns of trees, layered stone.
2. **Modern villa** — white concrete/quartz slab architecture, dark stone-brick columns, a glazed
   garage door, a glass-walled pool with visible water surface, planters with ivy, olive trees, hanging
   lanterns, wooden furniture made from stairs/slabs/trapdoors, interior detail visible from outside.
3. **Castle on a cliff** — grey castle with towers and parapets, a wooden bridge, layered cliff strata
   (browns/reds/greys in bands), forested slopes, haze in the distance, floating rock silhouettes.
4. **Village square** — symmetric row houses with stone-brick trimmed plank roofs, gravel paths, a
   central fountain with a blue beacon crystal, flower beds (allium, tulip, poppy), wheat fields, ivy
   walls, fence with lantern posts, banners.
5. **Large-scale terraced settlement** — same language: stone retaining walls, planted terraces, water.

Recurring visual vocabulary worth matching in Mobcraft: **stairs and slabs everywhere** (roofs,
mouldings, furniture), **glass panes as windows and glass blocks as aquarium walls**, **vines/ivy on
walls**, **hanging lanterns**, **gravel and cobble paths**, **terraced retaining walls with mixed
stone bands**, **wheat/flower beds**, **wooden furniture built from the block set itself**, and a
**light but warm atmospheric haze** over long distances.

## What the reviews say (the real gap list)

Sorted by how often it appears across the three listings, with the actionable meaning for us.

| Complaint | Frequency | What it tells us |
| --- | --- | --- |
| Ads interrupt play ("an ad every 40 seconds", "ads kept playing while my character just froze and I died") | Very high — top review on two of the three listings | Monetisation that pauses the simulator breaks the game. Mobcraft ships no ads, but must never pause the world while a menu opens: keep the simulation alive and only stop *input*. |
| Controls are too small / awkward ("make the control a little bit bigger", "the down flying button doesn't work", "controls need double tapping") | High | Buttons must be big, hit-test generously, and every action must actually be wired. Mobcraft: default button sizes raised, per-button touch gap, and every bind routed through one dispatcher. |
| Black/purple textures on some items and mobs; "asking for a Yellowtail Parrotfish gives a White Kob" | Medium | Missing texture/entity fallbacks and mislabelled species are the most visible quality failure in the genre. Mobcraft: every registered block/item must have an atlas tile (already pinned by `ContentRegistryTest`), and every wildlife species must have its own body + coat (`CreatureSpeciesTest`). |
| "Add more dimensions, biomes, recipes, mobs, blocks, items" (nether, end, ancient city, ice/sulphur caves, witch, zombie villager, warden, milk) | Medium | Content breadth is what keeps players: dimensions and cave variants are the most requested next step. |
| Advertised multiplayer that does not work | Medium | Never advertise what is not wired. Mobcraft is single-player and says so. |
| "Not many updates" | Low | A visible, steady content cadence matters as much as any single feature. |

Also visible in the review text: the audience asks for features in *Minecraft* terms (nether, end,
mace, spear, nautilus, ancient city). Mobcraft must answer the same *needs* with its own names — a
second dimension, deep cave biomes, more weapons in the existing tier ladder — not with borrowed words.

## Where Mobcraft already wins or loses against this reference

Already ahead of it, keep it that way:

- No ads, no network permission, offline by design.
- A real Java-style day/night cycle with a 20-minute day, moon phases, moving stars and volumetric
  cloud banks (screenshots here show only a flat blue sky).
- Directional sunlight with a soft shadow map and hemisphere ambient — the reference's interior light
  is baked, not simulated.
- Survival systems with depth: hunger/health, fall damage, mining hardness, tool tiers, blasting charges,
  bedroll sleep, settler trade.
- A customizable Split Controls layout with action bindings, big hit regions and saved profiles — the
  single loudest complaint in the reviews is exactly the thing we just built.

Behind it (the honest gap):

- **Content scale.** Its build screenshots lean on hundreds of decorative blocks: concrete, quartz,
  dark basalt columns, glass panes, vines, hanging lanterns, bells, banners, trapdoors, candles,
  furniture-friendly slabs/stairs in many stone families. Mobcraft ships 118 blocks / 168 items.
- **Decoration-specific blocks**: we have no vines/ivy, no wall-mounted lantern, no door variants, no
  slabs or stairs at all (only full blocks), no glass panes vs glass blocks distinction.
- **World types.** The sibling listing offers "flat, old and infinity" worlds; Mobcraft has one
  generator. A flat world and a "superflat for building" preset is a cheap, high-value addition.
- **Second dimension / deep caves.** Our cave systems are 3D-noise caves in one world; there is no
  underground biome layer and no second dimension.

## Concrete backlog derived from this teardown

Ordered by value per unit of work, with the files each touches.

1. **Slabs and stairs as real block shapes** (`engine/Registries.kt`, `engine/Mesher.kt`).
   Half-height and stepped collision/mesh. Everything in the screenshots above is built from them:
   roofs, trims, tables, chairs, retaining walls. Biggest visual upgrade available to us.
2. **Vines/ivy block** (`Registries.kt`, `Atlas.kt`, mesher cross-quad support). One block that makes
   any wall look inhabited; cheapest "build like the screenshots" win after slabs/stairs.
3. **World presets** (`engine/WorldGen.kt`, `GameActivity.kt` new-world dialog): flat (for building),
   default, and "endless" (no islands, pure continent). The review of the sibling lists exactly these.
4. **Wall-mounted lantern + candle + bell** (`Registries.kt`, `Atlas.kt`): light sources that are not
   full blocks; these are what make interiors read as lit in the store renders.
5. **Glass pane vs glass block** (`Registries.kt`, mesher): window walls without a full block's weight.
6. **A deep cave biome layer** (`WorldGen.kt`): crystal hollows vs ember depths, so caves are not one
   texture everywhere.
7. **More wildlife with distinct silhouettes** (`game/Entities.kt`, `game/Figures.kt`): the reference's
   own reviews complain that named animals look wrong; a species must always match its name and coat.
8. **Bigger default control sizes** (`controls/ControlLayout.kt`): done in this pass, review-driven.

## Rules for using this teardown

- Never copy its art, names, code, data files or layouts; every item above is re-implemented from the
  idea, in Mobcraft's own palette and naming.
- Do not add ads, ad SDKs or network calls to chase its monetisation; the reviews show what that costs.
- Do not advertise multiplayer, dimensions or features the build does not actually run.
