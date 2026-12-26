package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Villager;

public final class ChainOfCommandService {
   private final PolityStore store;
   private final RoleService roles;
   private final LeadershipLedger leadership;
   private final SettlementLedger settlements;
   private VanillaVillageScanner vanillaScanner;
   private ConstructionService construction;
   private final Map<Long, ChainOfCommandService.CommandRoster> rosters = new ConcurrentHashMap<>();

   public ChainOfCommandService(PolityStore store, RoleService roles, LeadershipLedger leadership, SettlementLedger settlements) {
      this.store = store;
      this.roles = roles;
      this.leadership = leadership;
      this.settlements = settlements;
   }

   public void setVanillaScanner(VanillaVillageScanner vanillaScanner) {
      this.vanillaScanner = vanillaScanner;
   }

   public void setConstruction(ConstructionService construction) {
      this.construction = construction;
   }

   public void refresh(Polity polity, List<Villager> residents) {
      if (polity != null && residents != null) {
         long pid = polity.id();
         long now = System.currentTimeMillis();
         ChainOfCommandService.CommandRoster r = this.rosters.computeIfAbsent(pid, k -> new ChainOfCommandService.CommandRoster());
         if (r.disarrayUntil > 0L && now >= r.disarrayUntil) {
            r.disarrayUntil = 0L;
            r.disarrayReason = "";
            r.disarrayEfficiency = 1.0;
         }

         UUID leaderId = this.leadership.get(polity).leaderId();
         Map<UUID, Villager> byId = new HashMap<>(residents.size() * 2);

         for (Villager v : residents) {
            if (!v.isDead() && v.isAdult()) {
               byId.put(v.getUniqueId(), v);
            }
         }

         boolean canPromote = now >= r.promotionBlockedUntil;
         if (!this.isAliveWithRole(byId, r.commanderId, RoleType.MILITIA, pid, leaderId) && canPromote) {
            Villager picked = this.pickBestForRole(residents, RoleType.MILITIA, pid, leaderId, Set.of());
            if (picked != null) {
               boolean wasFilled = r.commanderId != null;
               r.commanderId = picked.getUniqueId();
               r.commanderName = safeName(picked, "Guard Captain");
               if (wasFilled) {
                  this.logPromotion(pid, ChainOfCommandService.CommandRank.COMMANDER, r.commanderName);
               }
            } else {
               r.commanderId = null;
               r.commanderName = "Vacant";
            }
         }

         if (!this.isAliveWithRole(byId, r.cavalryLeaderId, RoleType.HORSE_GUARD, pid, leaderId) && canPromote) {
            Villager picked = this.pickBestForRole(residents, RoleType.HORSE_GUARD, pid, leaderId, Set.of());
            if (picked != null) {
               boolean wasFilled = r.cavalryLeaderId != null;
               r.cavalryLeaderId = picked.getUniqueId();
               r.cavalryLeaderName = safeName(picked, "Cavalry Captain");
               if (wasFilled) {
                  this.logPromotion(pid, ChainOfCommandService.CommandRank.CAVALRY_LEADER, r.cavalryLeaderName);
               }
            } else {
               r.cavalryLeaderId = null;
               r.cavalryLeaderName = "Vacant";
            }
         }

         if (!this.isAliveWithRole(byId, r.masterBuilderId, RoleType.BUILDER, pid, leaderId) && canPromote) {
            Villager picked = this.pickBestForRole(residents, RoleType.BUILDER, pid, leaderId, Set.of());
            if (picked != null) {
               boolean wasFilled = r.masterBuilderId != null;
               r.masterBuilderId = picked.getUniqueId();
               r.masterBuilderName = safeName(picked, "Chief Builder");
               if (wasFilled) {
                  this.logPromotion(pid, ChainOfCommandService.CommandRank.MASTER_BUILDER, r.masterBuilderName);
               }
            } else {
               r.masterBuilderId = null;
               r.masterBuilderName = "Vacant";
            }
         }

         Villager steward = r.chiefStewardId != null ? byId.get(r.chiefStewardId) : null;
         if ((steward == null || steward.getUniqueId().equals(leaderId)) && canPromote) {
            Set<UUID> reserved = new HashSet<>();
            if (r.commanderId != null) {
               reserved.add(r.commanderId);
            }

            if (r.cavalryLeaderId != null) {
               reserved.add(r.cavalryLeaderId);
            }

            if (r.masterBuilderId != null) {
               reserved.add(r.masterBuilderId);
            }

            Villager picked = this.pickSteward(residents, pid, leaderId, reserved);
            if (picked != null) {
               boolean wasFilled = r.chiefStewardId != null;
               r.chiefStewardId = picked.getUniqueId();
               r.chiefStewardName = safeName(picked, "Steward");
               if (wasFilled) {
                  this.logPromotion(pid, ChainOfCommandService.CommandRank.CHIEF_STEWARD, r.chiefStewardName);
               }
            } else {
               r.chiefStewardId = null;
               r.chiefStewardName = "Vacant";
            }
         }

         if (this.vanillaScanner != null) {
            Set<String> validHomeKeys = new HashSet<>();

            for (Villager v : residents) {
               if (!v.isDead() && v.isAdult()) {
                  HomeRecord home = this.vanillaScanner.homeOf(v.getUniqueId()).orElse(null);
                  if (home != null) {
                     String homeKey = home.centerX() + ":" + home.baseY() + ":" + home.centerZ();
                     validHomeKeys.add(homeKey);
                     UUID curHead = r.householdHeads.get(homeKey);
                     if (curHead == null || !byId.containsKey(curHead)) {
                        r.householdHeads.put(homeKey, v.getUniqueId());
                     }
                  }
               }
            }

            r.householdHeads.keySet().removeIf(k -> !validHomeKeys.contains(k));
            r.householdUnrest.keySet().removeIf(k -> !validHomeKeys.contains(k));
         } else {
            r.householdHeads.values().removeIf(id -> !byId.containsKey(id));
         }
      }
   }

