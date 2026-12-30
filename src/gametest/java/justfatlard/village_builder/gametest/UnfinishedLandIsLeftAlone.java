package justfatlard.village_builder.gametest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.BuildPlan;
import justfatlard.village_builder.building.Groundwork;
import justfatlard.village_builder.building.VillageGround;
import justfatlard.village_builder.integration.BuilderQuestRegistration;
import justfatlard.village_builder.util.BuildersTableFinder;
import justfatlard.village_builder.village.SiteSearch;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageDataManager;
import justfatlard.village_builder.village.VillageNeedsAnalyzer;
import justfatlard.village_builder.world.BuildersTableFeature;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;

/**
 * Nothing a village does reads land the game has been asked for and has not finished making, which would hold the
 * server until it had. The server does the land's waiting work while it is held and at no other time inside a
 * question, so if any of that was done the question held it.
 */
public final class UnfinishedLandIsLeftAlone implements FabricClientGameTest {
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/plains/houses/plains_small_house_1");
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
	private static final int REACH = 2;

	private interface Asked {
		void of(ServerLevel level, BlockPos place) throws ReflectiveOperationException;
	}

	private int patches;
	private final List<String> waited = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			ServerLevel level = server.overworld();
			VillageDataManager villages = Main.VILLAGE_DATA_MANAGER;
			Map<BlockPos, VillageData> known = GrownVillagesBuildCastles.field(VillageDataManager.class, villages, "villages");
			Object dawn = GrownVillagesBuildCastles.field(VillageDataManager.class, villages, "orchestrator");

