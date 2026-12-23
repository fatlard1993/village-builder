package justfatlard.village_builder.village;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import justfatlard.village_builder.BuilderTrades;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraft.world.item.crafting.TransmuteRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What a gift is worth to a village, in fractions of an emerald: what a villager pays for a raw
 * material, and for anything crafted, what went into it.
 *
 * <p>Crafted things are never priced above their ingredients, so nobody makes a gift worth more by
 * turning it into something else first.
 */
public final class GiftWorth {
   private static final Logger LOGGER = LoggerFactory.getLogger("village-builder");

   /** Divides by nine after the Builder's own rates, so an ingot is worth exactly the nuggets it makes. */
   public static final long EMERALD = 2_160_000L;
   /** An ordinary thing no villager buys: thirty-two to the emerald. */
   private static final long ORDINARY = EMERALD / 32;
   private static final long ENCHANTMENT_LEVEL = EMERALD / 2;

   /** How many of each make an emerald, as the game's own villagers buy them. */
   private static final Map<Item, Integer> PER_EMERALD = Map.ofEntries(
      Map.entry(Items.EMERALD, 1), Map.entry(Items.DIAMOND, 1),
      Map.entry(Items.RAW_IRON, 4), Map.entry(Items.RAW_GOLD, 2),
      Map.entry(Items.COAL, 15), Map.entry(Items.CHARCOAL, 15), Map.entry(Items.QUARTZ, 12),
      Map.entry(Items.DIRT, 32), Map.entry(Items.GRASS_BLOCK, 32), Map.entry(Items.SAND, 32),
      Map.entry(Items.COBBLED_DEEPSLATE, 16), Map.entry(Items.TUFF, 16), Map.entry(Items.CLAY_BALL, 10),
      Map.entry(Items.WHEAT, 20), Map.entry(Items.POTATO, 26), Map.entry(Items.CARROT, 22),
      Map.entry(Items.BEETROOT, 15), Map.entry(Items.PUMPKIN, 6), Map.entry(Items.MELON, 4),
      Map.entry(Items.STRING, 20), Map.entry(Items.FEATHER, 24), Map.entry(Items.FLINT, 26),
      Map.entry(Items.INK_SAC, 5), Map.entry(Items.NETHER_WART, 22), Map.entry(Items.ROTTEN_FLESH, 32),
      Map.entry(Items.RABBIT_HIDE, 9), Map.entry(Items.RABBIT_FOOT, 2), Map.entry(Items.TURTLE_SCUTE, 4),
      // No villager buys these, though some sell them for more.
      Map.entry(Items.ENDER_PEARL, 1), Map.entry(Items.BLAZE_ROD, 1), Map.entry(Items.GHAST_TEAR, 1),
      Map.entry(Items.SHULKER_SHELL, 1), Map.entry(Items.OBSIDIAN, 4), Map.entry(Items.LAPIS_LAZULI, 8),
      Map.entry(Items.REDSTONE, 8), Map.entry(Items.GLOWSTONE_DUST, 8), Map.entry(Items.AMETHYST_SHARD, 8),
      Map.entry(Items.SLIME_BALL, 8)
   );

   private static final Map<Item, Long> PRICES = new HashMap<>();

   /** One point of village standing. Divides evenly for the same reason {@link #EMERALD} does. */
   private static final long STANDING = 2_160_000L;
   private static final long ENCHANTMENT_STANDING = 5 * STANDING;
   /** Standing for things a village thinks more of than one point each. */
   private static final Map<Item, Integer> THANKS = Map.ofEntries(
      Map.entry(Items.DIAMOND, 10), Map.entry(Items.EMERALD, 10),
      Map.entry(Items.IRON_INGOT, 5), Map.entry(Items.RAW_IRON, 5),
      Map.entry(Items.GOLD_INGOT, 5), Map.entry(Items.RAW_GOLD, 5),
      // Each of these is also made out of something else, which would price it by that.
      Map.entry(Items.LEATHER, 1), Map.entry(Items.WHEAT, 1), Map.entry(Items.SLIME_BALL, 1), Map.entry(Items.RESIN_CLUMP, 1),
      Map.entry(Items.TOTEM_OF_UNDYING, 15), Map.entry(Items.TRIDENT, 8)
   );
   private static final Map<Item, Long> STANDINGS = new HashMap<>();

   private GiftWorth() {}

   private record Making(Item result, int count, List<List<Item>> ingredients, boolean cooking) {}

