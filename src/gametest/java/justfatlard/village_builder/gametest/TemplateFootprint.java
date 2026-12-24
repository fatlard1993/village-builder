package justfatlard.village_builder.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * A building put up from a template stands on the ground that was searched and levelled for it,
 * whichever way it faces: the levelled area runs from the build position across the template's
 * turned width and depth, and every block the template places lands inside it and reaches each of
 * its edges.
 *
 * <p>A vanilla house that is longer one way than the other, so a turn that forgot to swap the two
 * would show, and whose blocks reach all four sides of its box, so "fills the footprint" can be
 * asked of it. Each facing goes up on its own patch of flat mossy stone strewn with short grass; the grass
 * outside the footprint must all still stand, so nothing was built or cleared beside it.
 */
public final class TemplateFootprint implements FabricClientGameTest {
	private static final String MOD_ID = "village-builder";
	private static final int MAX_SIDE = 14;
	private static final int SPACING = 40;
	private static final int HEADROOM = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> session.onServer(server -> {
			ServerLevel overworld = server.overworld();
			Identifier id = pick(overworld);
			StructureTemplate template = overworld.getStructureTemplateManager().get(id).orElseThrow();
			Vec3i size = template.getSize();

			BlockPos player = session.player().blockPosition();
			int floorY = Math.min(overworld.getMaxY() - HEADROOM - 1, 160);
			Rotation[] rotations = Rotation.values();
			List<String> failures = new ArrayList<>();
			for (int i = 0; i < rotations.length; i++) {
				Rotation rotation = rotations[i];
				// Four patches in a square about the player, so every one is in loaded chunks.
				BlockPos site = new BlockPos(player.getX() + (i % 2 == 0 ? -1 : 1) * SPACING / 2, floorY,
					player.getZ() + (i < 2 ? -1 : 1) * SPACING / 2);
				int reach = SPACING / 2 - 2;
				stage(overworld, site, reach, floorY);
				if (overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site.getX(), site.getZ()) != floorY) {
					throw new AssertionError("the staged floor at " + site + " is not the surface");
				}

				boolean turned = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
				int width = turned ? size.getZ() : size.getX();
				int depth = turned ? size.getX() : size.getZ();

				if (!Main.BUILDING_MANAGER.placeTemplate(overworld, site, id, site, rotation)) {
					throw new AssertionError(id + " was not placed facing " + rotation);
				}

				int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
				List<BlockPos> trampled = new ArrayList<>();
				for (int dx = -reach; dx <= reach; dx++) {
					for (int dz = -reach; dz <= reach; dz++) {
						boolean inside = dx >= 0 && dx < width && dz >= 0 && dz < depth;
						BlockPos tuft = site.offset(dx, 0, dz);
						if (!inside && !overworld.getBlockState(tuft).is(Blocks.SHORT_GRASS)) trampled.add(tuft);
						// From the lowest layer a house may be sunk to: the staged ground is told from the house by its blocks.
						for (int dy = -3; dy < HEADROOM; dy++) {
							BlockState state = overworld.getBlockState(site.offset(dx, dy, dz));
							if (state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.STONE)) continue;
							minX = Math.min(minX, dx);
							maxX = Math.max(maxX, dx);
							minZ = Math.min(minZ, dz);
							maxZ = Math.max(maxZ, dz);
						}
					}
				}
				String placed = "x " + minX + ".." + maxX + ", z " + minZ + ".." + maxZ;
				String wanted = "x 0.." + (width - 1) + ", z 0.." + (depth - 1);
				if (!placed.equals(wanted)) {
					failures.add(rotation + ": placed blocks span " + placed + " of a levelled footprint " + wanted);
				}
				if (!trampled.isEmpty()) {
					failures.add(rotation + ": " + trampled.size() + " columns outside the footprint were built on or cleared, first " + trampled.getFirst().subtract(site));
				}
			}
			if (!failures.isEmpty()) {
				throw new AssertionError(id + " (" + size.getX() + "x" + size.getZ() + ") off its footprint:\n  " + String.join("\n  ", failures));
			}
			System.out.println("[village-builder test] " + id + " stood on its footprint facing all four ways");
		}));
		System.out.println("[village-builder test] PASSED TemplateFootprint");
	}

	/** A flat mossy stone floor with short grass on it and open air above, over a square either side of the site. */
	private static void stage(ServerLevel world, BlockPos site, int reach, int floorY) {
		for (int dx = -reach - 2; dx <= reach + 2; dx++) {
			for (int dz = -reach - 2; dz <= reach + 2; dz++) {
				int x = site.getX() + dx;
				int z = site.getZ() + dz;
				for (int y = floorY - 4; y < floorY - 1; y++) world.setBlock(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState(), 2);
				// Moss, which grass can grow on (on bare stone the first shape update knocks it down)
				// and which a builder's path never turns over.
				world.setBlock(new BlockPos(x, floorY - 1, z), Blocks.MOSS_BLOCK.defaultBlockState(), 2);
				world.setBlock(new BlockPos(x, floorY, z), Blocks.SHORT_GRASS.defaultBlockState(), 2);
				for (int y = floorY + 1; y < world.getMaxY(); y++) {
					BlockPos pos = new BlockPos(x, y, z);
					if (!world.getBlockState(pos).isAir()) world.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}

	/**
	 * The first vanilla house, by id, that is longer one way than the other, small enough for its
	 * patch, carries no entities, and whose blocks touch every side of its box.
	 */
	private static Identifier pick(ServerLevel world) {
		List<Identifier> all = new ArrayList<>();
		for (Map.Entry<String, List<Identifier>> biome : StructureAnalyzer.villageTemplates(world).entrySet()) all.addAll(biome.getValue());
		all.sort(null);
		for (Identifier id : all) {
			Optional<StructureTemplate> found = world.getStructureTemplateManager().get(id);
			if (found.isEmpty()) continue;
			StructureTemplate template = found.get();
			Vec3i size = template.getSize();
			if (size.getX() == size.getZ() || Math.max(size.getX(), size.getZ()) > MAX_SIDE) continue;
			if (!template.entityInfoList.isEmpty() || template.palettes.isEmpty()) continue;
			int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
			for (StructureBlockInfo info : template.palettes.getFirst().blocks()) {
				if (info.state().isAir() || info.state().is(Blocks.JIGSAW) || info.state().is(Blocks.SHORT_GRASS)) continue;
				minX = Math.min(minX, info.pos().getX());
				maxX = Math.max(maxX, info.pos().getX());
				minZ = Math.min(minZ, info.pos().getZ());
				maxZ = Math.max(maxZ, info.pos().getZ());
			}
			if (minX == 0 && minZ == 0 && maxX == size.getX() - 1 && maxZ == size.getZ() - 1) return id;
		}
		throw new AssertionError("no vanilla village house is longer one way than the other and fills its box");
	}
}
