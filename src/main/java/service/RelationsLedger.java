package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import dev.politycraft.model.Relation;
import dev.politycraft.model.Treaty;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class RelationsLedger {
   private static final long TRADE_PACT_MILLIS = 30L * 60L * 1000L;
   private static final long NON_AGGRESSION_MILLIS = 30L * 60L * 1000L;
   private static final long ALLIANCE_MILLIS = 45L * 60L * 1000L;
   private final PolityStore store;
   private final Map<RelationsLedger.Key, Relation> relations = new ConcurrentHashMap<>();
   private final Map<RelationsLedger.TreatyKey, Treaty> treaties = new ConcurrentHashMap<>();
   private final Map<RelationsLedger.Key, Long> lastDriftAt = new ConcurrentHashMap<>();
   private static final long TRUST_DRIFT_INTERVAL_MILLIS = 8L * 60L * 1000L;

   public RelationsLedger(PolityStore store) {
      this.store = store;
   }

   public void load(Relation relation) {
      this.relations.put(RelationsLedger.Key.of(relation.firstPolityId(), relation.secondPolityId()), relation);
   }

   public void loadTreaty(Treaty treaty) {
      this.treaties.put(new RelationsLedger.TreatyKey(treaty.firstPolityId(), treaty.secondPolityId(), treaty.kind()), treaty);
   }

   public boolean hasTreaty(long firstId, long secondId, String kind) {
      return this.hasTreatyAt(firstId, secondId, kind, System.currentTimeMillis());
   }

   private boolean hasTreatyAt(long firstId, long secondId, String kind, long at) {
      Treaty treaty = this.treaties.get(new RelationsLedger.TreatyKey(firstId, secondId, kind));
      return treaty != null && treaty.active(at);
   }

   public List<Treaty> treatiesOf(long polityId) {
      List<Treaty> list = new ArrayList<>();

      for (Treaty treaty : this.treaties.values()) {
         if (treaty.active(System.currentTimeMillis()) && (treaty.firstPolityId() == polityId || treaty.secondPolityId() == polityId)) {
            list.add(treaty);
         }
      }

      return list;
   }

   public synchronized void evaluateTreaties(Collection<Polity> polities, long now) {
      this.driftTrust(now);

      for (Map.Entry<RelationsLedger.TreatyKey, Treaty> entry : new ArrayList<>(this.treaties.entrySet())) {
         Treaty treaty = entry.getValue();
         if (!treaty.active(now)) {
            this.treaties.remove(entry.getKey());

            try {
               this.store.deleteTreaty(treaty.firstPolityId(), treaty.secondPolityId(), treaty.kind());
               this.store.logEvent(treaty.firstPolityId(), "TREATY_LAPSED", treaty.kind());
               this.store.logEvent(treaty.secondPolityId(), "TREATY_LAPSED", treaty.kind());
            } catch (SQLException ignored) {
            }
         }
      }

      List<Polity> list = new ArrayList<>(polities);
      list.sort(Comparator.comparingLong(Polity::id));
      Map<Long, Polity> byId = new java.util.HashMap<>();

      for (Polity polity : list) {
         byId.put(polity.id(), polity);
      }

      for (int i = 0; i < list.size(); i++) {
         Polity first = list.get(i);

         for (int j = i + 1; j < list.size(); j++) {
            Polity second = list.get(j);
            if (first.id() != second.id() && first.worldId().equals(second.worldId())) {
               Relation relation = this.get(first.id(), second.id());
               if (!relation.atWar()) {
                  try {
                     if (relation.trust() >= 30 && !this.hasTreaty(first.id(), second.id(), Treaty.TRADE_PACT)) {
                        this.formTreaty(first, second, Treaty.TRADE_PACT, now, TRADE_PACT_MILLIS, "TRADE_PACT");
                     }

                     if (relation.trust() >= 25
                        && relation.tradeVolume() >= 24
                        && !this.hasTreaty(first.id(), second.id(), Treaty.NON_AGGRESSION)
                        && !this.hasTreaty(first.id(), second.id(), Treaty.ALLIANCE)) {
                        this.formTreaty(first, second, Treaty.NON_AGGRESSION, now, NON_AGGRESSION_MILLIS, "NON_AGGRESSION_SEALED");
                     }

                     if (relation.trust() >= 65
                        && this.hasTreaty(first.id(), second.id(), Treaty.TRADE_PACT)
                        && !this.hasTreaty(first.id(), second.id(), Treaty.ALLIANCE)) {
                        this.formTreaty(first, second, Treaty.ALLIANCE, now, ALLIANCE_MILLIS, "ALLIANCE_FORMED");
                     }
                  } catch (SQLException ignored) {
                  }
               }
            }
         }
      }
   }

   private synchronized void formTreaty(Polity first, Polity second, String kind, long now, long duration, String eventCode) throws SQLException {
      Treaty treaty = new Treaty(first.id(), second.id(), kind, now, now + duration);
      this.store.saveTreaty(treaty);
      this.treaties.put(new RelationsLedger.TreatyKey(treaty.firstPolityId(), treaty.secondPolityId(), treaty.kind()), treaty);
      this.store.logEvent(first.id(), eventCode, second.name());
      this.store.logEvent(second.id(), eventCode, first.name());
   }

   private void driftTrust(long now) {
      for (Map.Entry<RelationsLedger.Key, Relation> entry : this.relations.entrySet()) {
         Relation relation = entry.getValue();
         if (relation.atWar() || relation.trust() == 0) {
            continue;
         }

         Long last = this.lastDriftAt.get(entry.getKey());
         if (last != null && now - last < TRUST_DRIFT_INTERVAL_MILLIS) {
            continue;
         }

         this.lastDriftAt.put(entry.getKey(), now);
         if (this.hasTreaty(relation.firstPolityId(), relation.secondPolityId(), Treaty.ALLIANCE)
            || this.hasTreaty(relation.firstPolityId(), relation.secondPolityId(), Treaty.TRADE_PACT)) {
            continue;
         }

         int step = relation.trust() > 0 ? -1 : 1;
         Relation next = new Relation(
            relation.firstPolityId(),
            relation.secondPolityId(),
            relation.trust() + step,
            relation.tradeVolume(),
            relation.atWar(),
            relation.peaceCooldownUntil()
         );
         try {
            this.persist(next);
         } catch (SQLException ignored) {
         }
      }
   }

   public synchronized void ensureNeutral(long firstId, long secondId) throws SQLException {
      if (firstId != secondId && !this.relations.containsKey(RelationsLedger.Key.of(firstId, secondId))) {
         this.persist(new Relation(firstId, secondId, 0, 0, false, 0L));
      }
   }

   public Relation get(long firstId, long secondId) {
      if (firstId == secondId) {
         throw new IllegalArgumentException("A polity cannot relate to itself");
      } else {
         return this.relations.getOrDefault(RelationsLedger.Key.of(firstId, secondId), new Relation(firstId, secondId, 0, 0, false, 0L));
      }
   }

   public synchronized void adjustTrust(long firstId, long secondId, int delta) throws SQLException {
      Relation current = this.get(firstId, secondId);
      this.persist(
         new Relation(
            firstId, secondId, Math.max(-100, Math.min(100, current.trust() + delta)), current.tradeVolume(), current.atWar(), current.peaceCooldownUntil()
         )
      );
   }

   public synchronized void declareWar(long attackerId, long defenderId) throws SQLException {
      Relation current = this.get(attackerId, defenderId);
      this.persist(new Relation(attackerId, defenderId, Math.min(-60, current.trust() - 25), current.tradeVolume(), true, 0L));

      for (String kind : new String[]{Treaty.TRADE_PACT, Treaty.NON_AGGRESSION, Treaty.ALLIANCE}) {
         TreatyKey key = new TreatyKey(attackerId, defenderId, kind);
         if (this.treaties.remove(key) != null) {
            this.store.deleteTreaty(attackerId, defenderId, kind);
         }
      }
   }

   public Relation tradeOffer(long firstId, long secondId, int units) {
      Relation current = this.get(firstId, secondId);
      if (current.atWar()) {
         throw new IllegalStateException("Trade blocked during war");
      } else {
         int trustGain = Math.max(1, units / (this.hasTreaty(firstId, secondId, Treaty.TRADE_PACT) ? 4 : 8));
         if (this.hasTreaty(firstId, secondId, Treaty.ALLIANCE)) {
            trustGain++;
         }

         return new Relation(
            firstId,
            secondId,
            Math.min(100, current.trust() + trustGain),
            Math.min(1000000, current.tradeVolume() + units),
            false,
            current.peaceCooldownUntil()
         );
      }
   }

   public void acceptTrade(Relation relation) {
      this.relations.put(RelationsLedger.Key.of(relation.firstPolityId(), relation.secondPolityId()), relation);
   }

   public synchronized void endWar(long firstId, long secondId, long cooldownUntil) throws SQLException {
      Relation current = this.get(firstId, secondId);
      this.persist(new Relation(firstId, secondId, current.trust(), current.tradeVolume(), false, cooldownUntil));
   }

   public Relation treatyRelation(long attackerId, long defenderId, long cooldownUntil) {
      Relation current = this.get(attackerId, defenderId);
      return new Relation(attackerId, defenderId, Math.min(-40, current.trust()), current.tradeVolume(), false, cooldownUntil);
   }

   public boolean canDeclareWar(long firstId, long secondId, long now) {
      Relation current = this.get(firstId, secondId);
      return !current.atWar()
         && now >= current.peaceCooldownUntil()
         && !this.hasTreatyAt(firstId, secondId, Treaty.NON_AGGRESSION, now)
         && !this.hasTreatyAt(firstId, secondId, Treaty.ALLIANCE, now);
   }

   public Optional<Relation> between(long firstId, long secondId) {
      return Optional.ofNullable(this.relations.get(RelationsLedger.Key.of(firstId, secondId)));
   }

   public boolean isAtWar(long firstId, long secondId) {
      return this.between(firstId, secondId).map(Relation::atWar).orElse(false);
   }

   public Collection<Relation> all() {
      return this.relations.values();
   }

   private void persist(Relation relation) throws SQLException {
      this.store.saveRelation(relation);
      this.relations.put(RelationsLedger.Key.of(relation.firstPolityId(), relation.secondPolityId()), relation);
   }

   private record Key(long first, long second) {
      private static RelationsLedger.Key of(long first, long second) {
         return first < second ? new RelationsLedger.Key(first, second) : new RelationsLedger.Key(second, first);
      }
   }

   private record TreatyKey(long first, long second, String kind) {
      private TreatyKey {
         if (first > second) {
            long swap = first;
            first = second;
            second = swap;
         }
      }
   }
}
