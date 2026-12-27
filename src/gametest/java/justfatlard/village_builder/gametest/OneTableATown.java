package justfatlard.village_builder.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.world.BuildersTableFeature;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * A town whose table has moved out of its bell's reach is not given a second table, and a bell with
 * no village building near it still is.
 */
public final class OneTableATown implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				table[0] = session.player().blockPosition().east(3);
				server.overworld().setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				village.recordBuiltStructure(table[0].east(60), 7);
				check(!owed(level, table[0].east(100)), "a town whose table is 100 blocks from its bell was to be given another");
				check(owed(level, table[0].east(400)), "a bell far from any village's buildings was not to be given a table");
			});
		});
	}

	/** Whether the search at this bell leaves it waiting for a table; it waits no longer after. */
	@SuppressWarnings("unchecked")
	private static boolean owed(ServerLevel level, BlockPos bell) {
		try {
			Method search = BuildersTableFeature.class.getDeclaredMethod("queueIfTableless", ServerLevel.class, BlockPos.class);
			search.setAccessible(true);
			search.invoke(null, level, bell);
			Field field = BuildersTableFeature.class.getDeclaredField("pendingBells");
			field.setAccessible(true);
			Map<BlockPos, Integer> pending = ((Map<Object, Map<BlockPos, Integer>>) field.get(null)).get(level.dimension());
			return pending != null && pending.remove(bell) != null;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not look for a table at a bell", e);
		}
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
