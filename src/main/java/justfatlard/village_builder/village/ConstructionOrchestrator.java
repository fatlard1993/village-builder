package justfatlard.village_builder.village;

import justfatlard.village_builder.util.Land;
import justfatlard.village_builder.util.BuildersTableFinder;
import java.util.ArrayList;
import org.jspecify.annotations.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.OptionalInt;
import justfatlard.village_builder.BuilderTrades;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_builder.building.VillageGround;
import justfatlard.village_builder.integration.Glue;
import justfatlard.village_builder.integration.BuilderMailRegistration;
import justfatlard.village_builder.integration.VillageQuestsIntegration;
import justfatlard.village_builder.util.VillageDimensions;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class ConstructionOrchestrator {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");
   /**
    * A building finished: three hammer knocks on wood and stone, composed on a Pandorical client
    * (assets/village-builder/composed/built.json). A bell rung where no bell hangs says one is there.
    */
   private static final SoundEvent BUILT = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Main.MOD_ID, "built"));

   private static final int BUILD_COOLDOWN_TICKS = 2400;
   private static final int ADMIRE_DURATION_TICKS = 900;
   private static final int ADMIRE_NAV_INTERVAL = 30;
   private static final int BUILDER_CACHE_TICKS = 100;
   private static final int BUILDER_CACHE_JITTER = 40;

   /** Of any wood: a log makes four, so this is fewer trees than a dawn of logs. */
   private static final int PLANKS_GATHERED = 12;
   private static final Map<Item, Integer> GATHER_RATES = Map.ofEntries(
      Map.entry(Items.COBBLESTONE, 12),
      Map.entry(Items.STONE, 12),
      Map.entry(Items.DIRT, 12),
      Map.entry(Items.SANDSTONE, 10),
      Map.entry(Items.TERRACOTTA, 8),
      Map.entry(Items.WOOL.pick(DyeColor.WHITE), 6),
      Map.entry(Items.OAK_LOG, 6),
      Map.entry(Items.SPRUCE_LOG, 6),
      Map.entry(Items.BIRCH_LOG, 6),
      Map.entry(Items.DARK_OAK_LOG, 6),
      Map.entry(Items.JUNGLE_LOG, 6),
      Map.entry(Items.ACACIA_LOG, 6),
      Map.entry(Items.MANGROVE_LOG, 6),
      Map.entry(Items.CHERRY_LOG, 6),
      Map.entry(Items.BAMBOO_BLOCK, 6),
      Map.entry(Items.CRIMSON_STEM, 6),
      Map.entry(Items.WARPED_STEM, 6),
      Map.entry(Items.COAL, 5),
      Map.entry(Items.TORCH, 8),
      Map.entry(Items.GLASS, 4),
      Map.entry(Items.IRON_INGOT, 2),
      Map.entry(Items.LEATHER, 2),
      Map.entry(Items.GOLD_INGOT, 1),
      Map.entry(Items.STONE_BRICKS, 8),
      Map.entry(Items.BRICKS, 6),
      Map.entry(Items.SAND, 12),
      Map.entry(Items.GLASS_PANE, 4),
      Map.entry(Items.TUFF_BRICKS, 8),
      Map.entry(Items.DEEPSLATE_BRICKS, 6),
      Map.entry(Items.COPPER_BLOCK.weathering().unaffected(), 3),
      Map.entry(Items.GLOWSTONE, 2),
      Map.entry(Items.CHEST, 2),
      Map.entry(Items.PUMPKIN, 3),
      Map.entry(Items.PUMPKIN_SEEDS, 4),
      Map.entry(Items.BONE_MEAL, 4)
   );

   private final VillageDataManager manager;
   private final Map<BlockPos, Integer> buildCooldowns = new HashMap<>();
   private final Map<BlockPos, Long> admireEvents = new HashMap<>();
   private final Map<BlockPos, long[]> builderCountCache = new HashMap<>();

   ConstructionOrchestrator(VillageDataManager manager) {
      this.manager = manager;
   }

   // --- Public interface called by VillageDataManager ---

   boolean hasCooldown(BlockPos center, int currentTick) {
      Integer expiry = this.buildCooldowns.get(center);
      return expiry != null && currentTick < expiry;
   }

   boolean hasBuilder(ServerLevel world, BlockPos center) {
      return this.countBuilders(world, center) > 0;
   }

   int countBuilders(ServerLevel world, BlockPos center) {
      long currentTick = world.getServer().getTickCount();
      long[] cached = this.builderCountCache.get(center);
      if (cached != null && currentTick < cached[1]) return (int) cached[0];
      int count = BuildersTableFinder.buildersOf(world, center).size();
      int jitter = (center.hashCode() & Integer.MAX_VALUE) % BUILDER_CACHE_JITTER;
      this.builderCountCache.put(center, new long[]{count, currentTick + BUILDER_CACHE_TICKS + jitter});
      return count;
   }

   void gatherAtDawn(ServerLevel world, VillageData villageData) {
      BlockPos center = villageData.getVillageCenter();
      if (!Land.isReady(world, center)) return;
      StructurePlan plan = villageData.getCurrentPlan();
      if (plan == null) return;
      int builderCount = this.countBuilders(world, center);
      if (builderCount == 0) return;

      List<StructureType.MaterialRequirement> needed = new ArrayList<>();
      for (StructureType.MaterialRequirement req : plan.getRequirements()) {
         if (villageData.getSupply(req.item()) < req.amount()) needed.add(req);
      }
      if (needed.isEmpty()) return;

      int index = villageData.getGatheringIndex() % needed.size();
      StructureType.MaterialRequirement target = needed.get(index);
      villageData.advanceGatheringIndex();
      int amount = Math.min(
         gatherRate(target.item()) * builderCount,
         target.amount() - villageData.getSupply(target.item())
      );
      if (amount <= 0) return;

      int overflow = villageData.tryAddMaterial(target.item(), amount);
      int gathered = amount - overflow;
      String targetItemKey = target.item().getDescriptionId();
      float completion = villageData.getCompletionPercentage() * 100.0F;

      if (gathered > 0) {
         manager.markPersistentDirty();
         LOGGER.debug("Village at {} gathered {} {} ({} builder{}, {} overflow)",
            center, gathered, targetItemKey, builderCount, builderCount > 1 ? "s" : "", overflow);
      }
   }

   void buildAtDawn(ServerLevel world, VillageData villageData) {
      StructurePlan plan = villageData.getCurrentPlan();
      if (plan == null) return;

      BlockPos center = villageData.getVillageCenter();
      this.builderCountCache.remove(center); // force fresh count before building
      if (!this.hasBuilder(world, center)) {
         LOGGER.debug("Builder no longer present at {}; construction deferred", center);
         return;
      }

      StructureEntry registryEntry = Main.STRUCTURE_REGISTRY.get(plan.getStructureId());
      StructureType resolvedType = StructureType.fromId(plan.getStructureId().getPath());
      OptionalInt clearance = plan.clearanceIn(world);
      if (clearance.isEmpty()) {
         LOGGER.error("Unknown structure '{}' in plan; reassigning", plan.getStructureId());
         villageData.clearCurrentPlan();
         villageData.clearAnalyzer();
         manager.markPersistentDirty();
         manager.assignNextPlan(world, villageData);
         return;
      }
      int clearanceSize = clearance.getAsInt();

      VillageData.Stores snapshot = villageData.snapshotAndConsumeMaterials();
      if (snapshot == null) {
         LOGGER.debug("Materials no longer sufficient for {}; construction deferred", plan.getDisplayName());
         return;
      }

      boolean sited = plan.findsItsOwnSite();
      SiteSearch.Outcome found = sited
         ? new SiteSearch.Outcome(this.findSitedSpot(world, villageData, registryEntry, clearanceSize), null)
         : findBuildingSpot(world, villageData, plan.getStructureId(), clearanceSize);
      BlockPos buildPos = found.site();
      if (buildPos == null) {
         villageData.restoreStores(snapshot);
         this.buildCooldowns.put(center, world.getServer().getTickCount() + BUILD_COOLDOWN_TICKS);
         this.refuseSite(world, villageData, plan, clearanceSize, found.obstacle());
         return;
      }

      // Provider checked first so a procedural id can never be shadowed by a StructureType
      // name collision.
      boolean procedural = registryEntry != null && registryEntry.planProvider() != null;
      boolean built;
      if (procedural) {
         built = Main.BUILDING_MANAGER.placeBuildPlan(world, buildPos, registryEntry.planProvider(),
            VillageDataManager.getVillageBiome(world, center), clearanceSize, center, sited);
      } else {
         built = resolvedType != null
            ? Main.BUILDING_MANAGER.buildStructure(world, buildPos, resolvedType, center)
            : Main.BUILDING_MANAGER.placeTemplate(world, buildPos, plan.getStructureId(), center);
      }

      if (!built) {
         villageData.restoreStores(snapshot);
         this.buildCooldowns.put(center, world.getServer().getTickCount() + BUILD_COOLDOWN_TICKS);
         manager.notifyVillage(world, center, Component.translatable("message.village-builder.build_failed"));
         LOGGER.warn("Failed to build {} at {}: {} (materials restored, cooldown applied)",
            plan.getDisplayName(), buildPos,
            procedural ? "procedural provider failed or returned no plan"
               : resolvedType != null ? "hardcoded blueprint failed"
                  : "template '" + plan.getStructureId() + "' missing or corrupted");
         return;
      }

      // Construction successful
      // An arena village is nobody's real village: it borrows no real village's name at the same
      // coordinates, and sends no letters out of the arena (below).
      boolean arena = VillageDimensions.isArena(world);
      String villageName = arena ? null : VillageQuestsIntegration.getVillageName(center);
      String patronName = villageData.getPlanPatronName();
      Component announcement;
      if (patronName != null && villageName != null) {
         announcement = Component.translatable("message.village-builder.building_constructed_patron",
            plan.getDisplayName(), villageName, patronName);
      } else if (villageName != null) {
         announcement = Component.translatable("message.village-builder.building_constructed_named",
            plan.getDisplayName(), villageName);
      } else {
         announcement = Component.translatable("message.village-builder.building_constructed",
            plan.getDisplayName());
      }
      manager.notifyVillage(world, center, announcement);

      world.playSound(null, buildPos, BUILT, SoundSource.BLOCKS, 1.0F, 1.0F);
      world.playSound(null, buildPos, SoundEvents.WOOD.placeSound().orElseThrow().value(), SoundSource.BLOCKS, 0.6F, 0.9F);
      world.playSound(null, buildPos, SoundEvents.STONE.placeSound().orElseThrow().value(), SoundSource.BLOCKS, 0.5F, 0.8F);
      LOGGER.info("Built {} at dawn at {}", plan.getDisplayName(), buildPos);

      VillageBuilderAPI.fireConstructionComplete(world, center, plan.getDisplayName(), buildPos);

      boolean offTheme = false;
      StructureEntry entry = Main.STRUCTURE_REGISTRY.get(plan.getStructureId());
      if (entry != null && !entry.biomePreferences().isEmpty()) {
         offTheme = !entry.fitsInBiome(VillageDataManager.getVillageBiome(world, center));
      }

      int nextBuildCount = villageData.getBuiltStructures().size() + 1;
      if (!arena) {
         VillageQuestsIntegration.thankPlayer(world, villageData.getPlanPatronUuid(), center, PATRON_THANKS);
         BuilderMailRegistration.notifyConstructionComplete(
            world.getServer(), center, plan.getDisplayName(),
            villageName, villageData.getPlanPatronUuid(), patronName, offTheme, nextBuildCount);
         BuilderMailRegistration.checkMilestoneMail(world.getServer(), center, nextBuildCount);
      }

      world.players().forEach(player -> {
         if (player.blockPosition().closerThan(buildPos, 64.0)) {
            grantAdvancement(world, player, "first_build");
            if (nextBuildCount >= 5) grantAdvancement(world, player, "five_builds");
            if (nextBuildCount >= 10) grantAdvancement(world, player, "ten_builds");
         }
      });

      this.celebrateNewBuilding(world, buildPos);
      villageData.recordBuiltStructure(buildPos, clearanceSize);
      if (entry != null) {
         villageData.recordLimitGroup(entry.limitGroup());
      }
      this.relocateWorkbench(world, villageData, buildPos);
      villageData.resetPlacementFailures();
      villageData.clearCurrentPlan();
      villageData.clearAnalyzer();
      this.buildCooldowns.put(center, world.getServer().getTickCount() + BUILD_COOLDOWN_TICKS);
      manager.markPersistentDirty();
      manager.assignNextPlan(world, villageData);
      BuilderTrades.refreshVillagerOffers(world, center);
   }

   void tickAdmireEvents(ServerLevel world, int tickCounter) {
      if (this.admireEvents.isEmpty()) return;
      if (tickCounter % ADMIRE_NAV_INTERVAL != 0) return;
      long currentTick = world.getServer().getTickCount();
      Iterator<Entry<BlockPos, Long>> iter = this.admireEvents.entrySet().iterator();
      while (iter.hasNext()) {
         Entry<BlockPos, Long> entry = iter.next();
         if (currentTick >= entry.getValue()) {
            iter.remove();
         } else {
            this.nudgeVillagersToward(world, entry.getKey());
         }
      }
   }

   void migrateCenter(BlockPos oldCenter, BlockPos newCenter) {
      Integer cooldown = this.buildCooldowns.remove(oldCenter);
      if (cooldown != null) this.buildCooldowns.put(newCenter, cooldown);
      long[] bcount = this.builderCountCache.remove(oldCenter);
      if (bcount != null) this.builderCountCache.put(newCenter, bcount);
   }

   void removeCenter(BlockPos center) {
      this.buildCooldowns.remove(center);
      this.builderCountCache.remove(center);
   }

   void expireStaleEntries(int currentTick) {
      this.buildCooldowns.entrySet().removeIf(e -> currentTick >= e.getValue());
      long now = currentTick;
      this.builderCountCache.entrySet().removeIf(e -> now >= e.getValue()[1]);
   }

   void reset() {
      this.buildCooldowns.clear();
      this.admireEvents.clear();
      this.builderCountCache.clear();
   }

   // --- Private implementation ---

   /**
    * After a successful construction, physically move the Builders Table block
    * to a position near the new build site. This signals to players where the
    * next construction will be; builders move from worksite to worksite.
    */
   private void relocateWorkbench(ServerLevel world, VillageData villageData, BlockPos buildPos) {
      BlockPos oldCenter = villageData.getVillageCenter();
      BlockPos newCenter = findTableSpot(world, villageData, buildPos);
      if (newCenter == null || !Land.isReadyToBuild(world, oldCenter.getX(), oldCenter.getZ())) {
         LOGGER.debug("Could not find relocation spot near {}; workbench stays at {}", buildPos, oldCenter);
         return;
      }

      // Move the physical block
      // Moved, not broken: a broken table spills the village's stores where it stood.
      List<Villager> crew = workingAt(world, oldCenter);
      world.removeBlock(oldCenter, true);
      world.setBlock(newCenter, Main.BUILDERS_TABLE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
      keepWorkingAt(world, crew, newCenter);

      // Update in-memory structures immediately (POI scan will confirm on next tick)
      manager.moveVillage(oldCenter, newCenter);

      LOGGER.info("Workbench relocated from {} to {} near new build at {}", oldCenter, newCenter, buildPos);
   }

   private static final int TABLE_NEAREST = 8;
   private static final int TABLE_USUAL = 15;
   private static final int TABLE_FURTHEST = 24;

   /** Open ground near a new building that can be walked to, picked at random, or null if there is none. */
   private static @Nullable BlockPos findTableSpot(ServerLevel world, VillageData villageData, BlockPos buildPos) {
      // With no street, from the new building itself: the table as it stands may be somewhere nobody can walk from.
      VillageGround ground = new VillageGround(world, buildPos, buildPos);
      List<BlockPos> near = new ArrayList<>();
      List<BlockPos> further = new ArrayList<>();
      for (int dx = -TABLE_FURTHEST; dx <= TABLE_FURTHEST; dx++) {
         for (int dz = -TABLE_FURTHEST; dz <= TABLE_FURTHEST; dz++) {
            int distance = (int) Math.sqrt(dx * dx + dz * dz);
            if (distance < TABLE_NEAREST || distance > TABLE_FURTHEST) continue;
            if (!Land.isReadyToBuild(world, buildPos.getX() + dx, buildPos.getZ() + dz)) continue;
            BlockPos spot = world.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, buildPos.offset(dx, 0, dz));
            if (ground.isWalkedTo(spot)
                  && world.getBlockState(spot).isAir()
                  && !VillageGround.isPath(world.getBlockState(spot.below()))
                  && !SiteSearch.crowdsADoor(world, spot, 1)
                  && !Glue.holds(world, spot) && !Glue.holds(world, spot.below())
                  && !villageData.overlapsExistingStructure(spot, 2)) {
               (distance <= TABLE_USUAL ? near : further).add(spot);
            }
         }
      }
      List<BlockPos> spots = near.isEmpty() ? further : near;
      return spots.isEmpty() ? null : spots.get(world.getRandom().nextInt(spots.size()));
   }

   /** The standing a finished building earns whoever bought its plan. */
   private static final int PATRON_THANKS = 10;

   /** Past the furthest the table moves, with room for whoever has wandered from it. */
   private static final double CREW_REACH = 128.0;

   private static List<Villager> workingAt(ServerLevel world, BlockPos table) {
      GlobalPos site = GlobalPos.of(world.dimension(), table);
      return world.getEntitiesOfClass(Villager.class, new AABB(table).inflate(CREW_REACH),
         v -> v.getBrain().getMemory(MemoryModuleType.JOB_SITE).filter(site::equals).isPresent());
   }

   /**
    * The table is the builder's job as well as the village's: whoever worked at it works at it still.
    * Left to find it gone, one who has traded with nobody yet would be out of a job at once.
    */
   private static void keepWorkingAt(ServerLevel world, List<Villager> crew, BlockPos table) {
      // The game writes a new job block down through the server's queue, so this goes in behind it.
      world.getServer().execute(() -> {
         for (Villager villager : crew) {
            if (villager.isRemoved()) continue;
            world.getPoiManager().take(type -> type.is(Main.BUILDERS_TABLE_POI_KEY), (type, at) -> at.equals(table), table, 1)
               .ifPresent(at -> villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(world.dimension(), at)));
         }
      });
   }

   /**
    * Where a structure with its own {@link justfatlard.village_builder.api.SiteFinder} goes: the
    * finder's answer, unless it is outside the border or on top of something glued or built by this village.
    */
   private BlockPos findSitedSpot(ServerLevel world, VillageData villageData, StructureEntry entry, int clearanceSize) {
      BlockPos site;
      try {
         site = entry.siteFinder().findSite(world, villageData.getVillageCenter(), world.getRandom());
      } catch (Exception e) {
         LOGGER.warn("Site finder for {} failed at {}: {}", entry.id(), villageData.getVillageCenter(), e.getMessage());
         return null;
      }
      if (site == null) return null;
      WorldBorder worldBorder = world.getWorldBorder();
      if (!worldBorder.isWithinBounds(site)
            || !worldBorder.isWithinBounds(site.offset(clearanceSize, 0, clearanceSize))
            || villageData.overlapsExistingStructure(site, clearanceSize)
            || isGlued(world, site, clearanceSize)) {
         return null;
      }
      return site;
   }

   /** Whether anything is glued within half a building's width of its own site, up or down: its finder dealt with the ground. */
   private static boolean isGlued(ServerLevel world, BlockPos site, int size) {
      for (BlockPos at : BlockPos.betweenClosed(site.offset(0, -size / 2, 0), site.offset(size - 1, size / 2, size - 1))) {
         if (Glue.holds(world, at)) return true;
      }
      return false;
   }

   private static SiteSearch.Outcome findBuildingSpot(ServerLevel world, VillageData villageData, Identifier structureId, int clearanceSize) {
      SiteSearch search = new SiteSearch(world, villageData.getVillageCenter(), villageData);
      BlockPos flag = villageData.getPreferredBuildSite();
      if (flag != null) {
         SiteSearch.Outcome flagged = search.findAround(flag, clearanceSize);
         if (flagged.obstacle() == SiteSearch.Obstacle.NOT_LOADED) return flagged;
         villageData.clearPreferredBuildSite();
         if (flagged.site() != null) return flagged;
         LOGGER.info("The flag at {} has no room for {} ({}); looking elsewhere", flag, structureId, flagged.obstacle());
      }
      return search.find(structureId, clearanceSize);
   }

   /**
    * A plan somebody chose is kept a few dawns, for them to make room for it. One the village chose
    * for itself is swapped at once for one that fits: the whole village was looked over, so waiting
    * would change nothing.
    */
   private void refuseSite(ServerLevel world, VillageData villageData, StructurePlan plan, int clearanceSize, SiteSearch.Obstacle obstacle) {
      BlockPos center = villageData.getVillageCenter();
      if (obstacle == SiteSearch.Obstacle.NOT_LOADED) {
         LOGGER.debug("Ground about the village at {} is not all loaded; {} waits", center, plan.getDisplayName());
         return;
      }
      villageData.incrementPlacementFailures();
      LOGGER.warn("No site for {} at {}: needs {}x{}, mostly in the way: {} (attempt {}/{})", plan.getDisplayName(), center,
         clearanceSize, clearanceSize, obstacle, villageData.getPlacementFailures(), VillageData.MAX_PLACEMENT_FAILURES);

      Component refusal = obstacle == null
         ? Component.translatable("message.village-builder.no_build_location", plan.getDisplayName())
         : Component.translatable("message.village-builder.no_build_location_because",
            plan.getDisplayName(), clearanceSize, clearanceSize, obstacle.describe());
      manager.notifyVillage(world, center, refusal);

      boolean chosenByPlayer = villageData.getPlanPatronName() != null;
      if (chosenByPlayer && villageData.getPlacementFailures() < VillageData.MAX_PLACEMENT_FAILURES) {
         manager.notifyVillage(world, center, Component.translatable("message.village-builder.make_room"));
         return;
      }
      StructureEntry entry = Main.STRUCTURE_REGISTRY.get(plan.getStructureId());
      if (entry != null && VillageNeedsAnalyzer.GREAT_WORK.equals(entry.limitGroup())) villageData.putOffGreatWork();
      villageData.resetPlacementFailures();
      villageData.clearCurrentPlan();
      villageData.clearAnalyzer();
      manager.markPersistentDirty();
      if (villageData.getOrCreateAnalyzer(world).hasRoomToGrow()) {
         manager.notifyVillage(world, center, Component.translatable("message.village-builder.plan_changed_no_space"));
         manager.assignNextPlan(world, villageData);
      } else {
         LOGGER.info("Village at {} has no room left ({} structures); pausing construction", center, villageData.getBuiltStructures().size());
         manager.notifyVillage(world, center, Component.translatable("message.village-builder.village_full"));
      }
   }

   private void celebrateNewBuilding(ServerLevel world, BlockPos buildingPos) {
      long expiryTick = world.getServer().getTickCount() + ADMIRE_DURATION_TICKS;
      this.admireEvents.put(buildingPos, expiryTick);
      this.nudgeVillagersToward(world, buildingPos);
   }

   private void nudgeVillagersToward(ServerLevel world, BlockPos buildingPos) {
      List<Villager> villagers = world.getEntitiesOfClass(Villager.class,
         new AABB(buildingPos).inflate(48.0), v -> true);
      RandomSource random = world.getRandom();
      for (Villager villager : villagers) {
         if (villager.distanceToSqr(buildingPos.getX(), buildingPos.getY(), buildingPos.getZ()) < 25.0) {
            villager.getLookControl().setLookAt(buildingPos.getX() + 0.5, buildingPos.getY() + 2, buildingPos.getZ() + 0.5);
         } else {
            double angle = random.nextFloat() * Math.PI * 2.0;
            int distance = random.nextInt(4) + 3;
            int tx = buildingPos.getX() + (int) (Math.cos(angle) * distance);
            int tz = buildingPos.getZ() + (int) (Math.sin(angle) * distance);
            BlockPos target = new BlockPos(tx, buildingPos.getY(), tz);
            if (!Land.isReady(world, target)) continue;
            while (target.getY() > world.getMinY() && world.getBlockState(target.below()).isAir()) target = target.below();
            while (target.getY() < world.getMaxY() - 1 && !world.getBlockState(target).isAir()) target = target.above();
            villager.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 0.5);
            villager.getLookControl().setLookAt(buildingPos.getX() + 0.5, buildingPos.getY() + 2, buildingPos.getZ() + 0.5);
         }
      }
   }

   private static void grantAdvancement(ServerLevel world, ServerPlayer player, String advancementPath) {
      AdvancementHolder holder = world.getServer().getAdvancements().get(
         Identifier.fromNamespaceAndPath("village-builder", advancementPath));
      if (holder != null) {
         AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
         if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
               player.getAdvancements().award(holder, criterion);
            }
         }
      }
   }

   private static int gatherRate(Item item) {
      Integer rate = GATHER_RATES.get(item);
      if (rate != null) return rate;
      return item.getDefaultInstance().is(ItemTags.PLANKS) ? PLANKS_GATHERED : 1;
   }
}
