# Village Builder - Development Guide

## Project Structure

```
village-builder/
├── src/main/
│   ├── java/justfatlard/village_builder/
│   │   ├── Main.java                     # Mod initializer: registration, events (single entrypoint; UI is Pandorical-driven, no client entrypoint)
│   │   ├── BuilderTrades.java            # Builder profession trade definitions
│   │   ├── api/
│   │   │   ├── BuildPlan.java            # Code-computed structure (relative blocks + chests)
│   │   │   ├── BuildPlanProvider.java    # Generates a BuildPlan at build time (procedural structures)
│   │   │   └── VillageBuilderAPI.java    # Public API for mod integration
│   │   ├── block/
│   │   │   ├── BuildersTableBlock.java   # Workstation block
│   │   │   └── BuildersTableBlockEntity.java
│   │   ├── building/
│   │   │   ├── BuildingManager.java      # Structure placement (templates + fallbacks)
│   │   │   ├── Groundwork.java           # What ground can be built on, and levelling a plot
│   │   │   ├── MaterialMapping.java      # Block → base material simplification
│   │   │   ├── StructureAnalyzer.java    # NBT template analysis + vanilla pool scanning
│   │   │   ├── StructureEntry.java       # Runtime structure definition record
│   │   │   ├── StructurePlan.java        # Plan instance for a village
│   │   │   ├── StructureRegistry.java    # Queryable registry (by need + biome)
│   │   │   └── StructureType.java        # Hardcoded fallback structure definitions
│   │   ├── integration/
│   │   │   ├── BuilderFetchQuest.java         # Fetch-materials quest type (village-quests)
│   │   │   ├── BuilderMailRegistration.java   # Mail notifications for village-mail
│   │   │   ├── BuilderQuestRegistration.java  # Registers quest types for village-quests
│   │   │   ├── Glue.java                      # What Kragle holds, which no building, fill, path or table may touch
│   │   │   ├── KragleGlue.java                # The half of Glue compiled against Kragle
│   │   │   ├── RushSuppliesQuest.java         # Time-sensitive delivery quest type (village-quests)
│   │   │   ├── SurveyBuildSiteQuest.java      # Build-site survey quest type (village-quests)
│   │   │   ├── VillageMailIntegration.java    # Soft dep via reflection (village-mail)
│   │   │   ├── VillageQuestsChests.java       # Claims procedurally placed chests as village property (village-quests)
│   │   │   └── VillageQuestsIntegration.java  # Soft dep via reflection (village-quests)
│   │   ├── item/
│   │   │   └── BuildersFlagItem.java     # Stakes a preferred build site
│   │   ├── mixin/
│   │   │   └── VillagerEntityMixin.java  # Hooks trade completion for material/plan tracking
│   │   ├── screen/
│   │   │   └── BuildersTableData.java    # Server→client Pandorical screen data (Builder's Table UI is built via Pandorical's screens() API, not a custom client screen)
│   │   ├── util/
│   │   │   ├── BuildersTableFinder.java  # POI-based table lookup
│   │   │   └── VillageDimensions.java    # Which worlds villages run in (overworld, PvP Dimensions arena)
│   │   ├── village/
│   │   │   ├── ConstructionOrchestrator.java # Coordinates dawn construction across villages
│   │   │   ├── SiteSearch.java           # Finds a building's plot, or says what is in the way
│   │   │   ├── VillageData.java          # Per-village state (plan + inventory)
│   │   │   ├── VillageDataManager.java   # Village lifecycle and construction
│   │   │   ├── VillageDataState.java     # PersistentState wrapper
│   │   │   └── VillageNeedsAnalyzer.java # Scans village to prioritize needs
│   │   └── world/
│   │       └── BuildersTableFeature.java # Auto-spawns tables in villages
│   └── resources/
│       ├── fabric.mod.json
│       ├── assets/village-builder/       # Client resources (textures, lang, models)
│       └── data/village-builder/         # Server data (recipes, loot tables)
└── build.gradle
```

## Prerequisites

- **JDK 25** or later
- Gradle wrapper is included; no separate Gradle install needed

