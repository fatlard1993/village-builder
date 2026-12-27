package justfatlard.village_builder.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_builder.village.VillageData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * A village left with its stores and no table builds nothing and puts up no table, and goes on when
 * it is given one.
 */
public final class NoTableNoBuilding implements FabricClientGameTest {
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/plains/houses/plains_small_house_1");
	private static final int REACH = 60;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				time(server, 6000);
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().atY(160);
				int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
				for (BlockPos at : BlockPos.betweenClosed(table[0].offset(-REACH, -3, -REACH), table[0].offset(REACH, -1, REACH))) {
					level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), flags);
				}
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				Villager builder = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				builder.setNoAi(true);
				builder.setPos(table[0].getX() + 2.5, table[0].getY(), table[0].getZ() + 0.5);
				builder.setVillagerData(builder.getVillagerData()
					.withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
				level.addFreshEntity(builder);
			});
			session.waitTicks(30);
			// The record left behind: its stores full, its table gone without having been broken.
			session.onServer(server -> {
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(server.overworld(), table[0]);
				stock(village, new StructurePlan(Main.STRUCTURE_REGISTRY.get(HOUSE)));
				server.overworld().removeBlock(table[0], true);
				check(village.hasAllMaterials(), "taking the table away took the stores with it");
				time(server, 23000);
			});
			session.waitTicks(60);
			session.onServer(server -> {
				check(built(server, table[0]) == 0, "a village with no table put up a building");
				check(Main.VILLAGE_DATA_MANAGER.getVillages().stream().allMatch(village -> village.getVillageCenter().equals(table[0])),
					"a table was put up from nothing");
				check(Main.VILLAGE_DATA_MANAGER.getVillages().getFirst().hasAllMaterials(), "the village's stores were not kept for its next table");
				time(server, 6000);
				server.overworld().setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(30);
			session.onServer(server -> time(server, 23000));
			session.waitTicks(60);
			session.onServer(server -> check(built(server, table[0]) == 1, "given its table back, the village did not build"));
		});
		System.out.println("[village-builder test] PASSED NoTableNoBuilding");
	}

	private static int built(MinecraftServer server, BlockPos table) {
		return Main.VILLAGE_DATA_MANAGER.getVillages().stream().mapToInt(village -> village.getBuiltStructures().size()).sum();
	}

	private static void time(MinecraftServer server, int to) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set " + to);
	}

	private static void stock(VillageData village, StructurePlan plan) {
		village.clearMaterials();
		village.setCurrentPlan(plan);
		for (StructureType.MaterialRequirement needed : plan.getRequirements()) village.tryAddMaterial(needed.item(), needed.amount());
		check(village.hasAllMaterials(), "the stores do not hold a house's materials");
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
