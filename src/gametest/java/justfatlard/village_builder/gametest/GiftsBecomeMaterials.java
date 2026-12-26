package justfatlard.village_builder.gametest;

import java.util.List;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType;
import justfatlard.village_builder.village.GiftWorth;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageNeedsAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * What a village cannot build with becomes what its plan is short of, at what a villager would pay
 * for it, never as items anyone could take out again; and no gift is worth more for being crafted.
 */
public final class GiftsBecomeMaterials implements FabricClientGameTest {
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
				worths();
				standings();

				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				village.clearMaterials();
				village.setCurrentPlan(plan(Items.OAK_LOG, 12, Items.IRON_INGOT, 4));
				give(level, table[0], new ItemStack(Items.OAK_LOG, 4));
				check(village.getMaterialCount(Items.OAK_LOG) == 4 && village.getHeldWorth() == 0, "logs did not go in the stores as logs");

				give(level, table[0], new ItemStack(Items.DIAMOND, 1));
				check(village.getInventoryStacks().stream().mapToInt(ItemStack::getCount).sum() == 4,
					"a diamond put something in the stores that can be taken out: " + village.getInventoryStacks());
				check(village.getSupply(Items.OAK_LOG) == 12, "a diamond makes up " + village.getSupply(Items.OAK_LOG) + " of 12 logs, not all");
				check(village.getSupply(Items.IRON_INGOT) == 0, "the same diamond was counted twice");
				check(!village.hasAllMaterials(), "a plan short of iron says it has everything");

				village.setCurrentPlan(plan(Items.OAK_LOG, 12, Items.IRON_PICKAXE, 1));
				ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
				worn.setDamageValue(worn.getMaxDamage() - 1);
				give(level, table[0], worn);
				check(village.getMaterialCount(Items.IRON_PICKAXE) == 0, "a worn pickaxe can be taken out of the stores mended");
				village.setCurrentPlan(plan(Items.OAK_LOG, 12, Items.IRON_INGOT, 4));

