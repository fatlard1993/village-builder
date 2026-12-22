# Village Builder API Integration Guide

## For Mod Developers

The Village Builder mod provides an API for other mods to interact with village construction.

### Available API Methods

```java
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.api.VillageBuilderAPI.DonationResult;

// Give items to the village at a place. It keeps all of them
DonationResult result = VillageBuilderAPI.processDonatedMaterials(
    world, donationPos, donatedItems
);
// result.accepted()     = everything the village kept
// result.rejected()     = everything, if there is no village there; otherwise empty
// result.overflowLost() = always 0, here for mods built when a full store lost items

// The same to a village anywhere, loaded or not, by the id villageAt or villages gives
UUID village = VillageBuilderAPI.villageAt(world, villagePos);
Map<UUID, BlockPos> everyVillage = VillageBuilderAPI.villages(world); // id -> its table
boolean given = VillageBuilderAPI.donate(world, village, donatedItems); // false if it is gone

// What a gift would become, to show before it is given: "about 8 Oak Log"
Component becomes = VillageBuilderAPI.describeGift(world, village, stack);

// Check if an item is a valid building material
boolean valid = VillageBuilderAPI.isBuildingMaterial(Items.COBBLESTONE); // true
boolean invalid = VillageBuilderAPI.isBuildingMaterial(Items.DIAMOND_SWORD); // false

// Check if an item is currently needed for the village's active construction plan
boolean needed = VillageBuilderAPI.isNeededForConstruction(world, villagePos, Items.OAK_LOG);

// Get current construction status text (or null if no active plan)
Component status = VillageBuilderAPI.getConstructionStatus(world, villagePos);
```

### Village-Mail Integration Example

```java
public class VillageMailIntegration {
    public static void deliverMaterials(ServerLevel world, BlockPos mailboxPos, List<ItemStack> items) {
        if (!FabricLoader.getInstance().isModLoaded("village-builder")) {
            return;
        }

        DonationResult result = VillageBuilderAPI.processDonatedMaterials(
            world, mailboxPos, items
        );

        if (!result.rejected().isEmpty()) {
            // No village there: the items are still yours to deal with
        }
    }
}
```

### Structure Registration

Other mods can register structures into the village building pool.

**Important:** The structure registry is rebuilt on every world load. Use `registerStructurePersistent` (recommended) to ensure your structure survives reloads. Call it from your mod's `onInitialize`:

```java
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.building.StructureType.MaterialRequirement;
import justfatlard.village_builder.village.VillageNeedsAnalyzer.VillageNeed;

// In your ModInitializer.onInitialize():
VillageBuilderAPI.registerStructurePersistent(
    Identifier.of("mymod", "fortified_house"),
    "Fortified House",
    VillageNeed.HOUSING,
    List.of(
        new MaterialRequirement(Items.COBBLESTONE, 200),
        new MaterialRequirement(Items.IRON_INGOT, 16),
        new MaterialRequirement(Items.OAK_LOG, 80)
    ),
    Set.of("plains", "taiga"),  // empty set = all biomes
    7  // clearance size in blocks
);
```

#### Limiting how many a village builds

By default a village may build a registered structure as often as its needs call for it. Village
Builder never treats a need as *satisfied* by a particular building (DEFENSE, for instance, is
measured in iron golems per villager), so a village that keeps wanting defence keeps accepting
whatever defensive structures are on offer.

Pass a **limit group** and a per-village maximum to cap that. Entries sharing a group count against
one another, so a mod offering the same building in several sizes can cap the whole family at one
per village rather than one of each:

```java
for (String size : List.of("small", "medium", "large")) {
    VillageBuilderAPI.registerStructurePersistent(
        Identifier.of("mymod", "castle_" + size),
        "Castle (" + size + ")",
        Set.of(VillageNeed.DEFENSE),
        requirementsFor(size),
        Set.of("plains"),
        clearanceFor(size),
        "mymod:castle",  // limit group: all three sizes count as one thing
        1                // at most one per village
    );
}
```

The count is per village, keyed by group, and persists with the village's saved data. It is not
decremented when a structure is destroyed, so a village that loses its keep does not immediately
start another. A `maxPerVillage` of zero or less means unlimited, which is what the overloads
without these two arguments give you.

#### Counting what was already there

The tally above counts what Village Builder itself completed. A structure that was already standing
when the village was first surveyed, placed by worldgen or by hand, is invisible to it, so a village
could hold one of yours and still be offered another.

Register a **seeder** to close that. It is asked once, when the village's data is created and before
its first plan is chosen, and its answer is folded into the tally:

```java
VillageBuilderAPI.registerLimitGroupSeeder("mymod:castle", (world, villageCenter) -> {
    // However your mod recognises its own work. Walking the village's structure pieces is
    // usually exact; a block scan is a guess.
    return countMyCastlesNear(world, villageCenter);
});
```

