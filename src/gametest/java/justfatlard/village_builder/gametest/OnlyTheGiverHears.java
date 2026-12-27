package justfatlard.village_builder.gametest;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.VillageBuilderAPI;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Materials sold to the Builder are told above the seller's hotbar and never in chat; a bystander is
 * told nothing of a sale or a gift.
 */
public final class OnlyTheGiverHears implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		List<String> chat = new CopyOnWriteArrayList<>(), aboveTheHotbar = new CopyOnWriteArrayList<>();
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> (overlay ? aboveTheHotbar : chat).add(message.getString()));
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			Villager[] builder = new Villager[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().east(3);
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				builder[0] = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				builder[0].setNoAi(true);
				builder[0].setPos(table[0].getX() + 1.5, table[0].getY(), table[0].getZ() + 0.5);
				builder[0].setVillagerData(builder[0].getVillagerData()
					.withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
				level.addFreshEntity(builder[0]);
			});
			session.waitTicks(10);
			session.onServer(server -> {
				check(Main.VILLAGE_DATA_MANAGER.getVillageData(server.overworld(), table[0]).getCurrentPlan() != null, "the village plans nothing, so it would say nothing");
				VillageBuilderAPI.processDonatedMaterials(server.overworld(), table[0], List.of(new ItemStack(Items.COBBLESTONE, 8), new ItemStack(Items.DIAMOND)));
				// Sold by somebody who is no longer there to tell.
				builder[0].notifyTrade(new MerchantOffer(new ItemCost(Items.COBBLESTONE, 16), new ItemStack(Items.EMERALD), 12, 1, 0F));
			});
			session.waitTicks(10);
			check(chat.stream().noneMatch(OnlyTheGiverHears::ofMaterials), "a bystander was told in chat: " + chat);
			check(aboveTheHotbar.stream().noneMatch(OnlyTheGiverHears::ofMaterials), "a bystander was told above the hotbar: " + aboveTheHotbar);
			session.onServer(server -> {
				builder[0].setTradingPlayer(session.player());
				builder[0].notifyTrade(new MerchantOffer(new ItemCost(Items.COBBLESTONE, 16), new ItemStack(Items.EMERALD), 12, 1, 0F));
				builder[0].setTradingPlayer(null);
			});
			session.waitTicks(10);
			check(chat.stream().noneMatch(OnlyTheGiverHears::ofMaterials), "the seller was told in chat: " + chat);
			check(aboveTheHotbar.stream().filter(OnlyTheGiverHears::ofMaterials).count() == 1, "the seller was not told once above the hotbar: " + aboveTheHotbar);
		});
	}

	private static boolean ofMaterials(String line) {
		return line.contains("added to village") || line.contains("kept for the village") || line.contains("kept as their worth");
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
