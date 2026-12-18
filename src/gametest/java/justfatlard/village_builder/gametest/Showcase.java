package justfatlard.village_builder.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.village_builder.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

/**
 * The picture for the readme and the mod page: a plains house the Builder has just put up, its
 * Builder's Table out front with the Builder beside it, and villagers come to look.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261218L;
	private static final Identifier HOUSE = Identifier.withDefaultNamespace("village/plains/houses/plains_medium_house_1");

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			// The table and the Builder's coat are drawn by Pandorical's client.
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			Vec3[] frame = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos site = Pictures.flattest(level, spawn, "minecraft:plains", 64, 24);
				if (site == null) site = Pictures.dryGround(level, spawn.getX(), spawn.getZ(), 24);
				if (site == null) throw new AssertionError("no ground for a house near spawn");
				site = Pictures.ground(level, site.getX(), site.getZ());
				Pictures.clearAround(level, site, 22, 16);
				Vec3i size = level.getStructureTemplateManager().get(HOUSE).orElseThrow().getSize();
				// Level grass under the house and all round it, so it stands on the ground rather
				// than on a plinth the levelling cut out of a slope.
				for (BlockPos pos : BlockPos.betweenClosed(site.offset(-14, -1, -12), site.offset(size.getX() + 14, -1, size.getZ() + 18))) {
					for (int down = 1; down <= 3; down++) level.setBlock(pos.below(down), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2 | 16);
					level.setBlock(pos, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
					for (int up = 1; up <= 20; up++) level.setBlock(pos.above(up), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
				}
				if (!Main.BUILDING_MANAGER.placeTemplate(level, site, HOUSE, site, Rotation.NONE)) {
					throw new AssertionError("the house was not built at " + site);
				}
				BlockPos front = Pictures.ground(level, site.getX() + size.getX() / 2, site.getZ() + size.getZ() + 3);
				level.setBlockAndUpdate(front.west(2), Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				return new Vec3[] {Vec3.atBottomCenterOf(front), Vec3.atCenterOf(site).add(size.getX() / 2.0, size.getY() / 2.5, size.getZ() / 2.0)};
			});
			Vec3 front = frame[0];
			// The Builder at the table, the rest stood about looking at the house.
			villager(server, front.add(-1.0, 0, 0.3), "village-builder:builder", 160);
			villager(server, front.add(1.2, 0, 0.8), "minecraft:farmer", 190);
			villager(server, front.add(2.6, 0, 0.1), "minecraft:none", 175);
			villager(server, front.add(0.3, 0, 1.6), "minecraft:librarian", 200);

			Pictures.look(server, front.add(7.0, 2.5, 11.0), frame[1]);
			Pictures.shoot(context, connection, "new-house");
		}
	}

	private static void villager(TestServerContext server, Vec3 at, String profession, float yaw) {
		server.runCommand(("summon minecraft:villager %.2f %.2f %.2f {NoAI:1b,Rotation:[%.1ff,0f],"
			+ "VillagerData:{profession:\"%s\",level:2,type:\"minecraft:plains\"}}")
			.formatted(at.x, at.y, at.z, yaw, profession));
	}
}
