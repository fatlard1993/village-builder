package justfatlard.village_builder;

import com.google.common.collect.ImmutableSet;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.village_builder.block.BuildersTableBlock;
import justfatlard.village_builder.block.BuildersTableBlockEntity;
import justfatlard.village_builder.building.BuildingManager;
import justfatlard.village_builder.item.BuildersFlagItem;
import justfatlard.village_builder.building.StructureAnalyzer;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureRegistry;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_builder.integration.BuilderMailRegistration;
import justfatlard.village_builder.integration.BuilderQuestRegistration;
import justfatlard.village_builder.util.VillageDimensions;
import justfatlard.village_builder.village.GiftWorth;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageDataManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import justfatlard.village_builder.world.BuildersTableFeature;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.Set;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
public class Main implements ModInitializer {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");
   public static final String MOD_ID = "village-builder";
   public static final Identifier BUILDERS_TABLE_ID = Identifier.fromNamespaceAndPath("village-builder", "builders_table");
   public static final Identifier BUILDERS_FLAG_ID = Identifier.fromNamespaceAndPath("village-builder", "builders_flag");
   public static final Identifier BUILDER_ID = Identifier.fromNamespaceAndPath("village-builder", "builder");
   public static final ResourceKey<Block> BUILDERS_TABLE_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, BUILDERS_TABLE_ID);
   public static final ResourceKey<Item> BUILDERS_TABLE_ITEM_KEY = ResourceKey.create(Registries.ITEM, BUILDERS_TABLE_ID);
   public static final ResourceKey<Item> BUILDERS_FLAG_ITEM_KEY = ResourceKey.create(Registries.ITEM, BUILDERS_FLAG_ID);
   public static final ResourceKey<PoiType> BUILDERS_TABLE_POI_KEY = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, BUILDERS_TABLE_ID);
   public static final ResourceKey<VillagerProfession> BUILDER_KEY = ResourceKey.create(Registries.VILLAGER_PROFESSION, BUILDER_ID);
   public static final BuildersTableBlock BUILDERS_TABLE_BLOCK = new BuildersTableBlock();
   public static BlockEntityType<BuildersTableBlockEntity> BUILDERS_TABLE_BLOCK_ENTITY;
   public static final BlockItem BUILDERS_TABLE_ITEM = new BlockItem(
      BUILDERS_TABLE_BLOCK, new Item.Properties().setId(BUILDERS_TABLE_ITEM_KEY).useItemDescriptionPrefix()
   );
   public static final BuildersFlagItem BUILDERS_FLAG_ITEM = new BuildersFlagItem(
      new Item.Properties().setId(BUILDERS_FLAG_ITEM_KEY).stacksTo(1)
   );
   public static PoiType BUILDERS_TABLE_POI;
   public static VillagerProfession BUILDER;
   public static final BuildingManager BUILDING_MANAGER = new BuildingManager();
   public static final VillageDataManager VILLAGE_DATA_MANAGER = new VillageDataManager();
   /**
    * Villages in PvP Dimensions' arena overworld, apart from the real ones: kept in memory only,
    * since an arena's plot is deleted when the arena ends, and forgotten as their chunks unload.
    */
   private static final VillageDataManager ARENA_VILLAGES = new VillageDataManager();
   public static final StructureRegistry STRUCTURE_REGISTRY = new StructureRegistry();

   /**
    * The villages of this world. The arena overworld has its own, which never reach the save;
    * everywhere else has the overworld's, as it always did.
    */
   public static VillageDataManager villages(Level world) {
      return VillageDimensions.isArena(world) ? ARENA_VILLAGES : VILLAGE_DATA_MANAGER;
   }

   public void onInitialize() {
      justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/villagebuilder", "For operators: the nearest village's building plan and how far along it is");
      // Mirror the block and items into Pandorical's content registry: clients build
      // their copy from these declarations, and a block that is only in vanilla's
      // registries leaves them guessing at it.
      PandoricalApi.content().registerBlock(MOD_ID + ":builders_table", new BlockRegistration()
         .baseBlock("minecraft:oak_planks")
         .interactive()
         .model(MOD_ID + ":block/builders_table"));
      PandoricalApi.content().registerItem(MOD_ID + ":builders_table", new ItemRegistration()
         .model(MOD_ID + ":block/builders_table"));
      PandoricalApi.content().registerItem(MOD_ID + ":builders_flag", new ItemRegistration()
         .model(MOD_ID + ":item/builders_flag")
         .maxStackSize(1));
      PandoricalApi.content().registerModAssets(MOD_ID);

      Registry.register(BuiltInRegistries.BLOCK, BUILDERS_TABLE_ID, BUILDERS_TABLE_BLOCK);
      BUILDERS_TABLE_BLOCK_ENTITY = Registry.register(
         BuiltInRegistries.BLOCK_ENTITY_TYPE,
         BUILDERS_TABLE_ID,
         new BlockEntityType<>(BuildersTableBlockEntity::new, Set.of(BUILDERS_TABLE_BLOCK))
      );
      Registry.register(BuiltInRegistries.ITEM, BUILDERS_TABLE_ID, BUILDERS_TABLE_ITEM);
      Registry.register(BuiltInRegistries.ITEM, BUILDERS_FLAG_ID, BUILDERS_FLAG_ITEM);
      BUILDERS_TABLE_POI = PoiTypes.register(BUILDERS_TABLE_POI_KEY,
         Set.copyOf(BUILDERS_TABLE_BLOCK.getStateDefinition().getPossibleStates()), 1, 48).value();
      BUILDER = Registry.register(
         BuiltInRegistries.VILLAGER_PROFESSION,
         BUILDER_ID,
         new VillagerProfession(
            Component.translatable("entity.minecraft.villager.village-builder.builder"),
            entry -> entry.is(BUILDERS_TABLE_POI_KEY),
            entry -> entry.is(BUILDERS_TABLE_POI_KEY),
            ImmutableSet.of(),
            ImmutableSet.of(),
            SoundEvents.VILLAGER_WORK_MASON,
            BuilderTrades.buildTradeTable()
         )
      );
      BuilderTrades.register();

      // Register Pandorical screen handlers for the Builder's Table
      BuildersTableBlockEntity.registerPandoricalHandlers();

      PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
         if (state.is(BUILDERS_TABLE_BLOCK) && world instanceof ServerLevel level && player instanceof ServerPlayer breaker) {
            BuildersTableBlock.brokenBy(breaker, level, pos);
         }
      });

      ServerLevelEvents.LOAD.register((server, world) -> {
         if (world.dimension() == Level.OVERWORLD) {
            STRUCTURE_REGISTRY.clear();
            STRUCTURE_REGISTRY.registerBuildersWorkshops();
            STRUCTURE_REGISTRY.registerSeasonalStructures();
            StructureAnalyzer.discoverModStructures(world, STRUCTURE_REGISTRY);
            STRUCTURE_REGISTRY.runReloadCallbacks();
            STRUCTURE_REGISTRY.markInitialized();
            GiftWorth.rebuild(server, world);
            VILLAGE_DATA_MANAGER.initialize(world);
         } else if (VillageDimensions.isArena(world)) {
            ARENA_VILLAGES.initializeTransient();
         }
      });
      ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> GiftWorth.rebuild(server, server.overworld()));
      ServerLevelEvents.UNLOAD.register((server, world) -> {
         // Every world, not just arenas: the next world opened in this game has the same
         // dimension keys, and would otherwise skip its own villages as already searched.
         BuildersTableFeature.clearForWorld(world.dimension());
         if (world.dimension() == Level.OVERWORLD) {
            VILLAGE_DATA_MANAGER.reset();
            GiftWorth.clear();
            STRUCTURE_REGISTRY.clear();
            BuildersTableFeature.forgetPendingSearches();
         } else if (VillageDimensions.isArena(world)) {
            ARENA_VILLAGES.initializeTransient();
         }
      });
      // An arena holds its chunks loaded while it runs, so one unloading means the arena ended or
      // everyone left it, and its plot may be deleted next: the villages on it go with it.
      ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> {
         if (VillageDimensions.isArena(world)) ARENA_VILLAGES.forgetVillagesIn(chunk.getPos().pack());
      });

      // Spawn a bare workbench block near the village bell when a new chunk loads.
      // One block per bell, no workshop building; the block relocates after each construction.
      ServerChunkEvents.CHUNK_LOAD.register((world, chunk, isNew) ->
          BuildersTableFeature.trySpawnInVillage(world, chunk.getPos().getWorldPosition()));

      ServerTickEvents.END_LEVEL_TICK.register(world -> {
         if (world instanceof ServerLevel serverWorld && VillageDimensions.isVillageWorld(world)) {
            villages(serverWorld).tick(serverWorld);
            BuildersTableFeature.tick(serverWorld);
         }
      });
      // The table among vanilla's workstation tables, after the loom that ends their run; the flag
      // with the map and spyglass, the other things for planning ground.
      CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output ->
         output.insertAfter(Items.LOOM, BUILDERS_TABLE_ITEM));
      CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output ->
         output.insertAfter(Items.MAP, BUILDERS_FLAG_ITEM));
      if (FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) {
         BuilderQuestRegistration.register();
         LOGGER.info("Registered builder quests with village-quests");
      }

      if (FabricLoader.getInstance().isModLoaded("village-mail")) {
         BuilderMailRegistration.register();
         LOGGER.info("Registered mail structures and notifications with village-mail");
      }

      CommandRegistrationCallback.EVENT
         .register(
            (dispatcher, registryAccess, environment) -> dispatcher.register(
               Commands.literal("villagebuilder")
                  .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                  .then(
                     Commands.literal("status")
                        .executes(
                           context -> {
                              CommandSourceStack source = context.getSource();
                              ServerLevel world = source.getLevel();
                              BlockPos playerPos = BlockPos.containing(source.getPosition());
                              VillageData data = villages(world).getExistingVillageData(world, playerPos);
                              if (data == null) {
                                 source.sendSuccess(() -> Component.literal("No village found near your position."), false);
                                 return 0;
                              } else {
                                 StructurePlan plan = data.getCurrentPlan();
                                 String planName = plan != null ? plan.getDisplayName() : "none";
                                 float completion = data.getCompletionPercentage() * 100.0F;
                                 int builtCount = data.getBuiltStructures().size();
                                 source.sendSuccess(
                                    () -> Component.literal(
                                       String.format(
                                          "Village at %s\n  Plan: %s (%.0f%% complete)\n  Built structures: %d\n  Gathering index: %d\n  Gifts held: %s emeralds' worth",
                                          data.getVillageCenter().toShortString(),
                                          planName,
                                          completion,
                                          builtCount,
                                          data.getGatheringIndex(),
                                          GiftWorth.emeralds(data.getHeldWorth())
                                       )
                                    ),
                                    false
                                 );
                                 if (plan != null) {
                                    StringBuilder materials = new StringBuilder("  Materials:");

                                    for (StructureType.MaterialRequirement req : plan.getRequirements()) {
                                       int have = data.getSupply(req.item());
                                       materials.append(String.format("\n    %s: %d/%d", req.item().toString(), have, req.amount()));
                                    }

                                    source.sendSuccess(() -> Component.literal(materials.toString()), false);
                                 }

                                 return 1;
                              }
                           }
                        )
                  )
                  .then(Commands.literal("list").executes(context -> {
                     CommandSourceStack source = context.getSource();
                     int count = villages(source.getLevel()).getVillageCount();
                     source.sendSuccess(() -> Component.literal("Tracked villages: " + count), false);
                     return count;
                  }))
                  .then(Commands.literal("reassign").executes(context -> {
                     CommandSourceStack source = context.getSource();
                     ServerLevel world = source.getLevel();
                     BlockPos playerPos = BlockPos.containing(source.getPosition());
                     VillageData data = villages(world).getExistingVillageData(world, playerPos);
                     if (data == null) {
                        source.sendSuccess(() -> Component.literal("No village found near your position."), false);
                        return 0;
                     } else {
                        data.clearCurrentPlan();
                        data.clearAnalyzer();
                        villages(world).markPersistentDirty();
                        source.sendSuccess(() -> Component.literal("Plan cleared. The village is given a new one in a moment."), false);
                        return 1;
                     }
                  }))
                  .then(Commands.literal("testplan").executes(context -> {
                     // Proves the procedural path end-to-end without any other mod installed:
                     // ground-snap, terrain prep, insertion-order placement, chest loot, path
                     // connection - through the exact code a registered provider would use.
                     CommandSourceStack source = context.getSource();
                     ServerLevel world = source.getLevel();
                     BlockPos playerPos = BlockPos.containing(source.getPosition());
                     justfatlard.village_builder.api.BuildPlanProvider provider =
                        (w, origin, random, biomeKey, facing) -> {
                           java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState> blocks =
                              new java.util.LinkedHashMap<>();
                           for (int x = 0; x < 7; x++) {
                              for (int z = 0; z < 7; z++) {
                                 boolean shell = x == 0 || x == 6 || z == 0 || z == 6;
                                 blocks.put(new BlockPos(x, 0, z),
                                    net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
                                 for (int y = 1; y <= 3; y++) {
                                    blocks.put(new BlockPos(x, y, z), shell
                                       ? net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState()
                                       : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                                 }
                              }
                           }
                           // Doorway punched after the wall, proving last-write-wins order.
                           blocks.put(new BlockPos(3, 1, 0),
                              net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                           blocks.put(new BlockPos(3, 2, 0),
                              net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                           return new justfatlard.village_builder.api.BuildPlan(
                              new net.minecraft.core.Vec3i(7, 4, 7), blocks,
                              java.util.List.of(new justfatlard.village_builder.api.BuildPlan.Chest(
                                 new BlockPos(3, 1, 5), net.minecraft.core.Direction.NORTH,
                                 Identifier.parse("minecraft:chests/village/village_plains_house"))));
                        };
                     boolean ok = BUILDING_MANAGER.placeBuildPlan(
                        world, playerPos, provider,
                        justfatlard.village_builder.api.VillageBuilderAPI.BIOME_PLAINS, 7, playerPos);
                     source.sendSuccess(() -> Component.literal(
                        ok ? "Test plan placed." : "Test plan placement failed; the server log says why."), false);
                     return ok ? 1 : 0;
                  }))
            )
         );
      LOGGER.info("Loaded Village Builder mod");
   }
}