## Structure Type Hierarchy

Three types represent structure metadata at different levels:

- **`StructureType`**: Enum with three entries: `BUILDERS_WORKSHOP`, `CHRISTMAS_TREE`, `PUMPKIN_FARM`. The safety net fallback. Contains blueprint dimensions, material requirements, and display names. Used by `BuildingManager` for hardcoded building placement.
- **`StructureEntry`**: The canonical runtime representation. A record that wraps any structure source (discovered from vanilla NBT, mod-registered via API, or converted from a `StructureType` fallback). Carries: ID, display name, need category, material requirements, biome preferences, clearance size, source tag, and optionally a limit group with a per-village maximum and a `BuildPlanProvider` for procedural structures.
- **`StructurePlan`**: What gets assigned to a village. Wraps either a `StructureEntry` or a `StructureType` and provides a unified interface for the village data system. The plan is what appears in the GUI, drives material requirements, and triggers construction.

**Flow:** `StructureAnalyzer` produces `StructureEntry` records → `StructureRegistry` stores them → `VillageNeedsAnalyzer` queries the registry and wraps results as `StructurePlan` → `VillageData` holds the active plan → `VillageDataManager` resolves back to entry/type for construction.

## Structure Discovery

The registry is populated at server startup from three sources: structures **discovered** from vanilla village NBT templates, structures **registered by other mods** via `VillageBuilderAPI`, and the hardcoded `StructureType` **fallbacks** (used only when no discovered or registered structure matches a need+biome query).

On world load:
1. `Main` clears and repopulates the registry
2. `registerBuildersWorkshops()` adds per-biome Builder's Workshop entries, and `registerSeasonalStructures()` adds the seasonal entries
3. `StructureAnalyzer.discoverModStructures()` reads each biome's `minecraft:village/<biome>/houses` template pool from the registry (`villageTemplates`) and takes every single-template element's location
4. For each template path, the analyzer loads the NBT, counts blocks via `MaterialMapping` (stone variants → cobblestone, etc.), rounds to clean stacks, classifies need (beds → housing, crops → food, workstations → profession), and registers the entry
5. Discovered entries override fallbacks with matching IDs
6. `runReloadCallbacks()` re-registers any mod-registered structures

Biome keys are simplified categories (`plains`, `taiga`, `desert`, `savanna`, `snowy`); discovered structures are tagged with their source biome, fallbacks match everywhere. `village-builder.accesswidener` widens `StructureTemplate.palettes` for the block analysis and `StructureTemplate.entityInfoList` for the entity check.

## Seasonal Structures

Two structures and one prank key off the real-world date, the structures gated at the registry query level:

- **Pumpkin Patch** (October): 9x9 irrigated farm with pumpkins, a decorative pile, and a scarecrow armor stand. Satisfies FOOD need. Generated by `create_pumpkin_farm.py`.
- **Village Christmas Tree** (November/December): 11x13 decorated spruce with glowstone ornaments, gold block star, and four loot chests (End City, Bastion, Buried Treasure, Ancient City). Satisfies PROSPERITY need. Generated by `create_christmas_tree.py`.
- **April Fools** (April 1): 25% chance any building is placed upside down. Structures with entities are excluded from the flip.

Seasonal structures are always registered in the registry (so saved plans survive month transitions), but only appear in query results during their active months. See `StructureRegistry.registerSeasonalStructures()` and `seasonalMonths`.

## Key Components

### 1. Builder Villager Profession
**Location**: `Main.java`: search for `BUILDER = Registry.register`

- Uses Builder's Table as workstation (POI)
- 5 trade levels: material purchases by tier (stone, logs, planks, decorative, metals/tools), structure plans from level 2, a Builder's Flag at level 5
- Offers are built at runtime by `BuilderTrades.buildDynamicOffers()`, which `VillagerEntityMixin.onUpdateTrades()` swaps in for the (empty) data-driven trade sets; the count asked per emerald halves when the current plan has under 25% of that material and doubles above 75%

### 2. Builder's Table Block
**Location**: `block/BuildersTableBlock.java`

