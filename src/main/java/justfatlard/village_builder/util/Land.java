package justfatlard.village_builder.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Land the game has finished making. {@code hasChunk} says yes to land that has only been asked for, and
 * reading a block of that holds the whole server until it is made.
 */
public final class Land {
   /** A block put down asks after the ones beside it, and the fill round a plot is a block outside it already. */
   private static final int BESIDE = 2;

   private Land() {
   }

   public static boolean isReady(ServerLevel world, BlockPos pos) {
      return isReady(world, pos.getX() >> 4, pos.getZ() >> 4);
   }

   public static boolean isReady(ServerLevel world, int chunkX, int chunkZ) {
      return world.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
   }

   /** Whether a block can be put down here with nothing beside it to wait for. */
   public static boolean isReadyToBuild(ServerLevel world, int x, int z) {
      return isReadyToBuild(world, x, z, 1, 1);
   }

   public static boolean isReadyToBuild(ServerLevel world, int minX, int minZ, int width, int depth) {
      for (int chunkX = minX - BESIDE >> 4; chunkX <= minX + width - 1 + BESIDE >> 4; chunkX++) {
         for (int chunkZ = minZ - BESIDE >> 4; chunkZ <= minZ + depth - 1 + BESIDE >> 4; chunkZ++) {
            if (!isReady(world, chunkX, chunkZ)) return false;
         }
      }
      return true;
   }
}