			ask(level, "the search for a site", (world, at) -> new SiteSearch(world, at, null, 20).find(HOUSE, 7));
			ask(level, "the search for doors", (world, at) -> call(SiteSearch.class, null, "crowdsADoor", world, at, 7));
			ask(level, "the look for ways to the street", (world, at) -> new VillageGround(world, at, at));
			ask(level, "the village's biome", VillageDataManager::getVillageBiome);
			ask(level, "the levelling of a plot", (world, at) -> Groundwork.level(world, at, 7, 7));
			ask(level, "a house", (world, at) -> Main.BUILDING_MANAGER.placeTemplate(world, at, HOUSE, at, Rotation.NONE));
			ask(level, "another mod's building", (world, at) -> Main.BUILDING_MANAGER.placeBuildPlan(world, at,
				(w, origin, random, biome, facing) -> null, "plains", 7, at));
			ask(level, "what a village needs", (world, at) -> new VillageNeedsAnalyzer(world, at).analyzeNeedsByPriority());
			ask(level, "a survey", (world, at) -> call(BuilderQuestRegistration.class, null, "pickSurveyTarget", world, at, new Random(1)));
			ask(level, "the check for buildings that are gone", (world, at) -> {
				VillageData village = new VillageData(at);
				village.recordBuiltStructure(at, 7);
				village.pruneAbsentFootprints(world);
			});
			ask(level, "the check for a table", (world, at) -> call(VillageDataManager.class, null, "hasItsTable", world, new VillageData(at)));
			ask(level, "the look for somewhere to move the table", (world, at) -> call(dawn.getClass(), dawn, "findTableSpot", world, new VillageData(at), at));
			ask(level, "a new village", (world, at) -> {
				villages.getVillageDataForTable(world, at);
				known.remove(at);
			});
			ask(level, "the look for the village somebody is in", (world, at) -> {
				VillageData village = new VillageData(at);
				village.recordBuiltStructure(at, 7);
				known.put(at, village);
				BuildersTableFinder.tableFor(world, at);
				known.remove(at);
			});
			ask(level, "the check for villages with no table", (world, at) -> {
				known.put(at, new VillageData(at));
				call(VillageDataManager.class, villages, "cleanupOrphanedVillages", world);
				known.remove(at);
			});
			besideIt(level, "somewhere for a village's first table", (world, edge) -> {
			}, (world, edge) -> call(BuildersTableFeature.class, null, "isLocationSuitable", world, edge));
			// Every other column is looked at, counted from the middle.
			besideIt(level, "the look for a well", (world, edge) -> world.setBlock(edge, Blocks.WATER.defaultBlockState(), FLAGS | Block.UPDATE_SKIP_ON_PLACE),
				(world, edge) -> new VillageNeedsAnalyzer(world, edge.offset(-6, 0, 0)).analyzeNeedsByPriority());
			besideIt(level, "a building at the edge of finished land", (world, edge) -> {
			}, (world, edge) -> Main.BUILDING_MANAGER.placeBuildPlan(world, edge.offset(-2, 0, 0), (w, origin, random, biome, facing) ->
				new BuildPlan(new Vec3i(3, 1, 1), Map.of(new BlockPos(2, 0, 0), Blocks.OAK_FENCE.defaultBlockState()), List.of()), "plains", 3, edge, true));
			besideIt(level, "a path at the edge of finished land", (world, edge) -> {
			}, (world, edge) -> {
				VillageGround ground = new VillageGround(world, edge, edge.offset(-5, 0, 0));
				check(ground.isWalkedTo(edge.offset(-4, 0, 0)), "nowhere is walked to: the scene is wrong");
				if (ground.isWalkedTo(edge)) world.setBlock(edge.below(), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
			});
		}));
		if (!this.waited.isEmpty()) throw new AssertionError("the server was held until land was made by: " + String.join("; ", this.waited));
		System.out.println("[village-builder test] PASSED UnfinishedLandIsLeftAlone");
	}

	/** Asks it in the middle of land that is still being made, and nowhere near any that is done. */
	private void ask(ServerLevel level, String what, Asked asked) {
		this.asked(level, what, this.nextPatch(), 0, asked);
	}

	/** Asks it on the last column of finished ground, with land still being made to the east. */
	private void besideIt(ServerLevel level, String what, Asked first, Asked asked) {
		ChunkPos finished = this.nextPatch();
		level.getChunk(finished.x(), finished.z());
		BlockPos edge = new BlockPos(finished.getMaxBlockX(), 200, finished.getMinBlockZ() + 8);
		for (int down = 1; down <= 5; down++) {
			for (BlockPos at : BlockPos.betweenClosed(edge.offset(-6, -down, -6), edge.offset(0, -down, 6))) level.setBlock(at, Blocks.STONE.defaultBlockState(), FLAGS);
		}
		try {
			first.of(level, edge);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not set the scene for " + what, e);
		}
		this.asked(level, what, new ChunkPos(finished.x() + 1 + REACH, finished.z()), REACH + 1, (world, place) -> asked.of(world, edge));
	}

	private ChunkPos nextPatch() {
		return new ChunkPos(400 + 60 * this.patches++, 400);
	}

	private void asked(ServerLevel level, String what, ChunkPos middle, int finishedToTheWest, Asked asked) {
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, middle, REACH);
		// Takes up what has been asked for and nothing more: fetching any chunk would also finish some of this land.
		try {
			call(ServerChunkCache.class, level.getChunkSource(), "runDistanceManagerUpdates");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not ask for land", e);
		}
		List<ChunkPos> unfinished = ChunkPos.rangeClosed(middle, REACH).toList();
		for (ChunkPos chunk : unfinished) {
			check(level.hasChunk(chunk.x(), chunk.z()), "the land for " + what + " was never asked for: the scene is wrong");
			check(level.getChunkSource().getChunkNow(chunk.x(), chunk.z()) == null, "the land for " + what + " was finished at once: the scene is wrong");
		}
		if (finishedToTheWest > 0) {
			check(level.getChunkSource().getChunkNow(middle.x() - finishedToTheWest, middle.z()) != null, "the ground for " + what + " is not finished: the scene is wrong");
		}
		BlockableEventLoop<Runnable> work = GrownVillagesBuildCastles.field(ServerChunkCache.class, level.getChunkSource(), "mainThreadProcessor");
		Queue<Runnable> waiting = GrownVillagesBuildCastles.field(BlockableEventLoop.class, work, "pendingRunnables");
		boolean[] asking = {true};
		work.schedule(() -> {
			if (asking[0]) new Throwable("[village-builder test] held by " + what).printStackTrace(System.out);
		});
		Runnable next = waiting.peek();
		check(next != null, "there is no work to see done: the scene is wrong");
		try {
			asked.of(level, middle.getMiddleBlockPosition(100));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not ask for " + what, e);
		}
		asking[0] = false;
		if (waiting.peek() != next) this.waited.add(what);
		level.getChunkSource().removeTicketWithRadius(TicketType.PORTAL, middle, REACH);
	}

	private static void call(Class<?> of, Object on, String name, Object... with) throws ReflectiveOperationException {
		for (Method method : of.getDeclaredMethods()) {
			if (!method.getName().equals(name) || method.getParameterCount() != with.length) continue;
			method.setAccessible(true);
			try {
				method.invoke(on, with);
			} catch (InvocationTargetException e) {
				throw new AssertionError(name + " failed", e.getCause());
			}
			return;
		}
		throw new NoSuchMethodException(of.getSimpleName() + "." + name);
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