   /** Settles every price from the server's recipes. Called when they load and when they change. */
   public static void rebuild(MinecraftServer server, ServerLevel level) {
      PRICES.clear();
      // Every log and every wool, not only those the Builder buys: a stripped log saws into the same planks.
      priceAll(ItemTags.LOGS, Items.OAK_LOG);
      priceAll(ItemTags.WOOL, Items.WOOL.pick(DyeColor.WHITE));
      BuilderTrades.RAW_MATERIALS.forEach(item -> PRICES.put(item, EMERALD / BuilderTrades.baseRate(item)));
      PER_EMERALD.forEach((item, rate) -> PRICES.put(item, EMERALD / rate));
      PRICES.put(Items.BELL, EMERALD * 4);
      PRICES.put(Items.NETHERITE_SCRAP, EMERALD * 4);
      PRICES.put(Items.ANCIENT_DEBRIS, EMERALD * 4);

      List<Making> makings = makings(server, level);
      Map<Item, Boolean> made = new HashMap<>();
      for (Making making : makings) made.put(making.result(), true);
      for (Making making : makings) {
         for (List<Item> options : making.ingredients()) {
            for (Item option : options) if (!made.containsKey(option)) PRICES.putIfAbsent(option, unbought(option));
         }
      }

      settle(makings, PRICES, false);
      // What is only ever made from itself, as a smithing template is, has no price from that.
      for (Making making : makings) {
         for (List<Item> options : making.ingredients()) {
            if (options.stream().noneMatch(PRICES::containsKey)) options.forEach(option -> PRICES.put(option, unbought(option)));
         }
      }
      settle(makings, PRICES, false);
      rebuildStandings(makings, made);
      LOGGER.info("Priced {} items as gifts to a village", PRICES.size());
   }

   /**
    * What each item earns when given and costs when taken. Nothing made is worth more than what went
    * into it, smelting included, or a village's stores could be taken, worked and given back at a gain.
    */
   private static void rebuildStandings(List<Making> makings, Map<Item, Boolean> made) {
      STANDINGS.clear();
      thankAll(ItemTags.LOGS, 2);
      thankAll(ItemTags.STONE_TOOL_MATERIALS, 2);
      thankAll(ItemTags.WOOL, 1);
      // An ore smelts into what it holds, so it is worth no less.
      thankAll(ItemTags.IRON_ORES, 5);
      thankAll(ItemTags.GOLD_ORES, 5);
      thankAll(ItemTags.DIAMOND_ORES, 10);
      thankAll(ItemTags.EMERALD_ORES, 10);
      THANKS.forEach((item, standing) -> STANDINGS.put(item, standing * STANDING));
      for (Making making : makings) {
         for (List<Item> options : making.ingredients()) {
            for (Item option : options) if (!made.containsKey(option)) STANDINGS.putIfAbsent(option, STANDING);
         }
      }
      settle(makings, STANDINGS, true);
      for (Making making : makings) {
         for (List<Item> options : making.ingredients()) {
            if (options.stream().noneMatch(STANDINGS::containsKey)) options.forEach(option -> STANDINGS.put(option, STANDING));
         }
      }
      settle(makings, STANDINGS, true);
   }

