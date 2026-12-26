package justfatlard.village_builder.integration;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import justfatlard.village_builder.Main;
import justfatlard.village_quests.quest.VillagerQuest;
import justfatlard.village_quests.util.InventoryHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public class SurveyBuildSiteQuest extends VillagerQuest {
   private static final int REACH = 8;

   private final BlockPos surveyTarget;
   private boolean walked = false;

   public SurveyBuildSiteQuest(String requesterName, UUID villagerUuid, BlockPos surveyTarget) {
      super(QuestType.VILLAGE_DEVELOPMENT, requesterName, villagerUuid, 10);
      this.surveyTarget = surveyTarget;
   }

   @Override
   public String getDescription() {
      String loc = surveyTarget.toShortString();
      String[] descriptions = {
         requesterName + ": \"I've got my eye on a spot near " + loc + " for the next building. Can you check if the ground's solid and there's room?\"",
         requesterName + ": \"There's a clearing around " + loc + " that might work. Walk it for me, tell me if it's right.\"",
         requesterName + ": \"I need someone to look at " + loc + " before I commit to building there. Does it seem stable?\"",
      };
      return descriptions[ThreadLocalRandom.current().nextInt(descriptions.length)];
   }

   @Override
   public String getObjective() {
      return this.walked
         ? "You've walked the site. Go back and tell " + requesterName
         : "Walk the site near " + surveyTarget.toShortString() + ", then tell " + requesterName;
   }

   @Override
   public boolean whileCarried(ServerPlayer player) {
      if (this.walked) return false;
      this.walked = player.blockPosition().closerThan(surveyTarget, REACH);
      return this.walked;
   }

   @Override
   public boolean checkCompletion(ServerPlayer player) {
      return this.walked;
   }

   @Override
   public void onComplete(ServerPlayer player) {
      InventoryHelper.give(player, new ItemStack(Main.BUILDERS_FLAG_ITEM, 1));
      String[] responses = {
         "Good ground. Good sight lines. Use the flag I gave you to stake the spot. I'll build there next.",
         "Solid enough. Mark it with that flag if it's where you want the next build. I'll trust your eye.",
         "Sounds promising. Plant the flag and I'll know where to break ground.",
         "That works. If you want to claim the site, stake it. I'll see what goes up there."
      };
      justfatlard.village_quests.util.VillagerVoice.queue(player, this.getVillagerUuid(), requesterName,
			responses[ThreadLocalRandom.current().nextInt(responses.length)]);
      this.completed = true;
   }
}
