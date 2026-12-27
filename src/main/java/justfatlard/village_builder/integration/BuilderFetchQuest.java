package justfatlard.village_builder.integration;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_quests.quest.VillagerQuest;
import justfatlard.village_quests.util.InventoryHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

public class BuilderFetchQuest extends VillagerQuest {
   private final Item requiredItem;
   private final int requiredAmount;
   private final BlockPos tablePos;

   public BuilderFetchQuest(String requesterName, UUID villagerUuid, Item item, int amount, BlockPos tablePos) {
      super(QuestType.FETCH, requesterName, villagerUuid, 12);
      this.requiredItem = item;
      this.requiredAmount = amount;
      this.tablePos = tablePos;
   }

   @Override
   public String getDescription() {
      String itemName = requiredItem.getName(requiredItem.getDefaultInstance()).getString().toLowerCase();
      String[] asks = {
         "We don't have enough " + itemName + " for the next building. Would you bring me some?",
         "I can't start building until I have more " + itemName + ". Would you bring me " + requiredAmount + "?",
         "I know what we're building next, but we've run out of " + itemName + ". Would you help me get some?",
         "Do you have " + requiredAmount + " " + itemName + " you could give me? We need it for the next building."
      };
      return requesterName + ": \"" + asks[ThreadLocalRandom.current().nextInt(asks.length)] + "\"";
   }

   @Override
   public String getObjective() {
      String itemName = requiredItem.getName(requiredItem.getDefaultInstance()).getString().toLowerCase();
      return "Bring " + requiredAmount + " " + itemName + " for the next building";
   }

   @Override
   public Item getSubmissionItem() {
      return requiredItem;
   }

   @Override
   public int getSubmissionAmount() {
      return requiredAmount;
   }

   @Override
   public boolean checkCompletion(ServerPlayer player) {
      return InventoryHelper.countItem(player.getInventory(), requiredItem) >= requiredAmount;
   }

   @Override
   public void onComplete(ServerPlayer player) {
      InventoryHelper.removeItem(player.getInventory(), requiredItem, requiredAmount);
      if (player.level() instanceof ServerLevel world) {
         Main.villages(world).addMaterialToVillage(world, tablePos, requiredItem, requiredAmount, player);
      }
      String[] responses = {
         "Thank you! That's just what we needed.",
         "Thank you! I'll use this in the next building.",
         "Thank you! We've been waiting for this.",
         "Thank you! I'll put it with the rest.",
         "Thank you! Now we're closer to starting."
      };
      justfatlard.village_quests.util.VillagerVoice.queue(player, this.getVillagerUuid(), requesterName,
			responses[ThreadLocalRandom.current().nextInt(responses.length)]);
      this.completed = true;
   }
}
