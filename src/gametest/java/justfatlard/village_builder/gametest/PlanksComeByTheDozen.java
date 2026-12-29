package justfatlard.village_builder.gametest;

import java.util.List;
import java.util.Set;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType.MaterialRequirement;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * One Builder with nobody helping has a small castle's materials in fifteen dawns. Planks and torches came in one at
 * a time, and it was fifty-one; a schoolhouse was half a year.
 */
public final class PlanksComeByTheDozen implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().east(3);
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				Villager builder = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				builder.setNoAi(true);
				builder.setPos(table[0].getX() + 2.5, table[0].getY(), table[0].getZ() + 0.5);
				builder.setVillagerData(builder.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
				level.addFreshEntity(builder);
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				int dawns = gather(level, village, List.of(new MaterialRequirement(Items.COBBLESTONE, 96), new MaterialRequirement(Items.OAK_PLANKS, 32),
					new MaterialRequirement(Items.OAK_LOG, 16), new MaterialRequirement(Items.TORCH, 8)));
				check(dawns == 15, "a small castle's materials took one Builder " + dawns + " dawns, not 15");
				for (Item planks : new Item[] {Items.SPRUCE_PLANKS, Items.ACACIA_PLANKS, Items.JUNGLE_PLANKS, Items.PALE_OAK_PLANKS, Items.BAMBOO_PLANKS}) {
					dawns = gather(level, village, List.of(new MaterialRequirement(planks, 60)));
					check(dawns == 5, "sixty " + planks + " took one Builder " + dawns + " dawns, not 5");
				}
			});
		});
		System.out.println("[village-builder test] PASSED PlanksComeByTheDozen");
	}

	private static int gather(ServerLevel level, VillageData village, List<MaterialRequirement> of) {
		village.clearMaterials();
		village.setCurrentPlan(new StructurePlan(new StructureEntry(Identifier.fromNamespaceAndPath("village-builder-gametest", "wanted"), "Wanted",
			Set.of(), of, Set.of(), 7, StructureEntry.Source.MOD_REGISTERED)));
		int dawns = 0;
		try {
			var orchestrator = VillageDataManager.class.getDeclaredField("orchestrator");
			orchestrator.setAccessible(true);
			Object it = orchestrator.get(Main.VILLAGE_DATA_MANAGER);
			var gather = it.getClass().getDeclaredMethod("gatherAtDawn", ServerLevel.class, VillageData.class);
			gather.setAccessible(true);
			for (; !village.hasAllMaterials() && dawns < 70; dawns++) gather.invoke(it, level, village);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not bring on the dawn", e);
		}
		return dawns;
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
