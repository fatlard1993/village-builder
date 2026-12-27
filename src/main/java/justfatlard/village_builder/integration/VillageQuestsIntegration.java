package justfatlard.village_builder.integration;

import java.lang.reflect.Method;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VillageQuestsIntegration {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");
   public static final boolean AVAILABLE;
   private static Method getVillageNameMethod;
   private static Method getPlayerReputationMethod;
   private static Method thankPlayerMethod;
   private static Method modifyPlayerReputationMethod;
   private static Method takeSuppliesMethod;
   private static Method giveSuppliesMethod;
   private static Method suppliesOwedMethod;

   public static String getVillageName(BlockPos villageCenter) {
      if (AVAILABLE && getVillageNameMethod != null) {
         try {
            if (getVillageNameMethod.invoke(null, villageCenter) instanceof String name && !name.isEmpty()) {
               return name;
            }
         } catch (Exception var3) {
            LOGGER.warn("Failed to get village name; village-quests API may have changed: {}", var3.getMessage());
         }

         return null;
      } else {
         return null;
      }
   }

   public static int getPlayerReputation(ServerPlayer player, BlockPos villageCenter) {
      if (AVAILABLE && getPlayerReputationMethod != null) {
         try {
            if (getPlayerReputationMethod.invoke(null, player, villageCenter) instanceof Integer rep) {
               return rep;
            }
         } catch (Exception var4) {
            LOGGER.warn("Failed to get player reputation; village-quests API may have changed: {}", var4.getMessage());
         }

         return 0;
      } else {
         return 0;
      }
   }

   public static boolean modifyPlayerReputation(ServerPlayer player, BlockPos villageCenter, int amount, String reason) {
      if (AVAILABLE && modifyPlayerReputationMethod != null) {
         try {
            modifyPlayerReputationMethod.invoke(null, player, villageCenter, amount, reason);
            return true;
         } catch (Exception var5) {
            LOGGER.warn("Failed to modify player reputation; village-quests API may have changed: {}", var5.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   /** Thanks a player who may not be on. A Village Quests too old to do that thanks nobody. */
   public static void thankPlayer(ServerLevel world, UUID player, BlockPos villageCenter, int points) {
      if (thankPlayerMethod == null || player == null) return;
      try {
         thankPlayerMethod.invoke(null, world, player, villageCenter, points);
      } catch (ReflectiveOperationException e) {
         LOGGER.warn("Could not have the village thank a player: {}", e.toString());
      }
   }

   /**
    * Charges for what a player took out of the stores, or returns it if negative. Taking uses up their
    * goodwill and is owed after that; a Village Quests too old to keep what is owed takes it all off.
    */
   public static boolean chargeForSupplies(ServerPlayer player, BlockPos villageCenter, int points) {
      if (takeSuppliesMethod == null) return modifyPlayerReputation(player, villageCenter, -points, "Took items from Builder's Table");
      try {
         if (points > 0) takeSuppliesMethod.invoke(null, player, villageCenter, points);
         else giveSuppliesMethod.invoke(null, player, villageCenter, -points, 0);
         return true;
      } catch (ReflectiveOperationException e) {
         LOGGER.warn("Failed to charge for supplies; village-quests API may have changed: {}", e.getMessage());
         return false;
      }
   }

   /** Whether a player has taken more from a village than the goodwill they had there. */
   public static boolean owesSupplies(ServerPlayer player, BlockPos villageCenter) {
      if (suppliesOwedMethod == null) return false;
      try {
         return (int) suppliesOwedMethod.invoke(null, player, villageCenter) > 0;
      } catch (ReflectiveOperationException e) {
         LOGGER.warn("Failed to ask what is owed for supplies; village-quests API may have changed: {}", e.getMessage());
         return false;
      }
   }

   static {
      boolean loaded = false;
      if (FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) {
         try {
            Class<?> villageAPI = Class.forName("justfatlard.village_quests.api.VillageQuestsAPI");

            try {
               getVillageNameMethod = villageAPI.getMethod("getVillageName", BlockPos.class);
            } catch (NoSuchMethodException var5) {
               LOGGER.warn("village-quests: getVillageName not found; village names unavailable");
            }

            try {
               getPlayerReputationMethod = villageAPI.getMethod("getPlayerReputation", ServerPlayer.class, BlockPos.class);
            } catch (NoSuchMethodException var4) {
               LOGGER.warn("village-quests: getPlayerReputation not found; reputation checks unavailable");
            }

            try {
               modifyPlayerReputationMethod = villageAPI.getMethod("modifyPlayerReputation", ServerPlayer.class, BlockPos.class, int.class, String.class);
            } catch (NoSuchMethodException var3) {
               LOGGER.warn("village-quests: modifyPlayerReputation not found; reputation modification unavailable");
            }

            try {
               Method take = villageAPI.getMethod("takeSupplies", ServerPlayer.class, BlockPos.class, int.class);
               giveSuppliesMethod = villageAPI.getMethod("giveSupplies", ServerPlayer.class, BlockPos.class, int.class, int.class);
               suppliesOwedMethod = villageAPI.getMethod("suppliesOwed", ServerPlayer.class, BlockPos.class);
               takeSuppliesMethod = take;
            } catch (NoSuchMethodException old) {
               LOGGER.warn("village-quests: supplies cannot be owed; update it, or taking a lot from a Builder's Table makes an enemy");
            }

            try {
               thankPlayerMethod = villageAPI.getMethod("thankPlayer", ServerLevel.class, UUID.class, BlockPos.class, int.class);
            } catch (NoSuchMethodException old) {
               LOGGER.warn("village-quests: nobody can be thanked for a building; update it for that");
            }

            loaded = true;
            LOGGER.info("village-quests integration loaded (names: {}, reputation: {})", getVillageNameMethod != null, modifyPlayerReputationMethod != null);
         } catch (ClassNotFoundException var6) {
            LOGGER.warn("village-quests mod is installed but its API class was not found; integration disabled.");
         } catch (Exception var7) {
            LOGGER.warn("village-quests mod detected but API unavailable: {}", var7.getMessage());
         }
      }

      AVAILABLE = loaded;
   }
}
