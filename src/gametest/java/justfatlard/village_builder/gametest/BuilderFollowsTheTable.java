package justfatlard.village_builder.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageDataManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The Builder's Table moves to each new building and its builder goes on working at it, in the same
 * job, though they have traded with nobody and the table is far off. Nobody else can take the job,
 * and one who works elsewhere is not drawn to it.
 */
public final class BuilderFollowsTheTable implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			Villager[] crew = new Villager[2];
			VillageData[] village = new VillageData[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().east(3);
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(table[0].north(6), Blocks.COMPOSTER.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				crew[0] = hire(level, table[0], Main.BUILDER_KEY);
				crew[1] = hire(level, table[0].north(6), VillagerProfession.FARMER);
				village[0] = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				relocate(level, village[0], table[0].east(40));
				if (village[0].getVillageCenter().closerThan(table[0], 17)) throw new AssertionError("the table did not move far enough to test");
			});
			session.waitTicks(200);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				BlockPos now = village[0].getVillageCenter();
				if (!crew[0].getVillagerData().profession().is(Main.BUILDER_KEY)) throw new AssertionError("the table moved and its builder is out of a job");
				check(crew[0], now, "the builder");
				check(crew[1], table[0].north(6), "the farmer");
				if (level.getPoiManager().take(type -> type.is(Main.BUILDERS_TABLE_POI_KEY), (type, at) -> at.equals(now), now, 1).isPresent()) {
					throw new AssertionError("the moved table is free for another villager to take");
				}
			});
			System.out.println("[village-builder test] PASSED BuilderFollowsTheTable");
		});
	}

	private static void check(Villager villager, BlockPos table, String who) {
		var site = villager.getBrain().getMemory(MemoryModuleType.JOB_SITE);
		if (site.isEmpty() || !site.get().pos().equals(table)) throw new AssertionError(who + " works at " + site + ", not " + table);
	}

	private static Villager hire(ServerLevel level, BlockPos site, ResourceKey<VillagerProfession> job) {
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		villager.snapTo(site.getX() + 0.5, site.getY(), site.getZ() + 1.5, 0F, 0F);
		villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), job));
		level.addFreshEntity(villager);
		// What a villager checks its job against is fixed when its brain is made, before it was given this one.
		villager.refreshBrain(level);
		if (level.getPoiManager().take(type -> true, (type, at) -> at.equals(site), site, 1).isEmpty()) throw new AssertionError("nothing to work at " + site + ": the scene is wrong");
		villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(level.dimension(), site));
		return villager;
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