- Custom workstation block with block entity
- Opens shared village inventory GUI (27 slots) with plan info panel on the right
- Crafted from Crafting Table + Smithing Table + Stonecutter + Furnace (2x2)
- Spawns naturally in villages via `BuildersTableFeature`

### 3. Village Needs Analysis
**Location**: `village/VillageNeedsAnalyzer.java`

Scans village area to determine what to build next:
- Counts beds, villagers, food, farmland, iron golems, profession diversity
- Returns prioritized need: HOUSING > FOOD > PROFESSION > DEFENSE > UTILITY > PROSPERITY
- Metrics cached for 1200 ticks (60 seconds)
- Before any need, `greatWork`: a village with 15 villagers across town, 2 Builders and 5 recorded buildings is given the costliest entry of the limit group `GREAT_WORK` (`village-castles:castle`) that it has the Builders and a site for. One that was refused a site is put off until another building is recorded, so a village cannot be stuck asking for it

### 4. Construction System
**Location**: `village/VillageDataManager.java` + `village/ConstructionOrchestrator.java` + `building/BuildingManager.java`

- Each village has a shared inventory and a current plan (StructurePlan backed by StructureEntry or StructureType fallback)
- Materials tracked directly in inventory, no hidden counters
- Completion percentage is weighted equally per material type (100% cobblestone + 0% iron = 50% complete)
- When all materials are gathered and a Builder is present, construction triggers at dawn
- BuildingManager tries .nbt templates first, falls back to hardcoded blueprint for Builder's Workshop
- A template's site is a square of `StructureEntry.clearanceIn(level)`: the registered clearance, raised to the template's longer side when the template loads, so a mod that passes too small a clearance still gets its whole building's ground checked, levelled and recorded. Procedural entries and hand-coded blueprints keep the clearance they were given
- A template faces one of four ways at random, and is shifted after turning so that every facing covers exactly `[pos, pos+width) x [pos, pos+depth)` of the turned footprint, the ground that was levelled (`TemplateFootprint` and `TemplateClearance` test both)
- `SiteSearch` looks at every plot within 48 blocks of the table, so finding none means there is none. A plot's columns may differ by 2 in height (3 for sides of 12 or more), and `Groundwork.level` cuts and fills them to the middle one before the template is placed. `VillageNeedsAnalyzer` asks the same search before it offers a plan
- 5 biome-specific Builder's Workshop templates ship with the mod; all other structures come from vanilla discovery or mod registration

#### Autonomous Gathering
Builders gather materials on their own each dawn:
- Each dawn, builders focus on **one material type** (round-robin through still-needed materials)
- Amount gathered = `GATHER_RATES[item] × builderCount`, capped to what's still needed
- Gathering only happens when the village has a plan, a Builder is present, and the chunk is loaded
- Progress tracked via `gatheringIndex` on VillageData (persisted in NBT)
- Materials that complete drop out of the rotation, giving remaining materials more frequent turns

| Material | Per Builder/Dawn | | Material | Per Builder/Dawn |
|----------|------------------|-|----------|------------------|
| Stone/Cobblestone/Dirt | 12 | | Iron Ingot/Leather | 2 |
| Sandstone | 10 | | Gold Ingot | 1 |
| Terracotta | 8 | | Diamond | 1 |
| Logs (all types) / Wool | 6 | | Tools/Bells/Anvils | 1 |
| Coal | 5 | | Planks (any wood) | 12 |
| Glass | 4 | | Torches | 8 |

**Rough timelines (Small House, no player help):** ~25 MC days with 1 builder, ~10 days with 3 builders.

#### Plan Assignment
Plans are set via three paths:
1. **Auto-assignment on village creation**: `VillageDataManager.getVillageData()` assigns a plan from `VillageNeedsAnalyzer` when a new village is first created
2. **Plan trades**: `VillagerEntityMixin.onTradeComplete()` sets the plan when a player buys a plan paper from a Builder
3. **Auto-assignment after construction**: `ConstructionOrchestrator.buildAtDawn()` assigns a new plan after each completed build

