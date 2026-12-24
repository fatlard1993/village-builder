package justfatlard.village_builder.building;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.JigsawBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * How a template turned one way meets the ground and the street.
 *
 * <p>A village house carries a {@code minecraft:building_entrance} jigsaw, which the game lines up
 * with the first free block above the street: its height is how many of the template's layers lie in
 * the ground, and the side it faces is the front. It can stand beside the door rather than before it,
 * so the way in is by the door where one opens on that side. A template without one is read from its door, and
 * one with no door either from its lowest whole layer, which is its floor.
 *
 * @param sunk      how many of the template's layers lie below the surface
 * @param doorsteps the columns outside its entrance, relative to the build position, at ground
 *                  level; empty when it has no entrance to speak of
 * @param yard      the columns from there in to the entrance, relative and at ground level too
 */
record TemplateFront(int sunk, List<VillageGround.Doorstep> doorsteps, List<BlockPos> yard) {
   private static final Identifier ENTRANCE = Identifier.withDefaultNamespace("building_entrance");
   private static final int DEEPEST_FLOOR = 1;
   /** How far along the front from its entrance marker a house's door may be. */
   private static final int DOOR_ASIDE = 3;

   static TemplateFront of(StructureTemplate template, Rotation rotation) {
      BoundingBox box = template.getBoundingBox(new StructurePlaceSettings().setRotation(rotation), BlockPos.ZERO);

      if (template.palettes.isEmpty()) return new TemplateFront(0, List.of(), List.of());
      Map<BlockPos, BlockState> blocks = new HashMap<>();
      for (StructureBlockInfo info : template.palettes.getFirst().blocks()) {
         blocks.put(StructureTemplate.transform(info.pos(), Mirror.NONE, rotation, BlockPos.ZERO), info.state().rotate(rotation));
      }
      for (JigsawBlockInfo jigsaw : template.getJigsaws(BlockPos.ZERO, rotation)) {
         Direction out = JigsawBlock.getFrontFacing(jigsaw.state());
         if (jigsaw.name().equals(ENTRANCE) && out.getAxis().isHorizontal()) {
            BlockPos door = doorBeside(jigsaw.pos(), out, blocks, box);
            return door != null ? leading(jigsaw.pos().getY(), door.relative(out), out, box)
               : leading(jigsaw.pos().getY(), jigsaw.pos(), out, box);
         }
      }
      TemplateFront fromDoor = fromDoor(blocks, box);
      return fromDoor != null ? fromDoor : new TemplateFront(floorDepth(blocks, box), List.of(), List.of());
   }

