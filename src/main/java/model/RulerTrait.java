package dev.politycraft.model;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

public enum RulerTrait {
   AUTHORITARIAN("Authoritarian"),
   KIND("Kind"),
   REFORMER("Reformer"),
   VOX_POPULI("Vox Populi"),
   CONQUEROR("Conqueror"),
   TRADE_MEGALOMANIAC("Trade Megalomaniac"),
   FAST_BUILDER("Fast Builder"),
   ORGANIZER("Organizer"),
   ARCHITECT("Architect"),
   TRADITIONALIST("Traditionalist"),
   FRUGAL("Frugal"),
   PARANOID("Paranoid"),
   PIOUS("Pious");

   private final String label;

   RulerTrait(String label) {
      this.label = label;
   }

   public String label() {
      return this.label;
   }

   public boolean conflictsWith(RulerTrait other) {
      if (other != null && other != this) {
         return switch (this) {
            case AUTHORITARIAN -> other == KIND || other == VOX_POPULI;
            case KIND -> other == AUTHORITARIAN || other == CONQUEROR || other == PARANOID;
            case REFORMER -> other == TRADITIONALIST;
            case VOX_POPULI -> other == AUTHORITARIAN || other == PARANOID;
            case CONQUEROR -> other == KIND;
            case TRADE_MEGALOMANIAC -> other == FRUGAL;
            case FAST_BUILDER, ORGANIZER, PIOUS -> false;
            case ARCHITECT -> other == FRUGAL;
            case TRADITIONALIST -> other == REFORMER;
            case FRUGAL -> other == ARCHITECT || other == TRADE_MEGALOMANIAC;
            case PARANOID -> other == KIND || other == VOX_POPULI;
         };
      } else {
         return true;
      }
   }

   public static boolean isValidCombination(List<RulerTrait> traits) {
      if (traits != null && !traits.isEmpty() && traits.size() <= 3) {
         for (int i = 0; i < traits.size(); i++) {
            for (int j = i + 1; j < traits.size(); j++) {
               if (traits.get(i).conflictsWith(traits.get(j))) {
                  return false;
               }
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public static List<RulerTrait> rollTraits(long seed, Faction faction) {
      Random rng = new Random(seed ^ -7046029254386353131L);
      int count = 1 + (rng.nextInt(10) < 8 ? 1 : 0) + (rng.nextInt(10) < 4 ? 1 : 0);
      List<RulerTrait> pool = buildWeightedPool(faction);
      List<RulerTrait> chosen = new ArrayList<>();
      int guard = 0;

      while (chosen.size() < count && guard++ < 80) {
         RulerTrait candidate = pool.get(rng.nextInt(pool.size()));
         if (candidate != ARCHITECT || rng.nextInt(100) < 18) {
            boolean conflict = false;
            Iterator var10 = chosen.iterator();

            while (true) {
               if (var10.hasNext()) {
                  RulerTrait existing = (RulerTrait)var10.next();
                  if (!existing.conflictsWith(candidate)) {
                     continue;
                  }

                  conflict = true;
               }

               if (!conflict) {
                  chosen.add(candidate);
               }
               break;
            }
         }
      }

      if (chosen.isEmpty()) {
         chosen.add(TRADITIONALIST);
      }

      return List.copyOf(chosen);
   }

   private static List<RulerTrait> buildWeightedPool(Faction faction) {
      List<RulerTrait> pool = new ArrayList<>();

      for (RulerTrait t : values()) {
         if (t == TRADITIONALIST) {
            continue;
         }

         int weight = t == ARCHITECT ? 1 : 3;
         if (faction != Faction.IRON_WARDENS || t != AUTHORITARIAN && t != CONQUEROR && t != PARANOID) {
            if (faction != Faction.MERCHANT_COMPACT || t != TRADE_MEGALOMANIAC && t != ORGANIZER && t != FAST_BUILDER && t != FRUGAL) {
               if (faction == Faction.CIVIC_COUNCIL && (t == KIND || t == REFORMER || t == VOX_POPULI || t == PIOUS || t == FAST_BUILDER)) {
                  weight += 3;
               }
            } else {
               weight += 3;
            }
         } else {
            weight += 3;
         }

         for (int i = 0; i < weight; i++) {
            pool.add(t);
         }
      }

      return pool;
   }

   public static String toCsv(List<RulerTrait> traits) {
      if (traits != null && !traits.isEmpty()) {
         StringBuilder sb = new StringBuilder();

         for (RulerTrait t : traits) {
            if (t != null) {
               if (!sb.isEmpty()) {
                  sb.append(',');
               }

               sb.append(t.name());
            }
         }

         return sb.isEmpty() ? TRADITIONALIST.name() : sb.toString();
      } else {
         return TRADITIONALIST.name();
      }
   }

   public static List<RulerTrait> parseCsv(String raw) {
      if (raw != null && !raw.isBlank()) {
         Set<RulerTrait> seen = EnumSet.noneOf(RulerTrait.class);
         List<RulerTrait> list = new ArrayList<>();

         for (String part : raw.split(",")) {
            String clean = part.trim().toUpperCase(Locale.ROOT);
            if (!clean.isEmpty()) {
               try {
                  RulerTrait trait = valueOf(clean);
                  if (seen.add(trait)) {
                     boolean compatible = list.stream().noneMatch(e -> e.conflictsWith(trait));
                     if (compatible && list.size() < 3) {
                        list.add(trait);
                     }
                  }
               } catch (IllegalArgumentException var10) {
               }
            }
         }

         return list.isEmpty() ? List.of(TRADITIONALIST) : List.copyOf(list);
      } else {
         return List.of(TRADITIONALIST);
      }
   }
}
