package justfatlard.village_builder.village;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.BuildingManager;
import justfatlard.village_builder.building.Groundwork;
import justfatlard.village_builder.building.VillageGround;
import justfatlard.village_builder.integration.Glue;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * Where in a village a building can go: every plot in range is looked at, so an answer of nowhere
 * means nowhere. Reads each column of ground once, so make a new one when the ground may have changed.
 */
public final class SiteSearch {
   private static final int RANGE = 48;
   private static final int LEAST_HEADROOM = 4;
   private static final int DOOR_ROOM = 2;
   /** How far under the ground a building can reach: the slope of its plot, and what is filled or sunk below that. */
   private static final int DEEPEST = 7;

   /** Blocks further out that a plot may be and still be taken over one with a step more slope. */
   private static final double STEP_COST = 6.0;
   /** The same, for a plot against the wall of something already standing. */
   private static final double CROWDED_COST = 10.0;
   /** The same, at random, so villages do not grow in rings. */
   private static final double WHIM = 10.0;

   /** What keeps a building off a plot. */
   public enum Obstacle {
      SLOPE, WATER, TREES, STREETS, BUILDINGS, GLUE, NO_WAY_IN, NOT_LOADED;

      public Component describe() {
         return Component.translatable("message.village-builder.obstacle." + this.name().toLowerCase(java.util.Locale.ROOT));
      }
   }

   /** Where to build, or what was most in the way. Exactly one is null. */
   public record Outcome(@Nullable BlockPos site, @Nullable Obstacle obstacle) {
      static Outcome at(BlockPos site) {
         return new Outcome(site, null);
      }

      static Outcome blockedBy(Obstacle obstacle) {
         return new Outcome(null, obstacle);
      }
   }

   /**
    * @param feetY     the first height above the ground
    * @param obstacle  why nothing can stand on this ground, or null if it can
    * @param openTo    the height of the first thing over it that a builder would not clear
    * @param overhead  what that thing is, or null under open sky
    */
   private record Column(int feetY, @Nullable Obstacle obstacle, boolean solid, int openTo, @Nullable Obstacle overhead) {
   }

   private record Plot(BlockPos pos, int relief, @Nullable Obstacle obstacle) {
   }

   private final ServerLevel world;
   private final BlockPos center;
   private final @Nullable VillageData village;
   private final int range;
   private final List<BoundingBox> gluedAreas;
   private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
   private final Map<Integer, Boolean> roomFor = new HashMap<>();

   public SiteSearch(ServerLevel world, BlockPos center, @Nullable VillageData village) {
      this(world, center, village, RANGE);
   }

   /** One that looks no further than {@code range}: for tests, whose staged ground is only so wide. */
   public SiteSearch(ServerLevel world, BlockPos center, @Nullable VillageData village, int range) {
      this.world = world;
      this.center = center;
      this.village = village;
      this.range = range;
      this.gluedAreas = Glue.areas(world);
   }

   /**
    * The best plot whose door has a way to the street, or failing any such, the best whose door at
    * least opens onto ground somebody can stand on.
    */
   public Outcome find(Identifier structureId, int size) {
      Map<Obstacle, Integer> inTheWay = new EnumMap<>(Obstacle.class);
      Map<BlockPos, Double> cost = new HashMap<>();
      this.forEachOrigin((x, z) -> {
         Plot plot = this.plotAt(x, z, size);
         if (plot.obstacle() != null) {
            inTheWay.merge(plot.obstacle(), 1, Integer::sum);
         } else {
            double fromCenter = Math.sqrt(this.distanceSqr(x, z, size, this.center));
            cost.put(plot.pos(), fromCenter + plot.relief() * STEP_COST
               + (this.isCrowded(x, z, size) ? CROWDED_COST : 0.0) + this.world.getRandom().nextDouble() * WHIM);
         }
      });

      List<BlockPos> best = new ArrayList<>(cost.keySet());
      best.sort(Comparator.comparing(cost::get));
      VillageGround ground = best.isEmpty() ? null : new VillageGround(this.world, this.center, this.center);
      BlockPos offStreet = null;
      for (BlockPos pos : best) {
         if (this.crowdsADoor(pos, size)) {
            inTheWay.merge(Obstacle.BUILDINGS, 1, Integer::sum);
            continue;
         }
         BuildingManager.Access access = Main.BUILDING_MANAGER.accessAt(this.world, ground, pos, structureId, size);
         if (access == BuildingManager.Access.ON_THE_STREET) return Outcome.at(pos);
         if (access == BuildingManager.Access.OPEN && offStreet == null) offStreet = pos;
         if (access == BuildingManager.Access.BLOCKED) inTheWay.merge(Obstacle.NO_WAY_IN, 1, Integer::sum);
      }
      if (offStreet != null) return Outcome.at(offStreet);
      if (inTheWay.containsKey(Obstacle.NOT_LOADED)) return Outcome.blockedBy(Obstacle.NOT_LOADED);
      return Outcome.blockedBy(inTheWay.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey());
   }

