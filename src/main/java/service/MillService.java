package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Grain -> flour -> bread chain: windmills/granary-mills mill grain into flour, bakeries bake flour
 * into bread. Stock is persisted per polity in runtime_state.
 */
public final class MillService {
   private static final String STATE_NAMESPACE = "mill";
   public static final int GRAIN_CAP = 480;
   public static final int FLOUR_CAP = 240;
   public static final int BREAD_CAP = 240;
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final ConstructionService construction;
   private final Map<Long, int[]> stocks = new ConcurrentHashMap<>();

   public MillService(JavaPlugin plugin, PolityStore store, ConstructionService construction) {
      this.plugin = plugin;
      this.store = store;
      this.construction = construction;
      this.loadPersisted();
   }

   private void loadPersisted() {
      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState(STATE_NAMESPACE).entrySet()) {
            String[] parts = entry.getValue().split(",");
            if (parts.length != 3) {
               continue;
            }

            try {
               long polityId = Long.parseLong(entry.getKey().trim());
               this.stocks
                  .put(
                     polityId,
                     new int[] {
                        Math.max(0, Integer.parseInt(parts[0].trim())),
                        Math.max(0, Integer.parseInt(parts[1].trim())),
                        Math.max(0, Integer.parseInt(parts[2].trim()))
                     }
                  );
            } catch (NumberFormatException ignored) {
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load mill stocks: " + exception.getMessage());
      }
   }

   public void flush() {
      Map<String, String> entries = new LinkedHashMap<>();

      for (Map.Entry<Long, int[]> entry : this.stocks.entrySet()) {
         int[] s = entry.getValue();
         entries.put(Long.toString(entry.getKey()), s[0] + "," + s[1] + "," + s[2]);
      }

      if (!entries.isEmpty()) {
         this.store.saveRuntimeState(STATE_NAMESPACE, entries);
      }
   }

   private int[] stock(long polityId) {
      return this.stocks.computeIfAbsent(polityId, id -> new int[3]);
   }

   private void persist(long polityId, int[] s) {
      this.store.saveRuntimeState(STATE_NAMESPACE, Map.of(Long.toString(polityId), s[0] + "," + s[1] + "," + s[2]));
   }

   public int grainOf(Polity polity) {
      return this.stock(polity.id())[0];
   }

   public int flourOf(Polity polity) {
      return this.stock(polity.id())[1];
   }

   public int breadOf(Polity polity) {
      return this.stock(polity.id())[2];
   }

   public int foodUnitsOf(Polity polity) {
      int[] s = this.stock(polity.id());
      return s[0] + s[1] + s[2] * 2;
   }

   public int addGrain(Polity polity, int amount) {
      return this.add(polity, 0, amount, GRAIN_CAP);
   }

   public int addFlour(Polity polity, int amount) {
      return this.add(polity, 1, amount, FLOUR_CAP);
   }

   public int addBread(Polity polity, int amount) {
      return this.add(polity, 2, amount, BREAD_CAP);
   }

   private int add(Polity polity, int slot, int amount, int cap) {
      if (amount <= 0) {
         return 0;
      }

      long id = polity.id();
      int[] s = this.stock(id);
      int granted = Math.min(amount, Math.max(0, cap - s[slot]));
      if (granted <= 0) {
         return 0;
      }

      s[slot] += granted;
      this.persist(id, s);
      return granted;
   }

   public int takeGrain(Polity polity, int requested) {
      return this.take(polity, 0, requested);
   }

   public int takeFlour(Polity polity, int requested) {
      return this.take(polity, 1, requested);
   }

   public int takeBread(Polity polity, int requested) {
      return this.take(polity, 2, requested);
   }

   public boolean consumeBread(Polity polity) {
      return this.take(polity, 2, 1) > 0;
   }

   public boolean consumeGrain(Polity polity) {
      return this.take(polity, 0, 1) > 0;
   }

   public static int consumeRationUnits(int[] s, int unitsNeeded) {
      if (s == null || unitsNeeded <= 0) {
         return 0;
      }

      int covered = 0;
      int bread = Math.min(s[2], unitsNeeded / 2);
      s[2] -= bread;
      covered += bread * 2;
      if (covered < unitsNeeded) {
         int flour = Math.min(s[1], unitsNeeded - covered);
         s[1] -= flour;
         covered += flour;
      }

      if (covered < unitsNeeded) {
         int grain = Math.min(s[0], unitsNeeded - covered);
         s[0] -= grain;
         covered += grain;
      }

      if (covered < unitsNeeded && s[2] > 0) {
         s[2]--;
         covered += 2;
      }

      return Math.min(unitsNeeded, covered);
   }

   public int takeRationUnits(Polity polity, int unitsNeeded) {
      if (unitsNeeded <= 0) {
         return 0;
      }

      long id = polity.id();
      int[] s = this.stock(id);
      int covered = consumeRationUnits(s, unitsNeeded);
      if (covered > 0) {
         this.persist(id, s);
      }

      return covered;
   }

   public int consumeFoodUnits(Polity polity, int units) {
      if (units <= 0) {
         return 0;
      }

      long id = polity.id();
      int[] s = this.stock(id);
      int need = units;
      int consumed = 0;

      while (need > 0 && s[2] > 0) {
         s[2]--;
         consumed += 2;
         need -= 2;
      }

      while (need > 0 && s[1] > 0) {
         s[1]--;
         consumed++;
         need--;
      }

      while (need > 0 && s[0] > 0) {
         s[0]--;
         consumed++;
         need--;
      }

      if (consumed > 0) {
         this.persist(id, s);
      }

      return consumed;
   }

   private int take(Polity polity, int slot, int requested) {
      if (requested <= 0) {
         return 0;
      }

      long id = polity.id();
      int[] s = this.stock(id);
      int taken = Math.min(s[slot], requested);
      if (taken <= 0) {
         return 0;
      }

      s[slot] -= taken;
      this.persist(id, s);
      return taken;
   }

   public void tick(Polity polity) {
      long id = polity.id();
      int[] s = this.stock(id);
      int millTier = Math.max(this.construction.buildingTier(id, "windmill"), this.construction.buildingTier(id, "granary-mill"));
      int bakeryTier = this.construction.buildingTier(id, "bakery");
      if (tickStock(s, millTier, bakeryTier)) {
         this.persist(id, s);
      }
   }

   public static boolean tickStock(int[] s, int millTier, int bakeryTier) {
      int beforeGrain = s[0];
      int beforeFlour = s[1];
      int beforeBread = s[2];

      if (millTier > 0) {
         for (int i = 0; i < millTier; i++) {
            if (s[0] < 2 || s[1] >= FLOUR_CAP) {
               break;
            }

            s[0] -= 2;
            s[1]++;
         }
      }

      if (bakeryTier > 0) {
         for (int i = 0; i < bakeryTier; i++) {
            if (s[1] < 1 || s[2] >= BREAD_CAP) {
               break;
            }

            s[1]--;
            s[2]++;
         }
      }

      return s[0] != beforeGrain || s[1] != beforeFlour || s[2] != beforeBread;
   }

   public String summary(Polity polity) {
      return "grain " + this.grainOf(polity) + " | flour " + this.flourOf(polity) + " | bread " + this.breadOf(polity);
   }
}
