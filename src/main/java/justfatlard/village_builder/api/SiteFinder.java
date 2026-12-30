package justfatlard.village_builder.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * Chooses where a procedural structure that needs particular ground goes: a pier where the village
 * meets the water, say, which the ordinary search (a level, solid, clear patch near the middle)
 * would never pick.
 *
 * <p>Asked in two places. When Village Builder chooses what a village builds next, an entry whose
 * finder answers null is not offered there at all, so a village with no shore is never set to
 * gathering for a pier. And at dawn, the answer is where it is built.
 *
 * <p>The answer is the {@link BuildPlan} origin exactly: the plan's (0, 0, 0). Village Builder
 * neither moves it to the surface nor prepares the ground under a sited plan, because ground it
 * levelled would be the wrong ground (a shore filled in with cobblestone is no longer a shore). The
 * plan brings whatever footing it needs, and its {@link BuildPlan#size() size} must cover every
 * block it places, since that is the area checked as loaded before anything is written.
 *
 * <p>Called on the server thread, so keep it to a short scan, and read only chunks that are finished
 * ({@code level.getChunkSource().getChunkNow} is not null; {@code hasChunkAt} also says yes to one still
 * being made, and reading that holds the server until it is): it is asked about villages nobody may be
 * standing near. A footprint overlapping something the village already built is refused after the finder
 * answers, and counts as no site that dawn.
 *
 * <p>Single abstract method with vanilla-typed parameters, so reflective mods can implement it
 * with a {@link java.lang.reflect.Proxy}.
 */
@FunctionalInterface
public interface SiteFinder {

   @Nullable BlockPos findSite(ServerLevel world, BlockPos villageCenter, RandomSource random);
}
