package justfatlard.village_builder.gametest;

import java.util.List;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.api.VillageBuilderAPI;
import justfatlard.village_builder.village.VillageData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A gift to a village whose stores are full is kept, not destroyed. */
public final class FullStoresKeepGifts implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] table = new BlockPos[1];
			session.onServer(server -> {
				table[0] = session.player().blockPosition().east(3);
				server.overworld().setBlockAndUpdate(table[0], Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = Main.VILLAGE_DATA_MANAGER.getVillageData(level, table[0]);
				village.tryAddMaterial(Items.DIRT, 27 * 64);
				var result = VillageBuilderAPI.processDonatedMaterials(level, table[0], List.of(new ItemStack(Items.COBBLESTONE, 64)));
				if (result.overflowLost() != 0) {
					throw new AssertionError(result.overflowLost() + " of 64 cobblestone were destroyed for want of room");
				}
				int taken = result.accepted().stream().mapToInt(ItemStack::getCount).sum();
				if (taken != 64) throw new AssertionError("the village took 64 cobblestone and says it took " + taken);
			});
		});
	}
}
