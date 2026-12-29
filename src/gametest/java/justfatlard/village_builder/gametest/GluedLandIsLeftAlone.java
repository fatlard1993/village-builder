package justfatlard.village_builder.gametest;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import justfatlard.kragle.Box;
import justfatlard.kragle.Glue;
import justfatlard.kragle.KragleMarks;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.village.SiteSearch;
import justfatlard.village_builder.village.VillageData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Land glued with Kragle, by a bottle or whole, is no building's site; and a house that goes up beside some neither
 * fills it, paves it nor has the table moved onto it. Each is seen to happen there first with no glue.
 */
public final class GluedLandIsLeftAlone implements FabricClientGameTest {
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/plains/houses/plains_small_house_1");
	private static final int REACH = 40;
	private static final int SIZE = 7;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			ServerLevel level = server.overworld();
			BlockPos table = session.player().blockPosition().atY(160);
			sites(level, table);
			beside(level, table);
			tableAndPiers(level, table);
		}));
		System.out.println("[village-builder test] PASSED GluedLandIsLeftAlone");
	}

	/** Twelve by twelve blocks of grass in a sheet of ice: whatever is wrong with the middle of it is wrong with every plot of seven. */
	private static void sites(ServerLevel level, BlockPos table) {
		BlockPos open = table.offset(12, -1, 12);
		BlockPos middle = open.offset(6, 0, 6);
		Runnable fresh = () -> {
			ground(level, table, Blocks.PACKED_ICE.defaultBlockState());
			fill(level, open, open.offset(11, 0, 11), Blocks.GRASS_BLOCK.defaultBlockState());
		};
		fresh.run();
		check(site(level, table) != null, "there is no site on open grass: the scene is wrong");
		bottle(level, middle);
		check(site(level, table) == null, "a house would go up on a glued block of grass");
		SiteSearch.Obstacle told = new SiteSearch(level, table, null, REACH / 2).findAround(middle.above(), SIZE).obstacle();
		check(told == SiteSearch.Obstacle.GLUE, "a flag on glued grass is refused for " + told);

		fresh.run();
		area(level, middle.below(4), middle.below(3));
		check(site(level, table) == null, "a house would go up over a glued cellar");
		fresh.run();
		area(level, middle.above(3), middle.above(5));
		check(site(level, table) == null, "a house would go up into glued air");
		fresh.run();
		area(level, middle.above(60), middle.above(70));
		check(site(level, table) != null, "glue sixty blocks up keeps a house off the ground");
		fresh.run();
		level.setBlock(middle.above(), Blocks.POPPY.defaultBlockState(), FLAGS);
		check(site(level, table) != null, "a poppy keeps a house off");
		bottle(level, middle.above());
		check(site(level, table) == null, "a house would go up on a glued poppy");

		fresh.run();
		fill(level, open, open.offset(11, 0, 11), Blocks.QUARTZ_BLOCK.defaultBlockState());
		check(around(level, table, middle.above()) != null, "a flag on a laid floor is refused");
		bottle(level, middle);
		check(around(level, table, middle.above()) == null, "a flag on a glued floor has a house go up over it");
	}

	/** A hollow against the wall, which is filled, and a strip across the way to the street, which is paved. */
	private static void beside(ServerLevel level, BlockPos table) {
		BlockPos site = table.offset(12, 0, 0);
		BlockPos hollow = site.offset(2, -1, -1);
		for (boolean glued : new boolean[] {false, true}) {
			ground(level, table, Blocks.GRASS_BLOCK.defaultBlockState());
			for (int z = -REACH; z <= REACH; z++) level.setBlock(table.offset(-6, -1, z), Blocks.DIRT_PATH.defaultBlockState(), FLAGS);
			level.setBlock(hollow, Blocks.AIR.defaultBlockState(), FLAGS);
			BlockPos from = table.offset(4, -1, -REACH);
			BlockPos to = table.offset(6, 0, REACH);
			if (glued) {
				area(level, hollow, hollow);
				area(level, from, to);
			}
			Map<BlockPos, BlockState> before = new HashMap<>();
			for (BlockPos at : BlockPos.betweenClosed(from, to)) before.put(at.immutable(), level.getBlockState(at));
			check(Main.BUILDING_MANAGER.placeTemplate(level, site, HOUSE, table, Rotation.NONE), "the house was not built: the scene is wrong");
			long paved = before.entrySet().stream().filter(was -> level.getBlockState(was.getKey()) != was.getValue()).count();
			boolean filled = !level.getBlockState(hollow).isAir();
			if (glued) {
				check(paved == 0, "a path was laid over " + paved + " glued blocks");
				check(!filled, "a glued hollow beside a house was filled");
			} else {
				check(paved > 0 && filled, "with no glue the way was paved " + paved + " blocks and the hollow " + (filled ? "" : "not ") + "filled: the scene is wrong");
			}
		}
	}

	private static void tableAndPiers(ServerLevel level, BlockPos table) {
		VillageData village = new VillageData(table);
		StructureEntry pier = new StructureEntry(Identifier.fromNamespaceAndPath("village-builder-gametest", "pier"), "Pier", Set.of(), List.of(), Set.of(), SIZE,
			StructureEntry.Source.MOD_REGISTERED, "", 0, null, (world, center, random) -> center.offset(20, 0, 20));
		for (boolean glued : new boolean[] {false, true}) {
			ground(level, table, Blocks.GRASS_BLOCK.defaultBlockState());
			if (glued) area(level, table.offset(-REACH, -1, -REACH), table.offset(REACH, -1, REACH));
			Object moved = dawnWork("findTableSpot", new Class<?>[] {ServerLevel.class, VillageData.class, BlockPos.class}, level, village, table);
			check(glued == (moved == null), glued ? "the table would be moved onto glued grass, to " + moved : "the table has nowhere to move to: the scene is wrong");
			Object shore = dawnWork("findSitedSpot", new Class<?>[] {ServerLevel.class, VillageData.class, StructureEntry.class, int.class}, level, village, pier, SIZE);
			check(glued == (shore == null), glued ? "a pier would go up on a glued shore" : "a pier has no shore: the scene is wrong");
		}
	}

	private static Object dawnWork(String name, Class<?>[] takes, Object... with) {
		try {
			Object orchestrator = GrownVillagesBuildCastles.field(justfatlard.village_builder.village.VillageDataManager.class, Main.VILLAGE_DATA_MANAGER, "orchestrator");
			Method method = orchestrator.getClass().getDeclaredMethod(name, takes);
			method.setAccessible(true);
			return method.invoke(orchestrator, with);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not ask " + name, e);
		}
	}

	private static BlockPos site(ServerLevel level, BlockPos table) {
		return new SiteSearch(level, table, null, REACH / 2).find(HOUSE, SIZE).site();
	}

	private static BlockPos around(ServerLevel level, BlockPos table, BlockPos flag) {
		return new SiteSearch(level, table, null, REACH / 2).findAround(flag, SIZE).site();
	}

	/** Five deep and level, with open air over it and nothing glued. */
	private static void ground(ServerLevel level, BlockPos table, BlockState top) {
		KragleMarks.get(level).unglueArea(new Box(table.getX() - 200, -64, table.getZ() - 200, table.getX() + 200, 319, table.getZ() + 200));
		fill(level, table.offset(-REACH, 0, -REACH), table.offset(REACH, 14, REACH), Blocks.AIR.defaultBlockState());
		fill(level, table.offset(-REACH, -5, -REACH), table.offset(REACH, -2, REACH), Blocks.DIRT.defaultBlockState());
		fill(level, table.offset(-REACH, -1, -REACH), table.offset(REACH, -1, REACH), top);
	}

	private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState with) {
		for (BlockPos at : BlockPos.betweenClosed(from, to)) level.setBlock(at, with, FLAGS);
	}

	private static void bottle(ServerLevel level, BlockPos at) {
		KragleMarks.get(level).glue(at, UUID.randomUUID(), "Somebody");
	}

	private static void area(ServerLevel level, BlockPos from, BlockPos to) {
		KragleMarks.get(level).glueArea(Box.corners(from, to), Glue.of(UUID.randomUUID(), "Somebody"));
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