   public void onEntityDied(Polity polity, World world, UUID entityId, String victimName) {
      if (polity != null && entityId != null) {
         ChainOfCommandService.CommandRoster r = this.rosters.get(polity.id());
         if (r != null) {
            ChainOfCommandService.CommandRank lostRank = null;
            if (entityId.equals(r.commanderId)) {
               lostRank = ChainOfCommandService.CommandRank.COMMANDER;
               r.commanderId = null;
               r.commanderName = "Fallen";
            } else if (entityId.equals(r.cavalryLeaderId)) {
               lostRank = ChainOfCommandService.CommandRank.CAVALRY_LEADER;
               r.cavalryLeaderId = null;
               r.cavalryLeaderName = "Fallen";
            } else if (entityId.equals(r.masterBuilderId)) {
               lostRank = ChainOfCommandService.CommandRank.MASTER_BUILDER;
               r.masterBuilderId = null;
               r.masterBuilderName = "Fallen";
            } else if (entityId.equals(r.chiefStewardId)) {
               lostRank = ChainOfCommandService.CommandRank.CHIEF_STEWARD;
               r.chiefStewardId = null;
               r.chiefStewardName = "Fallen";
            } else {
               String fallenHomeKey = null;

               for (Entry<String, UUID> entry : r.householdHeads.entrySet()) {
                  if (entityId.equals(entry.getValue())) {
                     fallenHomeKey = entry.getKey();
                     break;
                  }
               }

               if (fallenHomeKey != null) {
                  r.householdHeads.remove(fallenHomeKey);
                  r.householdUnrest.merge(fallenHomeKey, 30, (a, b) -> Math.min(100, a + b));
                  lostRank = ChainOfCommandService.CommandRank.HOUSEHOLD_HEAD;
               }
            }

            if (lostRank != null) {
               this.triggerDisarray(polity, world, lostRank, victimName != null ? victimName : lostRank.title());
            }
         }
      }
   }