   /** Whether anything this size could stand anywhere in range. Ground that is not loaded is taken to have room. */
   public boolean hasRoomFor(int size) {
      return this.roomFor.computeIfAbsent(size, wanted -> {
         for (int x = this.center.getX() - this.range; x <= this.center.getX() + this.range; x++) {
            for (int z = this.center.getZ() - this.range; z <= this.center.getZ() + this.range; z++) {
               if (!this.inRange(x, z)) continue;
               Plot plot = this.plotAt(x, z, wanted);
               if (plot.obstacle() == Obstacle.NOT_LOADED) return true;
               if (plot.obstacle() == null && !this.crowdsADoor(plot.pos(), wanted)) return true;
            }
         }
         return false;
      });
   }

   /**
    * The plot that takes in a flagged spot with the spot nearest its middle. Somebody chose this
    * ground, so if there is none a level floor they laid there will do, with the flag at its middle.
    */
   public Outcome findAround(BlockPos flag, int size) {
      BlockPos best = null;
      for (int x = flag.getX() - size + 1; x <= flag.getX(); x++) {
         for (int z = flag.getZ() - size + 1; z <= flag.getZ(); z++) {
            Plot plot = this.plotAt(x, z, size);
            if (plot.obstacle() != null || this.crowdsADoor(plot.pos(), size)) continue;
            if (best == null || this.distanceSqr(x, z, size, flag) < this.distanceSqr(best.getX(), best.getZ(), size, flag)) best = plot.pos();
         }
      }
      if (best != null) return Outcome.at(best);

      Plot middle = this.plotAt(flag.getX() - size / 2, flag.getZ() - size / 2, size);
      if (this.isLevelFloor(middle.pos(), size)) return Outcome.at(middle.pos());
      return Outcome.blockedBy(middle.obstacle() != null ? middle.obstacle() : Obstacle.BUILDINGS);
   }

   private interface Origins {
      void accept(int x, int z);
   }

   private void forEachOrigin(Origins origins) {
      for (int x = this.center.getX() - this.range; x <= this.center.getX() + this.range; x++) {
         for (int z = this.center.getZ() - this.range; z <= this.center.getZ() + this.range; z++) {
            if (this.inRange(x, z)) origins.accept(x, z);
         }
      }
   }

   private boolean inRange(int x, int z) {
      int dx = x - this.center.getX();
      int dz = z - this.center.getZ();
      return dx * dx + dz * dz <= this.range * this.range;
   }

   private double distanceSqr(int minX, int minZ, int size, BlockPos from) {
      double dx = minX + (size - 1) / 2.0 - from.getX();
      double dz = minZ + (size - 1) / 2.0 - from.getZ();
      return dx * dx + dz * dz;
   }

   private Plot plotAt(int minX, int minZ, int size) {
      int[] heights = new int[size * size];
      int lowest = Integer.MAX_VALUE;
      int highest = Integer.MIN_VALUE;
      Obstacle obstacle = null;
      for (int i = 0; i < heights.length && obstacle == null; i++) {
         Column column = this.column(minX + i / size, minZ + i % size);
         heights[i] = column.feetY();
         lowest = Math.min(lowest, column.feetY());
         highest = Math.max(highest, column.feetY());
         obstacle = column.obstacle() != null ? column.obstacle()
            : highest - lowest > Groundwork.steepest(size) ? Obstacle.SLOPE : null;
      }
      BlockPos pos = new BlockPos(minX, obstacle == null ? Groundwork.middle(heights) : heights[0], minZ);
      if (obstacle == null) obstacle = this.overhead(pos, size);
      if (obstacle == null && this.isTaken(pos, size)) obstacle = Obstacle.BUILDINGS;
      return new Plot(pos, highest - lowest, obstacle);
   }

   private boolean isTaken(BlockPos pos, int size) {
      return !this.world.getWorldBorder().isWithinBounds(pos)
         || !this.world.getWorldBorder().isWithinBounds(pos.offset(size, 0, size))
         || this.village != null && this.village.overlapsExistingStructure(pos, size);
   }

