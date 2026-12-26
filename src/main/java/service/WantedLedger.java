package dev.politycraft.service;

import dev.politycraft.model.OffenseType;
import dev.politycraft.model.WantedCharge;
import dev.politycraft.model.WantedEntry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;

public final class WantedLedger {
   private static final long PERSIST_STEP_MILLIS = 10000L;
   private final WantedLedger.Save saver;
   private final WantedLedger.Delete deleter;
   private final WantedLedger.SaveCharge chargeSaver;
   private final WantedLedger.DeleteCharges chargeDeleter;
   private final Map<WantedLedger.Key, Long> expiry = new HashMap<>();
   private final Map<WantedLedger.Key, Long> persisted = new HashMap<>();
   private final Map<WantedLedger.Key, Map<OffenseType, Integer>> charges = new HashMap<>();

   public WantedLedger(WantedLedger.Save saver, WantedLedger.Delete deleter) {
      this(saver, deleter, (p, u, o, c) -> {}, (p, u) -> {});
   }

   public WantedLedger(WantedLedger.Save saver, WantedLedger.Delete deleter, WantedLedger.SaveCharge chargeSaver, WantedLedger.DeleteCharges chargeDeleter) {
      this.saver = saver;
      this.deleter = deleter;
      this.chargeSaver = chargeSaver;
      this.chargeDeleter = chargeDeleter;
   }

   public synchronized void load(WantedEntry entry) {
      WantedLedger.Key key = new WantedLedger.Key(entry.polityId(), entry.playerId());
      this.expiry.put(key, entry.expiresAt());
      this.persisted.put(key, entry.expiresAt());
   }

   public synchronized void loadCharge(WantedCharge charge) {
      if (charge.count() > 0) {
         WantedLedger.Key key = new WantedLedger.Key(charge.polityId(), charge.playerId());
         this.charges.computeIfAbsent(key, k -> new EnumMap<>(OffenseType.class)).put(charge.offense(), charge.count());
      }
   }

   public synchronized boolean mark(long polityId, UUID playerId, long now, long durationMillis) {
      WantedLedger.Key key = new WantedLedger.Key(polityId, playerId);
      Long previous = this.expiry.get(key);
      boolean wasWanted = previous != null && previous > now;
      long until = Math.max(now + durationMillis, wasWanted ? previous : 0L);
      this.expiry.put(key, until);
      Long stored = this.persisted.get(key);
      if (!wasWanted || stored == null || until - stored >= PERSIST_STEP_MILLIS) {
         this.persisted.put(key, until);
         this.saver.save(polityId, playerId, until);
      }

      return !wasWanted;
   }

   public synchronized boolean recordOffense(long polityId, UUID playerId, OffenseType offense, long now, long durationMillis) {
      WantedLedger.Key key = new WantedLedger.Key(polityId, playerId);
      Map<OffenseType, Integer> map = this.charges.computeIfAbsent(key, k -> new EnumMap<>(OffenseType.class));
      int next = map.getOrDefault(offense, 0) + 1;
      map.put(offense, next);
      this.chargeSaver.save(polityId, playerId, offense, next);
      return this.mark(polityId, playerId, now, Math.max(durationMillis, offense.defaultSeconds() * 1000L));
   }

   public synchronized Map<OffenseType, Integer> chargesOf(long polityId, UUID playerId) {
      Map<OffenseType, Integer> map = this.charges.get(new WantedLedger.Key(polityId, playerId));
      return map != null && !map.isEmpty() ? new EnumMap<>(map) : Map.of();
   }

   public synchronized int totalHeat(long polityId, UUID playerId) {
      Map<OffenseType, Integer> map = this.charges.get(new WantedLedger.Key(polityId, playerId));
      if (map == null) {
         return 0;
      }

      int sum = 0;

      for (Entry<OffenseType, Integer> e : map.entrySet()) {
         sum += e.getKey().heat() * e.getValue();
      }

      return sum;
   }

