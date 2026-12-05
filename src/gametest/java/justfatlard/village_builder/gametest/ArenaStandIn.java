package justfatlard.village_builder.gametest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/**
 * The stand-in arena, {@code pvp-dimensions-justfatlard:overworld} as a flat overworld, for a test
 * game without PvP Dimensions. A pack of its own, added only then: shipped as plain test data it
 * took the id over from the real arena whenever PvP Dimensions was loaded too (the suite's shared
 * test client), and a load condition on it drops the id altogether rather than falling back to PvP
 * Dimensions' own file, since only the topmost file of an id is ever read.
 */
public final class ArenaStandIn implements ModInitializer {
	@Override
	public void onInitialize() {
		if (FabricLoader.getInstance().isModLoaded("pvp-dimensions-justfatlard")) return;
		FabricLoader.getInstance().getModContainer("village-builder-gametest").ifPresent(mod ->
			ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath("village-builder-gametest", "arena_standin"),
				"resourcepacks/arena_standin", mod, PackActivationType.DEFAULT_ENABLED));
	}
}
