package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.World;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Local market: dynamic prices from stock levels, wages paid to working citizens, and citizens
 * buying rations back from the town. Coins now circulate between the treasury and the population.
 */
public final class MarketService {
   private static final int WAGE_PER_WORKER = 2;
   private static final int RATION_PRICE = 1;
   private static final int LUXURY_THRESHOLD = 8;
   private static final int LUXURY_SPEND = 2;
   private static final long HUNGER_GRUDGE_INTERVAL_MILLIS = 120000L;
   private static final long PURSE_TTL_MILLIS = 1800000L;
   private static final long PURSE_SWEEP_INTERVAL_MILLIS = 60000L;
   private static final Map<String, Double> BASE_UNIT_PRICE = Map.of("food", 0.35, "wood", 0.28, "stone", 0.28, "iron", 0.85);
   public static final List<String> RESOURCES = List.of("food", "wood", "stone", "iron");
   private static final String STATE_NAMESPACE = "purse";
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final SettlementLedger settlements;
   private final ConstructionService construction;
   private final RoleService roles;
   private EconomyService economy;
   private final MillService mill;
   private final Map<UUID, Integer> purses = new ConcurrentHashMap<>();
   private final Map<UUID, Long> purseLastSeen = new ConcurrentHashMap<>();
   private long lastPurseSweepAt;
   private final Map<Long, Long> lastHungerEventAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastHungerGrudgeAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastWageShortfallAt = new ConcurrentHashMap<>();

   public MarketService(JavaPlugin plugin, PolityStore store, SettlementLedger settlements, ConstructionService construction, RoleService roles) {
      this.plugin = plugin;
      this.store = store;
      this.settlements = settlements;
      this.construction = construction;
      this.roles = roles;
      this.mill = new MillService(plugin, store, construction);
      this.loadPersisted();
   }

   private void loadPersisted() {
      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState(STATE_NAMESPACE).entrySet()) {
            try {
               UUID villagerId = UUID.fromString(entry.getKey().trim());
               int coins = Math.max(0, Integer.parseInt(entry.getValue().trim()));
               if (coins > 0) {
                  this.purses.put(villagerId, coins);
                  this.purseLastSeen.put(villagerId, System.currentTimeMillis());
               }
            } catch (IllegalArgumentException ignored) {
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load citizen purses: " + exception.getMessage());
      }
   }

