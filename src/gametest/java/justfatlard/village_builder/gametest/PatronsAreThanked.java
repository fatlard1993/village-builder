package justfatlard.village_builder.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_builder.integration.VillageQuestsIntegration;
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

/** Whoever bought the plan of a building is thought better of by the village once it stands. */
public final class PatronsAreThanked implements FabricClientGameTest {
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/plains/houses/plains_small_house_1");
	private static final int REACH = 60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			check(VillageQuestsIntegration.AVAILABLE, "Village Quests is not loaded, so no standing was tried");
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				time(server, 12000);
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().atY(160);
				int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
				for (BlockPos at : BlockPos.betweenClosed(table[0].offset(-REACH, -3, -REACH), table[0].offset(REACH, -1, REACH))) {
					level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), flags);
				}
				level.setBlockAndUpdate(table[0].west(6), Blocks.BELL.defaultBlockState());
				session.player().teleportTo(table[0].getX() - 2.5, table[0].getY(), table[0].getZ() + 0.5);
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				Villager builder = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				builder.setNoAi(true);
				builder.setPos(table[0].getX() + 2.5, table[0].getY(), table[0].getZ() + 0.5);
				builder.setVillagerData(builder.getVillagerData()
					.withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
				level.addFreshEntity(builder);
			});
			int[] standing = new int[1];
			for (int waited = 0; standing[0] == 0 && waited < 1200; waited += 20) {
				session.waitTicks(20);
				session.onServer(server -> {
					VillageQuestsIntegration.modifyPlayerReputation(session.player(), table[0], 50, "gametest");
					standing[0] = VillageQuestsIntegration.getPlayerReputation(session.player(), table[0]);
				});
			}
			check(standing[0] == 50, "the village holds a standing of " + standing[0] + ", not the 50 it was given");
			session.onServer(server -> {
				StructurePlan plan = new StructurePlan(Main.STRUCTURE_REGISTRY.get(HOUSE));
				Main.VILLAGE_DATA_MANAGER.setVillagePlan(server.overworld(), table[0], plan, session.player().getUUID(), "gametest");
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(server.overworld(), table[0]);
				village.clearMaterials();
				for (StructureType.MaterialRequirement needed : plan.getRequirements()) village.tryAddMaterial(needed.item(), needed.amount());
				time(server, 23000);
			});
			session.waitTicks(60);
			session.onServer(server -> {
				check(Main.VILLAGE_DATA_MANAGER.getVillages().stream().anyMatch(village -> !village.getBuiltStructures().isEmpty()), "nothing was built, so nobody could be thanked");
				int now = VillageQuestsIntegration.getPlayerReputation(session.player(), table[0]);
				check(now == 60, "whoever paid for the building went from 50 to " + now);
			});
		});
		System.out.println("[village-builder test] PASSED PatronsAreThanked");
	}

	private static void time(MinecraftServer server, int to) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set " + to);
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
