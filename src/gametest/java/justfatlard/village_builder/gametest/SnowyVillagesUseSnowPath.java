package justfatlard.village_builder.gametest;

import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * With Snow Path installed, a snowy village's new houses come with snow path and no dirt path:
 * the way to the street, the way to the table where there is no street, and what the house's own
 * template holds. A street laid in dirt before Snow Path was added does not carry on in dirt, and
 * a plains village is left as it was.
 */
public final class SnowyVillagesUseSnowPath implements FabricClientGameTest {
	private static final int REACH = 26;
	private static final int STREET_AT = 22;
	private static final int CENTER_AT = -14;
	private static final int DEEP = 5;
	private static final int HEADROOM = 24;
	private static final int BIOME_REACH = 12;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("snow-path-justfatlard")) {
			System.out.println("[village-builder test] SnowyVillagesUseSnowPath: Snow Path is not loaded, so nothing was tried");
			return;
		}
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			ServerLevel world = server.overworld();
			Block snowPath = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("snow-path-justfatlard", "snow_path"));
			BlockPos site = session.player().blockPosition().atY(160);
			List<Identifier> houses = StructureAnalyzer.villageTemplates(world).get("snowy").stream().limit(8).toList();
			List<String> wrong = new ArrayList<>();

			fillBiome(world, site, Biomes.SNOWY_PLAINS);
			for (Identifier house : houses) {
				build(world, site, house, Blocks.DIRT_PATH, snowPath, Blocks.DIRT_PATH, wrong);
				build(world, site, house, snowPath, snowPath, Blocks.DIRT_PATH, wrong);
				build(world, site, house, null, snowPath, Blocks.DIRT_PATH, wrong);
			}
			fillBiome(world, site, Biomes.PLAINS);
			build(world, site, houses.getFirst(), Blocks.DIRT_PATH, Blocks.DIRT_PATH, snowPath, wrong);
			build(world, site, houses.getFirst(), null, Blocks.DIRT_PATH, snowPath, wrong);

			if (!wrong.isEmpty()) throw new AssertionError(String.join("\n  ", wrong));
			System.out.println("[village-builder test] " + houses.size() + " snowy houses pathed in snow path");
		}));
		System.out.println("[village-builder test] PASSED SnowyVillagesUseSnowPath");
	}

	/** Puts a house up beside a street of one block, or none, and looks at every path block that was not there before. */
	private static void build(ServerLevel world, BlockPos site, Identifier house, Block street, Block wanted, Block unwanted, List<String> wrong) {
		stage(world, site, street);
		String what = house + " beside " + (street == null ? "no street" : street);
		if (!Main.BUILDING_MANAGER.placeTemplate(world, site, house, site.offset(CENTER_AT, 0, 0))) {
			wrong.add(what + " was not built");
			return;
		}
		int laid = 0;
		int stray = 0;
		for (BlockPos pos : BlockPos.betweenClosed(site.offset(-REACH, -DEEP, -REACH), site.offset(REACH, HEADROOM - 1, REACH))) {
			if (pos.getX() == site.getX() + STREET_AT) continue;
			Block block = world.getBlockState(pos).getBlock();
			if (block == wanted) laid++;
			if (block == unwanted) stray++;
		}
		if (laid == 0 || stray > 0) wrong.add(what + ": " + laid + " of " + wanted + " laid, and " + stray + " of " + unwanted);
	}

	private static void stage(ServerLevel world, BlockPos site, Block street) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
		for (BlockPos pos : BlockPos.betweenClosed(site.offset(-REACH, -DEEP, -REACH), site.offset(REACH, HEADROOM - 1, REACH))) {
			Block block = pos.getY() >= site.getY() ? Blocks.AIR : Blocks.COARSE_DIRT;
			if (street != null && pos.getY() == site.getY() - 1 && pos.getX() == site.getX() + STREET_AT) block = street;
			world.setBlock(pos, block.defaultBlockState(), flags);
		}
	}

	private static void fillBiome(ServerLevel world, BlockPos site, ResourceKey<Biome> biome) {
		BlockPos center = site.offset(CENTER_AT, 0, 0);
		var filled = FillBiomeCommand.fill(world, center.offset(-BIOME_REACH, -BIOME_REACH, -BIOME_REACH),
			center.offset(BIOME_REACH, BIOME_REACH, BIOME_REACH), world.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome));
		filled.ifRight(refused -> { throw new AssertionError("could not make the ground " + biome.identifier() + ": " + refused.getMessage()); });
	}
}
