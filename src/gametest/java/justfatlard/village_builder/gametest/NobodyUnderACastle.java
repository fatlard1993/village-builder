package justfatlard.village_builder.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.BuildPlan;
import justfatlard.village_builder.api.BuildPlanProvider;
import justfatlard.village_builder.building.StructureEntry;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The largest building there is goes up over a player in the middle of its site, and they are out of its walls after:
 * a Castle Seat where Village Castles is installed, and always a block of stone as big, the furthest there is to go.
 */
public final class NobodyUnderACastle implements FabricClientGameTest {
	private static final int SIZE = 44;
	private static final int REACH = 60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			boolean castles = FabricLoader.getInstance().isModLoaded("village-castles");
			if (!castles) System.out.println("[village-builder test] SKIPPED a real Castle Seat over a player: Village Castles is not in this game");
			for (boolean seat : castles ? new boolean[] {false, true} : new boolean[] {false}) {
				session.onServer(server -> {
					ServerLevel level = server.overworld();
					ServerPlayer player = session.player();
					player.setGameMode(GameType.SURVIVAL);
					BlockPos site = player.blockPosition().atY(160);
					int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
					for (BlockPos at : BlockPos.betweenClosed(site.offset(-REACH, -4, -REACH), site.offset(REACH, 40, REACH))) {
						level.setBlock(at, (at.getY() < site.getY() ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), flags);
					}
					BlockPos corner = site.offset(-SIZE / 2, 0, -SIZE / 2);
					StructureEntry entry = Main.STRUCTURE_REGISTRY.get(Identifier.parse("village-castles:villager_castle_large"));
					if (seat && entry == null) throw new AssertionError("Village Castles is here and its Castle Seat is not known");
					List<Vec3> from = seat ? spots(site) : List.of(Vec3.atBottomCenterOf(site));
					int stuck = 0;
					for (Vec3 stood : from) {
						player.teleportTo(stood.x, stood.y, stood.z);
						if (!Main.BUILDING_MANAGER.placeBuildPlan(level, corner, seat ? entry.planProvider() : stone(), "plains", SIZE, site.offset(-40, 0, 0))) {
							throw new AssertionError("the castle was not built: the scene is wrong");
						}
						if (!level.noBlockCollision(player, player.getBoundingBox().move(stood.subtract(player.position())).deflate(0.01))) stuck++;
						if (!level.noBlockCollision(player, player.getBoundingBox().deflate(0.01))) throw new AssertionError("a player at " + stood + " was built into " + (seat ? "a Castle Seat" : "stone"));
						for (BlockPos at : BlockPos.betweenClosed(corner.offset(-2, 0, -2), corner.offset(SIZE + 2, 40, SIZE + 2))) level.setBlock(at, Blocks.AIR.defaultBlockState(), flags);
					}
					if (stuck == 0) throw new AssertionError("nothing was built where the player stood: the scene is wrong");
					System.out.println("[village-builder test] a player was in the way of " + stuck + " of " + from.size() + (seat ? " Castle Seats" : " blocks of stone"));
				});
			}
		});
		System.out.println("[village-builder test] PASSED NobodyUnderACastle");
	}

	/** The middle and round it: a castle's plan differs each time, and is mostly rooms. */
	private static List<Vec3> spots(BlockPos middle) {
		List<Vec3> out = new ArrayList<>();
		for (int x = -8; x <= 8; x += 4) for (int z = -8; z <= 8; z += 4) out.add(Vec3.atBottomCenterOf(middle.offset(x, 0, z)));
		return out;
	}

	private static BuildPlanProvider stone() {
		Map<BlockPos, BlockState> blocks = new HashMap<>();
		for (BlockPos at : BlockPos.betweenClosed(0, 0, 0, SIZE - 1, 29, SIZE - 1)) blocks.put(at.immutable(), Blocks.STONE.defaultBlockState());
		return (level, origin, random, biome, facing) -> new BuildPlan(new Vec3i(SIZE, 30, SIZE), blocks, List.of());
	}
}