   /** The door nearest an entrance marker along its side of the house, with nothing between it and the edge, or null. */
   private static BlockPos doorBeside(BlockPos entrance, Direction out, Map<BlockPos, BlockState> blocks, BoundingBox box) {
      BlockPos nearest = null;
      int nearestAside = DOOR_ASIDE + 1;
      for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
         BlockPos pos = entry.getKey();
         BlockState state = entry.getValue();
         int above = pos.getY() - entrance.getY();
         if (above < 0 || above > 1 || !isDoorFoot(state) || state.getValue(DoorBlock.FACING).getAxis() != out.getAxis()) continue;
         int aside = out.getAxis() == Direction.Axis.X
            ? Math.abs(pos.getZ() - entrance.getZ()) : Math.abs(pos.getX() - entrance.getX());
         if (aside < nearestAside && isClearToEdge(pos, out, blocks, box)) {
            nearest = pos;
            nearestAside = aside;
         }
      }
      return nearest;
   }

   private static boolean isClearToEdge(BlockPos door, Direction out, Map<BlockPos, BlockState> blocks, BoundingBox box) {
      for (int i = 1; i <= toEdge(door, out, box); i++) {
         for (BlockPos pos : List.of(door.relative(out, i), door.relative(out, i).above())) {
            BlockState state = blocks.get(pos);
            if (state != null && !state.is(Blocks.JIGSAW) && !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) return false;
         }
      }
      return true;
   }

   private static boolean isDoorFoot(BlockState state) {
      return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
   }

   /** The lowest door, and of those the one nearest an edge, taken to open towards that edge. */
   private static TemplateFront fromDoor(Map<BlockPos, BlockState> blocks, BoundingBox box) {
      BlockPos door = null;
      Direction out = null;
      for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
         BlockState state = entry.getValue();
         if (!isDoorFoot(state)) continue;
         BlockPos pos = entry.getKey();
         // Which side of a door is outdoors is not in its facing: vanilla's own houses hang them both ways.
         Direction facing = state.getValue(DoorBlock.FACING);
         Direction side = toEdge(pos, facing, box) <= toEdge(pos, facing.getOpposite(), box) ? facing : facing.getOpposite();
         if (door == null || pos.getY() < door.getY()
               || pos.getY() == door.getY() && toEdge(pos, side, box) < toEdge(door, out, box)) {
            door = pos;
            out = side;
         }
      }
      if (door == null) return null;

      int sunk = door.getY();
      BlockPos step = door.relative(out).below();
      while (sunk > 0 && blocks.get(step) instanceof BlockState state
            && (state.getBlock() instanceof StairBlock || state.getBlock() instanceof SlabBlock)) {
         sunk--;
         step = step.relative(out).below();
      }
      return leading(sunk, door.relative(out), out, box);
   }

   private static int floorDepth(Map<BlockPos, BlockState> blocks, BoundingBox box) {
      for (int y = 0; y <= DEEPEST_FLOOR; y++) {
         int filled = 0;
         for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            if (entry.getKey().getY() == y && isFloor(entry.getValue())) filled++;
         }
         if (filled * 2 > box.getXSpan() * box.getZSpan()) return y + 1;
      }
      return 0;
   }

   private static boolean isFloor(BlockState state) {
      Block block = state.getBlock();
      return !state.isAir() && block != Blocks.JIGSAW && block != Blocks.STRUCTURE_VOID && !(block instanceof LeavesBlock);
   }

   /**
    * The template's open air at ground level, relative to the build position. The game leaves the
    * ground as it is there; cleared, each would be a hole in the yard.
    */
   List<BlockPos> openYard(StructureTemplate template, Rotation rotation) {
      if (this.sunk == 0 || template.palettes.isEmpty()) return List.of();
      BoundingBox box = template.getBoundingBox(new StructurePlaceSettings().setRotation(rotation), BlockPos.ZERO);
      Map<BlockPos, BlockState> blocks = new HashMap<>();
      for (StructureBlockInfo info : template.palettes.getFirst().blocks()) blocks.put(info.pos(), info.state());

      List<BlockPos> yard = new ArrayList<>();
      for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
         BlockPos pos = entry.getKey();
         if (pos.getY() != this.sunk - 1 || !entry.getValue().isAir()) continue;
         BlockState above = blocks.get(pos.above());
         if (above != null && !above.isAir()) continue;
         BlockPos turned = StructureTemplate.transform(pos, Mirror.NONE, rotation, BlockPos.ZERO);
         yard.add(turned.offset(-box.minX(), -this.sunk, -box.minZ()));
      }
      return yard;
   }

   /** Straight out from the first column before the entrance, over the yard, to the doorstep beyond the edge. */
   private static TemplateFront leading(int sunk, BlockPos before, Direction out, BoundingBox box) {
      BlockPos column = new BlockPos(before.getX() - box.minX(), 0, before.getZ() - box.minZ());
      int across = toEdge(before, out, box) + 1;
      List<BlockPos> yard = new ArrayList<>();
      for (int i = 0; i < across; i++) yard.add(column.relative(out, i));
      return new TemplateFront(sunk, List.of(new VillageGround.Doorstep(column.relative(out, across), out)), yard);
   }

   private static int toEdge(BlockPos pos, Direction side, BoundingBox box) {
      return switch (side) {
         case NORTH -> pos.getZ() - box.minZ();
         case SOUTH -> box.maxZ() - pos.getZ();
         case WEST -> pos.getX() - box.minX();
         case EAST -> box.maxX() - pos.getX();
         default -> throw new IllegalArgumentException("a building has no " + side + " side to leave by");
      };
   }
}