   public synchronized boolean hasLethalOffense(long polityId, UUID playerId) {
      Map<OffenseType, Integer> map = this.charges.get(new WantedLedger.Key(polityId, playerId));
      if (map != null && !map.isEmpty()) {
         for (OffenseType offense : map.keySet()) {
            if (!offense.arrestable()) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public synchronized String compactSummary(long polityId, UUID playerId) {
      Map<OffenseType, Integer> map = this.charges.get(new WantedLedger.Key(polityId, playerId));
      if (map != null && !map.isEmpty()) {
         List<Entry<OffenseType, Integer>> ordered = new ArrayList<>(map.entrySet());
         ordered.sort(
            Comparator.<Entry<OffenseType, Integer>>comparingInt(ex -> ((OffenseType)ex.getKey()).heat())
               .reversed()
               .thenComparing(ex -> ((OffenseType)ex.getKey()).name())
         );
         StringBuilder sb = new StringBuilder();
         int shown = 0;

         for (Entry<OffenseType, Integer> e : ordered) {
            if (shown >= 3) {
               break;
            }

            if (sb.length() > 0) {
               sb.append(" · ");
            }

            sb.append(e.getKey().label()).append(" x").append(e.getValue());
            shown++;
         }

         return sb.toString();
      } else {
         return "Wanted";
      }
   }

   public synchronized boolean isWanted(long polityId, UUID playerId, long now) {
      Long until = this.expiry.get(new WantedLedger.Key(polityId, playerId));
      return until != null && until > now;
   }

   public synchronized long remainingMillis(long polityId, UUID playerId, long now) {
      Long until = this.expiry.get(new WantedLedger.Key(polityId, playerId));
      return until == null ? 0L : Math.max(0L, until - now);
   }

   public synchronized List<WantedEntry> clearExpired(long now) {
      List<WantedEntry> cleared = new ArrayList<>();
      this.expiry.entrySet().removeIf(entryx -> {
         if ((Long)entryx.getValue() > now) {
            return false;
         }

         cleared.add(new WantedEntry(((WantedLedger.Key)entryx.getKey()).polityId, ((WantedLedger.Key)entryx.getKey()).playerId, (Long)entryx.getValue()));
         return true;
      });

      for (WantedEntry entry : cleared) {
         this.forget(entry.polityId(), entry.playerId());
      }

      return cleared;
   }

   public synchronized boolean clear(long polityId, UUID playerId) {
      boolean removed = this.expiry.remove(new WantedLedger.Key(polityId, playerId)) != null;
      if (removed) {
         this.forget(polityId, playerId);
      }

      return removed;
   }

   public synchronized List<WantedEntry> clearPlayer(UUID playerId) {
      List<WantedEntry> cleared = new ArrayList<>();
      this.expiry.entrySet().removeIf(entryx -> {
         if (!((WantedLedger.Key)entryx.getKey()).playerId.equals(playerId)) {
            return false;
         }

         cleared.add(new WantedEntry(((WantedLedger.Key)entryx.getKey()).polityId, playerId, (Long)entryx.getValue()));
         return true;
      });

      for (WantedEntry entry : cleared) {
         this.forget(entry.polityId(), entry.playerId());
      }

      return cleared;
   }

   public synchronized List<WantedEntry> active(long now) {
      List<WantedEntry> entries = new ArrayList<>();

      for (Entry<WantedLedger.Key, Long> entry : this.expiry.entrySet()) {
         if (entry.getValue() > now) {
            entries.add(new WantedEntry(entry.getKey().polityId, entry.getKey().playerId, entry.getValue()));
         }
      }

      return entries;
   }

   private void forget(long polityId, UUID playerId) {
      WantedLedger.Key key = new WantedLedger.Key(polityId, playerId);
      this.persisted.remove(key);
      this.charges.remove(key);
      this.deleter.delete(polityId, playerId);
      this.chargeDeleter.delete(polityId, playerId);
   }

   @FunctionalInterface
   public interface Delete {
      void delete(long var1, UUID var3);
   }

   @FunctionalInterface
   public interface DeleteCharges {
      void delete(long var1, UUID var3);
   }

   private record Key(long polityId, UUID playerId) {
   }

   @FunctionalInterface
   public interface Save {
      void save(long var1, UUID var3, long var4);
   }

   @FunctionalInterface
   public interface SaveCharge {
      void save(long var1, UUID var3, OffenseType var4, int var5);
   }
}
