package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.ElectionRecord;
import dev.politycraft.model.Faction;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RulerTrait;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class LeadershipLedger {
   private final PolityStore store;
   private final Map<Long, Leadership> leaders = new ConcurrentHashMap<>();

   public LeadershipLedger(PolityStore store) {
      this.store = store;
   }

   public void load(Leadership leadership) {
      this.leaders.put(leadership.polityId(), leadership);
   }

   public Leadership get(Polity polity) {
      return this.leaders
         .getOrDefault(
            polity.id(), new Leadership(polity.id(), polity.founderId(), "Council", Faction.CIVIC_COUNCIL, 0L, 0L, List.of(RulerTrait.TRADITIONALIST))
         );
   }

   public synchronized void change(Polity polity, UUID leaderId, String leaderName, Faction faction, long at, long termEndsAt) throws SQLException {
      long seed = (leaderId == null ? polity.id() : leaderId.getMostSignificantBits() ^ leaderId.getLeastSignificantBits()) ^ at;
      this.change(polity, leaderId, leaderName, faction, at, termEndsAt, RulerTrait.rollTraits(seed, faction));
   }

   public synchronized void change(Polity polity, UUID leaderId, String leaderName, Faction faction, long at, long termEndsAt, List<RulerTrait> traits) throws SQLException {
      List<RulerTrait> valid = traits != null && RulerTrait.isValidCombination(traits) ? List.copyOf(traits) : RulerTrait.rollTraits(at ^ polity.id(), faction);
      Leadership changed = new Leadership(polity.id(), leaderId, leaderName, faction, at, termEndsAt, valid);
      this.store.saveLeadership(changed);
      this.leaders.put(polity.id(), changed);
   }

   public void recordElection(ElectionRecord record) throws SQLException {
      this.store.recordElection(record);
   }

   public List<ElectionRecord> recentElections(long polityId, int limit) throws SQLException {
      return this.store.loadRecentElections(polityId, limit);
   }
}
