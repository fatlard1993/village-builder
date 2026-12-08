package justfatlard.village_builder.gametest;

import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * The Builder's Table sits among vanilla's workstations in Functional Blocks, straight after the
 * loom, and the Builder's Flag in Tools and Utilities straight after the map: no tab of their own.
 */
public final class CreativeTabPlacing implements FabricClientGameTest {
	private static final String MOD_ID = "village-builder";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.LOOM, Main.BUILDERS_TABLE_ITEM)
				.after(CreativeModeTabs.TOOLS_AND_UTILITIES, Items.MAP, Main.BUILDERS_FLAG_ITEM)
				.verify();
		});
		System.out.println("[village-builder test] PASSED CreativeTabPlacing");
	}
}
