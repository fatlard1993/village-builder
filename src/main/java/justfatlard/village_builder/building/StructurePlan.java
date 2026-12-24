package justfatlard.village_builder.building;

import java.util.List;
import java.util.OptionalInt;
import justfatlard.village_builder.Main;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

public class StructurePlan {
   private final Identifier structureId;
   private final String displayName;
   private final List<StructureType.MaterialRequirement> requirements;

   public StructurePlan(StructureType structureType) {
      this.structureId = Identifier.fromNamespaceAndPath("village-builder", structureType.getId());
      this.displayName = structureType.getDisplayName();
      this.requirements = List.of(structureType.getRequirements());
   }

   public StructurePlan(StructureEntry entry) {
      this.structureId = entry.id();
      this.displayName = entry.displayName();
      this.requirements = entry.requirements();
   }

   public Identifier getStructureId() {
      return this.structureId;
   }

   public String getDisplayName() {
      return this.displayName;
   }

   public List<StructureType.MaterialRequirement> getRequirements() {
      return this.requirements;
   }

   /** The side of the square plot it needs, or nothing if no such structure is known any more. */
   public OptionalInt clearanceIn(ServerLevel world) {
      StructureEntry entry = Main.STRUCTURE_REGISTRY.get(this.structureId);
      if (entry != null) return OptionalInt.of(entry.clearanceIn(world));
      StructureType type = StructureType.fromId(this.structureId.getPath());
      return type != null ? OptionalInt.of(type.getFootprintSize()) : OptionalInt.empty();
   }

   /** Whether its own {@link justfatlard.village_builder.api.SiteFinder} says where it goes. */
   public boolean findsItsOwnSite() {
      StructureEntry entry = Main.STRUCTURE_REGISTRY.get(this.structureId);
      return entry != null && entry.planProvider() != null && entry.siteFinder() != null;
   }
}
