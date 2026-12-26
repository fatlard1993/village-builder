package justfatlard.village_builder.integration;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import justfatlard.village_builder.Main;
import justfatlard.village_quests.quest.VillagerQuest;
import justfatlard.village_quests.util.InventoryHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

public class RushSuppliesQuest extends VillagerQuest {
   private static final int MINUTES = 5;

   private final Item requiredItem;
   private final int requiredAmount;
   private final BlockPos tablePos;
   private boolean late = false;

   public RushSuppliesQuest(String requesterName, UUID villagerUuid, Item item, int amount, BlockPos tablePos) {
      super(QuestType.TIME_SENSITIVE, requesterName, villagerUuid, 20);
      this.requiredItem = item;
      this.requiredAmount = amount;
      this.tablePos = tablePos;
   }

   @Override
   public String getDescription() {
      String itemName = requiredItem.getName(requiredItem.getDefaultInstance()).getString().toLowerCase();
      String[] asks = {
         "Construction stops today without " + requiredAmount + " " + itemName + ". Five minutes, before they all wander off.",
         "We're out of " + itemName + " and the crew is standing idle. " + requiredAmount + " of it, inside five minutes.",
         "I'm not in the habit of rushing people. But I need " + requiredAmount + " " + itemName + " in five minutes.",
      };
      return requesterName + ": \"" + asks[ThreadLocalRandom.current().nextInt(asks.length)] + "\"";
   }

   @Override
   public String getObjective() {
      String itemName = requiredItem.getName(requiredItem.getDefaultInstance()).getString().toLowerCase();
      return "Bring " + requiredAmount + " " + itemName + " to " + requesterName + " within " + MINUTES + " minutes. Late still helps, but not as much";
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
   public void onAccept(ServerPlayer player) {
      this.initStartTick(player.level().getServer().getTickCount());
   }

   /** Late goods are still goods. What the rush was worth is what runs out. */
   private boolean isLate(ServerPlayer player) {
      return this.startTick >= 0 && player.level().getServer().getTickCount() - this.startTick > MINUTES * 60 * 20;
   }

   @Override
   public boolean checkCompletion(ServerPlayer player) {
      this.late = isLate(player);
      return InventoryHelper.countItem(player.getInventory(), requiredItem) >= requiredAmount;
   }

   @Override
   public int getReputationShift() {
      return this.late ? super.getReputationShift() / 4 : super.getReputationShift();
   }

   @Override
   public void onComplete(ServerPlayer player) {
      InventoryHelper.removeItem(player.getInventory(), requiredItem, requiredAmount);
      if (player.level() instanceof ServerLevel world) {
         Main.villages(world).addMaterialToVillage(world, tablePos, requiredItem, requiredAmount);
      }
      String[] responses = this.late ? new String[]{
         "The crew's gone home. It'll go to use tomorrow, though. Thanks for coming back with it.",
         "Missed them. Still, it's in the stores now, and that's something."
      } : new String[]{
         "That's it. Thank you. The crew gets back to work now.",
         "I thought I'd have to push the schedule. You saved it.",
         "Put it down, get paid. That's the kind of work I respect."
      };
      justfatlard.village_quests.util.VillagerVoice.queue(player, this.getVillagerUuid(), requesterName,
			responses[ThreadLocalRandom.current().nextInt(responses.length)]);
      this.completed = true;
   }
}
