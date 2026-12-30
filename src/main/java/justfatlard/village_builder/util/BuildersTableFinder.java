package justfatlard.village_builder.util;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.village.VillageData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;

public class BuildersTableFinder {
   private static final int REACH = 64;

   /**
    * The table of the village this place is in: the nearest within reach, or else the one whose village
    * has a building within reach. The table follows each new building, so a town that has grown keeps it
    * further than that from some of its own people.
    */
   public static BlockPos tableFor(ServerLevel world, BlockPos pos) {
      BlockPos nearest = findNearestBuildersTable(world, pos, REACH);
      if (nearest != null) return nearest;

      BlockPos table = null;
      double closest = REACH;
      for (VillageData village : Main.villages(world).getVillages()) {
         BlockPos center = village.getVillageCenter();
         if (Land.isReady(world, center) && !world.getBlockState(center).is(Main.BUILDERS_TABLE_BLOCK)) continue;
         for (VillageData.BuiltStructure built : village.getBuiltStructures()) {
            double away = Math.hypot(built.pos().getX() - pos.getX(), built.pos().getZ() - pos.getZ());
            if (away > closest) continue;
            closest = away;
            table = center;
         }
      }
      return table;
   }

   /** The Builders of the village whose table this is: those near it, and those elsewhere in the same town. */
   public static List<Villager> buildersOf(ServerLevel world, BlockPos table) {
      return villagersOf(world, table, v -> v.getVillagerData().profession().is(Main.BUILDER_KEY));
   }

   /** Everybody in that village, across the whole town. */
   public static List<Villager> villagersOf(ServerLevel world, BlockPos table) {
      return villagersOf(world, table, v -> true);
   }

   private static List<Villager> villagersOf(ServerLevel world, BlockPos table, Predicate<Villager> wanted) {
      AABB near = new AABB(table).inflate(REACH);
      AABB town = near;
      for (VillageData village : Main.villages(world).getVillages()) {
         if (!village.getVillageCenter().equals(table)) continue;
         for (VillageData.BuiltStructure built : village.getBuiltStructures()) town = town.minmax(new AABB(built.pos()).inflate(REACH));
      }
      return world.getEntitiesOfClass(Villager.class, town, v -> wanted.test(v)
         && (near.intersects(v.getBoundingBox()) || table.equals(tableFor(world, v.blockPosition()))));
   }

   public static BlockPos findNearestBuildersTable(ServerLevel world, BlockPos center, int radius) {
      PoiManager poiStorage = world.getPoiManager();
      Optional<BlockPos> nearest = poiStorage.findClosest(poi -> poi.is(Main.BUILDERS_TABLE_POI_KEY), center, radius, Occupancy.ANY);
      return nearest.orElse(null);
   }
}
