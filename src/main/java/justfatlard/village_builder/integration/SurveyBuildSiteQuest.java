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
         requesterName + ": \"I'd like to put the next building near " + loc + ". Would you walk over there and see if there's enough "
            + "room?\"",
         requesterName + ": \"There's some empty ground near " + loc + ". Would you go and have a look at it, and tell me if we "
            + "could build there?\"",
         requesterName + ": \"Before I build anything near " + loc + ", I need somebody to go and look at the ground. Would you "
            + "do that for me?\"",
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
         "Thank you! If you want the next building there, put the flag I gave you on that spot, and I'll build on it.",
         "Thank you for looking! Put the flag I gave you wherever you want the next building to go.",
         "That sounds good! Put my flag down there, and that's where I'll build next.",
         "Thank you! You can pick the spot yourself: put the flag down, and I'll build there next."
      };
      justfatlard.village_quests.util.VillagerVoice.queue(player, this.getVillagerUuid(), requesterName,
			responses[ThreadLocalRandom.current().nextInt(responses.length)]);
      this.completed = true;
   }
}
