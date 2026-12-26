package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Faction;
import dev.politycraft.model.Government;
import dev.politycraft.model.Polity;
import dev.politycraft.model.Relation;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

public final class SettlementLedger {
   private final PolityStore store;
   private final int stockCap;
   private final Map<Long, SettlementState> states = new ConcurrentHashMap<>();

   public SettlementLedger(PolityStore store) {
      this(store, 1000000);
   }

   public SettlementLedger(PolityStore store, int stockCap) {
      this.store = store;
      this.stockCap = Math.max(1, stockCap);
   }

   public void load(SettlementState state) {
      this.states.put(state.polityId(), state);
   }

   public SettlementState get(Polity polity) {
      return this.states.computeIfAbsent(polity.id(), SettlementState::initial);
   }

   public void logHarvest(long polityId, String resource, int x, int y, int z) {
      this.store.logEvent(polityId, "HARVEST", resource + "@" + x + "," + y + "," + z);
   }

   public synchronized boolean deposit(Polity polity, String resource, int amount) throws SQLException {
      if (amount >= 1 && amount <= this.stockCap) {
         SettlementState current = this.get(polity);
         if (current.resource(resource) > this.stockCap - amount) {
            return false;
         }

         SettlementState updated = current.changeResource(resource, amount);
         this.store.saveSettlementState(updated);
         this.states.put(polity.id(), updated);
         return true;
      } else {
         return false;
      }
   }

   public synchronized int withdrawUpTo(Polity polity, String resource, int requested) throws SQLException {
      if (requested < 1) {
         return 0;
      }

      SettlementState current = this.get(polity);
      int taken = Math.min(current.resource(resource), requested);
      if (taken <= 0) {
         return 0;
      }

      SettlementState updated = current.changeResource(resource, -taken);
      this.store.saveSettlementState(updated);
      this.states.put(polity.id(), updated);
      return taken;
   }

   public synchronized boolean withdraw(Polity polity, String resource, int amount) throws SQLException {
      if (amount < 1) {
         return false;
      }

      SettlementState current = this.get(polity);
      if (current.resource(resource) < amount) {
         return false;
      }

      SettlementState updated = current.changeResource(resource, -amount);
      this.store.saveSettlementState(updated);
      this.states.put(polity.id(), updated);
      return true;
   }

   public synchronized void setResource(Polity polity, String resource, int amount) throws SQLException {
      if (amount >= 0 && amount <= this.stockCap) {
         SettlementState current = this.get(polity);
         SettlementState updated = current.changeResource(resource, amount - current.resource(resource));
         this.store.saveSettlementState(updated);
         this.states.put(polity.id(), updated);
      } else {
         throw new IllegalArgumentException("Resource stock must be between 0 and " + this.stockCap);
      }
   }

   public synchronized void setGovernment(Polity polity, Government government) throws SQLException {
      SettlementState current = this.get(polity);

      Faction faction = switch (government) {
         case COUNCIL, REPUBLIC, THEOCRACY, ANARCHO_COMMUNE -> Faction.CIVIC_COUNCIL;
         case MERCHANT_GUILD -> Faction.MERCHANT_COMPACT;
         case WARLORD, FEUDAL_BARONY, MONARCHY -> Faction.IRON_WARDENS;
      };
      SettlementState updated = current.withPolitics(
         current.stability(),
         current.unrest(),
         government,
         faction,
         government.baseTaxRate(),
         System.currentTimeMillis(),
         current.lastElectionAt(),
         current.nextElectionAt()
      );
      this.store.saveSettlementState(updated);
      this.states.put(polity.id(), updated);
   }

   public synchronized boolean deliverTrade(Polity recipient, String resource, int amount, Relation relation) throws SQLException {
      if (amount >= 1 && amount <= this.stockCap) {
         SettlementState current = this.get(recipient);
         if (current.resource(resource) > this.stockCap - amount) {
            return false;
         }

         SettlementState updated = current.changeResource(resource, amount);
         this.store.saveTrade(updated, relation);
         this.states.put(recipient.id(), updated);
         return true;
      } else {
         return false;
      }
   }

   public synchronized boolean spend(Polity polity, Map<String, Integer> costs) throws SQLException {
      SettlementState current = this.get(polity);

      for (Entry<String, Integer> cost : costs.entrySet()) {
         if (cost.getValue() < 0 || current.resource(cost.getKey()) < cost.getValue()) {
            return false;
         }
      }

      SettlementState updated = current;

      for (Entry<String, Integer> cost : costs.entrySet()) {
         updated = updated.changeResource(cost.getKey(), -cost.getValue());
      }

      this.store.saveSettlementState(updated);
      this.states.put(polity.id(), updated);
      return true;
   }

   public synchronized void replace(SettlementState updated) throws SQLException {
      this.store.saveSettlementState(updated);
      this.states.put(updated.polityId(), updated);
   }

   public synchronized int[] pillage(Polity defender, Polity attacker, Relation relation) throws SQLException {
      SettlementState losing = this.get(defender);
      SettlementState winning = this.get(attacker);
      int foodTaken = Math.max(0, Math.min(losing.food() / 3, this.stockCap - winning.food()));
      int woodTaken = Math.max(0, Math.min(losing.wood() / 4, this.stockCap - winning.wood()));
      int ironTaken = Math.max(0, Math.min(losing.iron() / 2, this.stockCap - winning.iron()));
      SettlementState newLosing = new SettlementState(
         losing.polityId(),
         losing.wood() - woodTaken,
         losing.food() - foodTaken,
         losing.stone(),
         losing.iron() - ironTaken,
         Math.max(0, losing.stability() - 20),
         Math.min(100, losing.unrest() + 25),
         losing.taxRate(),
         losing.government(),
         losing.rulingFaction(),
         losing.lastPoliticalEvent(),
         losing.lastElectionAt(),
         losing.nextElectionAt(),
         Math.max(0, losing.approval() - 12),
         losing.demoteWarningAt()
      );
      SettlementState newWinning = new SettlementState(
         winning.polityId(),
         Math.min(this.stockCap, winning.wood() + woodTaken),
         Math.min(this.stockCap, winning.food() + foodTaken),
         winning.stone(),
         Math.min(this.stockCap, winning.iron() + ironTaken),
         Math.min(100, winning.stability() + 8),
         Math.max(0, winning.unrest() - 10),
         winning.taxRate(),
         winning.government(),
         winning.rulingFaction(),
         winning.lastPoliticalEvent(),
         winning.lastElectionAt(),
         winning.nextElectionAt(),
         Math.min(100, winning.approval() + 6),
         winning.demoteWarningAt()
      );
      this.store.saveCapture(newLosing, newWinning, relation);
      this.states.put(defender.id(), newLosing);
      this.states.put(attacker.id(), newWinning);
      return new int[]{foodTaken, ironTaken, woodTaken};
   }
}
