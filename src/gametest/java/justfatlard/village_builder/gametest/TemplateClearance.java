package justfatlard.village_builder.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.building.StructureAnalyzer;
import justfatlard.village_builder.building.StructureEntry;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_builder.village.VillageNeedsAnalyzer.VillageNeed;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * A building another mod registers with too small a clearance (village-mail's 9x7 post offices
 * came with 5) is still sited on, and claims, the whole of the ground its template stands on: the
 * clearance the builders use is at least the template's longer side, every facing of the template
 * fits inside it, and the claim it records keeps a later building off its far corner. A procedural
 * entry, which has no template to measure, keeps the clearance it was given.
 */
public final class TemplateClearance implements FabricClientGameTest {
	private static final String MOD_ID = "village-builder";
	private static final int TOO_SMALL = 3;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> session.onServer(server -> {
			ServerLevel overworld = server.overworld();
			Identifier id = pick(overworld);
			Vec3i size = overworld.getStructureTemplateManager().get(id).orElseThrow().getSize();
			int longest = Math.max(size.getX(), size.getZ());
			StructureEntry original = Main.STRUCTURE_REGISTRY.get(id);
			List<String> failures = new ArrayList<>();
			try {
				// The way a mod hands one over, with a clearance smaller than the building.
				VillageBuilderAPI.registerStructure(id, "Undersized test building", VillageNeed.HOUSING, List.of(), Set.of(), TOO_SMALL);
				StructureEntry registered = Main.STRUCTURE_REGISTRY.get(id);
				if (registered.clearanceSize() != TOO_SMALL) throw new AssertionError("the undersized registration did not take");
				int clearance = registered.clearanceIn(overworld);
				if (clearance < longest) {
					failures.add("clearance " + clearance + " for a " + size.getX() + "x" + size.getZ() + " template registered with " + TOO_SMALL);
				}

				StructureTemplate template = overworld.getStructureTemplateManager().get(id).orElseThrow();
				for (Rotation rotation : Rotation.values()) {
					BoundingBox turned = template.getBoundingBox(new StructurePlaceSettings().setMirror(Mirror.NONE).setRotation(rotation), BlockPos.ZERO);
					if (turned.getXSpan() > clearance || turned.getZSpan() > clearance) {
						failures.add(rotation + ": a " + turned.getXSpan() + "x" + turned.getZSpan() + " footprint outruns clearance " + clearance);
					}
				}

				// The claim recorded once it stands keeps a second building off its far corner.
				BlockPos site = new BlockPos(1000, 64, 1000);
				VillageData village = new VillageData(site.offset(-20, 0, -20));
				village.recordBuiltStructure(site, clearance);
				BlockPos farCorner = site.offset(longest - 1, 0, longest - 1);
				if (!village.overlapsExistingStructure(farCorner, 1)) {
					failures.add("a building could go up at " + farCorner.subtract(site) + ", inside the " + longest + "-block template's ground");
				}

				// A procedural entry has nothing to measure and keeps what it was given.
				StructureEntry procedural = new StructureEntry(id, "Procedural test building", Set.of(VillageNeed.HOUSING), List.of(), Set.of(),
					TOO_SMALL, StructureEntry.Source.MOD_REGISTERED, null, StructureEntry.UNLIMITED,
					(world, origin, random, biome, facing) -> null);
				if (procedural.clearanceIn(overworld) != TOO_SMALL) {
					failures.add("a procedural entry's clearance became " + procedural.clearanceIn(overworld) + ", not its own " + TOO_SMALL);
				}
			} finally {
				if (original != null) Main.STRUCTURE_REGISTRY.register(original);
			}
			if (!failures.isEmpty()) {
				throw new AssertionError(id + " (" + size.getX() + "x" + size.getZ() + "):\n  " + String.join("\n  ", failures));
			}
			System.out.println("[village-builder test] " + id + " registered with clearance " + TOO_SMALL + " keeps its whole " + longest + "-block ground");
		}));
		System.out.println("[village-builder test] PASSED TemplateClearance");
	}

	/** The first vanilla house, by id, whose longer side is well past the undersized clearance. */
	private static Identifier pick(ServerLevel world) {
		List<Identifier> all = new ArrayList<>();
		for (Map.Entry<String, List<Identifier>> biome : StructureAnalyzer.villageTemplates(world).entrySet()) all.addAll(biome.getValue());
		all.sort(null);
		for (Identifier id : all) {
			var found = world.getStructureTemplateManager().get(id);
			if (found.isEmpty()) continue;
			Vec3i size = found.get().getSize();
			if (Math.max(size.getX(), size.getZ()) >= TOO_SMALL + 4) return id;
		}
		throw new AssertionError("no vanilla village house is bigger than " + (TOO_SMALL + 4) + " blocks on a side");
	}
}
