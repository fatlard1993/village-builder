package justfatlard.village_builder.building;

import justfatlard.village_builder.util.Land;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import justfatlard.village_builder.integration.Glue;
import justfatlard.village_builder.village.VillageDataManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;

/**
 * The ground about a village as somebody walking it finds it, read once from the loaded chunks:
 * which columns can be stood on, which of them are the town's streets, and the way from a doorstep
 * to the nearest street. With no street in reach, the village's centre stands in for one.
 */
public final class VillageGround {
   private static final int RADIUS = 72;
   private static final int SIDE = RADIUS * 2 + 1;
   /** Fewer path blocks together than this are a doorstep out of some house's template, leading nowhere. */
   private static final int SMALLEST_STREET = 10;
   private static final int CENTER_REACH = 2;

   private static final int STEP_COST = 10;
   private static final int TURN_COST = 5;
   private static final int CLIMB_COST = 8;
   private static final int UNPAVABLE_COST = 5;

   private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
   /** What Snow Path, where it is installed, lays a snowy village's streets in. */
   private static final Identifier SNOW_PATH = Identifier.fromNamespaceAndPath("snow-path-justfatlard", "snow_path");
   private static final Set<Block> STREET_BLOCKS = Stream.concat(
      Stream.of(Blocks.DIRT_PATH, Blocks.SMOOTH_SANDSTONE),
      BuiltInRegistries.BLOCK.getOptional(SNOW_PATH).stream()
   ).collect(Collectors.toUnmodifiableSet());
   private static final Set<Block> PAVABLE = Set.of(
      Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.PODZOL, Blocks.MYCELIUM,
      Blocks.SAND, Blocks.RED_SAND, Blocks.SNOW_BLOCK
   );
   private static final Set<Block> OTHER_GROUND = Set.of(Blocks.GRAVEL, Blocks.SANDSTONE, Blocks.COBBLESTONE, Blocks.MOSS_BLOCK);

   /** Where somebody stands on leaving a building: {@code at} is where their feet are, {@code out} the way they are facing. */
   public record Doorstep(BlockPos at, Direction out) {
   }

   /** The ground a building stands on, which no way to its door may cross. */
   public record Plot(int minX, int minZ, int width, int depth) {
      boolean contains(int x, int z) {
         return x >= this.minX && x < this.minX + this.width && z >= this.minZ && z < this.minZ + this.depth;
      }

      /** The middle of each side, for a building with no door to say where its front is. */
      List<Doorstep> sides(int y) {
         int midX = this.minX + this.width / 2;
         int midZ = this.minZ + this.depth / 2;
         return List.of(
            new Doorstep(new BlockPos(midX, y, this.minZ - 1), Direction.NORTH),
            new Doorstep(new BlockPos(this.minX + this.width, y, midZ), Direction.EAST),
            new Doorstep(new BlockPos(midX, y, this.minZ + this.depth), Direction.SOUTH),
            new Doorstep(new BlockPos(this.minX - 1, y, midZ), Direction.WEST)
         );
      }
   }

   /** The columns walked from a doorstep to the street, both ends included. */
   public record Route(List<BlockPos> columns, int cost, Block surface) {
   }

   private enum Footing { NONE, UNPAVABLE, PAVABLE, STREET_BLOCK }

   private final ServerLevel world;
   private final Block path;
   private final int originX;
   private final int originZ;
   private final int[] feetY = new int[SIDE * SIDE];
   private final Footing[] footing = new Footing[SIDE * SIDE];
   private final boolean[] street = new boolean[SIDE * SIDE];
   private final boolean[] goal;
   private final boolean[] reachesGoal = new boolean[SIDE * SIDE];

   public VillageGround(ServerLevel world, BlockPos around, BlockPos villageCenter) {
      this.world = world;
      this.path = pathIn(world, villageCenter);
      this.originX = around.getX() - RADIUS;
      this.originZ = around.getZ() - RADIUS;
      this.survey();
      this.goal = this.findStreets() ? this.street : this.aroundCenter(villageCenter);
      this.floodFromGoal();
   }

   /** What a village lays where the game would lay dirt path: Snow Path's own in a snowy one, where that mod is installed. */
   static Block pathIn(ServerLevel world, BlockPos villageCenter) {
      if (!VillageDataManager.getVillageBiome(world, villageCenter).equals("snowy")) return Blocks.DIRT_PATH;
      return BuiltInRegistries.BLOCK.getOptional(SNOW_PATH).orElse(Blocks.DIRT_PATH);
   }

   /** Whether a block is one that streets and the ways to them are laid in. */
   public static boolean isPath(BlockState state) {
      return STREET_BLOCKS.contains(state.getBlock());
   }

   public boolean isStreet(int x, int z) {
      int column = this.column(x, z);
      return column >= 0 && this.street[column];
   }