#### Key Constants
| Constant | Value | Purpose |
|----------|-------|---------|
| `VILLAGE_RADIUS` | 64 blocks | Search radius for tables, villagers, player notifications |
| `FUZZY_MATCH_RADIUS` | 16 blocks | Max distance a table can move and still keep its village data |
| `BUILD_COOLDOWN_TICKS` | 2400 (2 min) | Prevents multiple builds in the same dawn window |
| `CLEANUP_INTERVAL` | 6000 (5 min) | How often orphaned village entries are cleaned up |
| `SCAN_RADIUS` | 32 blocks | VillageNeedsAnalyzer block scan radius (smaller than VILLAGE_RADIUS to limit iteration cost) |
| `CACHE_DURATION_TICKS` | 1200 (60 sec) | VillageNeedsAnalyzer metrics cache lifetime |

### Path Connection

`VillageGround` finds the streets round a village and the cheapest walk from a new building's door to one, or to the Builder's Table where there is no street. The path is laid in the street's own block, over soil and sand only.

`VillageGround.pathIn` is what stands in for dirt path: Snow Path's block in a village whose table is in a snowy biome, where that mod is loaded. Both the paths laid and any dirt path in a building's template go by it. `SnowyVillagesUseSnowPath` needs Snow Path's jar: `-Ptest.level=full -Ptest.addMods=<folder of jars>`.

### 5. API for Integration
**Location**: `api/VillageBuilderAPI.java`

Public methods:
- `processDonatedMaterials(ServerLevel, BlockPos, List<ItemStack>)`: gives items to the village at a place, which keeps all of them; `DonationResult.rejected()` is only filled where there is no village
- `villages(ServerLevel)` / `villageAt(ServerLevel, BlockPos)`: every village's id and where its table stands, loaded or not; the id of the one at a place. The id stays the same when the table moves
- `donate(ServerLevel, UUID, List<ItemStack>)`: the same gift, to a village by id, loaded or not; false if it is gone
- `describeGift(ServerLevel, UUID, ItemStack)`: what a gift would become, to show before it is given
- `standingFor(ItemStack)`: the standing a gift is good for, which is also what taking it out of the table costs
- `isBuildingMaterial(Item)`: check if item is in the material pool
- `isNeededForConstruction(ServerLevel, BlockPos, Item)`: check if item is needed for current plan
- `getConstructionStatus(ServerLevel, BlockPos)`: get current construction status text (null if no plan)
- `registerStructure(...)` / `registerStructurePersistent(...)` / `registerTemplatePersistent(...)`: register structures into the build pool; persistent variants survive world reloads via reload callbacks. A `registerStructurePersistent` overload takes a limit group and a per-village maximum
- `registerProceduralPersistent(...)`: register a structure whose blocks a `BuildPlanProvider` computes at build time (returns a `BuildPlan`), with limit group and per-village maximum. An overload also takes a `SiteFinder`, for a structure that needs particular ground (minedew-fishing's pier, at the water's edge): a village is offered it only while the finder can name a site, and at dawn the plan goes exactly where the finder says, with no ground levelled under it, since levelling a shore would fill it in. The plan brings its own footing and its `size` covers every block it places
- `registerLimitGroupSeeder(String, LimitGroupSeeder)`: count structures of a limit group already in a village (placed by worldgen or by hand) when its data is first created
- `onConstructionComplete(ConstructionListener)` / `onPlanChanged(PlanChangedListener)`: event hooks

**What becomes of a gift** (`VillageDataManager.receiveGift`, `village/GiftWorth.java`): an item some building the village could be given asks for goes in the 27 slots. Everything else, and what does not fit, is kept as worth on `VillageData`, and `getSupply` counts it toward whatever the plan is short of; it is spent when the building is paid for. It never turns into items, because players can take items out of the table and a gift would then be a way to trade junk for iron.

`GiftWorth` prices in emeralds, 2,160,000 parts to one. Materials the Builder buys are worth what `BuilderTrades.baseRate` pays; other raw items what vanilla villagers pay, with a few nobody buys (ender pearls, obsidian, bells, netherite scrap) priced by hand; crafted items the cheapest way to make them, so crafting never raises a gift's worth; anything else by rarity (common 1/32 of an emerald, uncommon 1, rare 4, epic 16). Wear takes a share off and each enchantment level adds half an emerald. Prices are settled when the overworld loads and again on `/reload`.