   private static void thankAll(TagKey<Item> tag, int standing) {
      for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) STANDINGS.put(item.value(), standing * STANDING);
   }

   /**
    * Prices what can be made from what is priced, over and over until nothing changes. Crafting only
    * ever lowers a price, so it does settle; the bound is for a recipe that makes more of a thing
    * out of itself.
    *
    * @param cookingLowers whether smelting lowers a price already known, as crafting does
    */
   private static void settle(List<Making> makings, Map<Item, Long> prices, boolean cookingLowers) {
      boolean changed = true;
      for (int pass = 0; changed && pass < 64; pass++) {
         changed = false;
         for (Making making : makings) {
            Long known = prices.get(making.result());
            if (making.cooking() && known != null && !cookingLowers) continue;
            long cost = cost(making, prices);
            if (cost < 0) continue;
            long each = Math.max(1L, cost / making.count());
            if (known == null || each < known) {
               prices.put(making.result(), each);
               changed = true;
            }
         }
      }
   }

   private static void priceAll(TagKey<Item> tag, Item like) {
      long price = EMERALD / BuilderTrades.baseRate(like);
      for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) PRICES.put(item.value(), price);
   }

   public static void clear() {
      PRICES.clear();
      STANDINGS.clear();
   }

   private static List<Making> makings(MinecraftServer server, ServerLevel level) {
      ContextMap context = SlotDisplayContext.fromLevel(level);
      List<Making> makings = new ArrayList<>();
      for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
         Recipe<?> recipe = holder.value();
         if (recipe.isSpecial() || recipe instanceof TransmuteRecipe || recipe instanceof SmithingTrimRecipe) continue;
         PlacementInfo placement = recipe.placementInfo();
         if (placement.isImpossibleToPlace()) continue;
         List<List<Item>> ingredients = new ArrayList<>();
         for (Ingredient ingredient : placement.ingredients()) {
            List<Item> options = ingredient.items().map(Holder::value).toList();
            if (!options.isEmpty()) ingredients.add(options);
         }
         if (ingredients.isEmpty()) continue;
         for (RecipeDisplay display : recipe.display()) {
            ItemStack result = display.result().resolveForFirstStack(context);
            if (result.isEmpty()) continue;
            makings.add(new Making(result.getItem(), Math.max(1, result.getCount()), ingredients,
               recipe instanceof AbstractCookingRecipe));
         }
      }
      return makings;
   }

   /** What goes into it, less what the crafting hands back; -1 while an ingredient has no price yet. */
   private static long cost(Making making, Map<Item, Long> prices) {
      long total = 0;
      for (List<Item> options : making.ingredients()) {
         long cheapest = -1;
         for (Item option : options) {
            Long price = prices.get(option);
            if (price == null) continue;
            ItemStackTemplate left = option.getCraftingRemainder();
            if (left != null) price = Math.max(0L, price - prices.getOrDefault(left.item().value(), price));
            if (cheapest < 0 || price < cheapest) cheapest = price;
         }
         if (cheapest < 0) return -1;
         total += cheapest;
      }
      return total;
   }

   private static long unbought(Item item) {
      Rarity rarity = new ItemStack(item).getRarity();
      return switch (rarity) {
         case COMMON -> ORDINARY;
         case UNCOMMON -> EMERALD;
         case RARE -> EMERALD * 4;
         case EPIC -> EMERALD * 16;
      };
   }

   /** One of the item, plain. Never nothing. */
   public static long of(Item item) {
      Long price = PRICES.get(item);
      return price != null ? price : unbought(item);
   }

   /** The whole stack: less for wear, more for enchantments, and with whatever is packed inside it. */
   public static long of(ItemStack stack) {
      if (stack.isEmpty()) return 0L;
      long each = of(stack.getItem());
      if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
         each = Math.max(1L, each * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
      }
      each += ENCHANTMENT_LEVEL * (levels(stack.get(DataComponents.ENCHANTMENTS)) + levels(stack.get(DataComponents.STORED_ENCHANTMENTS)));
      return each * stack.getCount() + ofContents(stack);
   }

   /** The standing a stack earns when it is given, in points. */
   public static double standing(ItemStack stack) {
      return (double) standing(stack, true) / STANDING;
   }

   /** What a stack costs when it is taken, for {@link #points}: as if it were new, since wear can be mended. */
   public static long standingToTake(ItemStack stack) {
      return standing(stack, false);
   }

   /** Whole points of standing to charge for what was taken, rounded up as gifts are rounded down. */
   public static int points(long taken) {
      return (int) Math.min(Integer.MAX_VALUE, Math.ceilDiv(taken, STANDING));
   }

   private static long standing(ItemStack stack, boolean worn) {
      if (stack.isEmpty()) return 0L;
      long each = STANDINGS.getOrDefault(stack.getItem(), STANDING);
      if (worn && stack.isDamageableItem() && stack.getMaxDamage() > 0) {
         each = each * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage();
      }
      each += ENCHANTMENT_STANDING * (levels(stack.get(DataComponents.ENCHANTMENTS)) + levels(stack.get(DataComponents.STORED_ENCHANTMENTS)));
      for (ItemStack inside : contents(stack)) each += standing(inside, worn);
      return each * stack.getCount();
   }

   /** What is packed inside a box or a bundle, without the box. */
   private static long ofContents(ItemStack stack) {
      long total = 0;
      for (ItemStack inside : contents(stack)) total += of(inside);
      return total * stack.getCount();
   }

   private static List<ItemStack> contents(ItemStack stack) {
      List<ItemStack> contents = new ArrayList<>();
      ItemContainerContents box = stack.get(DataComponents.CONTAINER);
      if (box != null) for (ItemStackTemplate inside : box.nonEmptyItems()) contents.add(inside.create());
      BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
      if (bundle != null) for (ItemStackTemplate inside : bundle.items()) contents.add(inside.create());
      return contents;
   }

   private static int levels(ItemEnchantments enchantments) {
      if (enchantments == null) return 0;
      int total = 0;
      for (var entry : enchantments.entrySet()) total += entry.getIntValue();
      return total;
   }

   /** How many whole items, or emeralds, a worth comes to, for a player to read. */
   public static String emeralds(long worth) {
      double count = (double) worth / EMERALD;
      return count >= 10 ? String.valueOf(Math.round(count))
         : String.format(java.util.Locale.ROOT, "%.1f", count).replaceFirst("\\.0$", "");
   }
}