   public void triggerLeaderDisarray(Polity polity, World world, String leaderName) {
      if (polity != null) {
         long now = System.currentTimeMillis();
         ChainOfCommandService.CommandRoster r = this.rosters.computeIfAbsent(polity.id(), k -> new ChainOfCommandService.CommandRoster());
         long until = now + 120000L;
         r.disarrayUntil = Math.max(r.disarrayUntil, until);
         r.promotionBlockedUntil = Math.max(r.promotionBlockedUntil, now + 45000L);
         r.disarrayReason = "Ruler " + (leaderName != null ? leaderName : "Leader") + " fell";
         r.disarrayEfficiency = Math.min(r.disarrayEfficiency, 0.65);
         this.store.logEvent(polity.id(), "COMMAND_DISARRAY", r.disarrayReason + " (120s)");
      }
   }

   private void triggerDisarray(Polity polity, World world, ChainOfCommandService.CommandRank rank, String name) {
      long now = System.currentTimeMillis();
      ChainOfCommandService.CommandRoster r = this.rosters.computeIfAbsent(polity.id(), k -> new ChainOfCommandService.CommandRoster());
      double durationScale = 1.0;
      if (this.construction != null) {
         if ((rank == ChainOfCommandService.CommandRank.COMMANDER || rank == ChainOfCommandService.CommandRank.CAVALRY_LEADER)
            && this.construction.hasBlueprint(polity.id(), "war-hq")) {
            durationScale *= 0.65;
         }

         if (rank == ChainOfCommandService.CommandRank.MASTER_BUILDER && this.construction.hasBlueprint(polity.id(), "builders-hq")) {
            durationScale *= 0.65;
         }

         if (this.construction.hasBlueprint(polity.id(), "cathedral")) {
            durationScale *= 0.8;
         }
      }

      long durationMs = Math.max(15000L, Math.round(rank.disarraySeconds() * 1000L * durationScale));
      if (now + durationMs > r.disarrayUntil) {
         r.disarrayUntil = now + durationMs;
         r.disarrayReason = rank.title() + " (" + name + ") fell";
      }

      r.disarrayEfficiency = Math.min(r.disarrayEfficiency, rank.efficiencyFactor());
      if (rank != ChainOfCommandService.CommandRank.HOUSEHOLD_HEAD) {
         r.promotionBlockedUntil = Math.max(r.promotionBlockedUntil, now + durationMs / 2L);
      }

      SettlementState cur = this.settlements.get(polity);

      try {
         this.settlements
            .replace(
               cur.withStability(Math.max(0, cur.stability() - rank.stabilityDrop()), Math.min(100, cur.unrest() + rank.unrestSpike()))
                  .withApproval(Math.max(0, cur.approval() - (rank == ChainOfCommandService.CommandRank.HOUSEHOLD_HEAD ? 1 : 4)))
            );
      } catch (SQLException var15) {
      }

      this.store.logEvent(polity.id(), "COMMAND_DISARRAY", rank.title() + " " + name + " killed — disarray " + rank.disarraySeconds() + "s");
      if (world != null && rank != ChainOfCommandService.CommandRank.HOUSEHOLD_HEAD && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         int cx = (polity.centerChunkX() << 4) + 8;
         int cz = (polity.centerChunkZ() << 4) + 8;
         world.playSound(world.getHighestBlockAt(cx, cz).getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 0.9F, 0.6F);
      }
   }

   public boolean isInDisarray(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      if (r == null) {
         return false;
      } else if (System.currentTimeMillis() >= r.disarrayUntil) {
         r.disarrayUntil = 0L;
         r.disarrayReason = "";
         r.disarrayEfficiency = 1.0;
         return false;
      } else {
         return true;
      }
   }

   public String disarrayReason(long polityId) {
      return this.isInDisarray(polityId) ? this.rosters.get(polityId).disarrayReason : "";
   }

