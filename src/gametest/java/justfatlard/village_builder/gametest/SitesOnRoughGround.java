package justfatlard.village_builder.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.Groundwork;
import justfatlard.village_builder.village.SiteSearch;
import justfatlard.village_builder.village.SiteSearch.Obstacle;
import justfatlard.village_builder.village.SiteSearch.Outcome;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap.Types;

/**
 * The one plot a village has is found wherever it is, broken ground is built on and levelled, a
 * frozen river never is, and a refusal says what was in the way.
 */
public final class SitesOnRoughGround implements FabricClientGameTest {
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/snowy/houses/snowy_small_house_1");
	private static final int SIZE = 7;
	private static final int RANGE = 20;
	private static final int REACH = RANGE + SIZE + 3;
	private static final int PATCH_AT = 10;
	private static final int PATCH_SIDE = SIZE + 2;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			ServerLevel world = server.overworld();
			BlockPos center = session.player().blockPosition().atY(160);

			stage(world, center, (dx, dz) -> 0, (dx, dz) -> Blocks.ICE);
			Outcome frozen = search(world, center).find(HOUSE, SIZE);
			check(frozen.site() == null && frozen.obstacle() == Obstacle.WATER, "a village on ice was told " + frozen);
			check(!search(world, center).hasRoomFor(SIZE), "a village on ice plans a house it has no room for");

			stage(world, center, (dx, dz) -> 0, (dx, dz) -> onPatch(dx, dz) ? Blocks.GRASS_BLOCK : Blocks.ICE);
			for (int i = 0; i < 20; i++) {
				Outcome found = search(world, center).find(HOUSE, SIZE);
				check(found.site() != null && covers(found.site().subtract(center)), "the one plot was not found: " + found);
			}
			check(search(world, center).hasRoomFor(SIZE), "a village with one plot does not know it");
			Outcome corner = search(world, center).findAround(center.offset(PATCH_AT, 0, PATCH_AT), SIZE);
			check(corner.site() != null && covers(corner.site().subtract(center)), "a flag at the plot's corner got " + corner);
			Outcome onIce = search(world, center).findAround(center, SIZE);
			check(onIce.obstacle() == Obstacle.WATER, "a flag on ice got " + onIce);

			stage(world, center, (dx, dz) -> 0, (dx, dz) -> Blocks.STONE_BRICKS);
			check(search(world, center).find(HOUSE, SIZE).obstacle() == Obstacle.BUILDINGS, "a paved square was built on unasked");
			check(search(world, center).findAround(center, SIZE).site() != null, "a flag on a level paved square was refused");

			stage(world, center, (dx, dz) -> 3 * Math.floorMod(Math.floorDiv(dx, 3), 2), (dx, dz) -> Blocks.GRASS_BLOCK);
			check(search(world, center).find(HOUSE, SIZE).obstacle() == Obstacle.SLOPE, "three-block ledges were taken for a site");

			stage(world, center, (dx, dz) -> Math.floorMod(Math.floorDiv(dx, 3), 2), (dx, dz) -> Blocks.GRASS_BLOCK);
			Outcome stepped = search(world, center).find(HOUSE, SIZE);
			check(stepped.site() != null, "ground in one-block steps was refused for " + stepped.obstacle());
			BlockPos site = stepped.site();
			check(Groundwork.level(world, site, SIZE, SIZE), "the plot was not levelled");
			for (BlockPos at : BlockPos.betweenClosed(site, site.offset(SIZE - 1, 0, SIZE - 1))) {
				int height = world.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
				check(height == site.getY(), "the plot is " + (height - site.getY()) + " off level at " + at.subtract(site));
				check(world.getBlockState(at.below()).is(Blocks.GRASS_BLOCK), "levelling left " + world.getBlockState(at.below()) + " for grass");
			}
			check(Main.BUILDING_MANAGER.placeTemplate(world, site, HOUSE, center), "the house was not built on stepped ground");
			System.out.println("[village-builder test] sites found on broken ground and refused on ice");
		}));
		System.out.println("[village-builder test] PASSED SitesOnRoughGround");
	}

	private static SiteSearch search(ServerLevel world, BlockPos center) {
		return new SiteSearch(world, center, null, RANGE);
	}

	private static boolean onPatch(int dx, int dz) {
		return dx >= PATCH_AT && dx < PATCH_AT + PATCH_SIDE && dz >= PATCH_AT && dz < PATCH_AT + PATCH_SIDE;
	}

	private static boolean covers(BlockPos origin) {
		return onPatch(origin.getX(), origin.getZ()) && onPatch(origin.getX() + SIZE - 1, origin.getZ() + SIZE - 1);
	}

	private interface Height {
		int at(int dx, int dz);
	}

	private interface Top {
		Block at(int dx, int dz);
	}

	private static void stage(ServerLevel world, BlockPos center, Height height, Top top) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
		for (int dx = -REACH; dx <= REACH; dx++) {
			for (int dz = -REACH; dz <= REACH; dz++) {
				int feet = height.at(dx, dz);
				for (int dy = -5; dy < 12; dy++) {
					Block block = dy >= feet ? Blocks.AIR : dy == feet - 1 ? top.at(dx, dz) : Blocks.DIRT;
					world.setBlock(center.offset(dx, dy, dz), block.defaultBlockState(), flags);
				}
			}
		}
	}

	private static void check(boolean held, String otherwise) {
		if (!held) throw new AssertionError(otherwise);
	}
}
