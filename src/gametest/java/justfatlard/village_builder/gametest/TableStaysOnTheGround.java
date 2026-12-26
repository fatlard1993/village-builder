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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The Builder's Table moves by each new building to ground that can be walked to: never a roof, a
 * cliff top or an island, and where there is nothing else near, it stays where it is.
 */
public final class TableStaysOnTheGround implements FabricClientGameTest {
	private static final int AROUND = 28;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] at = new BlockPos[2];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				BlockPos building = at[0] = session.player().blockPosition().above(8);
				// Only one quarter of the land about the building is level with it: the others are a roof, a cliff top and an island in a lake.
				for (int x = -AROUND; x <= AROUND; x++) for (int z = -AROUND; z <= AROUND; z++) {
					boolean inside = Math.abs(x) < 4 && Math.abs(z) < 4;
					BlockPos floor = building.offset(x, -1, z);
					fill(level, floor.below(3), 3, Blocks.DIRT);
					if (inside || x >= 0 && z >= 0) level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
					else if (x >= 0) {
						level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
						level.setBlock(floor.above(4), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
					} else if (z >= 0) fill(level, floor, 5, Blocks.GRASS_BLOCK);
					else level.setBlock(floor, (x < -7 && z < -3 ? Blocks.GRASS_BLOCK : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				at[1] = building.offset(20, 0, 20);
				level.setBlockAndUpdate(at[1], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, at[1]);
				for (int i = 0; i < 12; i++) {
					BlockPos before = village.getVillageCenter();
					relocate(level, village, at[0]);
					BlockPos now = village.getVillageCenter();
					if (now.equals(before)) throw new AssertionError("the table did not move, with ground to move to");
					BlockPos from = now.subtract(at[0]);
					if (from.getX() < 0 || from.getZ() < 0 || from.getY() != 0) throw new AssertionError("the table went where nobody can walk: " + from.toShortString() + " from the building");
				}
				// The last of the ground roofed over: nowhere to go.
				BlockPos last = village.getVillageCenter();
				for (int x = 0; x <= AROUND; x++) for (int z = 0; z <= AROUND; z++) {
					if (x >= 4 || z >= 4) level.setBlock(at[0].offset(x, 4, z), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				relocate(level, village, at[0]);
				if (!village.getVillageCenter().equals(last)) throw new AssertionError("with nowhere to go, the table went to " + village.getVillageCenter().subtract(at[0]).toShortString() + " from the building");
				if (!level.getBlockState(last).is(Main.BUILDERS_TABLE_BLOCK)) throw new AssertionError("the table that stayed is gone");
			});
			System.out.println("[village-builder test] PASSED TableStaysOnTheGround");
		});
	}

	private static void fill(ServerLevel level, BlockPos from, int high, Block block) {
		for (int y = 0; y < high; y++) level.setBlock(from.above(y), block.defaultBlockState(), Block.UPDATE_CLIENTS);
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
