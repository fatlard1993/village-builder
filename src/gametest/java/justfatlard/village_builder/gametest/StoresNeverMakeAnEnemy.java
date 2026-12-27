package justfatlard.village_builder.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.block.BuildersTableBlockEntity;
import justfatlard.village_builder.integration.VillageQuestsIntegration;
import justfatlard.village_builder.village.VillageData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Somebody a village is fond of can carry off its cobblestone and not be its enemy for it. */
public final class StoresNeverMakeAnEnemy implements FabricClientGameTest {
	private static final int FOND = 933;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			check(VillageQuestsIntegration.AVAILABLE, "Village Quests is not loaded, so no standing was tried");
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				BlockPos at = session.player().blockPosition();
				server.overworld().setBlockAndUpdate(at.west(3), Blocks.BELL.defaultBlockState());
				table[0] = at.east(3);
				server.overworld().setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			int[] standing = new int[1];
			for (int waited = 0; standing[0] == 0 && waited < 1200; waited += 20) {
				session.waitTicks(20);
				session.onServer(server -> {
					VillageQuestsIntegration.modifyPlayerReputation(session.player(), table[0], FOND, "gametest");
					standing[0] = standing(session.player(), table[0]);
				});
			}
			check(standing[0] == FOND, "the village holds a standing of " + standing[0] + ", not the " + FOND + " it was given");

			session.onServer(server -> {
				ServerPlayer player = session.player();
				player.getInventory().clearContent();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(server.overworld(), table[0]);
				village.clearMaterials();
				village.tryAddMaterial(Items.COBBLESTONE, 1024);
				((BuildersTableBlockEntity) server.overworld().getBlockEntity(table[0])).openScreen(player);
			});
			session.waitTicks(10);
			session.onServer(server -> {
				ServerPlayer player = session.player();
				for (int slot = 0; slot < 27; slot++) player.containerMenu.clicked(slot, 0, ContainerInput.QUICK_MOVE, player);
				int carried = player.getInventory().countItem(Items.COBBLESTONE);
				check(carried == 1024, "carried off " + carried + " cobblestone, not 1024");
				player.closeContainer();
				standing[0] = standing(player, table[0]);
			});
			check(standing[0] == 0, "1024 cobblestone took a standing of " + FOND + " to " + standing[0] + ", not to nothing");

			session.onServer(server -> {
				ServerPlayer player = session.player();
				check(VillageQuestsIntegration.owesSupplies(player, table[0]), "they owe nothing for what their goodwill did not cover");
				player.getInventory().clearContent();
				Main.VILLAGE_DATA_MANAGER.getVillageData(server.overworld(), table[0]).tryAddMaterial(Items.COBBLESTONE, 64);
				((BuildersTableBlockEntity) server.overworld().getBlockEntity(table[0])).openScreen(player);
			});
			session.waitTicks(10);
			session.onServer(server -> {
				ServerPlayer player = session.player();
				player.containerMenu.clicked(0, 0, ContainerInput.QUICK_MOVE, player);
				check(standing(player, table[0]) == 0, "taking more while owing made a standing of " + standing(player, table[0]));
				for (int slot = 27; slot < 63; slot++) player.containerMenu.clicked(slot, 0, ContainerInput.QUICK_MOVE, player);
				check(player.getInventory().countItem(Items.COBBLESTONE) == 0, "the cobblestone would not go back");
				check(standing(player, table[0]) == 0, "putting back what was just taken paid " + standing(player, table[0]) + " towards something else");
				player.closeContainer();
			});
		});
	}

	private static int standing(Player player, BlockPos village) {
		return VillageQuestsIntegration.getPlayerReputation((ServerPlayer) player, village);
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
