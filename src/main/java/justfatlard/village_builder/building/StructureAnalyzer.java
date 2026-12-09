package justfatlard.village_builder.building;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import com.mojang.datafixers.util.Pair;
import justfatlard.village_builder.village.VillageNeedsAnalyzer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.Palette;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StructureAnalyzer {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");
   private static final Map<String, String> DISPLAY_NAMES = Map.ofEntries(
      Map.entry("small_house", "Small House"),
      Map.entry("medium_house", "Medium House"),
      Map.entry("big_house", "Large House"),
      Map.entry("large_farm", "Large Farm"),
      Map.entry("small_farm", "Small Farm"),
      Map.entry("farm", "Farm"),
      Map.entry("butcher_shop", "Butcher Shop"),
      Map.entry("butchers_shop", "Butcher Shop"),
      Map.entry("armorer_house", "Armorer's Workshop"),
      Map.entry("armorer", "Armorer's Workshop"),
      Map.entry("fisher_cottage", "Fisher's Cottage"),
      Map.entry("fisher", "Fisher's Cottage"),
      Map.entry("fletcher_house", "Fletcher's Workshop"),
      Map.entry("cartographer", "Cartographer's Workshop"),
      Map.entry("cartographer_house", "Cartographer's Workshop"),
      Map.entry("shepherd_house", "Shepherd's House"),
      Map.entry("shepherds_house", "Shepherd's House"),
      Map.entry("shepherd", "Shepherd's House"),
      Map.entry("mason_house", "Mason's Workshop"),
      Map.entry("mason", "Mason's Workshop"),
      Map.entry("masons_house", "Mason's Workshop"),
      Map.entry("weapon_smith", "Weaponsmith's Workshop"),
      Map.entry("accessory", "Flower Garden"),
      Map.entry("weaponsmith", "Weaponsmith's Workshop"),
      Map.entry("tool_smith", "Toolsmith's Workshop"),
      Map.entry("temple", "Temple"),
      Map.entry("library", "Library"),
      Map.entry("meeting_point", "Meeting Point"),
      Map.entry("stable", "Stable"),
      Map.entry("animal_pen", "Animal Pen")
   );

   public static StructureEntry analyze(ServerLevel world, Identifier templateId, String displayName, Set<String> biomePreferences) {
      StructureTemplateManager manager = world.getStructureTemplateManager();
      Optional<StructureTemplate> templateOpt = manager.get(templateId);
      if (templateOpt.isEmpty()) {
         LOGGER.debug("Template not found: {}", templateId);
         return null;
      } else {
         StructureTemplate template = templateOpt.get();
         Vec3i size = template.getSize();
         Map<Item, Integer> materialCounts = new HashMap<>();
         int bedCount = 0;
         int cropCount = 0;
         int workstationCount = 0;
         int fenceCount = 0;
         int wallBlockCount = 0;
         int ironBarCount = 0;
         int totalBlocks = 0;

         List<StructureBlockInfo> blockInfos;
         try {
            if (template.palettes.isEmpty()) {
               LOGGER.debug("Template {} has empty block info lists", templateId);
               return null;
            }

            blockInfos = ((Palette)template.palettes.getFirst()).blocks();
         } catch (Exception var24) {
            LOGGER.error("Failed to access block info for template {}; access widener may not be applied correctly", templateId, var24);
            return null;
         }

         for (StructureBlockInfo blockInfo : blockInfos) {
            Block block = blockInfo.state().getBlock();
            if (block instanceof BedBlock) {
               bedCount++;
            }

            if (block instanceof CropBlock) {
               cropCount++;
            }

            if (block instanceof FenceBlock || block instanceof FenceGateBlock) {
               fenceCount++;
            }

            if (block instanceof WallBlock) {
               wallBlockCount++;
            }

            if (block == Blocks.IRON_BARS) {
               ironBarCount++;
            }

            if (isWorkstation(block)) {
               workstationCount++;
            }

            Item material = MaterialMapping.getMaterial(block);
            if (material != null) {
               int weight = MaterialMapping.getWeight(block);
               materialCounts.merge(material, weight, Integer::sum);
               totalBlocks++;
            } else if (MaterialMapping.isGenericWood(block)) {
               String biome = biomePreferences.isEmpty() ? "plains" : biomePreferences.iterator().next();
               Item biomeLog = MaterialMapping.getBiomeLog(biome);
               int weight = MaterialMapping.getGenericWoodWeight(block);
               materialCounts.merge(biomeLog, weight, Integer::sum);
               totalBlocks++;
            }
         }

         if (totalBlocks == 0) {
            LOGGER.debug("Template {} has no mapped building materials", templateId);
            return null;
         } else {
            List<StructureType.MaterialRequirement> requirements = new ArrayList<>();

            for (Entry<Item, Integer> entry : materialCounts.entrySet()) {
               int rounded = MaterialMapping.roundToCleanStack(entry.getValue());
               if (rounded > 0) {
                  requirements.add(new StructureType.MaterialRequirement(entry.getKey(), rounded));
               }
            }

            requirements.sort((a, b) -> Integer.compare(b.amount(), a.amount()));
            Set<VillageNeedsAnalyzer.VillageNeed> needs = classifyNeeds(
               bedCount, cropCount, workstationCount, fenceCount, wallBlockCount, ironBarCount, totalBlocks
            );
            int clearance = Math.max(size.getX(), size.getZ());
            return new StructureEntry(templateId, displayName, needs, List.copyOf(requirements), biomePreferences, clearance, StructureEntry.Source.DISCOVERED);
         }
      }
   }

   private static Set<VillageNeedsAnalyzer.VillageNeed> classifyNeeds(
      int beds, int crops, int workstations, int fences, int wallBlocks, int ironBars, int totalBlocks
   ) {
      Set<VillageNeedsAnalyzer.VillageNeed> needs = new HashSet<>();
      if (beds >= 1) {
         needs.add(VillageNeedsAnalyzer.VillageNeed.HOUSING);
      }

      if (crops >= 4) {
         needs.add(VillageNeedsAnalyzer.VillageNeed.FOOD);
      }

      if (fences >= 8) {
         needs.add(VillageNeedsAnalyzer.VillageNeed.FOOD);
      }

      if (workstations >= 1) {
         needs.add(VillageNeedsAnalyzer.VillageNeed.PROFESSION);
      }

      if (wallBlocks >= 6 || ironBars >= 4) {
         needs.add(VillageNeedsAnalyzer.VillageNeed.DEFENSE);
      }

      if (needs.isEmpty()) {
         needs.add(totalBlocks > 200 ? VillageNeedsAnalyzer.VillageNeed.PROSPERITY : VillageNeedsAnalyzer.VillageNeed.UTILITY);
      }

      return Set.copyOf(needs);
   }

   private static boolean isWorkstation(Block block) {
      return block == Blocks.SMITHING_TABLE
         || block == Blocks.BLAST_FURNACE
         || block == Blocks.BREWING_STAND
         || block == Blocks.CARTOGRAPHY_TABLE
         || block == Blocks.COMPOSTER
         || block == Blocks.FLETCHING_TABLE
         || block == Blocks.GRINDSTONE
         || block == Blocks.LOOM
         || block == Blocks.SMOKER
         || block == Blocks.STONECUTTER
         || block == Blocks.LECTERN
         || block == Blocks.BARREL
         || block == Blocks.CAULDRON;
   }

   public static int discoverModStructures(ServerLevel world, StructureRegistry registry) {
      int count = 0;
      for (Entry<String, List<Identifier>> biomePool : villageTemplates(world).entrySet()) {
         String biome = biomePool.getKey();

         for (Identifier templateId : biomePool.getValue()) {
            StructureEntry entry = analyze(world, templateId, formatDisplayName(templateId.getPath()), Set.of(biome));
            if (entry != null) {
               registry.register(entry);
               count++;
            }
         }
      }

      if (count == 0) {
         LOGGER.error(
            "Structure discovery found ZERO vanilla structures! The access widener may be misconfigured, or vanilla template paths have changed. Villages will only be able to build Builder's Workshops."
         );
      } else {
         LOGGER.info("Discovered {} vanilla village structures", count);
      }

      return count;
   }

   /** The village biomes Builders know, each the name of a vanilla {@code village/<biome>/houses} pool. */
   private static final List<String> VILLAGE_BIOMES = List.of("plains", "taiga", "savanna", "desert", "snowy");

   /**
    * Every building template a village of each biome can grow, read from Minecraft's own
    * {@code minecraft:village/<biome>/houses} template pools, so the list is whatever the game (and any
    * datapack that changes those pools) actually generates rather than a copy that drifts from it.
    */
   public static Map<String, List<Identifier>> villageTemplates(ServerLevel world) {
      Registry<StructureTemplatePool> pools = world.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL);
      Map<String, List<Identifier>> out = new LinkedHashMap<>();

      for (String biome : VILLAGE_BIOMES) {
         Identifier poolId = Identifier.withDefaultNamespace("village/" + biome + "/houses");
         Optional<StructureTemplatePool> pool = pools.getOptional(poolId);
         if (pool.isEmpty()) {
            LOGGER.warn("No template pool {}: {} villages will have no vanilla buildings", poolId, biome);
            continue;
         }

         Set<Identifier> templates = new LinkedHashSet<>();
         for (Pair<StructurePoolElement, Integer> element : pool.get().getTemplates()) {
            if (element.getFirst() instanceof SinglePoolElement single) {
               try {
                  templates.add(single.getTemplateLocation());
               } catch (RuntimeException inline) {
                  // A template given inline rather than by location has no id to build from
               }
            }
         }

         out.put(biome, List.copyOf(templates));
      }

      return out;
   }

   private static String formatDisplayName(String path) {
      String filename = path.substring(path.lastIndexOf(47) + 1);
      String stem = filename.replaceAll("_\\d+$", "");

      for (String biome : new String[]{"plains_", "taiga_", "savanna_", "desert_", "snowy_"}) {
         if (stem.startsWith(biome)) {
            stem = stem.substring(biome.length());
            break;
         }
      }

      String display = DISPLAY_NAMES.get(stem);
      if (display != null) {
         return display;
      } else {
         String[] words = stem.split("_");
         StringBuilder sb = new StringBuilder();

         for (String word : words) {
            if (!word.isEmpty()) {
               if (sb.length() > 0) {
                  sb.append(' ');
               }

               sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
         }

         return sb.toString();
      }
   }
}
