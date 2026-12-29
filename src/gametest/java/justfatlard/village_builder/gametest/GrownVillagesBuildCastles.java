package justfatlard.village_builder.gametest;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.BuildPlan;
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.building.StructurePlan;
import justfatlard.village_builder.building.StructureType.MaterialRequirement;
import justfatlard.village_builder.village.SiteSearch;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageDataManager;
import justfatlard.village_builder.village.VillageNeedsAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * A village of fifteen, with two Builders and five buildings up, plans a castle next, the biggest it has the Builders
 * for, once. The castles here answer no need, so nothing else could have chosen them.
 */
public final class GrownVillagesBuildCastles implements FabricClientGameTest {
	private static final int REACH = 60;
	/** Whether the ground the castles ask for is there: a site can be gone by the dawn it is wanted. */
	private static boolean room = true;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				table[0] = session.player().blockPosition().atY(160);
				int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
				for (BlockPos at : BlockPos.betweenClosed(table[0].offset(-REACH, -1, -REACH), table[0].offset(REACH, -1, REACH))) {
					level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), flags);
				}
				level.setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				List<StructureEntry> real = castles();
				if (FabricLoader.getInstance().isModLoaded("village-castles")) {
					check(real.size() == 3, "Village Castles is here and Builders know " + real.size() + " castles, not three");
				} else {
					System.out.println("[village-builder test] SKIPPED that Village Castles' own castles are known: it is not in this game");
				}
				real.forEach(entry -> check(entry.maxPerVillage() == 1, entry.id() + " may be built " + entry.maxPerVillage() + " times a village"));

				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				findsRoomQuickly(level, table[0], village);
				Main.STRUCTURE_REGISTRY.clear();
				Main.STRUCTURE_REGISTRY.registerBuildersWorkshops();
				Main.STRUCTURE_REGISTRY.register(castle("keep", 96, 32, 16, 8));
				Main.STRUCTURE_REGISTRY.register(castle("fort", 256, 64, 32, 16));
				Main.STRUCTURE_REGISTRY.register(castle("seat", 448, 128, 64, 24));
				try {
					grows(level, table[0], village);
				} finally {
					Main.STRUCTURE_REGISTRY.runReloadCallbacks();
				}
			});
		});
		System.out.println("[village-builder test] PASSED GrownVillagesBuildCastles");
	}

	/** Open ground is where there is most to look at: it held the server up for three seconds. Best of three, on a busy machine. */
	private static void findsRoomQuickly(ServerLevel level, BlockPos table, VillageData village) {
		long quickest = Long.MAX_VALUE;
		for (int i = 0; i < 3; i++) {
			long from = System.nanoTime();
			check(new SiteSearch(level, table, village).find(id("seat"), 44).site() != null, "there is no room for a castle on open ground: the scene is wrong");
			quickest = Math.min(quickest, (System.nanoTime() - from) / 1_000_000);
		}
		check(quickest < 400, "finding a castle's site held the server up for " + quickest + " ms");
	}

	private static void grows(ServerLevel level, BlockPos table, VillageData village) {
		for (int built = 0; built < 4; built++) village.recordBuiltStructure(table.offset(-50 + 8 * built, 0, -50), 4);
		villager(level, table.east(2), true);
		villager(level, table.east(3), true);
		// Some of them live across town, further out than a village's needs are counted.
		for (int i = 0; i < 13; i++) villager(level, table.offset(i < 6 ? 45 : -4, 0, i), false);
		plans(level, table, null, "with four buildings up");
		village.recordBuiltStructure(table.offset(-18, 0, -50), 4);
		plans(level, table, "fort", "of fifteen, with two Builders and five buildings up");

		Villager last = level.getEntitiesOfClass(Villager.class, new AABB(table).inflate(8),
			v -> !v.getVillagerData().profession().is(Main.BUILDER_KEY)).getFirst();
		last.discard();
		plans(level, table, null, "of fourteen");
		Villager third = villager(level, table.east(4), true);
		plans(level, table, "seat", "with three Builders");
		third.discard();
		villager(level, table.east(4), false);
		Villager second = level.getEntitiesOfClass(Villager.class, new AABB(table).inflate(8),
			v -> v.getVillagerData().profession().is(Main.BUILDER_KEY)).getLast();
		second.discard();
		villager(level, table.east(5), false);
		plans(level, table, null, "with one Builder");
		villager(level, table.east(3), true);

		// Its ground gone by the dawn it is all gathered, a village builds something else first instead of asking again every dawn.
		StructurePlan fort = new StructurePlan(Main.STRUCTURE_REGISTRY.get(id("fort")));
		village.clearMaterials();
		village.setCurrentPlan(fort);
		for (MaterialRequirement needed : fort.getRequirements()) village.tryAddMaterial(needed.item(), needed.amount());
		check(village.hasAllMaterials(), "the stores do not hold a fort's materials");
		room = false;
		buildAtDawn(level, village);
		room = true;
		check(village.getCurrentPlan() != null && !isCastle(village.getCurrentPlan()), "a village whose fort had nowhere to go plans " + name(village.getCurrentPlan()));
		check(village.getMaterialCount(Items.COBBLESTONE) >= 256, "the fort that was never built cost the village its cobblestone");
		plans(level, table, null, "that has just been refused one");
		village.recordBuiltStructure(table.offset(-10, 0, -50), 4);
		plans(level, table, "fort", "that has built something since one was refused");

		// One it generated with, that nobody told it of when it was found, and its table has long moved away from.
		Map<String, VillageBuilderAPI.LimitGroupSeeder> seeders = field(VillageBuilderAPI.class, null, "limitGroupSeeders");
		var real = seeders.put(VillageNeedsAnalyzer.GREAT_WORK, (world, pos) -> pos.equals(village.getBuiltStructures().getFirst().pos()) ? 1 : 0);
		plans(level, table, null, "that came with one");
		if (real == null) seeders.remove(VillageNeedsAnalyzer.GREAT_WORK);
		else seeders.put(VillageNeedsAnalyzer.GREAT_WORK, real);

		GrownVillagesBuildCastles.<Map<String, Integer>>field(VillageData.class, village, "limitGroupCounts").clear();
		plans(level, table, "fort", "that turned out to have none");
		village.recordLimitGroup(VillageNeedsAnalyzer.GREAT_WORK);
		plans(level, table, null, "that has built one");
	}

	private static void plans(ServerLevel level, BlockPos table, String castle, String village) {
		StructurePlan plan = new VillageNeedsAnalyzer(level, table).getRecommendedPlan();
		if (castle == null) check(!isCastle(plan), "a village " + village + " plans a castle, " + name(plan));
		else check(plan.getStructureId().equals(id(castle)), "a village " + village + " plans " + name(plan) + ", not the " + castle);
	}

	private static List<StructureEntry> castles() {
		return Main.STRUCTURE_REGISTRY.getAll().stream().filter(entry -> VillageNeedsAnalyzer.GREAT_WORK.equals(entry.limitGroup())).toList();
	}

	private static boolean isCastle(StructurePlan plan) {
		StructureEntry entry = Main.STRUCTURE_REGISTRY.get(plan.getStructureId());
		return entry != null && VillageNeedsAnalyzer.GREAT_WORK.equals(entry.limitGroup());
	}

	/** Priced as Village Castles prices its own. */
	private static StructureEntry castle(String name, int cobblestone, int planks, int logs, int torches) {
		return new StructureEntry(id(name), name, Set.of(), List.of(new MaterialRequirement(Items.COBBLESTONE, cobblestone), new MaterialRequirement(Items.OAK_PLANKS, planks),
			new MaterialRequirement(Items.OAK_LOG, logs), new MaterialRequirement(Items.TORCH, torches)), Set.of(), 7, StructureEntry.Source.MOD_REGISTERED, VillageNeedsAnalyzer.GREAT_WORK, 1,
			(level, origin, random, biome, facing) -> new BuildPlan(new Vec3i(7, 1, 7), Map.of(BlockPos.ZERO, Blocks.COBBLESTONE.defaultBlockState()), List.of()),
			(level, center, random) -> room ? center.offset(20, 0, 20) : null);
	}

	private static Identifier id(String name) {
		return Identifier.fromNamespaceAndPath("village-builder-gametest", name);
	}

	private static String name(StructurePlan plan) {
		return plan == null ? "nothing" : plan.getStructureId().toString();
	}

	private static Villager villager(ServerLevel level, BlockPos at, boolean builds) {
		Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		villager.setNoAi(true);
		villager.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		if (builds) villager.setVillagerData(villager.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Main.BUILDER_KEY)));
		level.addFreshEntity(villager);
		check(level.getEntity(villager.getUUID()) == villager, "a villager at " + at + " is out of the loaded world");
		return villager;
	}

	@SuppressWarnings("unchecked")
	static <T> T field(Class<?> of, Object on, String name) {
		try {
			var field = of.getDeclaredField(name);
			field.setAccessible(true);
			return (T) field.get(on);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not look at " + of.getSimpleName() + "." + name, e);
		}
	}

	private static void buildAtDawn(ServerLevel level, VillageData village) {
		try {
			Object orchestrator = field(VillageDataManager.class, Main.VILLAGE_DATA_MANAGER, "orchestrator");
			var method = orchestrator.getClass().getDeclaredMethod("buildAtDawn", ServerLevel.class, VillageData.class);
			method.setAccessible(true);
			method.invoke(orchestrator, level, village);
		} catch (InvocationTargetException e) {
			throw new AssertionError("a dawn's work threw", e.getCause());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not bring on the dawn", e);
		}
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
