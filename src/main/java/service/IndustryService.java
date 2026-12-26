package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Production chain on top of raw iron: a smith forges 1 iron into 1 tool (consumed by builders)
 * or 1 arm (consumed by militia in wartime) per forge cycle. Stock is persisted per polity.
 */
public final class IndustryService {
   private static final int TOOL_BASE_CAP = 12;
   private static final int ARMS_BASE_CAP = 6;
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final SettlementLedger settlements;
   private final ConstructionService construction;
   private final Map<Long, int[]> stocks = new ConcurrentHashMap<>();

   public IndustryService(JavaPlugin plugin, PolityStore store, SettlementLedger settlements, ConstructionService construction) {
      this.plugin = plugin;
      this.store = store;
      this.settlements = settlements;
      this.construction = construction;
      this.loadPersisted();
   }

   private static final String STATE_NAMESPACE = "industry";

   private void loadPersisted() {
      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState(STATE_NAMESPACE).entrySet()) {
            String[] parts = entry.getValue().split(",");
            if (parts.length != 2) {
               continue;
            }

            try {
               long polityId = Long.parseLong(entry.getKey().trim());
               this.stocks.put(polityId, new int[] {Math.max(0, Integer.parseInt(parts[0].trim())), Math.max(0, Integer.parseInt(parts[1].trim()))});
            } catch (NumberFormatException ignored) {
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load industry stocks: " + exception.getMessage());
      }
   }

   public void flush() {
      Map<String, String> entries = new LinkedHashMap<>();

      for (Map.Entry<Long, int[]> entry : this.stocks.entrySet()) {
         entries.put(Long.toString(entry.getKey()), entry.getValue()[0] + "," + entry.getValue()[1]);
      }

      if (!entries.isEmpty()) {
         this.store.saveRuntimeState(STATE_NAMESPACE, entries);
      }
   }

   private int[] stock(long polityId) {
      return this.stocks.computeIfAbsent(polityId, id -> new int[2]);
   }

   public int toolsOf(Polity polity) {
      return this.stock(polity.id())[0];
   }

   public int armsOf(Polity polity) {
      return this.stock(polity.id())[1];
   }

   public int toolsCap(Polity polity) {
      int tier = Math.max(
         this.construction.buildingTier(polity.id(), "smithy"),
         this.construction.buildingTier(polity.id(), "blacksmith-yard")
      );
      return TOOL_BASE_CAP + tier * 12;
   }

   public int armsCap(Polity polity) {
      int tier = this.construction.buildingTier(polity.id(), "blacksmith-yard");
      return tier > 0 ? ARMS_BASE_CAP + tier * 10 : 0;
   }

   public double armDamageBonus(Polity polity) {
      return Math.min(1.5, this.armsOf(polity) * 0.1);
   }

   public double toolSpeedFactor(Polity polity) {
      int tools = this.toolsOf(polity);
      if (tools <= 0) {
         return 1.0;
      }

      double fill = Math.min(1.0, tools / (double)Math.max(1, this.toolsCap(polity)));
      return 1.0 + 0.5 * fill;
   }

   public boolean smithForge(Polity polity, boolean arms) {
      if (!this.plugin.getConfig().getBoolean("economy.industry-enabled", true)) {
         return false;
      }

      long id = polity.id();
      int smithyTier = this.construction.buildingTier(id, "smithy");
      int blacksmithTier = this.construction.buildingTier(id, "blacksmith-yard");
      if (arms ? blacksmithTier <= 0 : Math.max(smithyTier, blacksmithTier) <= 0) {
         return false;
      }

      int[] s = this.stock(id);
      int cap = arms ? this.armsCap(polity) : this.toolsCap(polity);
      int slot = arms ? 1 : 0;
      if (s[slot] >= cap) {
         return false;
      }

      if (this.settlements.get(polity).iron() < 1) {
         return false;
      }

      try {
         if (!this.settlements.withdraw(polity, "iron", 1)) {
            return false;
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not withdraw iron for smithing in " + polity.name() + ": " + exception.getMessage());
         return false;
      }

      s[slot] = Math.min(cap, s[slot] + 1);
      this.persist(id, s);
      return true;
   }

   public boolean consumeTool(Polity polity) {
      long id = polity.id();
      int[] s = this.stock(id);
      if (s[0] <= 0) {
         return false;
      }

      s[0]--;
      this.persist(id, s);
      return true;
   }

   public void tick(Polity polity, World world, boolean atWar, long now) {
      if (!this.plugin.getConfig().getBoolean("economy.industry-enabled", true)) {
         return;
      }

      long id = polity.id();
      int[] s = this.stock(id);
      if (s[1] > 0 && atWar) {
         s[1]--;
         this.persist(id, s);
      }
   }

   private void persist(long id, int[] s) {
      this.store.saveRuntimeState(STATE_NAMESPACE, Map.of(Long.toString(id), s[0] + "," + s[1]));
   }

   public String summary(Polity polity) {
      return "tools " + this.toolsOf(polity) + "/" + this.toolsCap(polity) + " | arms " + this.armsOf(polity) + "/" + this.armsCap(polity);
   }
}
