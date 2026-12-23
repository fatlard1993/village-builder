package justfatlard.village_builder.block;

import justfatlard.village_builder.Main;
import justfatlard.village_builder.util.VillageDimensions;
import justfatlard.village_builder.village.GiftWorth;
import justfatlard.village_builder.village.VillageData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import net.minecraft.world.level.block.sounds.BlockSoundSets;
public class BuildersTableBlock extends Block implements EntityBlock {
   public BuildersTableBlock() {
      super(Properties.of().setId(Main.BUILDERS_TABLE_BLOCK_KEY).strength(2.5F).sound(BlockSoundSets.WOOD));
   }

   @Override
   public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return new BuildersTableBlockEntity(pos, state);
   }

   /**
    * Whoever breaks a village's only table has taken its stores, and pays for them as if by hand.
    * One lost any other way spills nothing, or blowing it up would take them for free: the village
    * keeps them for its next table.
    */
   public static void brokenBy(ServerPlayer player, ServerLevel world, BlockPos pos) {
      VillageData village = Main.villages(world).getVillageCenteredAt(pos);
      if (village == null || !village.hasStock() || Main.villages(world).hasOtherTablesInVillage(world, pos)) return;
      long cost = 0;
      for (ItemStack stack : village.getInventoryStacks()) {
         if (stack.isEmpty()) continue;
         cost += GiftWorth.standingToTake(stack);
         world.addFreshEntity(new ItemEntity(world, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack.copy()));
      }
      village.clearMaterials();
      Main.villages(world).markPersistentDirty();
      BuildersTableBlockEntity.charge(player, pos, GiftWorth.points(cost));
   }

   @Override
   protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
      if (!world.isClientSide() && player instanceof ServerPlayer serverPlayer) {
         if (!VillageDimensions.isVillageWorld(world)) {
            serverPlayer.sendSystemMessage(Component.translatable("message.village-builder.wrong_dimension"));
            return InteractionResult.CONSUME;
         }
         if (world.getBlockEntity(pos) instanceof BuildersTableBlockEntity buildersTable) {
            buildersTable.openScreen(serverPlayer);
         }
      }
      return InteractionResult.SUCCESS;
   }
}
