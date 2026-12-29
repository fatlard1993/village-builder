package justfatlard.village_builder.integration;

import java.util.List;
import justfatlard.kragle.api.KragleApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Compiled against Kragle, and only loaded where it is installed: everybody else asks {@link Glue}. */
final class KragleGlue {
   private KragleGlue() {
   }

   static boolean holds(ServerLevel world, BlockPos pos) {
      return !KragleApi.gluedBy(world, pos).isEmpty();
   }

   static List<BoundingBox> areas(ServerLevel world) {
      String dimension = world.dimension().identifier().toString();
      return KragleApi.areas(world.getServer()).stream().filter(area -> area.dimension().equals(dimension))
         .map(area -> new BoundingBox(area.minX(), area.minY(), area.minZ(), area.maxX(), area.maxY(), area.maxZ())).toList();
   }
}
