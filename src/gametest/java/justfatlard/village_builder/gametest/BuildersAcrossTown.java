package justfatlard.village_builder.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageNeedsAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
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
 * A Builder across town from its table still works for the village: what is sold to them arrives, and
 * the village has a Builder to build with. One outside the town does not.
 */
public final class BuildersAcrossTown implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				table[0] = session.player().blockPosition().east(3);
				server.overworld().setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				for (BlockPos far : new BlockPos[]{table[0].west(90), table[0].east(90)})
					server.overworld().setChunkForced(far.getX() >> 4, far.getZ() >> 4, true);
			});
			session.waitTicks(40);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				village.clearMaterials();
				village.recordBuiltStructure(table[0].east(50), 7);

				Villager outside = builder(level, table[0].west(90));
				sell(outside);
				check(village.getMaterialCount(Items.COBBLESTONE) == 0, "a Builder outside the town sold to its village");
				check(builders(level, table[0]) == 0, "a Builder outside the town was counted as its own");

				Villager across = builder(level, table[0].east(90));
				sell(across);
				check(village.getMaterialCount(Items.COBBLESTONE) == 16, "of 16 cobblestone sold across town, " + village.getMaterialCount(Items.COBBLESTONE) + " arrived");
				check(builders(level, table[0]) == 1, "a town with a Builder across it has " + builders(level, table[0]) + " to build with");
			});
		});
	}

	private static Villager builder(ServerLevel level, BlockPos at) {
		Villager builder = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		builder.setNoAi(true);
		builder.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		builder.setVillagerData(builder.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
		level.addFreshEntity(builder);
		check(level.getEntity(builder.getUUID()) == builder, "a Builder at " + at + " is out of the loaded world");
		return builder;
	}

	private static void sell(Villager builder) {
		builder.notifyTrade(new MerchantOffer(new ItemCost(Items.COBBLESTONE, 16), new ItemStack(Items.EMERALD), 12, 1, 0F));
	}

	/** Counted afresh, as the village does when it plans. */
	private static int builders(ServerLevel level, BlockPos table) {
		try {
			var count = VillageNeedsAnalyzer.class.getDeclaredMethod("countBuilders");
			count.setAccessible(true);
			return (int) count.invoke(new VillageNeedsAnalyzer(level, table));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not count a village's Builders", e);
		}
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
