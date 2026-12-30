package justfatlard.village_builder.village;

import justfatlard.village_builder.util.Land;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.block.BuildersTableBlockEntity;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VillageData {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");
   private static final int CURRENT_NBT_VERSION = 5;
   private UUID id = UUID.randomUUID();
   private BlockPos villageCenter;
   private StructurePlan currentPlan = null;
   private final NonNullList<ItemStack> inventory = NonNullList.withSize(27, ItemStack.EMPTY);
   private final VillageInventory inventoryWrapper = new VillageInventory(this);
   private boolean dirty = false;
   private int gatheringIndex = 0;
   private int placementFailures = 0;
   static final int MAX_PLACEMENT_FAILURES = 3;
   static final int MAX_BUILT_STRUCTURES = 40;
   private final List<BuiltStructure> builtStructures = new ArrayList<>();
   /**
    * How many structures of each limit group this village has completed, ever.
    *
    * <p>Separate from {@link #builtStructures} on purpose: that list is a spatial record capped at
    * {@link #MAX_BUILT_STRUCTURES} which drops its oldest entry once full, so counting limit groups
    * from it would quietly let a village rebuild a one-per-village structure after forty others.
    * This tally is small, keyed by group, and never evicts.
    */
   private final Map<String, Integer> limitGroupCounts = new HashMap<>();
   private transient VillageNeedsAnalyzer cachedAnalyzer;
   private BlockPos preferredBuildSite = null;
   private long heldWorth = 0;
   private UUID planPatronUuid;
   private String planPatronName;
   /** A great work had nowhere to go when it came to it, so the village builds something else before it plans one again. */
   private transient boolean greatWorkPutOff;

   public VillageData(BlockPos villageCenter) {
      this.villageCenter = villageCenter;
   }

   public void markDirty() {
      this.dirty = true;
   }

   public boolean isDirty() {
      return this.dirty;
   }

   public void clearDirty() {
      this.dirty = false;
   }

   public void setVillageCenter(BlockPos newCenter) {
      this.villageCenter = newCenter;
      this.cachedAnalyzer = null;
      this.markDirty();
   }

   public VillageNeedsAnalyzer getOrCreateAnalyzer(ServerLevel world) {
      if (this.cachedAnalyzer == null) {
         this.cachedAnalyzer = new VillageNeedsAnalyzer(world, this.villageCenter);
      }
      return this.cachedAnalyzer;
   }

   public void clearAnalyzer() {
      this.cachedAnalyzer = null;
   }

   public int getGatheringIndex() {
      return this.gatheringIndex;
   }

   public void advanceGatheringIndex() {
      this.gatheringIndex++;
      this.markDirty();
   }

   public void recordBuiltStructure(BlockPos pos, int size) {
      this.builtStructures.add(new BuiltStructure(pos, size));
      this.greatWorkPutOff = false;
      while (this.builtStructures.size() > MAX_BUILT_STRUCTURES) {
         this.builtStructures.remove(0);
      }
      this.markDirty();
   }

   boolean isGreatWorkPutOff() {
      return this.greatWorkPutOff;
   }

   void putOffGreatWork() {
      this.greatWorkPutOff = true;
   }

   /** Count one completed structure against its limit group. */
   public void recordLimitGroup(String limitGroup) {
      if (limitGroup == null || limitGroup.isBlank()) {
         return;
      }
      this.limitGroupCounts.merge(limitGroup, 1, Integer::sum);
      this.markDirty();
   }

   /**
    * Record structures of a limit group that the village already had before Village Builder saw
    * it. Only applies when the group has no tally yet, so re-seeding an established village
    * cannot inflate its count.
    */
   public void seedLimitGroup(String limitGroup, int count) {
      if (limitGroup == null || limitGroup.isBlank() || count <= 0) {
         return;
      }
      if (this.limitGroupCounts.putIfAbsent(limitGroup, count) == null) {
         this.markDirty();
      }
   }

   /** How many of this limit group the village has completed. */
   public int getLimitGroupCount(String limitGroup) {
      return limitGroup == null ? 0 : this.limitGroupCounts.getOrDefault(limitGroup, 0);
   }

   /** Whether the village may still build this entry, given its per-village limit. */
   public boolean canBuild(StructureEntry entry) {
      return entry == null || entry.allowsAnotherInVillage(this.getLimitGroupCount(entry.limitGroup()));
   }

   public int getPlacementFailures() {
      return this.placementFailures;
   }

   public void incrementPlacementFailures() {
      this.placementFailures++;
      this.markDirty();
   }

   public void resetPlacementFailures() {
      this.placementFailures = 0;
   }

   public List<BuiltStructure> getBuiltStructures() {
      return this.builtStructures;
   }

   public int pruneAbsentFootprints(ServerLevel world) {
      int removed = 0;
      Iterator<BuiltStructure> iter = this.builtStructures.iterator();
      while (iter.hasNext()) {
         BuiltStructure bs = iter.next();
         BlockPos center = bs.pos().offset(bs.size() / 2, 0, bs.size() / 2);
         if (Land.isReady(world, center)) {
            boolean groundSolid = world.getBlockState(center.below()).isSolid();
            boolean hasStructure = !world.getBlockState(center).isAir() || !world.getBlockState(center.above()).isAir();
            if (!groundSolid && !hasStructure) {
               iter.remove();
               removed++;
            }
         }
      }
      if (removed > 0) {
         this.markDirty();
      }
      return removed;
   }

   public boolean overlapsExistingStructure(BlockPos pos, int size) {
      for (BuiltStructure existing : this.builtStructures) {
         if (footprintsOverlap(pos, size, existing.pos(), existing.size())) {
            return true;
         }
      }
      return false;
   }

   private static boolean footprintsOverlap(BlockPos a, int sizeA, BlockPos b, int sizeB) {
      return a.getX() < b.getX() + sizeB
         && a.getX() + sizeA > b.getX()
         && a.getZ() < b.getZ() + sizeB
         && a.getZ() + sizeA > b.getZ();
   }

   public Container getInventory() {
      return this.inventoryWrapper;
   }

   public NonNullList<ItemStack> getInventoryStacks() {
      return this.inventory;
   }

   public StructurePlan getCurrentPlan() {
      return this.currentPlan;
   }

   public void setCurrentPlan(StructurePlan plan) {
      this.currentPlan = plan;
      this.markDirty();
   }

   // Returns the number of items that did not fit (overflow). addToInventory mutates toAdd in place;
   // toAdd.getCount() after insertion is what remains unplaced.
   public int tryAddMaterial(Item item, int count) {
      ItemStack toAdd = new ItemStack(item, count);
      this.addToInventory(toAdd);
      this.stockMoved();
      return toAdd.getCount();
   }

   public int getMaterialCount(Item item) {
      int total = 0;
      for (ItemStack stack : this.inventory) {
         if (!stack.isEmpty() && stack.getItem() == item) {
            total += stack.getCount();
         }
      }
      return total;
   }

   public void clearMaterials() {
      for (int i = 0; i < this.inventory.size(); i++) {
         this.inventory.set(i, ItemStack.EMPTY);
      }
      this.stockMoved();
   }

   public boolean hasStock() {
      return !this.inventoryWrapper.isEmpty();
   }

   private void stockMoved() {
      BuildersTableBlockEntity.recount(this);
      this.markDirty();
   }

   /** Everything the plan asks for, from the stores and, for what they are short of, the held worth of gifts. */
   public boolean hasAllMaterials() {
      if (this.currentPlan == null) return false;
      for (StructureType.MaterialRequirement req : this.currentPlan.getRequirements()) {
         if (this.getSupply(req.item()) < req.amount()) return false;
      }
      return true;
   }

   public float getCompletionPercentage() {
      if (this.currentPlan == null) return 0.0F;
      List<StructureType.MaterialRequirement> reqs = this.currentPlan.getRequirements();
      if (reqs.isEmpty()) return 1.0F;
      float sum = 0.0F;
      for (StructureType.MaterialRequirement req : reqs) {
         sum += Math.min(1.0F, (float) this.getSupply(req.item()) / req.amount());
      }
      return sum / reqs.size();
   }

   /**
    * What the village can count on of an item: what is in the stores, and what the held worth of
    * gifts makes up of the plan's shortfall in it. The plan's materials are made up in the order it
    * lists them, so the same worth is never counted toward two of them.
    */
   public int getSupply(Item item) {
      int stored = this.getMaterialCount(item);
      if (this.currentPlan == null || this.heldWorth <= 0) return stored;
      long left = this.heldWorth;
      for (StructureType.MaterialRequirement req : this.currentPlan.getRequirements()) {
         int made = this.madeUp(req, left);
         if (req.item() == item) return stored + made;
         left -= made * GiftWorth.of(req.item());
      }
      return stored;
   }

   private int madeUp(StructureType.MaterialRequirement req, long worth) {
      int missing = Math.max(0, req.amount() - this.getMaterialCount(req.item()));
      return (int) Math.min(missing, worth / GiftWorth.of(req.item()));
   }

   /** The first of the plan's materials still short once the held worth is counted, or null. */
   public Item getShortest() {
      if (this.currentPlan == null) return null;
      for (StructureType.MaterialRequirement req : this.currentPlan.getRequirements()) {
         if (this.getSupply(req.item()) < req.amount()) return req.item();
      }
      return null;
   }

   /** The worth of gifts that are not in the stores as items: see {@link GiftWorth}. */
   public long getHeldWorth() {
      return this.heldWorth;
   }

   public void holdWorth(long worth) {
      if (worth <= 0) return;
      this.heldWorth += worth;
      this.markDirty();
   }

   /** What a village had before a building was paid for, to put back if it does not go up. */
   public record Stores(List<ItemStack> inventory, long heldWorth) {
   }

   public Stores snapshotAndConsumeMaterials() {
      if (this.currentPlan == null || !this.hasAllMaterials()) return null;
      List<ItemStack> snapshot = new ArrayList<>(this.inventory.size());
      for (ItemStack stack : this.inventory) {
         snapshot.add(stack.copy());
      }
      Stores before = new Stores(snapshot, this.heldWorth);
      for (StructureType.MaterialRequirement req : this.currentPlan.getRequirements()) {
         this.heldWorth -= this.madeUp(req, this.heldWorth) * GiftWorth.of(req.item());
         int remaining = req.amount();
         for (int i = 0; i < this.inventory.size() && remaining > 0; i++) {
            ItemStack stack = this.inventory.get(i);
            if (!stack.isEmpty() && stack.getItem() == req.item()) {
               int toRemove = Math.min(remaining, stack.getCount());
               stack.shrink(toRemove);
               if (stack.isEmpty()) this.inventory.set(i, ItemStack.EMPTY);
               remaining -= toRemove;
            }
         }
      }
      this.stockMoved();
      return before;
   }

   public void restoreStores(Stores before) {
      for (int i = 0; i < this.inventory.size() && i < before.inventory().size(); i++) {
         this.inventory.set(i, before.inventory().get(i));
      }
      this.heldWorth = before.heldWorth();
      this.stockMoved();
   }

   private void addToInventory(ItemStack toAdd) {
      for (int i = 0; i < this.inventory.size() && !toAdd.isEmpty(); i++) {
         ItemStack slot = this.inventory.get(i);
         if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, toAdd)) {
            int canAdd = Math.min(slot.getMaxStackSize() - slot.getCount(), toAdd.getCount());
            if (canAdd > 0) {
               slot.grow(canAdd);
               toAdd.shrink(canAdd);
            }
         }
      }
      for (int i = 0; i < this.inventory.size() && !toAdd.isEmpty(); i++) {
         if (this.inventory.get(i).isEmpty()) {
            this.inventory.set(i, toAdd.split(Math.min(toAdd.getCount(), toAdd.getMaxStackSize())));
         }
      }
      if (!toAdd.isEmpty()) {
         LOGGER.warn("Village inventory full; {}x {} could not fit", toAdd.getCount(), toAdd.getItem());
      }
   }

   public void clearCurrentPlan() {
      this.currentPlan = null;
      this.planPatronUuid = null;
      this.planPatronName = null;
      this.markDirty();
   }

   public BlockPos getPreferredBuildSite() {
      return this.preferredBuildSite;
   }

   public void setPreferredBuildSite(BlockPos pos) {
      this.preferredBuildSite = pos;
      this.markDirty();
   }

   public void clearPreferredBuildSite() {
      if (this.preferredBuildSite != null) {
         this.preferredBuildSite = null;
         this.markDirty();
      }
   }

   public void setPlanPatron(UUID uuid, String name) {
      this.planPatronUuid = uuid;
      this.planPatronName = name;
   }

   public UUID getPlanPatronUuid() {
      return this.planPatronUuid;
   }

   public String getPlanPatronName() {
      return this.planPatronName;
   }

   /** The same village wherever its table moves to. */
   public UUID getId() {
      return this.id;
   }

   public BlockPos getVillageCenter() {
      return this.villageCenter;
   }

   // --- NBT Serialization ---

   public static VillageData fromNbt(CompoundTag nbt) {
      int cx = nbt.getIntOr("centerX", 0);
      int cy = nbt.getIntOr("centerY", 64);
      int cz = nbt.getIntOr("centerZ", 0);
      int version = nbt.getIntOr("nbtVersion", 0);
      try {
         return fromNbtInternal(nbt);
      } catch (Exception e) {
         LOGGER.error(
            "Failed to deserialize village data at ({}, {}, {}) [nbtVersion={}]; inventory, plan, and structure history were lost. This is a bug; please report it.",
            cx, cy, cz, version, e
         );
         return new VillageData(new BlockPos(cx, cy, cz));
      }
   }

   private static VillageData fromNbtInternal(CompoundTag nbt) {
      int version = nbt.getIntOr("nbtVersion", 0);
      if (version > CURRENT_NBT_VERSION) {
         LOGGER.warn("Village data has newer version {} (current: {}); loading anyway, some data may be lost", version, CURRENT_NBT_VERSION);
      }

      BlockPos center = new BlockPos(
         nbt.getIntOr("centerX", 0),
         nbt.getIntOr("centerY", 64),
         nbt.getIntOr("centerZ", 0)
      );
      VillageData data = new VillageData(center);

      nbt.getString("planPatronUuid").ifPresent(uuidStr -> {
         try {
            data.planPatronUuid = UUID.fromString(uuidStr);
         } catch (IllegalArgumentException e) {
            LOGGER.warn("Invalid patron UUID in saved village data at {}: {}", center, uuidStr);
         }
      });
      nbt.getString("planPatronName").ifPresent(name -> data.planPatronName = name);

      if (nbt.contains("flagX")) {
         data.preferredBuildSite = new BlockPos(
            nbt.getIntOr("flagX", 0),
            nbt.getIntOr("flagY", 64),
            nbt.getIntOr("flagZ", 0)
         );
      }

      nbt.getString("currentPlan").ifPresent(planId -> {
         Identifier structureId = Identifier.tryParse(planId);
         if (structureId != null) {
            StructureType type = StructureType.fromId(structureId.getPath());
            if (type != null) {
               data.currentPlan = new StructurePlan(type);
            } else {
               StructureEntry entry = Main.STRUCTURE_REGISTRY.get(structureId);
               if (entry != null) {
                  data.currentPlan = new StructurePlan(entry);
               } else {
                  LOGGER.warn("Could not resolve saved plan '{}'; will reassign on next tick", planId);
               }
            }
         }
      });

      if (nbt.contains("Inventory")) {
         nbt.getList("Inventory").ifPresent(inventoryList -> {
            for (int i = 0; i < inventoryList.size(); i++) {
               inventoryList.getCompound(i).ifPresent(slotNbt -> {
                  int slot = slotNbt.getByteOr("Slot", (byte) 0) & 255;
                  if (slot >= 0 && slot < data.inventory.size()) {
                     ItemStack.CODEC
                        .parse(NbtOps.INSTANCE, slotNbt)
                        .resultOrPartial(LOGGER::error)
                        .ifPresent(stack -> data.inventory.set(slot, stack));
                  }
               });
            }
         });
      }

      nbt.read("id", UUIDUtil.CODEC).ifPresent(id -> data.id = id);
      data.heldWorth = Math.max(0L, nbt.getLongOr("heldWorth", 0L));
      data.gatheringIndex = Math.max(0, nbt.getIntOr("gatheringIndex", 0));

      if (nbt.contains("BuiltStructures")) {
         nbt.getList("BuiltStructures").ifPresent(list -> {
            for (int i = 0; i < list.size(); i++) {
               list.getCompound(i).ifPresent(entry -> {
                  int bx = entry.getIntOr("x", 0);
                  int by = entry.getIntOr("y", 64);
                  int bz = entry.getIntOr("z", 0);
                  int size = entry.getIntOr("size", 5);
                  data.builtStructures.add(new BuiltStructure(new BlockPos(bx, by, bz), size));
               });
            }
         });
      }

      if (nbt.contains("LimitGroupCounts")) {
         nbt.getCompound("LimitGroupCounts").ifPresent(counts -> {
            for (String group : counts.keySet()) {
               data.limitGroupCounts.put(group, counts.getIntOr(group, 0));
            }
         });
      }

      return data;
   }

   public CompoundTag toNbt() {
      CompoundTag nbt = new CompoundTag();
      nbt.putInt("nbtVersion", CURRENT_NBT_VERSION);
      nbt.putInt("centerX", this.villageCenter.getX());
      nbt.putInt("centerY", this.villageCenter.getY());
      nbt.putInt("centerZ", this.villageCenter.getZ());
      nbt.putInt("gatheringIndex", this.gatheringIndex);
      nbt.store("id", UUIDUtil.CODEC, this.id);
      nbt.putLong("heldWorth", this.heldWorth);

      if (this.planPatronUuid != null) {
         nbt.putString("planPatronUuid", this.planPatronUuid.toString());
      }
      if (this.planPatronName != null) {
         nbt.putString("planPatronName", this.planPatronName);
      }
      if (this.preferredBuildSite != null) {
         nbt.putInt("flagX", this.preferredBuildSite.getX());
         nbt.putInt("flagY", this.preferredBuildSite.getY());
         nbt.putInt("flagZ", this.preferredBuildSite.getZ());
      }

      if (this.currentPlan != null) {
         nbt.putString("currentPlan", this.currentPlan.getStructureId().toString());
      }

      ListTag inventoryList = new ListTag();
      for (int i = 0; i < this.inventory.size(); i++) {
         ItemStack stack = this.inventory.get(i);
         if (!stack.isEmpty()) {
            int slot = i;
            ItemStack copy = stack.copy();
            ItemStack.CODEC.encodeStart(NbtOps.INSTANCE, copy).resultOrPartial(LOGGER::error).ifPresent(stackNbt -> {
               if (stackNbt instanceof CompoundTag compound) {
                  compound.putByte("Slot", (byte) slot);
                  inventoryList.add(compound);
               }
            });
         }
      }

      nbt.put("Inventory", inventoryList);

      ListTag builtList = new ListTag();
      for (BuiltStructure bs : this.builtStructures) {
         CompoundTag entry = new CompoundTag();
         entry.putInt("x", bs.pos().getX());
         entry.putInt("y", bs.pos().getY());
         entry.putInt("z", bs.pos().getZ());
         entry.putInt("size", bs.size());
         builtList.add(entry);
      }
      nbt.put("BuiltStructures", builtList);

      CompoundTag limitCounts = new CompoundTag();
      this.limitGroupCounts.forEach(limitCounts::putInt);
      nbt.put("LimitGroupCounts", limitCounts);

      return nbt;
   }

   public record BuiltStructure(BlockPos pos, int size) {
   }

   static class VillageInventory implements Container {
      private final VillageData villageData;

      public VillageInventory(VillageData villageData) {
         this.villageData = villageData;
      }

      @Override
      public int getContainerSize() {
         return this.villageData.inventory.size();
      }

      @Override
      public boolean isEmpty() {
         for (ItemStack stack : this.villageData.inventory) {
            if (!stack.isEmpty()) return false;
         }
         return true;
      }

      @Override
      public ItemStack getItem(int slot) {
         return this.villageData.inventory.get(slot);
      }

      @Override
      public ItemStack removeItem(int slot, int amount) {
         ItemStack result = ContainerHelper.removeItem(this.villageData.inventory, slot, amount);
         if (!result.isEmpty()) this.setChanged();
         return result;
      }

      @Override
      public ItemStack removeItemNoUpdate(int slot) {
         ItemStack result = ContainerHelper.takeItem(this.villageData.inventory, slot);
         if (!result.isEmpty()) this.setChanged();
         return result;
      }

      @Override
      public void setItem(int slot, ItemStack stack) {
         this.villageData.inventory.set(slot, stack);
         this.setChanged();
      }

      @Override
      public void setChanged() {
         this.villageData.markDirty();
      }

      @Override
      public boolean stillValid(Player player) {
         BlockPos checkPos = this.villageData.villageCenter;
         return player.distanceToSqr(checkPos.getX() + 0.5, checkPos.getY() + 0.5, checkPos.getZ() + 0.5) <= 64.0;
      }

      @Override
      public void clearContent() {
         this.villageData.inventory.clear();
         this.setChanged();
      }
   }
}