**Standing** (`GiftWorth.standing`, `BuildersTableBlockEntity.account`): an item has one standing value, earned when it is given and charged when it is taken, so taking and giving back never comes out ahead, between any number of players or villages. Three things hold that up:
- Nothing made is worth more than what went into it, smelting included. Otherwise a log taken for 2 came back as four planks at 2 each.
- Taking is charged in full and rounded up; gifts are rounded down, and village-mail caps each at 50. A worn tool costs what it would new.
- Stores leave the village only through the table's screen or by a player breaking its last table, and both are charged. Stock with no room in the stores becomes held worth instead of falling on the ground.

Raw things earn 1, logs and cobblestone 2, iron and gold ingots 5, diamonds and emeralds 10, plus 5 for each enchantment level. The screen charges as things leave the slots and gives it back as they return, item by item. What the village or another player moves meanwhile is not charged to whoever has the table open (`recount`). There is no floor: standing goes below zero, as it does for any other offence. The screen says the cost in words, because village-quests never shows standing as a number.

Not covered: selling stock back to the Builder for emeralds and giving those, and handing it in for a quest.

### 6. Village Data Persistence
**Location**: `village/VillageDataState.java` + `village/VillageDataManager.java`

- Village data is saved to the world via Minecraft's `PersistentState` system
- One canonical map: `BlockPos` (the table position) → `VillageData`. No separate runtime cache. PersistentState serializes this map directly.
- On world load, orphaned entries (table destroyed while chunk was loaded) are cleaned up
- On world unload, all state is reset to prevent stale references across sessions

**Fuzzy matching**: If a Builder's Table is broken and replaced within 16 blocks (`FUZZY_MATCH_RADIUS`), the existing village data migrates to the new position instead of creating a new village. The needs analyzer cache is invalidated on migration.

**NBT format**: Village data is serialized with `nbtVersion` (int, currently 5), `id`, `heldWorth`, `centerX/Y/Z`, `currentPlan` (structure ID string), `Inventory` (ItemStack list), `gatheringIndex`, `BuiltStructures`, `LimitGroupCounts`, and optionally `flagX/Y/Z` (preferred build site). Older versions load with defaults for missing fields. Add migration logic in `VillageData.fromNbtInternal` when incrementing `CURRENT_NBT_VERSION`.

| nbtVersion | Changes |
|------------|---------|
| 0 | baseline |
| 1 | (initial versioning) |
| 2 | added `planPatronUuid`, `planPatronName` |
| 3 | added `flagX/Y/Z` (preferred build site) |
| 4 | added `LimitGroupCounts` (per-village limit group tallies) |
| 5 | added `id` (made up on load for an older village) and `heldWorth` (gifts not kept as items) |

**Table destruction**: When a player breaks a village's last Builder's Table, its inventory drops as items and they pay for it as if they had taken it by hand; the held worth of gifts goes with the village at the next orphan check. A table lost any other way (an explosion, a command) drops nothing: the village keeps its stores, and its entry, until a table stands within 16 blocks again.

## Building & Testing

### Build the mod:
```bash
./gradlew clean build
```

Output: `build/libs/village-builder-<mod_version>.jar`

### Run client for testing:
```bash
./gradlew runClient
```

### Run server for testing:
```bash
./gradlew runServer
```

### Structure Generators

Python scripts in the project root generate `.nbt` structure templates:

- `create_textures.py`: Villager profession and item textures
- `create_workshops.py`: 5 biome-specific Builder's Workshop templates
- `create_christmas_tree.py`: Christmas tree with loot chests
- `create_pumpkin_farm.py`: Pumpkin patch with scarecrow entity

To regenerate after modifying:
```
python3 create_workshops.py
python3 create_christmas_tree.py
python3 create_pumpkin_farm.py
```

Output goes to `src/main/resources/data/village-builder/structure/`. The generated `.nbt` files are committed to the repo; the scripts are dev tools, not build dependencies.