   public long disarraySecondsLeft(long polityId) {
      return !this.isInDisarray(polityId) ? 0L : Math.max(0L, (this.rosters.get(polityId).disarrayUntil - System.currentTimeMillis()) / 1000L);
   }

   public double commandEfficiency(long polityId) {
      return !this.isInDisarray(polityId) ? 1.0 : Math.max(0.55, Math.min(1.0, this.rosters.get(polityId).disarrayEfficiency));
   }

   public String rankTitleOf(long polityId, UUID entityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      if (r == null || entityId == null) {
         return null;
      } else if (entityId.equals(r.commanderId)) {
         return ChainOfCommandService.CommandRank.COMMANDER.title();
      } else if (entityId.equals(r.cavalryLeaderId)) {
         return ChainOfCommandService.CommandRank.CAVALRY_LEADER.title();
      } else if (entityId.equals(r.masterBuilderId)) {
         return ChainOfCommandService.CommandRank.MASTER_BUILDER.title();
      } else {
         return entityId.equals(r.chiefStewardId) ? ChainOfCommandService.CommandRank.CHIEF_STEWARD.title() : null;
      }
   }

   public String commanderName(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? "Vacant" : r.commanderName;
   }

   public String cavalryLeaderName(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? "Vacant" : r.cavalryLeaderName;
   }

   public String masterBuilderName(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? "Vacant" : r.masterBuilderName;
   }

   public String chiefStewardName(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? "Vacant" : r.chiefStewardName;
   }

   public UUID commanderId(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? null : r.commanderId;
   }

   public UUID cavalryLeaderId(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? null : r.cavalryLeaderId;
   }

   public UUID masterBuilderId(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? null : r.masterBuilderId;
   }

   public UUID chiefStewardId(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? null : r.chiefStewardId;
   }

   public int householdCount(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      return r == null ? 0 : r.householdHeads.size();
   }

   public int grievingHouseholdCount(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      if (r == null) {
         return 0;
      }

      int n = 0;

      for (int u : r.householdUnrest.values()) {
         if (u >= 15) {
            n++;
         }
      }

      return n;
   }

   public void onRiotPulse(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      if (r != null) {
         for (String hk : r.householdHeads.keySet()) {
            if (Math.random() < 0.35) {
               r.householdUnrest.merge(hk, 14, (a, b) -> Math.min(100, a + b));
            }
         }
      }
   }

   public void onOrderRestored(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      if (r != null) {
         r.householdUnrest.replaceAll((k, u) -> Math.max(0, u - 20));
         if (r.disarrayUntil > 0L) {
            long now = System.currentTimeMillis();
            long rem = r.disarrayUntil - now;
            if (rem > 20000L) {
               r.disarrayUntil = now + rem / 2L;
            }
         }
      }
   }

   public void onLandmarkBuilt(Polity polity, String blueprint) {
      if (polity != null && blueprint != null) {
         if ("war-hq".equals(blueprint) || "builders-hq".equals(blueprint) || "cathedral".equals(blueprint)) {
            ChainOfCommandService.CommandRoster r = this.rosters.get(polity.id());
            if (r != null && r.disarrayUntil > 0L) {
               r.disarrayUntil = System.currentTimeMillis();
               r.disarrayReason = "";
               r.disarrayEfficiency = 1.0;
               r.promotionBlockedUntil = 0L;
               this.store.logEvent(polity.id(), "COMMAND_RESTORED", BlueprintPlanner.displayName(blueprint) + " ended command disarray");
            }
         }
      }
   }

   public String summaryLine(long polityId) {
      ChainOfCommandService.CommandRoster r = this.rosters.get(polityId);
      if (r == null) {
         return "Unformed";
      }

      int grieving = this.grievingHouseholdCount(polityId);
      String base = "Capt: "
         + r.commanderName
         + " | Cav: "
         + r.cavalryLeaderName
         + " | Arch: "
         + r.masterBuilderName
         + " | Stew: "
         + r.chiefStewardName
         + " | Homes: "
         + r.householdHeads.size()
         + (grieving > 0 ? " (" + grieving + " tense)" : "");
      return this.isInDisarray(polityId) ? base + " [DISARRAY " + this.disarraySecondsLeft(polityId) + "s]" : base;
   }