   private @Nullable Obstacle overhead(BlockPos pos, int size) {
      int headroom = Math.max(LEAST_HEADROOM, size / 2);
      for (int i = 0; i < size * size; i++) {
         Column column = this.column(pos.getX() + i / size, pos.getZ() + i % size);
         if (column.openTo() < pos.getY() + headroom) return column.overhead();
      }
      return null;
   }

   private boolean isLevelFloor(BlockPos pos, int size) {
      int feetY = this.column(pos.getX(), pos.getZ()).feetY();
      for (int i = 0; i < size * size; i++) {
         Column column = this.column(pos.getX() + i / size, pos.getZ() + i % size);
         if (!column.solid() || column.feetY() != feetY) return false;
      }
      BlockPos floor = pos.atY(feetY);
      return this.overhead(floor, size) == null && !this.isTaken(floor, size);
   }

   private boolean isCrowded(int minX, int minZ, int size) {
      for (int i = -1; i <= size; i++) {
         if (this.isBuilt(minX + i, minZ - 1) || this.isBuilt(minX + i, minZ + size)
               || this.isBuilt(minX - 1, minZ + i) || this.isBuilt(minX + size, minZ + i)) return true;
      }
      return false;
   }

   private boolean isBuilt(int x, int z) {
      return this.column(x, z).obstacle() == Obstacle.BUILDINGS;
   }

   /** Whether building here would put a wall in front of a door that is already standing. */
   private boolean crowdsADoor(BlockPos pos, int size) {
      return crowdsADoor(this.world, pos, size);
   }

   static boolean crowdsADoor(ServerLevel world, BlockPos pos, int size) {
      for (BlockPos near : BlockPos.betweenClosed(
            pos.offset(-DOOR_ROOM, -1, -DOOR_ROOM), pos.offset(size - 1 + DOOR_ROOM, 2, size - 1 + DOOR_ROOM))) {
         if (world.hasChunkAt(near) && world.getBlockState(near).getBlock() instanceof DoorBlock) return true;
      }
      return false;
   }

   private Column column(int x, int z) {
      return this.columns.computeIfAbsent(ChunkPos.pack(x, z), key -> this.read(x, z));
   }

   private Column read(int x, int z) {
      if (!this.world.hasChunk(x >> 4, z >> 4)) return new Column(this.center.getY(), Obstacle.NOT_LOADED, false, Integer.MAX_VALUE, null);
      int feetY = this.world.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z);
      BlockPos ground = new BlockPos(x, feetY - 1, z);
      BlockState state = this.world.getBlockState(ground);
      Obstacle obstacle = null;
      if (this.isGluedUnder(ground)) {
         obstacle = Obstacle.GLUE;
      } else if (!state.getFluidState().isEmpty() || state.is(BlockTags.ICE)) {
         obstacle = Obstacle.WATER;
      } else if (VillageGround.isPath(state)) {
         obstacle = Obstacle.STREETS;
      } else if (!Groundwork.isNatural(this.world, ground, state)) {
         obstacle = isTree(state) ? Obstacle.TREES : Obstacle.BUILDINGS;
      }

      int gluedFrom = this.gluedAreas.stream().filter(area -> area.minY() >= feetY && area.isInside(x, area.minY(), z))
         .mapToInt(BoundingBox::minY).min().orElse(Integer.MAX_VALUE);
      int skyFrom = this.world.getHeight(Types.WORLD_SURFACE, x, z);
      for (int y = feetY; y < skyFrom; y++) {
         if (y >= gluedFrom) break;
         BlockState above = this.world.getBlockState(ground.atY(y));
         if (!above.isAir() && Glue.holds(this.world, ground.atY(y))) return new Column(feetY, obstacle, solidFloor(state, obstacle), y, Obstacle.GLUE);
         if (!Groundwork.isClearable(above)) {
            return new Column(feetY, obstacle, solidFloor(state, obstacle), y, isTree(above) ? Obstacle.TREES : Obstacle.BUILDINGS);
         }
      }
      return new Column(feetY, obstacle, solidFloor(state, obstacle), gluedFrom, gluedFrom == Integer.MAX_VALUE ? null : Obstacle.GLUE);
   }

   private boolean isGluedUnder(BlockPos ground) {
      for (int down = 0; down < DEEPEST; down++) {
         if (Glue.holds(this.world, ground.below(down))) return true;
      }
      return false;
   }

   private static boolean solidFloor(BlockState state, @Nullable Obstacle obstacle) {
      return state.isSolid() && obstacle != Obstacle.WATER && obstacle != Obstacle.TREES && obstacle != Obstacle.GLUE;
   }

   private static boolean isTree(BlockState state) {
      return state.is(BlockTags.LOGS) || state.getBlock() instanceof LeavesBlock;
   }
}