It runs on the server thread during village discovery, so keep it cheap: a structure lookup or a
short block scan, not a world sweep. A seeder that throws is logged and skipped rather than
aborting discovery. Seeding only applies when the group has no tally yet, so it cannot inflate an
established village's count.

Alternatively, use `registerStructure` for one-time registration (e.g., after world load events), but the registration will be lost on the next world reload unless you re-register.

### NBT Template Registration

If your mod ships `.nbt` structure files, use `registerTemplatePersistent` to register them with a display name. The template ID must match a file at `data/{namespace}/structures/{path}.nbt` in your mod's jar. Village Builder will place the template directly when construction triggers.

```java
// Register an NBT template structure
// File: data/mymod/structures/castle_house.nbt
VillageBuilderAPI.registerTemplatePersistent(
    Identifier.of("mymod", "castle_house"),
    "Castle House",
    VillageNeed.HOUSING,
    List.of(
        new MaterialRequirement(Items.STONE, 200),
        new MaterialRequirement(Items.OAK_LOG, 80),
        new MaterialRequirement(Items.IRON_INGOT, 16)
    ),
    Set.of("plains", "taiga"),  // empty set = all biomes
    9  // clearance size in blocks
);
```

**Multi-need structures:** A structure can satisfy multiple needs. Use `Set.of(VillageNeed.HOUSING, VillageNeed.FOOD)` for a farmhouse with beds that satisfies both housing and food needs. The single-need convenience methods wrap the value in a `Set.of()` for you.

The display name you provide is what players see in the Builder's Table GUI and trade offers. Choose something a villager would say: "Castle House", not "mymod_castle_house_v2".

Registered structures compete on equal footing with vanilla structures. The village will choose them based on need and biome match.

### Event Hooks

React to village lifecycle events without mixins:

```java
// Called when a structure is built
VillageBuilderAPI.onConstructionComplete((world, villageCenter, structureName, buildPos) -> {
    // Send a celebration message, spawn particles, update your mod's state, etc.
    LOGGER.info("Village at {} built: {}", villageCenter, structureName);
});

// Called when a village's construction plan changes
VillageBuilderAPI.onPlanChanged((world, villageCenter, newPlanName) -> {
    // Update displays, notify players, adjust pricing, etc.
    LOGGER.info("Village at {} now planning: {}", villageCenter, newPlanName);
});
```

Register these in your `onInitialize`. **Important:** Listeners are cleared on world unload to prevent stale references. If your mod needs listeners to survive across world reloads, re-register them on each world load event (e.g., via `ServerWorldEvents.LOAD`).

### Biome Constants

Use these constants instead of magic strings for biome preferences:

```java
VillageBuilderAPI.BIOME_PLAINS   // "plains"
VillageBuilderAPI.BIOME_TAIGA    // "taiga"
VillageBuilderAPI.BIOME_DESERT   // "desert"
VillageBuilderAPI.BIOME_SAVANNA  // "savanna"
VillageBuilderAPI.BIOME_SNOWY    // "snowy"

// Example: register a structure for plains and taiga
VillageBuilderAPI.registerStructurePersistent(
    Identifier.of("mymod", "lodge"),
    "Hunting Lodge",
    VillageNeed.PROFESSION,
    requirements,
    Set.of(VillageBuilderAPI.BIOME_PLAINS, VillageBuilderAPI.BIOME_TAIGA),
    8
);
```

### Building Materials

What `isBuildingMaterial` accepts is drawn from two sources: `BuilderTrades.MATERIAL_POOL_SET` and `MaterialMapping.getAllMaterialItems()`. This includes:
- Stone types: Cobblestone, Stone, Stone Bricks, Sand, Sandstone, Bricks, Terracotta
- Wood types: All log and plank variants (Oak, Spruce, Birch, Dark Oak, Jungle, Acacia, Mangrove, Cherry, Bamboo, Crimson, Warped)
- Glass, Dirt, Grass Block, Clay Ball
- Metals: Iron Ingot, Gold Ingot
- Wool variants, Coal, Charcoal
- Tools: Iron/Diamond Pickaxe, Iron/Diamond Axe, Iron Shovel, Wooden Hoe
- Gems: Diamond
- Special: Anvil, Bell, Book

**Note:** If `processDonatedMaterials` is called and no Builder's Table exists nearby, all items are returned in `result.rejected()`, and nothing has been taken.

**Note:** `processDonatedMaterials` sends a notification message to players within 64 blocks when materials are accepted. If your mod also sends notifications, consider suppressing your own to avoid double messages.

**Note:** The village inventory has 27 slots. During trade interactions, overflow materials are dropped as item entities near the table. Through `processDonatedMaterials` and `donate`, what does not fit is kept as its worth in materials instead, along with anything the village cannot build with, and goes toward whatever its buildings are short of.

**Note:** All API methods access shared mutable state and should only be called from the server thread.

### Optional Dependency

Add to your `fabric.mod.json`:

```json
{
  "suggests": {
    "village-builder": "*"
  }
}
```

This makes village-builder an optional integration: your mod works without it, but adds features when both are installed.