## Quick-Start Testing

Useful commands for rapid testing in a singleplayer creative world:

```bash
# Give yourself a Builder's Table
/give @s village-builder:builders_table

# Give yourself a Builder's Flag (stake a preferred build site by right-clicking ground)
/give @s village-builder:builders_flag

# Summon a max-level Builder villager
/summon minecraft:villager ~ ~ ~ {VillagerData:{profession:"village-builder:builder",level:5,type:"minecraft:plains"}}

# Fast-forward to dawn (triggers construction + gathering)
/time set 23000

# Fill inventory quickly: give yourself stacks of common materials
/give @s cobblestone 64
/give @s oak_log 64
/give @s iron_ingot 16
```

#### Seasonal Content Testing

Seasonal structures are gated by system date. To test outside their active months, temporarily modify the month check in `StructureRegistry.isAvailableThisSeason()` or use the `/villagebuilder reassign` command after adjusting the system clock.

## Testing Checklist

- [ ] Place Builder's Table block
- [ ] Right-click to open GUI, see shared village inventory
- [ ] Spawn builder villager near table
- [ ] Verify villager claims Builder's Table as workstation
- [ ] Test material purchase trades (give materials → get emeralds)
- [ ] Test plan trades (give emeralds → get plan paper)
- [ ] Verify materials added to village inventory via trades
- [ ] Deposit materials directly into Builder's Table GUI
- [ ] Wait for dawn construction when all materials gathered
- [ ] Verify structure spawns and announcement broadcasts
- [ ] Test with multiple players

## Compatibility

Targets the Minecraft, Fabric Loader, Fabric API, and Java versions declared in this mod's `gradle.properties` and `fabric.mod.json`: check there for the exact currently-supported versions.

## Builder-Count Gating

Large structures are gated by the number of Builder villagers in the village:
- Structures requiring >500 total materials need **3 builders**
- Structures requiring >200 total materials need **2 builders**
- All other structures need **1 builder**

When the village's top need has structures but they all require more builders than available, the needs analyzer redirects to building a Builder's Workshop. This naturally grows the village's builder workforce before attempting larger projects.

## Advancements

The mod includes 4 player-facing advancements (advancement chain, on the shared village tab):
- **Breaking Ground**: Place a Builder's Table
- **It Takes a Village**: Be within 64 blocks when a village completes a construction
- **Growing Community**: Be within 64 blocks when a village completes its 5th (or later) construction
- **Master Patron**: Be within 64 blocks when a village completes its 10th (or later) construction

## Server Commands

All commands require operator (permission level 2 / GAMEMASTERS):
- `/villagebuilder status`: Show nearby village info: current plan, completion percentage, built structure count, gathering index, and per-material progress
- `/villagebuilder list`: Show the total number of tracked villages across the server
- `/villagebuilder reassign`: Clear the current plan for the nearest village and force a new plan assignment on the next tick (based on fresh needs analysis)
- `/villagebuilder testplan`: Place a 7x4x7 test building (with a loot chest) at your position through the procedural `BuildPlanProvider` path, to check that path without any other mod installed

## Known Limitations & Open Questions

- **Hardcoded vanilla template paths**: `StructureAnalyzer.getVanillaVillagePools()` lists ~140 template paths manually. If Mojang adds/renames structures, the list goes stale silently. Dynamic pool registry scanning would fix this. If discovery finds zero structures, an ERROR-level log is emitted.
- **Modded biomes**: Unmapped biomes fall through to "plains". Badlands map to "desert". Bamboo/jungle map to "plains" (not "savanna"). All other unlisted biomes (Terralith, BYG, etc.) default to "plains": no crash, just no biome-specific structure preference.
- **Defense structures**: Defense classification (walls, towers) relies on block composition heuristics. Iron bars and cobblestone walls trigger it, but novel defense blocks from mods won't.
- **Material caching**: Discovered material requirements are recomputed every server start from NBT templates. Caching to disk would speed startup for large modpacks.
- **Chunk-loading dependency**: Villages only grow when their chunks are loaded. Autonomous gathering and construction require a player nearby. This is inherent to vanilla's chunk system.
- **Overworld only**: Village Builder only operates in the Overworld dimension. Builder's Tables placed in other dimensions will not function. The one exception is PvP Dimensions' arena overworld (`pvp-dimensions-justfatlard:overworld`, recognised by id in `util/VillageDimensions`, no dependency): its villages are kept by a separate `VillageDataManager` (`Main.villages(world)`) in memory only, never saved, sending no village-mail and borrowing no village-quests name, and forgotten as their chunk unloads, since an arena's plot is deleted after it ends. The mod's demo for that arena is `src/main/resources/pvp-dimensions/demo.json`.

