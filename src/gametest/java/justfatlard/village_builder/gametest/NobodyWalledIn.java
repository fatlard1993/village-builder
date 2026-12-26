package justfatlard.village_builder.gametest;

import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.Main;
import justfatlard.village_builder.building.StructureAnalyzer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

/**
 * A crowd stands on every spot a house is about to cover, a player and a horse with a rider among
 * them, and the house goes up: none of them is in a wall after, all are on a floor close by, and one
 * who stood clear of it has not been moved.
 */
public final class NobodyWalledIn implements FabricClientGameTest {
	private static final int REACH = 30;
	private static final int FAR = 24;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			session.onServer(server -> {
				ServerLevel world = server.overworld();
				ServerPlayer player = session.player();
				player.setGameMode(GameType.SURVIVAL);
				BlockPos site = player.blockPosition().atY(160);
				int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
				List<Identifier> houses = StructureAnalyzer.villageTemplates(world).get("plains").stream().limit(6).toList();
				List<String> wrong = new ArrayList<>();
				int wouldBeStuck = 0;
				for (Identifier house : houses) {
					for (BlockPos pos : BlockPos.betweenClosed(site.offset(-REACH, -5, -REACH), site.offset(REACH, 24, REACH))) {
						world.setBlock(pos, (pos.getY() >= site.getY() ? Blocks.AIR : Blocks.COARSE_DIRT).defaultBlockState(), flags);
					}
					Vec3i size = world.getStructureTemplateManager().get(house).orElseThrow().getSize();
					List<Entity> crowd = new ArrayList<>();
					List<Vec3> stood = new ArrayList<>();
					for (int x = 0; x < size.getX(); x++) for (int z = 0; z < size.getZ(); z++) {
						crowd.add(stand(world, EntityTypes.VILLAGER.create(world, EntitySpawnReason.COMMAND), site.offset(x, 0, z)));
					}
					Entity horse = stand(world, EntityTypes.HORSE.create(world, EntitySpawnReason.COMMAND), site.offset(size.getX() / 2, 0, 0));
					Entity rider = stand(world, EntityTypes.ZOMBIE.create(world, EntitySpawnReason.COMMAND), site.offset(size.getX() / 2, 0, 0));
					rider.startRiding(horse, true, false);
					crowd.add(horse);
					crowd.add(rider);
					player.teleportTo(site.getX() + 0.5, site.getY(), site.getZ() + 0.5);
					crowd.add(player);
					Entity bystander = stand(world, EntityTypes.VILLAGER.create(world, EntitySpawnReason.COMMAND), site.offset(-FAR, 0, -FAR));
					Vec3 clear = bystander.position();
					for (Entity one : crowd) stood.add(one.position());

					if (!Main.BUILDING_MANAGER.placeTemplate(world, site, house, site.offset(-14, 0, 0), Rotation.NONE)) throw new AssertionError(house + " was not built: the scene is wrong");
					for (int i = 0; i < crowd.size(); i++) {
						Entity one = crowd.get(i);
						String who = house + ": a " + one.getType().toShortString() + " from " + BlockPos.containing(stood.get(i)).subtract(site);
						if (!world.noBlockCollision(one, one.getBoundingBox().move(stood.get(i).subtract(one.position())).deflate(0.01))) wouldBeStuck++;
						if (!world.noBlockCollision(one, one.getBoundingBox().deflate(0.01))) wrong.add(who + " is in a wall");
						if (one.position().distanceTo(stood.get(i)) > 16) wrong.add(who + " was sent " + Math.round(one.position().distanceTo(stood.get(i))) + " blocks away");
					}
					if (rider.getVehicle() != horse) wrong.add(house + ": the rider was thrown from the horse");
					if (!bystander.position().equals(clear)) wrong.add(house + ": somebody clear of it was moved");
					for (Entity one : crowd) if (one != player) one.discard();
					bystander.discard();
				}
				if (wouldBeStuck < houses.size()) throw new AssertionError("only " + wouldBeStuck + " were ever in the way: the scene is wrong");
				if (!wrong.isEmpty()) throw new AssertionError(wrong.size() + " wrong:\n  " + String.join("\n  ", wrong.subList(0, Math.min(12, wrong.size()))));
				System.out.println("[village-builder test] " + wouldBeStuck + " stepped out of " + houses.size() + " houses");
			});
			// The player's own game agrees, once it has caught up
			session.waitTicks(40);
			session.onServer(server -> {
				ServerPlayer player = session.player();
				if (player.isInWall() || player.getHealth() < player.getMaxHealth()) throw new AssertionError("the player is in a wall, or was hurt by one: " + player.getHealth());
			});
		});
		System.out.println("[village-builder test] PASSED NobodyWalledIn");
	}

	private static Entity stand(ServerLevel world, Entity entity, BlockPos at) {
		if (entity instanceof net.minecraft.world.entity.Mob mob) mob.setNoAi(true);
		entity.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0F, 0F);
		world.addFreshEntity(entity);
		return entity;
	}
}