   /** Whether somebody can stand here having walked from the street: not a roof, a cliff top or the far side of water. */
   public boolean isWalkedTo(BlockPos feet) {
      int column = this.column(feet.getX(), feet.getZ());
      return column >= 0 && this.reachesGoal[column] && this.feetY[column] == feet.getY();
   }

   /** Whether there is anywhere walked to from the street in this box of columns, edges included. */
   public boolean isAnyWalkedTo(int minX, int minZ, int maxX, int maxZ) {
      for (int x = Math.max(minX, this.originX); x <= Math.min(maxX, this.originX + SIDE - 1); x++) {
         for (int z = Math.max(minZ, this.originZ); z <= Math.min(maxZ, this.originZ + SIDE - 1); z++) {
            if (this.reachesGoal[this.column(x, z)]) return true;
         }
      }
      return false;
   }

   /** False where there is neither a street nor ground by the centre, so nothing can be said to be walked to. */
   public boolean isWalkable() {
      for (boolean from : this.goal) if (from) return true;
      return false;
   }

   /** Whether somebody stepping out at the doorstep finds ground to stand on, no more than a block up or down. */
   public boolean opensOnto(Doorstep doorstep) {
      int column = this.column(doorstep.at().getX(), doorstep.at().getZ());
      return column >= 0 && this.footing[column] != Footing.NONE
         && Math.abs(this.feetY[column] - doorstep.at().getY()) <= 1;
   }

   /** The cheapest way from a doorstep to the street round the building's own plot, or null if there is none. */
   public Route route(Doorstep doorstep, Plot plot) {
      if (!this.opensOnto(doorstep) || plot.contains(doorstep.at().getX(), doorstep.at().getZ())) return null;
      int start = this.column(doorstep.at().getX(), doorstep.at().getZ());
      if (!this.reachesGoal[start]) return null;

      // A state is a column and the way it was entered, so that turning has a price and paths run straight.
      int[] cost = new int[SIDE * SIDE * SIDES.length];
      int[] cameFrom = new int[cost.length];
      Arrays.fill(cost, Integer.MAX_VALUE);
      PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
      int first = start * SIDES.length + sideIndex(doorstep.out());
      cost[first] = 0;
      cameFrom[first] = -1;
      open.add(new long[]{0, first});

      while (!open.isEmpty()) {
         long[] next = open.poll();
         int state = (int) next[1];
         if (next[0] > cost[state]) continue;
         int column = state / SIDES.length;
         if (this.goal[column]) return this.trace(state, cameFrom, cost[state]);

         for (int side = 0; side < SIDES.length; side++) {
            int neighbour = this.step(column, SIDES[side]);
            if (neighbour < 0 || plot.contains(this.x(neighbour), this.z(neighbour))) continue;
            int climb = Math.abs(this.feetY[neighbour] - this.feetY[column]);
            int total = cost[state] + STEP_COST + climb * CLIMB_COST
               + (side == state % SIDES.length ? 0 : TURN_COST)
               + (this.footing[neighbour] == Footing.UNPAVABLE ? UNPAVABLE_COST : 0);
            int entered = neighbour * SIDES.length + side;
            if (total < cost[entered]) {
               cost[entered] = total;
               cameFrom[entered] = state;
               open.add(new long[]{total, entered});
            }
         }
      }
      return null;
   }