## Optional Mod Integration

- **village-quests**: Full integration via `BuilderQuestRegistration`: three quest types registered under the `"builder"` profession via `QuestRegistry.registerProfessionQuest`:
  - **BuilderFetchQuest** (FETCH, +12 rep): builder asks player to gather materials needed for the current construction plan; on completion, items go directly into the village stockpile.
  - **SurveyBuildSiteQuest** (VILLAGE_DEVELOPMENT, +10 rep): builder asks player to visit a candidate build location; on completion, player receives a Builder's Flag to stake the site.
  - **RushSuppliesQuest** (TIME_SENSITIVE, +20 rep): urgent material delivery when village is ≥60% complete; 5-minute deadline, higher reward. Offered at reputation ≥25 when nearly ready to build.
  - Quest selection is weighted by material shortage (most-needed item prioritized). Survey quests surface when all materials are gathered (reputation ≥25). Village-quests must be installed for any of this to activate; `village-builder` compileOnly-depends on its JAR (`../village-quests/build/libs/village-quests-<mod_version>.jar`, the version read from `../village-quests/gradle.properties`), and the build fails if that JAR has not been built.
  - Village names from village-quests appear in build announcements. Taking items out of the Builder's Table costs what they would earn as a gift (see [Standing](#5-api-for-integration)). Chests placed by procedural structures are claimed as village property (`VillageQuestsChests`). Loads conditionally when `village-quests-justfatlard` is present.
- **village-mail**: Full integration via `VillageMailIntegration` + `BuilderMailRegistration`. village-mail registers its own post office and public mailbox templates through `registerTemplatePersistent`. Sends mail notifications to mailbox owners within 96 blocks when construction completes (first build, then every 3rd), milestone reflections at 5/10/15/20 builds, and personal notes to plan patrons (25% chance); village-wide letters go out at most once per 24000 ticks per village, and with village-quests installed an online recipient needs reputation 25+. Plan assignments intentionally do NOT trigger mail; the village doesn't chase you down with a shopping list. Uses reflection into `MailApi`: no hard dependency. Donations posted at a public mailbox arrive through `VillageBuilderAPI.donate`, for villages near or far.

## Installation

Install server-side alongside its declared dependencies (see `fabric.mod.json`); connecting Java games need only Pandorical, without which they cannot join. Version targets live in `gradle.properties` (Minecraft, loader, Fabric API) and `fabric.mod.json` (Java).

## Building from Source

Village Builder builds against Pandorical's live source, not a published artifact: `settings.gradle` includes `../pandorical`. Check both out side by side or the build fails before it starts.

```bash
./gradlew build
```

The compiled JAR will be in `build/libs/`.

## API

Other mods can integrate with Village Builder via `VillageBuilderAPI`. See [INTEGRATION_EXAMPLE.md](INTEGRATION_EXAMPLE.md) for full details.

```java
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.api.VillageBuilderAPI.DonationResult;

// Give a village anything: what it cannot build with is kept as its worth in materials
DonationResult result = VillageBuilderAPI.processDonatedMaterials(
    world, donationPos, donatedItems
);

// Register a custom structure for villages to build
VillageBuilderAPI.registerStructurePersistent(
    Identifier.fromNamespaceAndPath("mymod", "fortified_house"), "Fortified House",
    VillageNeedsAnalyzer.VillageNeed.HOUSING,
    List.of(new StructureType.MaterialRequirement(Items.COBBLESTONE, 200)),
    Set.of("plains", "taiga"), 7
);
```