   private void logPromotion(long polityId, ChainOfCommandService.CommandRank rank, String name) {
      this.store.logEvent(polityId, "FIELD_PROMOTION", name + " promoted to " + rank.title());
   }

   private boolean isAliveWithRole(Map<UUID, Villager> byId, UUID id, RoleType role, long pid, UUID leaderId) {
      if (id != null && !id.equals(leaderId)) {
         Villager v = byId.get(id);
         return v != null && this.roles.hasRole(v, role, pid);
      } else {
         return false;
      }
   }

   private Villager pickBestForRole(List<Villager> residents, RoleType role, long pid, UUID leaderId, Set<UUID> skip) {
      return residents.stream()
         .filter(
            v -> !v.isDead()
               && v.isAdult()
               && (leaderId == null || !leaderId.equals(v.getUniqueId()))
               && !skip.contains(v.getUniqueId())
               && this.roles.hasRole(v, role, pid)
         )
         .min(Comparator.comparing(v -> v.getUniqueId().toString()))
         .orElse(null);
   }

   private Villager pickSteward(List<Villager> residents, long pid, UUID leaderId, Set<UUID> skip) {
      RoleType[] priority = new RoleType[]{RoleType.FARMER, RoleType.SMITH, RoleType.LUMBERJACK, RoleType.MINER, RoleType.HAULER};

      for (RoleType rt : priority) {
         Villager v = this.pickBestForRole(residents, rt, pid, leaderId, skip);
         if (v != null) {
            return v;
         }
      }

      return null;
   }

   private static String safeName(Villager v, String fallback) {
      String custom = v.getCustomName();
      return custom != null && !custom.isBlank() ? custom : fallback;
   }

   public enum CommandRank {
      COMMANDER("Captain of the Guard", 95L, 8, 6, 0.72),
      CAVALRY_LEADER("Horse Squadron Leader", 80L, 6, 4, 0.78),
      MASTER_BUILDER("Master Builder", 70L, 4, 3, 0.8),
      CHIEF_STEWARD("Chief Steward", 60L, 4, 3, 0.84),
      HOUSEHOLD_HEAD("Household Head", 35L, 2, 1, 0.94);

      private final String title;
      private final long disarraySeconds;
      private final int unrestSpike;
      private final int stabilityDrop;
      private final double efficiencyFactor;

      CommandRank(String title, long disarraySeconds, int unrestSpike, int stabilityDrop, double efficiencyFactor) {
         this.title = title;
         this.disarraySeconds = disarraySeconds;
         this.unrestSpike = unrestSpike;
         this.stabilityDrop = stabilityDrop;
         this.efficiencyFactor = efficiencyFactor;
      }

      public String title() {
         return this.title;
      }

      public long disarraySeconds() {
         return this.disarraySeconds;
      }

      public int unrestSpike() {
         return this.unrestSpike;
      }

      public int stabilityDrop() {
         return this.stabilityDrop;
      }

      public double efficiencyFactor() {
         return this.efficiencyFactor;
      }
   }

   private static final class CommandRoster {
      UUID commanderId;
      String commanderName = "Vacant";
      UUID cavalryLeaderId;
      String cavalryLeaderName = "Vacant";
      UUID masterBuilderId;
      String masterBuilderName = "Vacant";
      UUID chiefStewardId;
      String chiefStewardName = "Vacant";
      final Map<String, UUID> householdHeads = new HashMap<>();
      final Map<String, Integer> householdUnrest = new HashMap<>();
      long promotionBlockedUntil;
      long disarrayUntil;
      String disarrayReason = "";
      double disarrayEfficiency = 1.0;
   }
}
