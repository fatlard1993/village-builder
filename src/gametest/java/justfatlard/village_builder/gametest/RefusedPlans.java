package justfatlard.village_builder.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageDataManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * A plan with nowhere to go costs the village nothing: one a player chose is kept three dawns, and
 * one the village chose is swapped at once for one that has room.
 */
public final class RefusedPlans implements FabricClientGameTest {
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/snowy/houses/snowy_small_house_1");
	private static final int REACH = 60;
	private static final int PATCH = 6;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().atY(160);
				int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
				for (BlockPos at : BlockPos.betweenClosed(table[0].offset(-REACH, -1, -REACH), table[0].offset(REACH, -1, REACH))) {
					level.setBlock(at, Blocks.PACKED_ICE.defaultBlockState(), flags);
				}
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				Villager builder = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				builder.setNoAi(true);
				builder.setPos(table[0].getX() + 2.5, table[0].getY(), table[0].getZ() + 0.5);
				builder.setVillagerData(builder.getVillagerData()
					.withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
				level.addFreshEntity(builder);
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);

				stock(village, new StructurePlan(Main.STRUCTURE_REGISTRY.get(HOUSE)));
				village.setPlanPatron(UUID.randomUUID(), "Somebody");
				for (int dawn = 1; dawn < 3; dawn++) {
					dawn(level, village);
					check(village.getCurrentPlan() != null && village.getCurrentPlan().getStructureId().equals(HOUSE) && village.hasAllMaterials(),
						"on dawn " + dawn + " a player's plan was lost or its materials spent");
				}
				dawn(level, village);
				check(village.getCurrentPlan() == null, "a village with no room at all still plans " + name(village));

				for (BlockPos at : BlockPos.betweenClosed(table[0].offset(20, -1, 20), table[0].offset(19 + PATCH, -1, 19 + PATCH))) {
					level.setBlockAndUpdate(at, Blocks.GRASS_BLOCK.defaultBlockState());
				}
				StructurePlan house = new StructurePlan(Main.STRUCTURE_REGISTRY.get(HOUSE));
				stock(village, house);
				village.setPlanPatron(null, null);
				dawn(level, village);
				check(village.getCurrentPlan() != null, "a village with room for something small plans nothing");
				int size = village.getCurrentPlan().clearanceIn(level).orElseThrow();
				check(size <= PATCH, "a village with room for " + PATCH + " blocks plans " + name(village) + ", which needs " + size);
				for (StructureType.MaterialRequirement needed : house.getRequirements()) {
					check(village.getMaterialCount(needed.item()) >= needed.amount(), "the refused house cost the village its " + needed.item());
				}
			});
		});
		System.out.println("[village-builder test] PASSED RefusedPlans");
	}

	private static void stock(VillageData village, StructurePlan plan) {
		village.clearMaterials();
		village.setCurrentPlan(plan);
		for (StructureType.MaterialRequirement needed : plan.getRequirements()) village.tryAddMaterial(needed.item(), needed.amount());
		check(village.hasAllMaterials(), "the stores do not hold a house's materials");
	}

	private static String name(VillageData village) {
		return village.getCurrentPlan() == null ? "nothing" : village.getCurrentPlan().getStructureId().toString();
	}

	private static void dawn(ServerLevel level, VillageData village) {
		try {
			Field orchestrator = VillageDataManager.class.getDeclaredField("orchestrator");
			orchestrator.setAccessible(true);
			Object it = orchestrator.get(Main.VILLAGE_DATA_MANAGER);
			Method build = it.getClass().getDeclaredMethod("buildAtDawn", ServerLevel.class, VillageData.class);
			build.setAccessible(true);
			build.invoke(it, level, village);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not bring on the dawn", e);
		}
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
