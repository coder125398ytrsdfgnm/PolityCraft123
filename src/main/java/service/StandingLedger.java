package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class StandingLedger {
   private final PolityStore store;
   private final Map<StandingLedger.Key, StandingLedger.Entry> entries = new ConcurrentHashMap<>();
   private final long decayMillis;

   public StandingLedger(PolityStore store, long decayMillis) {
      this.store = store;
      this.decayMillis = decayMillis;
   }

   public void load(PolityStore.StandingRow row) {
      this.entries.put(new StandingLedger.Key(row.polityId(), row.playerId()), new StandingLedger.Entry(row.crime(), row.updatedAt()));
   }

   public synchronized int crime(Polity polity, UUID playerId) {
      StandingLedger.Entry entry = this.entries.get(new StandingLedger.Key(polity.id(), playerId));
      if (entry == null) {
         return 0;
      }

      return decayedCrime(entry.crime, System.currentTimeMillis() - entry.updatedAt, this.decayMillis);
   }

   public static int decayedCrime(int crime, long elapsedMillis, long decayMillis) {
      if (crime <= 0) {
         return 0;
      }

      if (decayMillis <= 0L) {
         return crime;
      }

      return (int)Math.max(0L, (long)crime - Math.max(0L, elapsedMillis) / decayMillis);
   }

   public synchronized int recordCrime(Polity polity, UUID playerId) {
      int updated = this.crime(polity, playerId) + 1;
      long now = System.currentTimeMillis();
      this.entries.put(new StandingLedger.Key(polity.id(), playerId), new StandingLedger.Entry(updated, now));
      this.store.saveStanding(polity.id(), playerId, updated, now);
      return updated;
   }

   public synchronized int reduceCrime(Polity polity, UUID playerId, int amount) {
      int remaining = Math.max(0, this.crime(polity, playerId) - amount);
      long now = System.currentTimeMillis();
      this.entries.put(new StandingLedger.Key(polity.id(), playerId), new StandingLedger.Entry(remaining, now));
      this.store.saveStanding(polity.id(), playerId, remaining, now);
      return remaining;
   }

   private record Entry(int crime, long updatedAt) {
   }

   private record Key(long polityId, UUID playerId) {
   }
}
