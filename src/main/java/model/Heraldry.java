package dev.politycraft.model;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BannerMeta;

public record Heraldry(DyeColor field, DyeColor trimColor, String trimPatternKey, DyeColor charge, String patternKey) {
   private static final List<DyeColor> COLORS = List.of(
      DyeColor.RED,
      DyeColor.BLUE,
      DyeColor.GREEN,
      DyeColor.YELLOW,
      DyeColor.PURPLE,
      DyeColor.BLACK,
      DyeColor.CYAN,
      DyeColor.ORANGE,
      DyeColor.WHITE,
      DyeColor.LIGHT_BLUE,
      DyeColor.BROWN,
      DyeColor.GRAY
   );
   private static final List<String> TRIM_KEYS = List.of(
      "border", "curly_border", "stripe_bottom", "stripe_top", "half_horizontal", "half_vertical", "bricks", "triangle_bottom", "small_stripes"
   );
   private static final List<String> CHARGE_KEYS = List.of(
      "cross", "straight_cross", "stripe_downright", "stripe_downleft", "circle", "rhombus", "creeper", "flower", "globe", "stripe_center"
   );

   public Heraldry(DyeColor field, DyeColor charge, String patternKey) {
      this(field, defaultTrimColor(field, charge), "border", charge, normalizeKey(patternKey));
   }

   public static Heraldry generate(long seed) {
      return generateUnique(seed, Set.of());
   }

   public static Heraldry generateUnique(long seed, Set<String> existingSignatures) {
      Random random = new Random(seed);

      for (int attempt = 0; attempt < 128; attempt++) {
         DyeColor field = COLORS.get(random.nextInt(COLORS.size()));
         List<DyeColor> nonField = COLORS.stream().filter(color -> color != field).toList();
         DyeColor trimColor = nonField.get(random.nextInt(nonField.size()));
         List<DyeColor> chargePool = nonField.stream().filter(color -> color != trimColor).toList();
         DyeColor charge = chargePool.get(random.nextInt(chargePool.size()));
         String trimKey = TRIM_KEYS.get(random.nextInt(TRIM_KEYS.size()));
         String chargeKey = CHARGE_KEYS.get(random.nextInt(CHARGE_KEYS.size()));
         Heraldry candidate = new Heraldry(field, trimColor, trimKey, charge, chargeKey);
         if (!existingSignatures.contains(candidate.signature())) {
            return candidate;
         }
      }

      int base = (int)Math.floorMod((long)seed, (long)COLORS.size());
      DyeColor field = COLORS.get(base);
      DyeColor trim = COLORS.get((base + 3) % COLORS.size());
      DyeColor charge = COLORS.get((base + 7) % COLORS.size());
      return new Heraldry(field, trim, "border", charge, "cross");
   }

   public String signature() {
      return this.field.name() + ":" + this.trimColor.name() + ":" + this.trimPatternKey + ":" + this.charge.name() + ":" + this.patternKey;
   }

   public Heraldry swappedForCoup() {
      return new Heraldry(this.charge, this.field, this.trimPatternKey, this.trimColor, this.patternKey);
   }

   public List<Pattern> resolvePatterns() {
      List<Pattern> patterns = new ArrayList<>(2);
      PatternType trimType = resolvePatternType(this.trimPatternKey);
      if (trimType != null) {
         patterns.add(new Pattern(this.trimColor, trimType));
      }

      PatternType chargeType = resolvePatternType(this.patternKey);
      if (chargeType != null) {
         patterns.add(new Pattern(this.charge, chargeType));
      }

      return patterns;
   }

   public ItemStack createBanner(String label) {
      ItemStack banner = new ItemStack(this.bannerMaterial());
      if (banner.getItemMeta() instanceof BannerMeta meta) {
         for (Pattern pattern : this.resolvePatterns()) {
            meta.addPattern(pattern);
         }

         meta.setDisplayName(label == null ? this.field.name().toLowerCase(Locale.ROOT) + " standard" : label);
         banner.setItemMeta(meta);
      }

      return banner;
   }

   public Material bannerMaterial() {
      return Material.valueOf(this.field.name() + "_BANNER");
   }

   public static Heraldry fromNames(String field, String trimColor, String trimPattern, String charge, String pattern) {
      DyeColor fieldDye = parseDye(field, DyeColor.BLUE);
      DyeColor chargeDye = parseDye(charge, DyeColor.YELLOW);
      DyeColor trimDye = parseDye(trimColor, defaultTrimColor(fieldDye, chargeDye));
      String trimKey = trimPattern != null && !trimPattern.isBlank() ? normalizeKey(trimPattern) : "border";
      return new Heraldry(fieldDye, trimDye, trimKey, chargeDye, normalizeKey(pattern));
   }

   private static DyeColor parseDye(String raw, DyeColor fallback) {
      if (raw == null || raw.isBlank()) {
         return fallback;
      }

      try {
         return DyeColor.valueOf(raw.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ignored) {
         return fallback;
      }
   }

   public static Heraldry fromNames(String field, String charge, String pattern) {
      return fromNames(field, null, null, charge, pattern);
   }

   private static DyeColor defaultTrimColor(DyeColor field, DyeColor charge) {
      for (DyeColor color : COLORS) {
         if (color != field && color != charge) {
            return color;
         }
      }

      return DyeColor.WHITE;
   }

   public static String normalizeKey(String raw) {
      if (raw != null && !raw.isBlank()) {
         String lower = raw.toLowerCase(Locale.ROOT).trim();
         if (lower.startsWith("minecraft:")) {
            lower = lower.substring("minecraft:".length());
         }

         return lower;
      } else {
         return "cross";
      }
   }

   private static PatternType resolvePatternType(String key) {
      String normalized = normalizeKey(key);
      Registry<PatternType> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.BANNER_PATTERN);
      PatternType found = (PatternType)registry.get(NamespacedKey.minecraft(normalized));
      return found != null ? found : (PatternType)registry.get(NamespacedKey.minecraft("cross"));
   }
}
