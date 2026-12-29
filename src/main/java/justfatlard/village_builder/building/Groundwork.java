package justfatlard.village_builder.building;

import java.util.Arrays;
import justfatlard.village_builder.integration.Glue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What ground a building can be put on, the height it goes at there, and making the ground meet it. */
public final class Groundwork {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");
   private static final int FILL_DEPTH = 3;
   private static final int CLEAR_HEIGHT = 8;
   private static final double SLAB_TOP = 0.5;

   private Groundwork() {
   }

   /** How far apart the highest and lowest of a plot's columns may be, all of which {@link #level} can put right. */
   public static int steepest(int size) {
      return size >= 12 ? FILL_DEPTH : 2;
   }

   /**
    * Ground nobody laid, as far as a block can say. Farmland and paths, whole or slab, stand a pixel
    * short of a full or half block, so asking for one of those leaves them out.
    */
   public static boolean isNatural(ServerLevel world, BlockPos pos, BlockState state) {
      boolean ground = state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
         || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.SNOW_BLOCK);
      if (!ground) return false;
      double top = topOf(world, pos, state);
      return top == 1.0 || top == SLAB_TOP;
   }

   /** What a builder clears away without asking: plants, snow, and the leaves of a tree nobody shaped. */
   public static boolean isClearable(BlockState state) {
      Block block = state.getBlock();
      return state.isAir() || state.canBeReplaced() || block instanceof VegetationBlock || block instanceof MushroomBlock
         || block == Blocks.SNOW || block instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT);
   }

   /** The height a building goes at on a plot: that of its middle column by height, so as little as can be is moved. */
   public static int levelOf(ServerLevel world, int minX, int minZ, int width, int depth) {
      int[] heights = new int[width * depth];
      for (int i = 0; i < heights.length; i++) {
         heights[i] = world.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, minX + i / depth, minZ + i % depth);
      }
      return middle(heights);
   }

   public static int middle(int[] heights) {
      int lowest = Arrays.stream(heights).min().orElseThrow();
      int[] at = new int[Arrays.stream(heights).max().orElseThrow() - lowest + 1];
      for (int height : heights) at[height - lowest]++;
      int height = 0;
      for (int below = at[0]; below <= (heights.length - 1) / 2; below += at[height]) height++;
      return lowest + height;
   }

   /**
    * Brings a plot to the height of {@code origin}: natural ground above it is cut away, hollows
    * below it are filled, and what grows there is cleared. Hollows are filled one block outside the
    * plot as well, so no wall stands over a drop, but never what somebody has glued. Nothing is touched unless all of it is loaded.
    */
   public static boolean level(ServerLevel world, BlockPos origin, int width, int depth) {
      for (int x = -1; x <= width; x++) {
         for (int z = -1; z <= depth; z++) {
            if (!world.hasChunk((origin.getX() + x) >> 4, (origin.getZ() + z) >> 4)) {
               LOGGER.warn("Ground at {} is not all loaded, so none of it was levelled", origin);
               return false;
            }
         }
      }
      for (int x = -1; x <= width; x++) {
         for (int z = -1; z <= depth; z++) {
            BlockPos column = origin.offset(x, 0, z);
            boolean inside = x >= 0 && x < width && z >= 0 && z < depth;
            BlockPos surface = world.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, column).below();
            BlockState top = world.getBlockState(surface);
            if (inside) {
               clear(world, column, surface, top);
            } else if (VillageGround.isPath(top)) {
               continue;
            }
            fill(world, column, surface, top);
         }
      }
      return true;
   }

   private static void clear(ServerLevel world, BlockPos column, BlockPos surface, BlockState top) {
      int highest = Math.max(column.getY() + CLEAR_HEIGHT - 1, surface.getY());
      for (int y = highest; y >= column.getY(); y--) {
         BlockPos pos = column.atY(y);
         BlockState state = world.getBlockState(pos);
         if (!state.isAir() && (isClearable(state) || isNatural(world, pos, state))) {
            world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
         }
      }
      BlockPos floor = column.below();
      BlockState bared = world.getBlockState(floor);
      boolean cut = surface.getY() > floor.getY();
      boolean halfBlock = surface.getY() == floor.getY() && topOf(world, floor, bared) == SLAB_TOP;
      if ((cut || halfBlock) && isNatural(world, floor, bared)) {
         world.setBlock(floor, facing(world, surface, top), Block.UPDATE_CLIENTS);
      }
   }

   private static void fill(ServerLevel world, BlockPos column, BlockPos surface, BlockState top) {
      BlockState facing = facing(world, surface, top);
      BlockState body = facing.is(BlockTags.SUBSTRATE_OVERWORLD) ? Blocks.DIRT.defaultBlockState()
         : facing.is(Blocks.SAND) ? Blocks.SANDSTONE.defaultBlockState()
         : facing.is(Blocks.RED_SAND) ? Blocks.RED_SANDSTONE.defaultBlockState()
         : Blocks.COBBLESTONE.defaultBlockState();
      int floor = column.getY() - 1;
      for (int y = floor; y > floor - FILL_DEPTH; y--) {
         BlockPos pos = column.atY(y);
         if (Glue.holds(world, pos)) break;
         BlockState state = world.getBlockState(pos);
         if (!state.isAir() && !state.canBeReplaced()) {
            boolean halfBlock = y < floor && isNatural(world, pos, state) && topOf(world, pos, state) == SLAB_TOP;
            if (halfBlock) world.setBlock(pos, body, Block.UPDATE_CLIENTS);
            break;
         }
         world.setBlock(pos, y == floor ? facing : body, Block.UPDATE_CLIENTS);
      }
   }

   /** What moved ground is faced with: what lay on top of it, or cobblestone where that was no soil or sand. */
   private static BlockState facing(ServerLevel world, BlockPos surface, BlockState top) {
      if (!isNatural(world, surface, top)) return Blocks.COBBLESTONE.defaultBlockState();
      if (topOf(world, surface, top) == SLAB_TOP) return Blocks.GRASS_BLOCK.defaultBlockState();
      boolean loose = top.is(Blocks.SAND) || top.is(Blocks.RED_SAND);
      return loose || top.is(BlockTags.SUBSTRATE_OVERWORLD) ? top.getBlock().defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
   }

   private static double topOf(ServerLevel world, BlockPos pos, BlockState state) {
      VoxelShape shape = state.getCollisionShape(world, pos);
      return shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y);
   }
}