				ItemStack crate = new ItemStack(Items.SHULKER_BOX);
				crate.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 3))));
				check(GiftWorth.of(crate) - GiftWorth.of(crate.getItem()) == 3 * GiftWorth.EMERALD, "what is packed in a box is not counted");

				give(level, table[0], new ItemStack(Items.EMERALD, 2));
				check(village.hasAllMaterials() && village.getCompletionPercentage() == 1.0F, "the plan is paid for and does not say so");

				VillageData reloaded = VillageData.fromNbt(village.toNbt());
				check(reloaded.getHeldWorth() == village.getHeldWorth() && reloaded.getId().equals(village.getId()),
					"held worth or the village's id is lost on saving");

				long before = village.getHeldWorth();
				VillageData.Stores stores = village.snapshotAndConsumeMaterials();
				long spent = 8 * GiftWorth.of(Items.OAK_LOG) + 4 * GiftWorth.of(Items.IRON_INGOT);
				check(before - village.getHeldWorth() == spent, "the building cost " + (before - village.getHeldWorth()) + " of held worth, not " + spent);
				check(village.getMaterialCount(Items.OAK_LOG) == 0, "the building left its logs in the stores");
				village.restoreStores(stores);
				check(village.getHeldWorth() == before && village.getMaterialCount(Items.OAK_LOG) == 4, "a building that did not go up was still paid for");

				// Full stores: worth kept, and used once a plan wants it.
				village.tryAddMaterial(Items.DIRT, 27 * 64);
				long held = village.getHeldWorth();
				give(level, table[0], new ItemStack(Items.OAK_LOG, 64));
				int stored = village.getMaterialCount(Items.OAK_LOG);
				check(village.getHeldWorth() - held == (4 + 64 - stored) * GiftWorth.of(Items.OAK_LOG), "logs with no room for them were not kept");
			});
		});
	}

	private static void worths() {
		expect(Items.OAK_LOG, GiftWorth.EMERALD / 8);
		expect(Items.IRON_INGOT, GiftWorth.EMERALD / 4);
		expect(Items.COBBLESTONE, GiftWorth.EMERALD / 16);
		expect(Items.DIAMOND, GiftWorth.EMERALD);
		expect(Items.IRON_BLOCK, 9 * GiftWorth.EMERALD / 4);
		expect(Items.OAK_PLANKS, GiftWorth.EMERALD / 32);
		expect(Items.STRIPPED_OAK_LOG, GiftWorth.EMERALD / 8);
		check(4 * GiftWorth.of(Items.OAK_PLANKS) <= GiftWorth.of(Items.OAK_LOG), "sawing a log makes it worth more");
		check(16 * GiftWorth.of(Items.GLASS_PANE) <= 6 * GiftWorth.of(Items.GLASS), "cutting glass into panes makes it worth more");
		check(GiftWorth.of(Items.IRON_SHOVEL) <= GiftWorth.of(Items.IRON_INGOT) + 2 * GiftWorth.of(Items.STICK), "a shovel is worth more than its iron");
		check(GiftWorth.of(Items.NETHERITE_SWORD) > GiftWorth.of(Items.NETHERITE_INGOT), "a netherite sword is worth less than its ingot");
		check(GiftWorth.of(Items.ENDER_PEARL) > GiftWorth.of(Items.COBBLESTONE), "an ender pearl is worth no more than cobblestone");
		ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
		worn.setDamageValue(worn.getMaxDamage() - 1);
		check(GiftWorth.of(worn) < GiftWorth.of(new ItemStack(Items.DIAMOND_SWORD)) / 100, "a sword on its last swing is priced as new");
	}

	/** What each earns when given is what it costs to take, so nothing may be worth more for being worked. */
	private static void standings() {
		stands(Items.COBBLESTONE, 2);
		stands(Items.STONE, 2);
		stands(Items.OAK_LOG, 2);
		stands(Items.OAK_PLANKS, 0.5);
		stands(Items.GLASS, 1);
		stands(Items.GLASS_PANE, 0.375);
		stands(Items.WHEAT, 1);
		stands(Items.LEATHER, 1);
		stands(Items.IRON_INGOT, 5);
		stands(Items.RAW_IRON, 5);
		stands(Items.IRON_BLOCK, 45);
		stands(Items.GOLD_INGOT, 5);
		stands(Items.DIAMOND, 10);
		stands(Items.EMERALD, 10);
		// Another mod may cut more sticks from a log, which makes each worth less.
		double stick = GiftWorth.standing(new ItemStack(Items.STICK));
		check(stick > 0 && stick <= 0.25, "a stick earns " + stick + " standing, more than the planks in it or nothing");
		stands(Items.IRON_PICKAXE, 15 + 2 * stick);
		ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
		worn.setDamageValue(worn.getMaxDamage() - 1);
		check(GiftWorth.standing(worn) < 1, "a pickaxe on its last swing earns as much as a new one");
		check(GiftWorth.points(GiftWorth.standingToTake(worn)) == 16, "a worn pickaxe costs less to take than it earns once mended");
	}

	private static void stands(Item item, double standing) {
		double is = GiftWorth.standing(new ItemStack(item));
		check(Math.abs(is - standing) < 1e-6, item + " earns " + is + " standing, not " + standing);
	}

	private static void expect(Item item, long worth) {
		check(GiftWorth.of(item) == worth, item + " is worth " + GiftWorth.of(item) + ", not " + worth);
	}

	static StructurePlan plan(Item first, int firstCount, Item second, int secondCount) {
		return new StructurePlan(new StructureEntry(Identifier.fromNamespaceAndPath("village-builder-gametest", "shed"), "Shed",
			java.util.Set.of(VillageNeedsAnalyzer.VillageNeed.HOUSING),
			List.of(new StructureType.MaterialRequirement(first, firstCount), new StructureType.MaterialRequirement(second, secondCount)),
			java.util.Set.of(), 3, StructureEntry.Source.MOD_REGISTERED));
	}

	private static void give(ServerLevel level, BlockPos table, ItemStack stack) {
		var result = VillageBuilderAPI.processDonatedMaterials(level, table, List.of(stack));
		check(result.rejected().isEmpty() && result.accepted().size() == 1, stack + " was not taken whole");
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
