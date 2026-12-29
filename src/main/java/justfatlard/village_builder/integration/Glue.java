package justfatlard.village_builder.integration;

import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** What players have glued with Kragle, which a village leaves as it is. Nothing is, where Kragle is not installed. */
public final class Glue {
   private static final boolean KRAGLE = FabricLoader.getInstance().isModLoaded("kragle");

   private Glue() {
   }

   public static boolean holds(ServerLevel world, BlockPos pos) {
      return KRAGLE && KragleGlue.holds(world, pos);
   }

   /** The areas of this world glued whole, the empty air in them too. */
   public static List<BoundingBox> areas(ServerLevel world) {
      return KRAGLE ? KragleGlue.areas(world) : List.of();
   }
}