   public void flush() {
      this.mill.flush();
      Map<String, String> entries = new LinkedHashMap<>();

      for (Map.Entry<UUID, Integer> entry : this.purses.entrySet()) {
         entries.put(entry.getKey().toString(), Integer.toString(entry.getValue()));
      }

      if (!entries.isEmpty()) {
         this.store.saveRuntimeState(STATE_NAMESPACE, entries);
      }
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public MillService mill() {
      return this.mill;
   }

   public int targetStock(Polity polity, String resource) {
      int tier = polity.tier().level();
      int base = switch (resource == null ? "" : resource) {
         case "food" -> 30;
         case "wood" -> 30;
         case "stone" -> 26;
         case "iron" -> 14;
         default -> 24;
      };
      return base + tier * 12;
   }

   public double priceIndex(Polity polity, String resource) {
      SettlementState st = this.settlements.get(polity);
      int stock = st.resource(resource);
      int target = Math.max(1, this.targetStock(polity, resource));
      double ratio = (target - stock) / (double)target;
      double idx = 1.0 + 0.8 * ratio;
      return Math.max(0.45, Math.min(2.4, idx));
   }

   public double unitPrice(Polity polity, String resource) {
      return BASE_UNIT_PRICE.getOrDefault(resource, 0.3) * this.priceIndex(polity, resource);
   }

   public String priceLine(Polity polity) {
      StringBuilder sb = new StringBuilder();

      for (String resource : RESOURCES) {
         if (sb.length() > 0) {
            sb.append(" | ");
         }

         sb.append(resource).append(' ').append(String.format(Locale.ROOT, "%.2f", this.unitPrice(polity, resource))).append("c");
      }

      return sb.toString();
   }

   public String marketMood(Polity polity) {
      SettlementState st = this.settlements.get(polity);
      double idx = this.priceIndex(polity, "food");

      if (idx >= 1.5) {
         return "scarce (food dear)";
      } else if (idx <= 0.7) {
         return "glutted (goods cheap)";
      } else {
         return "steady";
      }
   }

   private boolean consumeRation(Polity polity, int[] breadCredit) {
      if (breadCredit[0] > 0) {
         breadCredit[0]--;
         return true;
      }

      if (this.mill.consumeBread(polity)) {
         breadCredit[0] = 1;
         return true;
      }

      if (this.mill.consumeGrain(polity)) {
         return true;
      }

      return this.consumeFood(polity);
   }

   private boolean consumeFood(Polity polity) {
      try {
         return this.settlements.withdraw(polity, "food", 1);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not withdraw ration food for " + polity.name() + ": " + exception.getMessage());
         return false;
      }
   }

   public void tick(Polity polity, World world, List<Villager> residents, long now) {
      if (this.plugin.getConfig().getBoolean("economy.market-enabled", true)) {
         this.mill.tick(polity);
      }

      if (this.plugin.getConfig().getBoolean("economy.market-enabled", true) && !residents.isEmpty()) {
         List<Villager> adults = new ArrayList<>();

         for (Villager v : residents) {
            if (v != null && !v.isDead() && v.isAdult()) {
               adults.add(v);
            }
         }

         if (!adults.isEmpty()) {
            for (Villager v : adults) {
               this.purseLastSeen.put(v.getUniqueId(), now);
            }

            int workers = adults.size();
            long treasury = polity.treasury();
            int perWorker = (int)Math.min(WAGE_PER_WORKER, treasury / workers);
            int paid = perWorker * workers;
            Map<UUID, Integer> changedPurses = new LinkedHashMap<>();

            if (paid > 0 && this.economy != null) {
               this.economy.addTreasury(polity, -paid);

               for (Villager v : adults) {
                  changedPurses.put(v.getUniqueId(), this.purses.merge(v.getUniqueId(), perWorker, Integer::sum));
               }
            } else if (workers > 0 && this.economy != null && now - this.lastWageShortfallAt.getOrDefault(polity.id(), 0L) >= 180000L) {
               this.lastWageShortfallAt.put(polity.id(), now);
               this.store.logEvent(polity.id(), "WAGES_SHORTFALL", "Treasury empty; " + workers + " workers went unpaid");
            }

            int rationsPaid = 0;
            List<Villager> hungryAdults = new ArrayList<>();
            int[] breadCredit = {0};

            for (Villager v : adults) {
               int balance = this.purses.getOrDefault(v.getUniqueId(), 0);

               if (balance >= RATION_PRICE && this.consumeRation(polity, breadCredit)) {
                  int remaining = balance - RATION_PRICE;
                  this.purses.put(v.getUniqueId(), remaining);
                  changedPurses.put(v.getUniqueId(), remaining);
                  rationsPaid++;
               } else {
                  hungryAdults.add(v);
               }
            }

            if (rationsPaid > 0 && this.economy != null) {
               this.economy.addTreasury(polity, rationsPaid);
            }

            if (!hungryAdults.isEmpty()) {
               if (this.roles != null && now - this.lastHungerGrudgeAt.getOrDefault(polity.id(), 0L) >= HUNGER_GRUDGE_INTERVAL_MILLIS) {
                  this.lastHungerGrudgeAt.put(polity.id(), now);

                  for (Villager v : hungryAdults) {
                     this.roles.addGrudge(v, 1);
                  }
               }

               if (now - this.lastHungerEventAt.getOrDefault(polity.id(), 0L) >= 120000L) {
                  this.lastHungerEventAt.put(polity.id(), now);
                  this.store.logEvent(polity.id(), "MARKET_HUNGER", hungryAdults.size() + " citizens went without a ration");
               }
            }

            int luxury = 0;

            for (Villager v : adults) {
               int balance = this.purses.getOrDefault(v.getUniqueId(), 0);

               if (balance > LUXURY_THRESHOLD) {
                  int remaining = balance - LUXURY_SPEND;
                  this.purses.put(v.getUniqueId(), remaining);
                  changedPurses.put(v.getUniqueId(), remaining);
                  luxury += LUXURY_SPEND;
               }
            }

            if (luxury > 0 && this.economy != null) {
               this.economy.addTreasury(polity, luxury);
            }

            if (!changedPurses.isEmpty()) {
               Map<String, String> entries = new LinkedHashMap<>();

               for (Map.Entry<UUID, Integer> entry : changedPurses.entrySet()) {
                  entries.put(entry.getKey().toString(), Integer.toString(entry.getValue()));
               }

               this.store.saveRuntimeState(STATE_NAMESPACE, entries);
            }

            this.sweepStalePurses(now);
         }
      }
   }

   private void sweepStalePurses(long now) {
      if (now - this.lastPurseSweepAt < PURSE_SWEEP_INTERVAL_MILLIS) {
         return;
      }

      this.lastPurseSweepAt = now;
      Map<String, String> cleared = new LinkedHashMap<>();
      Iterator<Map.Entry<UUID, Long>> it = this.purseLastSeen.entrySet().iterator();

      while (it.hasNext()) {
         Map.Entry<UUID, Long> entry = it.next();
         if (now - entry.getValue() >= PURSE_TTL_MILLIS) {
            it.remove();
            this.purses.remove(entry.getKey());
            cleared.put(entry.getKey().toString(), "0");
         }
      }

      for (UUID id : this.purses.keySet()) {
         this.purseLastSeen.putIfAbsent(id, now);
      }

      if (!cleared.isEmpty()) {
         this.store.saveRuntimeState(STATE_NAMESPACE, cleared);
      }
   }
}