   /** Lays the route in the street's own surface, over soil and sand and never over anything built or glued. */
   public void pave(Route route) {
      for (BlockPos column : route.columns()) {
         BlockPos feet = this.world.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, column);
         if (!PAVABLE.contains(this.world.getBlockState(feet.below()).getBlock()) || Glue.holds(this.world, feet.below())) continue;
         for (BlockPos above : List.of(feet.above(), feet)) {
            this.clearPlant(above);
         }
         this.world.setBlock(feet.below(), route.surface().defaultBlockState(), Block.UPDATE_CLIENTS);
      }
   }

   /**
    * Carries a route's surface on over a building's own yard, once it stands. The columns are given
    * at foot level, since the height of one under the eaves is the roof's.
    */
   public void paveYard(Route route, List<BlockPos> yard) {
      for (BlockPos feet : yard) {
         if (!PAVABLE.contains(this.world.getBlockState(feet.below()).getBlock()) || !this.isOpen(feet)) continue;
         this.clearPlant(feet.above());
         this.clearPlant(feet);
         this.world.setBlock(feet.below(), route.surface().defaultBlockState(), Block.UPDATE_CLIENTS);
      }
   }

   /** Clears only what grows: a torch or a carpet by the door is the house's. */
   private void clearPlant(BlockPos pos) {
      BlockState state = this.world.getBlockState(pos);
      if ((state.getBlock() instanceof VegetationBlock || state.is(Blocks.SNOW)) && !Glue.holds(this.world, pos)) {
         this.world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
      }
   }

   private void survey() {
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (int column = 0; column < this.footing.length; column++) {
         int x = this.x(column);
         int z = this.z(column);
         this.footing[column] = Footing.NONE;
         if (!Land.isReadyToBuild(this.world, x, z)) continue;
         int y = this.world.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z);
         this.feetY[column] = y;
         Footing found = footingOf(this.world.getBlockState(pos.set(x, y - 1, z)));
         if (found != Footing.NONE && this.isOpen(pos.set(x, y, z)) && this.isOpen(pos.set(x, y + 1, z))) {
            this.footing[column] = found;
         }
      }
   }

   private boolean isOpen(BlockPos pos) {
      return this.world.getBlockState(pos).getCollisionShape(this.world, pos).isEmpty();
   }

   private static Footing footingOf(BlockState surface) {
      Block block = surface.getBlock();
      if (STREET_BLOCKS.contains(block)) return Footing.STREET_BLOCK;
      if (PAVABLE.contains(block)) return Footing.PAVABLE;
      boolean ground = OTHER_GROUND.contains(block) || surface.is(BlockTags.BASE_STONE_OVERWORLD);
      return ground ? Footing.UNPAVABLE : Footing.NONE;
   }

   /**
    * Marks every run of path blocks big enough to be a street. A street lies in the ground, so it
    * has soil or sand beside it; a flat smooth sandstone roof has none.
    */
   private boolean findStreets() {
      boolean any = false;
      boolean[] seen = new boolean[this.footing.length];
      for (int from = 0; from < this.footing.length; from++) {
         if (seen[from] || this.footing[from] != Footing.STREET_BLOCK) continue;
         List<Integer> run = new ArrayList<>(List.of(from));
         boolean inGround = false;
         seen[from] = true;
         for (int i = 0; i < run.size(); i++) {
            int column = run.get(i);
            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  int beside = this.column(this.x(column) + dx, this.z(column) + dz);
                  if (beside < 0 || Math.abs(this.feetY[beside] - this.feetY[column]) > 1) continue;
                  if (this.footing[beside] == Footing.PAVABLE) inGround = true;
                  if (this.footing[beside] == Footing.STREET_BLOCK && !seen[beside]) {
                     seen[beside] = true;
                     run.add(beside);
                  }
               }
            }
         }
         if (inGround && run.size() >= SMALLEST_STREET) {
            any = true;
            for (int column : run) this.street[column] = true;
         }
      }
      return any;
   }

   private boolean[] aroundCenter(BlockPos center) {
      boolean[] around = new boolean[this.footing.length];
      for (int dx = -CENTER_REACH; dx <= CENTER_REACH; dx++) {
         for (int dz = -CENTER_REACH; dz <= CENTER_REACH; dz++) {
            int column = this.column(center.getX() + dx, center.getZ() + dz);
            if (column >= 0 && this.footing[column] != Footing.NONE) around[column] = true;
         }
      }
      return around;
   }

   private void floodFromGoal() {
      ArrayDeque<Integer> open = new ArrayDeque<>();
      for (int column = 0; column < this.goal.length; column++) {
         if (this.goal[column]) {
            this.reachesGoal[column] = true;
            open.add(column);
         }
      }
      while (!open.isEmpty()) {
         int column = open.poll();
         for (Direction side : SIDES) {
            int neighbour = this.step(column, side);
            if (neighbour >= 0 && !this.reachesGoal[neighbour]) {
               this.reachesGoal[neighbour] = true;
               open.add(neighbour);
            }
         }
      }
   }

   private Route trace(int last, int[] cameFrom, int cost) {
      List<BlockPos> columns = new ArrayList<>();
      for (int state = last; state >= 0; state = cameFrom[state]) {
         int column = state / SIDES.length;
         columns.add(new BlockPos(this.x(column), this.feetY[column], this.z(column)));
      }
      Collections.reverse(columns);
      Block surface = this.world.getBlockState(columns.getLast().below()).getBlock();
      if (!STREET_BLOCKS.contains(surface)) {
         surface = surface == Blocks.SAND ? Blocks.SMOOTH_SANDSTONE : Blocks.DIRT_PATH;
      }
      if (surface == Blocks.DIRT_PATH) surface = this.path;
      return new Route(columns, cost, surface);
   }

   /** The column one step over, or -1 if it cannot be walked to from here. */
   private int step(int column, Direction side) {
      int neighbour = this.column(this.x(column) + side.getStepX(), this.z(column) + side.getStepZ());
      return neighbour >= 0 && this.footing[neighbour] != Footing.NONE
         && Math.abs(this.feetY[neighbour] - this.feetY[column]) <= 1 ? neighbour : -1;
   }

   private static int sideIndex(Direction direction) {
      return Arrays.asList(SIDES).indexOf(direction);
   }

   private int column(int x, int z) {
      int dx = x - this.originX;
      int dz = z - this.originZ;
      return dx < 0 || dx >= SIDE || dz < 0 || dz >= SIDE ? -1 : dx * SIDE + dz;
   }

   private int x(int column) {
      return this.originX + column / SIDE;
   }

   private int z(int column) {
      return this.originZ + column % SIDE;
   }
}
