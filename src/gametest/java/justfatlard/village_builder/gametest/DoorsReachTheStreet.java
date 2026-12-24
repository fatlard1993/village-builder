package justfatlard.village_builder.gametest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.JigsawBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * Each biome's vanilla houses, put up as a Builder puts them up, beside a street on one side after
 * another: the house is sunk so its door is at the height the game's own villages give it, and
 * somebody can walk from the street to that door on nothing but path and the house's own floor.
 *
 * <p>The staged ground is coarse dirt, which no house brings, so ground walked on by accident is
 * told from path. A few path blocks lie nearer the house than the street does, as the doorstep of
 * a neighbour's house would, and are not to be taken for the street.
 */
public final class DoorsReachTheStreet implements FabricClientGameTest {
	private static final String MOD_ID = "village-builder";
	private static final int REACH = 26;
	private static final int STREET_AT = 22;
	private static final int DECOY_AT = 18;
	private static final int DEEP = 5;
	private static final int HEADROOM = 24;
	private static final int MAX_SIDE = 14;
	private static final int PER_BIOME = 8;
	private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> session.onServer(server -> {
			ServerLevel world = server.overworld();
			BlockPos player = session.player().blockPosition();
			int floorY = Math.min(world.getMaxY() - HEADROOM - 1, 160);
			BlockPos site = new BlockPos(player.getX(), floorY, player.getZ());
			List<String> failures = new ArrayList<>();
			int built = 0;
			for (Map.Entry<String, List<Identifier>> biome : StructureAnalyzer.villageTemplates(world).entrySet()) {
				Block street = biome.getKey().equals("desert") ? Blocks.SMOOTH_SANDSTONE : Blocks.DIRT_PATH;
				int ofBiome = 0;
				for (Identifier id : biome.getValue()) {
					if (ofBiome == PER_BIOME) break;
					StructureTemplate template = world.getStructureTemplateManager().get(id).orElseThrow();
					Integer doorHeight = doorAboveStreet(template);
					Vec3i size = template.getSize();
					int side = Math.max(size.getX(), size.getZ());
					if (doorHeight == null || side > MAX_SIDE || size.getY() > HEADROOM) continue;
					ofBiome++;
					Direction streetSide = SIDES[built++ % SIDES.length];
					stage(world, site, streetSide, street);
					if (!Main.BUILDING_MANAGER.placeTemplate(world, site, id, site)) {
						failures.add(id + " was not built");
						continue;
					}
					List<BlockPos> doors = lowestDoors(world, site, side);
					if (doors.isEmpty()) {
						failures.add(id + " stands without its door");
					} else if (doors.getFirst().getY() - floorY != doorHeight) {
						failures.add(id + ": its door is " + (doors.getFirst().getY() - floorY) + " above the ground, not " + doorHeight);
					} else if (!walkable(world, site, streetSide, doors)) {
						failures.add(id + ": no way on the path from the street on the " + streetSide + " to its door");
					}
				}
				if (ofBiome == 0) throw new AssertionError("no " + biome.getKey() + " house to try");
			}
			if (!failures.isEmpty()) {
				throw new AssertionError(failures.size() + " of " + built + " houses:\n  " + String.join("\n  ", failures));
			}
			System.out.println("[village-builder test] " + built + " houses sunk to their floors and walked to from the street");
		}));
		System.out.println("[village-builder test] PASSED DoorsReachTheStreet");
	}

	/**
	 * How far above the street a house's lowest door stands in a village the game made, or null if it
	 * has none or that one is a cellar's, below the street.
	 */
	private static Integer doorAboveStreet(StructureTemplate template) {
		Integer entrance = null;
		for (JigsawBlockInfo jigsaw : template.getJigsaws(BlockPos.ZERO, Rotation.NONE)) {
			if (jigsaw.name().getPath().equals("building_entrance")
				&& JigsawBlock.getFrontFacing(jigsaw.state()).getAxis().isHorizontal()) entrance = jigsaw.pos().getY();
		}
		if (entrance == null || template.palettes.isEmpty()) return null;
		int lowest = Integer.MAX_VALUE;
		for (StructureBlockInfo info : template.palettes.getFirst().blocks()) {
			if (isDoorFoot(info.state())) lowest = Math.min(lowest, info.pos().getY());
		}
		return lowest == Integer.MAX_VALUE || lowest < entrance ? null : lowest - entrance;
	}

	private static List<BlockPos> lowestDoors(ServerLevel world, BlockPos site, int side) {
		for (int dy = -DEEP; dy < HEADROOM; dy++) {
			List<BlockPos> doors = new ArrayList<>();
			for (BlockPos pos : BlockPos.betweenClosed(site.offset(0, dy, 0), site.offset(side - 1, dy, side - 1))) {
				if (isDoorFoot(world.getBlockState(pos))) doors.add(pos.immutable());
			}
			if (!doors.isEmpty()) return doors;
		}
		return List.of();
	}

	private static boolean isDoorFoot(BlockState state) {
		return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
	}

	private static boolean walkable(ServerLevel world, BlockPos site, Direction streetSide, List<BlockPos> doors) {
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		BlockPos start = site.relative(streetSide, STREET_AT);
		open.add(start);
		seen.add(start);
		while (!open.isEmpty()) {
			BlockPos at = open.poll();
			if (doors.contains(at)) return true;
			for (Direction side : SIDES) {
				for (int dy = -1; dy <= 1; dy++) {
					BlockPos next = at.relative(side).above(dy);
					if (Math.abs(next.getX() - site.getX()) > REACH || Math.abs(next.getZ() - site.getZ()) > REACH) continue;
					if (standable(world, next) && seen.add(next)) open.add(next);
				}
			}
		}
		return false;
	}

	private static boolean standable(ServerLevel world, BlockPos feet) {
		BlockState floor = world.getBlockState(feet.below());
		return !floor.is(Blocks.COARSE_DIRT) && !floor.getCollisionShape(world, feet.below()).isEmpty()
			&& passable(world, feet) && passable(world, feet.above());
	}

	private static boolean passable(ServerLevel world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return state.getBlock() instanceof DoorBlock || state.getCollisionShape(world, pos).isEmpty();
	}

	private static void stage(ServerLevel world, BlockPos site, Direction streetSide, Block street) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
		Direction along = streetSide.getClockWise();
		for (int dx = -REACH; dx <= REACH; dx++) {
			for (int dz = -REACH; dz <= REACH; dz++) {
				for (int dy = -DEEP; dy < HEADROOM; dy++) {
					world.setBlock(site.offset(dx, dy, dz), (dy < 0 ? Blocks.COARSE_DIRT : Blocks.AIR).defaultBlockState(), flags);
				}
			}
		}
		for (int i = -REACH; i <= REACH; i++) {
			world.setBlock(site.relative(streetSide, STREET_AT).relative(along, i).below(), street.defaultBlockState(), flags);
		}
		for (int i = 0; i < 3; i++) {
			world.setBlock(site.relative(streetSide, DECOY_AT).relative(along, i).below(), Blocks.DIRT_PATH.defaultBlockState(), flags);
		}
	}
}
