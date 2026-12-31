package justfatlard.village_builder.gametest;

import java.util.List;
import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * This mod loads, its mixins bind, and a world comes up with it installed.
 *
 * <p>Getting there proves most of it: a mixin that no
 * longer applies refuses the mod outright, a registration that throws takes the client down, and a
 * datapack that will not parse fails the world. Anything this mod can only be caught doing with a
 * player in hand belongs in the body of {@link Smoke#run}, added here when there is something
 * worth watching for; at the full level it checks the composed sounds load.
 */
public final class SmokeTest implements FabricClientGameTest {
	private static final String MOD_ID = "village-builder";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "village-builder", session -> {
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.LOOM, Main.BUILDERS_TABLE_ITEM)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.MAP, Main.BUILDERS_FLAG_ITEM)
				.verify();
			VillageTab.hasItsPicture(context);
			// At the full level: a finished building's hammer knocks are composed on the client from wood and stone.
			composed(context, "built", 3, "a finished building's knocks");
		});
	}

	/** A composed sound has to load, keep its pattern, and name only sounds the game has. */
	private static void composed(ClientGameTestContext context, String name, int steps, String what) {
		// Pandorical's client classes are not on this test's compile path, so it is asked by name.
		var id = Identifier.fromNamespaceAndPath("village-builder", name);
		Object composed = context.computeOnClient(client -> call(strands(), null, "composed", id));
		if (composed == null) throw new AssertionError(what + " was not loaded as a composed sound");
		List<?> pattern = (List<?>) call(composed.getClass(), composed, "pattern");
		if (pattern.size() != steps) throw new AssertionError(what + " lost its pattern: " + pattern);
		for (Object named : (List<?>) call(composed.getClass(), composed, "sounds")) {
			if (context.computeOnClient(client -> client.getSoundManager().getSoundEvent((Identifier) named)) == null) {
				throw new AssertionError(what + " names " + named + ", which the game has no sound for");
			}
		}
	}

	private static Class<?> strands() {
		try {
			return Class.forName("justfatlard.pandorical.client.ambience.Strands");
		} catch (ClassNotFoundException e) {
			throw new AssertionError("Pandorical has no Strands to ask for composed sounds", e);
		}
	}

	private static Object call(Class<?> type, Object on, String method, Object... args) {
		try {
			for (var each : type.getMethods()) {
				if (each.getName().equals(method) && each.getParameterCount() == args.length) return each.invoke(on, args);
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not ask Pandorical's " + type.getSimpleName() + "." + method, e);
		}
		throw new AssertionError("Pandorical's " + type.getSimpleName() + " has no " + method);
	}
}
