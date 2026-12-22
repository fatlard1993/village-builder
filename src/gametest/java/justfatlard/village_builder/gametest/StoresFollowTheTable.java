package justfatlard.village_builder.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageDataManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

/**
 * The Builder's Table moves to each new building, often further than a hand-moved table is matched
 * to its village, and the village's stores and tallies go with it.
 */
public final class StoresFollowTheTable implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			VillageData[] village = new VillageData[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().east(3);
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				village[0] = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				village[0].tryAddMaterial(Items.COBBLESTONE, 100);
				village[0].recordLimitGroup("test:group");
				relocate(level, village[0], table[0].east(40));
				if (village[0].getVillageCenter().closerThan(table[0], 16)) throw new AssertionError("the table did not move far enough to test");
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData found = Main.VILLAGE_DATA_MANAGER.getVillageData(level, village[0].getVillageCenter());
				if (found.getMaterialCount(Items.COBBLESTONE) != 100 || found.getLimitGroupCount("test:group") != 1) {
					throw new AssertionError("the table moved to a new building and left the village's stores behind: "
						+ found.getMaterialCount(Items.COBBLESTONE) + " of 100 cobblestone");
				}
				if (Main.VILLAGE_DATA_MANAGER.getVillageCount() != 1) {
					throw new AssertionError("one village is recorded as " + Main.VILLAGE_DATA_MANAGER.getVillageCount());
				}
			});
		});
	}

	private static void relocate(ServerLevel level, VillageData village, BlockPos building) {
		try {
			Field orchestrator = VillageDataManager.class.getDeclaredField("orchestrator");
			orchestrator.setAccessible(true);
			Object it = orchestrator.get(Main.VILLAGE_DATA_MANAGER);
			Method move = it.getClass().getDeclaredMethod("relocateWorkbench", ServerLevel.class, VillageData.class, BlockPos.class);
			move.setAccessible(true);
			move.invoke(it, level, village, building);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not move the table", e);
		}
	}
}
