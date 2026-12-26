package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.ElectionRecord;
import dev.politycraft.model.Faction;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SettlementTier;
import dev.politycraft.model.WarState;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public final class PoliticsService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final LeadershipLedger leadership;
   private final RoleService roles;
   private final HeraldryService heraldry;
   private final Map<Long, FactionState> factions = new ConcurrentHashMap<>();
   private final Map<Long, Long> riotUntil = new ConcurrentHashMap<>();
   private final Map<Long, Long> protestStartedAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastProtestEndedAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> crackdownUntil = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastCrackdownAt = new ConcurrentHashMap<>();
   private final Map<Long, Integer> lowApprovalStreak = new ConcurrentHashMap<>();
   private final Map<Long, PoliticsService.ProtestDemand> protestDemands = new ConcurrentHashMap<>();
   private final Map<Long, PoliticsService.CelebrationState> celebrations = new ConcurrentHashMap<>();
   private final Map<Long, Integer> missingLeaderTicks = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastRiotAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastAnarchyAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastRegimeChangeAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> foundedAt = new ConcurrentHashMap<>();
   private final Map<String, Long> lastPlayerNotifyAt = new ConcurrentHashMap<>();
   private final Set<Long> ruinedPolities = ConcurrentHashMap.newKeySet();
   private final Set<Long> pendingEmergencyElection = ConcurrentHashMap.newKeySet();
   private final Set<Long> pendingSuccessionElection = ConcurrentHashMap.newKeySet();
   private final Map<Long, String> pendingCelebrationNotify = new ConcurrentHashMap<>();
   private final Map<Long, String> pendingProtestNotify = new ConcurrentHashMap<>();
   private ChunkTicketManager tickets;
   private ChronicleService chronicle;
   private ExpansionService expansion;
   private MigrationService migration;
   private ConstructionService construction;
   private WarfareService warfare;
   private SignBoardService signBoard;
   private StandingLedger standing;
   private ChainOfCommandService chainOfCommand;
   private EconomyService economy;
   private final Map<Long, Long> lastHarvestFestivalAt = new ConcurrentHashMap<>();
   private final Map<Long, PoliticsService.StrikeKind> activeStrikes = new ConcurrentHashMap<>();
   private final Map<Long, PoliticsService.RulerDecree> activeDecrees = new ConcurrentHashMap<>();
   private final Map<Long, Integer> strikeStreak = new ConcurrentHashMap<>();
   private final Map<Long, Long> strikeStartedAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> strikeWarningUntil = new ConcurrentHashMap<>();
   private final Map<Long, PoliticsService.StrikeDemand> strikeDemands = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastStrikeEndedAt = new ConcurrentHashMap<>();
   private final Map<Long, Integer> leaderHouseFireHits = new ConcurrentHashMap<>();
   private final Map<Long, Integer> riotArrestCounts = new ConcurrentHashMap<>();
   private final Map<Long, Long> postRiotCleanupUntil = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastFireWarnAt = new ConcurrentHashMap<>();
   private final Set<Long> leaderResidenceCompromised = ConcurrentHashMap.newKeySet();
   private final Map<Long, Long> leaderSeenAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastCoupRollAt = new ConcurrentHashMap<>();
   private long lastNotifyPruneAt = 0L;
   private static final String RUNTIME_NAMESPACE = "politics";
   private static final long LEADER_ABSENT_GRACE_MS = 180000L;
   private static final long COUP_ROLL_INTERVAL_MS = 900000L;

   public PoliticsService(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      SettlementLedger settlements,
      LeadershipLedger leadership,
      RoleService roles,
      HeraldryService heraldry
   ) throws SQLException {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.leadership = leadership;
      this.roles = roles;
      this.heraldry = heraldry;

      for (FactionState state : store.loadFactionStates()) {
         this.factions.put(state.polityId(), state);
      }

      this.ruinedPolities.addAll(store.loadRuinedPolityIds());
      this.restoreRuntimeState();
   }

   private void restoreRuntimeState() {
      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState(RUNTIME_NAMESPACE).entrySet()) {
            long polityId;
            try {
               polityId = Long.parseLong(entry.getKey());
            } catch (NumberFormatException ignored) {
               continue;
            }

            String[] parts = entry.getValue().split("\\|", -1);
            if (parts.length < 16) {
               continue;
            }

            long now = System.currentTimeMillis();
            long riotUntil = parseLong(parts[0]);
            long protestStarted = parseLong(parts[1]);
            long crackdownUntil = parseLong(parts[3]);
            long lastProtestEnded = parseLong(parts[4]);
            int streak = (int)parseLong(parts[5]);
            int strikeStreakValue = (int)parseLong(parts[7]);
            long lastRegimeChange = parseLong(parts[9]);
            long lastRiot = parseLong(parts[10]);
            long lastAnarchy = parseLong(parts[11]);
            long lastCrackdown = parseLong(parts[14]);
            long lastHarvest = parseLong(parts[15]);
            if (riotUntil > now) {
               this.riotUntil.put(polityId, riotUntil);
            }

            if (protestStarted > 0L) {
               this.protestStartedAt.put(polityId, protestStarted);
               this.protestDemands.put(polityId, parseDemand(parts[2]));
            }

            if (crackdownUntil > now) {
               this.crackdownUntil.put(polityId, crackdownUntil);
            }

            if (lastProtestEnded > 0L) {
               this.lastProtestEndedAt.put(polityId, lastProtestEnded);
            }

            if (streak > 0) {
               this.lowApprovalStreak.put(polityId, streak);
            }

            PoliticsService.StrikeKind strike = parseStrike(parts[6]);
            if (strike != PoliticsService.StrikeKind.NONE) {
               this.activeStrikes.put(polityId, strike);
            }

            if (strikeStreakValue > 0) {
               this.strikeStreak.put(polityId, strikeStreakValue);
            }

            long strikeStarted = parts.length > 16 ? parseLong(parts[16]) : 0L;
            long strikeWarning = parts.length > 17 ? parseLong(parts[17]) : 0L;
            long lastStrikeEnded = parts.length > 19 ? parseLong(parts[19]) : 0L;
            if (strikeStarted > 0L && strike != PoliticsService.StrikeKind.NONE) {
               this.strikeStartedAt.put(polityId, strikeStarted);
            }

            if (strikeWarning > now) {
               this.strikeWarningUntil.put(polityId, strikeWarning);
            }

            if (parts.length > 18 && !parts[18].isEmpty()) {
               this.strikeDemands.put(polityId, parseStrikeDemand(parts[18]));
            }

            if (lastStrikeEnded > 0L) {
               this.lastStrikeEndedAt.put(polityId, lastStrikeEnded);
            }

            PoliticsService.RulerDecree decree = parseDecree(parts[8]);
            if (decree != PoliticsService.RulerDecree.STANDARD_RULE) {
               this.activeDecrees.put(polityId, decree);
            }

            if (lastRegimeChange > 0L) {
               this.lastRegimeChangeAt.put(polityId, lastRegimeChange);
            }

            if (lastRiot > 0L) {
               this.lastRiotAt.put(polityId, lastRiot);
            }

            if (lastAnarchy > 0L) {
               this.lastAnarchyAt.put(polityId, lastAnarchy);
            }

            if ("1".equals(parts[12])) {
               this.pendingEmergencyElection.add(polityId);
            }

            if ("1".equals(parts[13])) {
               this.pendingSuccessionElection.add(polityId);
            }

            if (lastCrackdown > 0L) {
               this.lastCrackdownAt.put(polityId, lastCrackdown);
            }

            if (lastHarvest > 0L) {
               this.lastHarvestFestivalAt.put(polityId, lastHarvest);
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not restore politics state: " + exception.getMessage());
      }
   }

   private static long parseLong(String raw) {
      try {
         return Long.parseLong(raw.trim());
      } catch (RuntimeException ignored) {
         return 0L;
      }
   }

   private static PoliticsService.ProtestDemand parseDemand(String raw) {
      try {
         return PoliticsService.ProtestDemand.valueOf(raw.trim());
      } catch (RuntimeException ignored) {
         return PoliticsService.ProtestDemand.FAIR_RULE;
      }
   }

   private static PoliticsService.StrikeKind parseStrike(String raw) {
      try {
         return PoliticsService.StrikeKind.valueOf(raw.trim());
      } catch (RuntimeException ignored) {
         return PoliticsService.StrikeKind.NONE;
      }
   }

   private static PoliticsService.StrikeDemand parseStrikeDemand(String raw) {
      try {
         return PoliticsService.StrikeDemand.valueOf(raw.trim());
      } catch (RuntimeException ignored) {
         return PoliticsService.StrikeDemand.FAIR_TREATMENT;
      }
   }

   private static PoliticsService.RulerDecree parseDecree(String raw) {
      try {
         return PoliticsService.RulerDecree.valueOf(raw.trim());
      } catch (RuntimeException ignored) {
         return PoliticsService.RulerDecree.STANDARD_RULE;
      }
   }

   private void persistPolityState(long polityId) {
      String demand = this.protestDemands.containsKey(polityId) ? this.protestDemands.get(polityId).name() : "";
      PoliticsService.StrikeKind strike = this.activeStrikes.getOrDefault(polityId, PoliticsService.StrikeKind.NONE);
      PoliticsService.RulerDecree decree = this.activeDecrees.getOrDefault(polityId, PoliticsService.RulerDecree.STANDARD_RULE);
      String value = this.riotUntil.getOrDefault(polityId, 0L)
         + "|"
         + this.protestStartedAt.getOrDefault(polityId, 0L)
         + "|"
         + demand
         + "|"
         + this.crackdownUntil.getOrDefault(polityId, 0L)
         + "|"
         + this.lastProtestEndedAt.getOrDefault(polityId, 0L)
         + "|"
         + this.lowApprovalStreak.getOrDefault(polityId, 0)
         + "|"
         + strike.name()
         + "|"
         + this.strikeStreak.getOrDefault(polityId, 0)
         + "|"
         + decree.name()
         + "|"
         + this.lastRegimeChangeAt.getOrDefault(polityId, 0L)
         + "|"
         + this.lastRiotAt.getOrDefault(polityId, 0L)
         + "|"
         + this.lastAnarchyAt.getOrDefault(polityId, 0L)
         + "|"
         + (this.pendingEmergencyElection.contains(polityId) ? "1" : "0")
         + "|"
         + (this.pendingSuccessionElection.contains(polityId) ? "1" : "0")
         + "|"
         + this.lastCrackdownAt.getOrDefault(polityId, 0L)
         + "|"
         + this.lastHarvestFestivalAt.getOrDefault(polityId, 0L)
         + "|"
         + this.strikeStartedAt.getOrDefault(polityId, 0L)
         + "|"
         + this.strikeWarningUntil.getOrDefault(polityId, 0L)
         + "|"
         + (this.strikeDemands.containsKey(polityId) ? this.strikeDemands.get(polityId).name() : "")
         + "|"
         + this.lastStrikeEndedAt.getOrDefault(polityId, 0L);
      this.store.saveRuntimeState(RUNTIME_NAMESPACE, Map.of(Long.toString(polityId), value));
   }

   private void clearPolityRuntimeState(long polityId) {
      this.riotUntil.remove(polityId);
      this.protestStartedAt.remove(polityId);
      this.protestDemands.remove(polityId);
      this.crackdownUntil.remove(polityId);
      this.lowApprovalStreak.remove(polityId);
      this.activeStrikes.remove(polityId);
      this.strikeStreak.remove(polityId);
      this.strikeStartedAt.remove(polityId);
      this.strikeWarningUntil.remove(polityId);
      this.strikeDemands.remove(polityId);
      this.lastStrikeEndedAt.remove(polityId);
      this.activeDecrees.remove(polityId);
      this.celebrations.remove(polityId);
      this.pendingEmergencyElection.remove(polityId);
      this.pendingSuccessionElection.remove(polityId);
      this.missingLeaderTicks.remove(polityId);
      this.leaderHouseFireHits.remove(polityId);
      this.riotArrestCounts.remove(polityId);
      this.leaderResidenceCompromised.remove(polityId);
      this.postRiotCleanupUntil.remove(polityId);
      this.pendingCelebrationNotify.remove(polityId);
      this.pendingProtestNotify.remove(polityId);
      this.leaderSeenAt.remove(polityId);
      this.lastCoupRollAt.remove(polityId);
      this.lastProtestEndedAt.remove(polityId);
      this.lastRiotAt.remove(polityId);
      this.lastRegimeChangeAt.remove(polityId);
      this.lastHarvestFestivalAt.remove(polityId);
      this.store.deleteRuntimeState(RUNTIME_NAMESPACE, List.of(Long.toString(polityId)));
   }

   private boolean isLeaderPresent(UUID leaderId) {
      return leaderId != null && this.plugin.getServer().getEntity(leaderId) instanceof Villager lv && !lv.isDead();
   }

   private boolean isLeaderVacant(long polityId, UUID leaderId, long now) {
      if (leaderId == null) {
         return true;
      } else if (this.isLeaderPresent(leaderId)) {
         this.leaderSeenAt.put(polityId, now);
         return false;
      } else {
         long seen = this.leaderSeenAt.computeIfAbsent(polityId, ignored -> now);
         return now - seen >= LEADER_ABSENT_GRACE_MS;
      }
   }

   public void wireExtras(ChunkTicketManager tickets, ChronicleService chronicle, ExpansionService expansion) {
      this.tickets = tickets;
      this.chronicle = chronicle;
      this.expansion = expansion;
   }

   public void setMigration(MigrationService migration) {
      this.migration = migration;
   }

   public void setConstruction(ConstructionService construction) {
      this.construction = construction;
   }

   public void setWarfare(WarfareService warfare) {
      this.warfare = warfare;
   }

   public void setSignBoard(SignBoardService signBoard) {
      this.signBoard = signBoard;
   }

   public void setStanding(StandingLedger standing) {
      this.standing = standing;
   }

   public void setChainOfCommand(ChainOfCommandService chainOfCommand) {
      this.chainOfCommand = chainOfCommand;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public PoliticsService.RulerDecree activeDecree(long polityId) {
      return this.activeDecrees.getOrDefault(polityId, PoliticsService.RulerDecree.STANDARD_RULE);
   }

   public PoliticsService.StrikeKind activeStrike(long polityId) {
      return !this.ruinedPolities.contains(polityId) && !this.isRioting(polityId)
         ? this.activeStrikes.getOrDefault(polityId, PoliticsService.StrikeKind.NONE)
         : PoliticsService.StrikeKind.NONE;
   }

   public boolean isOnStrike(long polityId) {
      return this.activeStrike(polityId) != PoliticsService.StrikeKind.NONE;
   }

   public PoliticsService.StrikeDemand activeStrikeDemand(long polityId) {
      return this.strikeDemands.getOrDefault(polityId, PoliticsService.StrikeDemand.FAIR_TREATMENT);
   }

   public boolean hasStrikeThreat(long polityId) {
      return !this.ruinedPolities.contains(polityId) && !this.isRioting(polityId) && !this.isOnStrike(polityId) && this.strikeWarningUntil.containsKey(polityId);
   }

   public boolean isStrikeThreat(long polityId) {
      if (!this.hasStrikeThreat(polityId)) {
         return false;
      }

      Long until = this.strikeWarningUntil.get(polityId);
      return until != null && until > System.currentTimeMillis();
   }

   public long strikeThreatSeconds(long polityId) {
      Long until = this.strikeWarningUntil.get(polityId);
      return until == null ? 0L : Math.max(0L, (until - System.currentTimeMillis() + 999L) / 1000L);
   }

   public long strikeElapsedSeconds(long polityId) {
      Long started = this.strikeStartedAt.get(polityId);
      return started == null ? 0L : Math.max(0L, (System.currentTimeMillis() - started) / 1000L);
   }

   public static PoliticsService.StrikeDemand pickStrikeDemand(int food, int taxRate, boolean atWar) {
      if (food < 12) {
         return PoliticsService.StrikeDemand.FEED_TOWN;
      } else if (atWar) {
         return PoliticsService.StrikeDemand.END_WAR;
      } else {
         return taxRate >= 15 ? PoliticsService.StrikeDemand.CUT_TAXES : PoliticsService.StrikeDemand.FAIR_TREATMENT;
      }
   }

   public static boolean isStrikeDemandMet(PoliticsService.StrikeDemand demand, int food, int taxRate, int approval, int unrest, boolean atWar) {
      if (demand == null) {
         return false;
      }

      return switch (demand) {
         case FEED_TOWN -> food >= 16;
         case END_WAR -> !atWar;
         case CUT_TAXES -> taxRate <= 9;
         case FAIR_TREATMENT -> approval >= 40 && unrest <= 45;
      };
   }

   public static PoliticsService.StrikeKind pickStrikeKind(boolean atWar, int approval, int food, int taxRate) {
      if (atWar || approval <= 20) {
         return PoliticsService.StrikeKind.GENERAL;
      } else {
         return food >= 12 && taxRate >= 15 ? PoliticsService.StrikeKind.FARMERS_HAULERS : PoliticsService.StrikeKind.BUILDERS_MINERS;
      }
   }

   public static boolean shouldEscalateStrike(PoliticsService.StrikeKind kind, long startedAt, long now, long escalateMs) {
      return kind != PoliticsService.StrikeKind.NONE && kind != PoliticsService.StrikeKind.GENERAL && startedAt > 0L && now - startedAt >= escalateMs;
   }

   public boolean isRoleOnStrike(long polityId, RoleType role) {
      PoliticsService.StrikeKind strike = this.activeStrike(polityId);
      if (strike != PoliticsService.StrikeKind.NONE && role != null) {
         return switch (strike) {
            case NONE -> false;
            case BUILDERS_MINERS -> role == RoleType.BUILDER || role == RoleType.MINER || role == RoleType.LUMBERJACK || role == RoleType.SMITH;
            case FARMERS_HAULERS -> role == RoleType.FARMER || role == RoleType.HAULER;
            case GENERAL -> role == RoleType.BUILDER
               || role == RoleType.FARMER
               || role == RoleType.LUMBERJACK
               || role == RoleType.MINER
               || role == RoleType.SMITH
               || role == RoleType.HAULER;
         };
      } else {
         return false;
      }
   }

   public double buildSpeedMultiplier(long polityId) {
      double mult = 1.0;
      Polity p = this.registry.byId(polityId).orElse(null);
      if (p != null) {
         mult *= this.settlements.get(p).government().buildSpeedMultiplier();
      }

      PoliticsService.RulerDecree decree = this.activeDecree(polityId);
      if (decree == PoliticsService.RulerDecree.PUBLIC_WORKS) {
         mult *= 1.25;
      } else if (decree == PoliticsService.RulerDecree.EMERGENCY_DRAFT) {
         mult *= 0.85;
      }

      if (this.construction != null && this.construction.hasBlueprint(polityId, "builders-hq")) {
         mult *= 1.2;
      }

      if (this.isStrikeThreat(polityId)) {
         mult *= 0.7;
      }

      if (this.isRoleOnStrike(polityId, RoleType.BUILDER)) {
         mult *= 0.25;
      }

      if (this.chainOfCommand != null) {
         mult *= this.chainOfCommand.commandEfficiency(polityId);
      }

      return Math.max(0.2, mult);
   }

   public double guardDamageMultiplier(long polityId) {
      double mult = 1.0;
      Polity p = this.registry.byId(polityId).orElse(null);
      if (p != null) {
         mult *= this.settlements.get(p).government().guardDamageMultiplier();
      }

      PoliticsService.RulerDecree decree = this.activeDecree(polityId);
      if (decree == PoliticsService.RulerDecree.EMERGENCY_DRAFT || decree == PoliticsService.RulerDecree.MARTIAL_LAW) {
         mult *= 1.18;
      }

      if (this.construction != null) {
         if (this.construction.hasBlueprint(polityId, "war-hq")) {
            mult *= 1.12;
         }

         if (this.construction.hasBlueprint(polityId, "leader-estate")) {
            mult *= 1.08;
         }
      }

      if (this.chainOfCommand != null) {
         mult *= this.chainOfCommand.commandEfficiency(polityId);
      }

      return Math.max(0.5, mult);
   }

   public double coupResistanceOf(long polityId) {
      Polity p = this.registry.byId(polityId).orElse(null);
      double res = p != null ? this.settlements.get(p).government().coupResistance() : 0.25;
      if (this.construction != null) {
         if (this.construction.hasBlueprint(polityId, "grand-library")) {
            res += 0.15;
         }

         if (this.construction.hasBlueprint(polityId, "cathedral")) {
            res += 0.06;
         }

         if (this.construction.hasBlueprint(polityId, "leader-estate")) {
            res += 0.16;
         } else if (this.construction.hasBlueprint(polityId, "leader-villa")) {
            res += 0.1;
         } else if (this.construction.hasBlueprint(polityId, "leader-house")) {
            res += 0.05;
         }
      }

      return Math.max(0.0, Math.min(0.9, res));
   }

   public int leaderPrestigeBonus(long polityId) {
      if (this.construction == null) {
         return 0;
      } else if (this.construction.hasBlueprint(polityId, "leader-estate")) {
         return 3;
      } else if (this.construction.hasBlueprint(polityId, "leader-villa")) {
         return 2;
      } else {
         return this.construction.hasBlueprint(polityId, "leader-house") ? 1 : 0;
      }
   }

   public int leaderHouseFireDamage(long polityId) {
      return this.leaderHouseFireHits.getOrDefault(polityId, 0);
   }

   public int riotArrestsCount(long polityId) {
      return this.riotArrestCounts.getOrDefault(polityId, 0);
   }

   public boolean needsPostRiotCleanup(long polityId) {
      Long until = this.postRiotCleanupUntil.get(polityId);
      if (until == null) {
         return false;
      } else if (System.currentTimeMillis() >= until) {
         this.postRiotCleanupUntil.remove(polityId);
         return false;
      } else {
         return true;
      }
   }

   public String protestStageLabel(long polityId) {
      if (!this.isProtesting(polityId)) {
         return "";
      } else {
         long started = this.protestStartedAt.getOrDefault(polityId, System.currentTimeMillis());
         long secs = (System.currentTimeMillis() - started) / 1000L;
         if (secs >= 55L) {
            return "Flashpoint";
         } else {
            return secs >= 25L ? "Escalating" : "Petition";
         }
      }
   }

   public void recordLeaderHouseFire(Polity polity, World world, Location fireLoc) {
      if (polity != null && fireLoc != null && this.isRioting(polity.id())) {
         BuildFootprint fp = this.leaderResidence(polity.id());
         if (fp != null && fp.containsXZ(fireLoc.getBlockX(), fireLoc.getBlockZ(), 3)) {
            int hits = this.leaderHouseFireHits.merge(polity.id(), 1, Integer::sum);
            long now = System.currentTimeMillis();
            if (hits == 4) {
               SettlementState cur = this.settlements.get(polity);

               try {
                  this.settlements.replace(cur.withStability(Math.max(0, cur.stability() - 6), Math.min(100, cur.unrest() + 6)));
               } catch (SQLException var11) {
                  this.plugin.getLogger().warning("Politics state write failed: " + var11.getMessage());
               }

               this.store.logEvent(polity.id(), "ESTATE_BURNING", this.leaderResidenceLabel(polity.id()) + " caught fire!");
               if (world != null && now - this.lastFireWarnAt.getOrDefault(polity.id(), 0L) >= 20000L) {
                  this.lastFireWarnAt.put(polity.id(), now);
                  this.broadcastPolity(
                     polity,
                     world,
                     28,
                     "ESTATE ON FIRE!",
                     "Rioters set " + this.leaderResidenceLabel(polity.id()) + " ablaze!",
                     NamedTextColor.RED,
                     "[PolityCraft] Rioters set " + polity.name() + "'s " + this.leaderResidenceLabel(polity.id()) + " ablaze!",
                     "ESTATE_FIRE",
                     20000L
                  );
               }
            } else if (hits == 10 && this.leaderResidenceCompromised.add(polity.id())) {
               SettlementState cur = this.settlements.get(polity);

               try {
                  this.settlements
                     .replace(
                        cur.withStability(Math.max(0, cur.stability() - 10), Math.min(100, cur.unrest() + 10)).withApproval(Math.max(0, cur.approval() - 10))
                     );
               } catch (SQLException var10) {
                  this.plugin.getLogger().warning("Politics state write failed: " + var10.getMessage());
               }

               this.pendingEmergencyElection.add(polity.id());
               this.store.logEvent(polity.id(), "ESTATE_BURNED", this.leaderResidenceLabel(polity.id()) + " heavily burned by mob");
            }

            this.persistPolityState(polity.id());
         }
      }
   }

   public void onRioterArrested(Polity polity, World world, String officerLabel) {
      if (polity != null && this.isRioting(polity.id())) {
         int count = this.riotArrestCounts.merge(polity.id(), 1, Integer::sum);
         Long curUntil = this.riotUntil.get(polity.id());
         long now = System.currentTimeMillis();
         SettlementState cur = this.settlements.get(polity);

         try {
            this.settlements.replace(cur.withStability(Math.min(100, cur.stability() + 2), Math.max(0, cur.unrest() - 3)));
         } catch (SQLException var11) {
            this.plugin.getLogger().warning("Politics state write failed: " + var11.getMessage());
         }

         this.store.logEvent(polity.id(), "RIOTER_JAILED", officerLabel + " jailed rioter #" + count);
         if (curUntil != null) {
            long nextUntil = curUntil - 6000L;
            if (nextUntil <= now) {
               this.saveFromRuin(polity, world, "Loyalist Army & Jail (" + count + " jailed)");
            } else {
               this.riotUntil.put(polity.id(), nextUntil);
            }
         }
      }
   }

   public boolean appeaseUnrest(Polity polity, World world, Player player) {
      if (polity != null && player != null) {
         boolean protesting = this.isProtesting(polity.id());
         boolean striking = this.isOnStrike(polity.id());
         if (!protesting && !striking) {
            return false;
         }

         long now = System.currentTimeMillis();
         this.protestStartedAt.remove(polity.id());
         this.lastProtestEndedAt.put(polity.id(), now);
         this.protestDemands.remove(polity.id());
         this.crackdownUntil.remove(polity.id());
         this.lowApprovalStreak.remove(polity.id());
         this.clearStrike(polity, "Appeased by " + player.getName());
         SettlementState cur = this.settlements.get(polity);

         try {
            this.settlements
               .replace(cur.withStability(Math.min(100, cur.stability() + 8), Math.max(0, cur.unrest() - 16)).withApproval(Math.min(100, cur.approval() + 14)));
         } catch (SQLException var10) {
            this.plugin.getLogger().warning("Politics state write failed: " + var10.getMessage());
         }

         if (this.standing != null) {
            this.standing.reduceCrime(polity, player.getUniqueId(), 3);
         }

         if (this.chainOfCommand != null) {
            this.chainOfCommand.onOrderRestored(polity.id());
         }

         this.store.logEvent(polity.id(), "UNREST_APPEASED", player.getName() + " settled grievances");
         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (this.signBoard != null) {
            this.signBoard.refreshPolity(polity);
         }

         if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
            Location plaza = this.protestRallySpot(polity, world);
            world.playSound(plaza, Sound.ENTITY_VILLAGER_YES, 1.2F, 1.05F);
            world.spawnParticle(Particle.HAPPY_VILLAGER, plaza.clone().add(0.0, 1.5, 0.0), 18, 2.5, 1.0, 2.5, 0.0);
         }

         this.persistPolityState(polity.id());
         return true;
      } else {
         return false;
      }
   }

   public BuildFootprint leaderResidence(long polityId) {
      return this.construction == null
         ? null
         : this.construction
            .findFootprint(polityId, "leader-estate")
            .or(() -> this.construction.findFootprint(polityId, "leader-villa"))
            .or(() -> this.construction.findFootprint(polityId, "leader-house"))
            .orElse(null);
   }

   public String leaderResidenceLabel(long polityId) {
      BuildFootprint fp = this.leaderResidence(polityId);
      return fp == null ? "None yet" : BlueprintPlanner.displayName(fp.blueprint());
   }

   public Location leaderHouseAnchor(Polity polity, World world) {
      if (world != null && polity != null) {
         BuildFootprint fp = this.leaderResidence(polity.id());
         return fp != null && world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)
            ? new Location(world, fp.centerX() + 0.5, fp.baseY() + 1, fp.centerZ() + 0.5)
            : null;
      } else {
         return null;
      }
   }

   public void clearStrike(Polity polity, String reason) {
      if (polity != null) {
         PoliticsService.StrikeKind old = this.activeStrikes.remove(polity.id());
         boolean hadWarning = this.strikeWarningUntil.remove(polity.id()) != null;
         this.strikeStreak.remove(polity.id());
         this.strikeStartedAt.remove(polity.id());
         this.strikeDemands.remove(polity.id());
         boolean struck = old != null && old != PoliticsService.StrikeKind.NONE;
         if (struck || hadWarning) {
            this.lastStrikeEndedAt.put(polity.id(), System.currentTimeMillis());
         }

         if (struck) {
            this.store.logEvent(polity.id(), "STRIKE_ENDED", old.label() + " ended: " + reason);
         } else if (hadWarning) {
            this.store.logEvent(polity.id(), "STRIKE_CANCELLED", "Strike threat withdrawn: " + reason);
         }

         if (struck || hadWarning) {
            if (this.chronicle != null) {
               this.chronicle.refreshPolity(polity);
            }

            if (this.signBoard != null) {
               this.signBoard.refreshPolity(polity);
            }

            this.persistPolityState(polity.id());
         }
      }
   }

   private void beginStrikeThreat(Polity polity, World world, SettlementState state, long warningMs, boolean atWar) {
      if (!this.isOnStrike(polity.id()) && !this.hasStrikeThreat(polity.id())) {
         PoliticsService.StrikeDemand demand = pickStrikeDemand(state.food(), state.taxRate(), atWar);
         long until = System.currentTimeMillis() + warningMs;
         this.strikeWarningUntil.put(polity.id(), until);
         this.strikeDemands.put(polity.id(), demand);
         long secs = Math.max(1L, warningMs / 1000L);
         this.store.logEvent(polity.id(), "STRIKE_THREAT", demand.label() + " (" + secs + "s to act)");
         this.broadcastPolity(
            polity,
            world,
            32,
            "STRIKE THREAT",
            demand.label() + " · " + secs + "s",
            NamedTextColor.GOLD,
            "[PolityCraft] Workers in " + polity.name() + " threaten to strike — demand: " + demand.label() + ". " + secs + "s to act.",
            "STRIKE_THREAT",
            45000L
         );
         if (this.signBoard != null) {
            this.signBoard.refreshPolity(polity);
         }

         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         this.persistPolityState(polity.id());
      }
   }

   private void beginStrike(Polity polity, World world, SettlementState state, PoliticsService.StrikeDemand demand, boolean atWar) {
      PoliticsService.StrikeKind kind = pickStrikeKind(atWar, state.approval(), state.food(), state.taxRate());
      this.strikeWarningUntil.remove(polity.id());
      this.strikeStartedAt.put(polity.id(), System.currentTimeMillis());
      this.strikeDemands.put(polity.id(), demand);
      this.activeStrikes.put(polity.id(), kind);
      this.store.logEvent(polity.id(), "STRIKE_STARTED", kind.label() + " [" + demand.label() + "] (App " + state.approval() + "%, Tax " + state.taxRate() + "%)");
      this.broadcastPolity(
         polity,
         world,
         32,
         "STRIKE!",
         kind.label(),
         NamedTextColor.RED,
         "[PolityCraft] Strike in " + polity.name() + ": " + kind.label() + " — demand: " + demand.label() + ".",
         "STRIKE_STARTED",
         45000L
      );
      if (this.signBoard != null) {
         this.signBoard.refreshPolity(polity);
      }

      if (this.chronicle != null) {
         this.chronicle.refreshPolity(polity);
      }

      this.persistPolityState(polity.id());
   }

   private void settleStrikeDemand(Polity polity, World world, SettlementState state, PoliticsService.StrikeDemand demand) {
      this.clearStrike(polity, "Demand met (" + demand.label() + ")");

      try {
         this.settlements
            .replace(state.withStability(state.stability(), Math.max(0, state.unrest() - 10)).withApproval(Math.min(100, state.approval() + 8)));
      } catch (SQLException var6) {
         this.plugin.getLogger().warning("Politics state write failed: " + var6.getMessage());
      }

      this.store.logEvent(polity.id(), "STRIKE_SETTLED", "Demand met: " + demand.label());
      this.broadcastPolity(
         polity,
         world,
         32,
         "STRIKE SETTLED",
         demand.label() + " met",
         NamedTextColor.GREEN,
         "[PolityCraft] Strike in " + polity.name() + " settled — " + demand.label() + " met.",
         "STRIKE_SETTLED",
         45000L
      );
      this.persistPolityState(polity.id());
   }

   public boolean adminStartStrike(Polity polity, World world) {
      if (!this.ruinedPolities.contains(polity.id()) && !this.isOnStrike(polity.id()) && !this.hasStrikeThreat(polity.id())) {
         SettlementState cur = this.settlements.get(polity);
         int lowApproval = Math.min(cur.approval(), 26);

         try {
            this.settlements.replace(cur.withApproval(lowApproval));
         } catch (SQLException var8) {
            this.plugin.getLogger().warning("Politics state write failed: " + var8.getMessage());
         }

         boolean atWar = this.warfare != null && this.warfare.isAtWarAny(polity.id());
         long warningMs = Math.max(5L, this.plugin.getConfig().getLong("politics.strike-warning-seconds", 45L)) * 1000L;
         this.beginStrikeThreat(polity, world, cur.withApproval(lowApproval), warningMs, atWar);
         return this.hasStrikeThreat(polity.id());
      } else {
         return false;
      }
   }

   public FactionState getFactions(long polityId) {
      return this.factions.computeIfAbsent(polityId, FactionState::initial);
   }

   public boolean isRuined(long polityId) {
      return this.ruinedPolities.contains(polityId);
   }

   public void markRuinedInMemory(long polityId) {
      this.ruinedPolities.add(polityId);
   }

   public boolean isRioting(long polityId) {
      if (this.ruinedPolities.contains(polityId)) {
         return false;
      }

      Long until = this.riotUntil.get(polityId);
      return until != null && System.currentTimeMillis() < until;
   }

   public boolean isProtesting(long polityId) {
      return !this.ruinedPolities.contains(polityId) && !this.isRioting(polityId) ? this.protestStartedAt.containsKey(polityId) : false;
   }

   public boolean isCrackdownActive(long polityId) {
      if (this.ruinedPolities.contains(polityId)) {
         return false;
      }

      Long until = this.crackdownUntil.get(polityId);
      return until != null && System.currentTimeMillis() < until;
   }

   public String protestDemandLabel(long polityId) {
      if (!this.isProtesting(polityId)) {
         return "";
      }

      PoliticsService.ProtestDemand demand = this.protestDemands.get(polityId);
      return demand == null ? PoliticsService.ProtestDemand.FAIR_RULE.label() : demand.label();
   }

   public boolean isCelebrating(long polityId) {
      if (this.ruinedPolities.contains(polityId) || this.isRioting(polityId)) {
         return false;
      }

      PoliticsService.CelebrationState cs = this.celebrations.get(polityId);
      if (cs == null) {
         return false;
      }

      if (System.currentTimeMillis() >= cs.until()) {
         this.celebrations.remove(polityId);
         return false;
      }

      if (celebrationCancelledByUnrest(this.isProtesting(polityId), this.isOnStrike(polityId))) {
         this.celebrations.remove(polityId);
         this.pendingCelebrationNotify.remove(polityId);
         return false;
      }

      return true;
   }

   public static boolean celebrationCancelledByUnrest(boolean protesting, boolean striking) {
      return protesting || striking;
   }

   public String celebrationReason(long polityId) {
      PoliticsService.CelebrationState cs = this.celebrations.get(polityId);
      return cs == null ? "" : cs.reason();
   }

   public boolean canCelebratePromotion(Polity polity, SettlementTier targetTier) {
      if (polity != null && targetTier != null) {
         if (!this.ruinedPolities.contains(polity.id()) && !this.isRioting(polity.id())) {
            long now = System.currentTimeMillis();
            long born = Math.max(polity.createdAt(), this.foundedAt.getOrDefault(polity.id(), 0L));
            if (now - born < 120000L) {
               return false;
            } else if (now - this.lastRiotAt.getOrDefault(polity.id(), 0L) < 600000L) {
               return false;
            } else {
               return now - this.lastAnarchyAt.getOrDefault(polity.id(), 0L) < 600000L ? false : targetTier.level() > SettlementTier.SETTLEMENT.level();
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public void notifyFounded(Polity polity, World world, Location bell) {
      if (polity != null && world != null && bell != null) {
         this.foundedAt.put(polity.id(), System.currentTimeMillis());
         this.broadcastPolity(
            polity,
            world,
            20,
            "NEW TOWN · " + polity.name(),
            "Founded",
            NamedTextColor.GOLD,
            "[PolityCraft] A new town, " + polity.name() + ", has been founded here.",
            "FOUNDED",
            60000L
         );
      }
   }

   public void triggerCelebration(Polity polity, World world, String reason) {
      long defaultSecs = Math.max(20L, this.plugin.getConfig().getLong("politics.celebration-seconds", 45L));
      this.triggerCelebration(polity, world, reason, defaultSecs);
   }

   public static boolean celebrationBlockedByUnrest(boolean protesting, boolean striking, boolean strikeThreat) {
      return protesting || striking || strikeThreat;
   }

   public static boolean celebrationBoostActive(boolean celebrating, boolean protesting, boolean onStrike) {
      return celebrating && !protesting && !onStrike;
   }

   public void triggerCelebration(Polity polity, World world, String reason, long seconds) {
      if (polity != null
         && !this.ruinedPolities.contains(polity.id())
         && !this.isRioting(polity.id())
         && !celebrationBlockedByUnrest(this.isProtesting(polity.id()), this.isOnStrike(polity.id()), this.hasStrikeThreat(polity.id()))) {
         long now = System.currentTimeMillis();
         if (now - this.lastAnarchyAt.getOrDefault(polity.id(), 0L) >= 600000L) {
            long duration = Math.max(15L, seconds) * 1000L;
            String label = reason == null ? "Civic Festival" : reason;
            this.celebrations.put(polity.id(), new PoliticsService.CelebrationState(now + duration, label));
            SettlementState cur = this.settlements.get(polity);

            try {
               this.settlements
                  .replace(cur.withStability(Math.min(100, cur.stability() + 2), Math.max(0, cur.unrest() - 3)).withApproval(Math.min(100, cur.approval() + 3)));
            } catch (SQLException var13) {
               this.plugin.getLogger().warning("Politics state write failed: " + var13.getMessage());
            }

            this.pendingCelebrationNotify.put(polity.id(), label);
            if (this.signBoard != null) {
               this.signBoard.refreshPolity(polity);
            }

            this.persistPolityState(polity.id());
         }
      }
   }

   public void announceCelebrationIfReady(Polity polity, World world, Location plaza, int gatheredCount, int eligibleCount) {
      String label = this.pendingCelebrationNotify.get(polity.id());
      if (label != null && world != null && plaza != null) {
         if (!this.isCelebrating(polity.id())) {
            this.pendingCelebrationNotify.remove(polity.id());
         } else {
            int needed = Math.min(3, Math.max(1, (eligibleCount + 1) / 2));
            if (gatheredCount >= needed) {
               if (this.pendingCelebrationNotify.remove(polity.id()) != null) {
                  if (world.isChunkLoaded(plaza.getBlockX() >> 4, plaza.getBlockZ() >> 4)) {
                     world.playSound(plaza, Sound.BLOCK_BELL_USE, 1.2F, 1.15F);
                     world.playSound(plaza, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.9F, 1.1F);
                     world.spawnParticle(Particle.HAPPY_VILLAGER, plaza.clone().add(0.0, 1.5, 0.0), 22, 3.0, 1.0, 3.0, 0.0);
                     world.spawnParticle(Particle.NOTE, plaza.clone().add(0.0, 2.0, 0.0), 14, 2.5, 0.8, 2.5, 0.2);
                     world.spawnParticle(Particle.FIREWORK, plaza.clone().add(0.0, 4.5, 0.0), 18, 1.8, 1.2, 1.8, 0.06);
                     this.broadcastPolity(
                        polity,
                        world,
                        20,
                        "FESTIVAL · " + polity.name(),
                        label,
                        NamedTextColor.AQUA,
                        "[PolityCraft] " + polity.name() + " is celebrating in the square (" + label + ").",
                        "FESTIVAL",
                        30000L
                     );
                  }
               }
            }
         }
      }
   }

   public void onBuildingCompleted(Polity polity, World world, String blueprint) {
      if (polity != null && blueprint != null && !this.ruinedPolities.contains(polity.id())) {
         String feastLabel = switch (blueprint) {
            case "chapel" -> "Chapel Consecration";
            case "cathedral" -> "Cathedral Dedication";
            case "guild-hall" -> "Guild Hall Chartered";
            case "builders-hq" -> "Builders HQ Opened";
            case "war-hq" -> "War HQ Commissioned";
            case "treasury-hall" -> "Treasury Dedicated";
            case "palace-keep" -> "Palace Coronation";
            case "senate-chamber" -> "Senate Opening";
            case "grand-plaza" -> "Grand Plaza Dedication";
            case "town-gate-keep" -> "Gate Keep Completed";
            case "tavern-inn" -> "Tavern Opening Night";
            case "leader-house" -> "Leader's House Warming";
            case "leader-villa" -> "Leader's Villa Dedication";
            case "leader-estate" -> "Grand Estate Gala";
            case "library", "grand-library", "archive-hall" -> "Library Dedication";
            default -> null;
         };
         if (feastLabel != null) {
            SettlementState cur = this.settlements.get(polity);

            try {
               this.settlements
                  .replace(cur.withStability(Math.min(100, cur.stability() + 3), Math.max(0, cur.unrest() - 4)).withApproval(Math.min(100, cur.approval() + 4)));
            } catch (SQLException var10) {
               this.plugin.getLogger().warning("Politics state write failed: " + var10.getMessage());
            }

            if (this.chainOfCommand != null) {
               this.chainOfCommand.onLandmarkBuilt(polity, blueprint);
            }
            long secs = switch (blueprint) {
               case "palace-keep", "cathedral", "grand-library", "leader-estate", "senate-chamber", "grand-plaza", "chapel", "guild-hall" -> 42L;
               default -> 24L;
            };
            this.triggerCelebration(polity, world, feastLabel, secs);
         }
      }
   }

   public boolean onDemandSatisfied(Polity polity, World world, Player helper, String demandCode) {
      if (polity != null && this.isProtesting(polity.id())) {
         PoliticsService.ProtestDemand active = this.protestDemands.getOrDefault(polity.id(), PoliticsService.ProtestDemand.FAIR_RULE);
         boolean matches = active.name().equalsIgnoreCase(demandCode) || "FAIR_RULE".equals(demandCode) && active == PoliticsService.ProtestDemand.FAIR_RULE;
         if (!matches) {
            return false;
         }

         long now = System.currentTimeMillis();
         this.protestStartedAt.remove(polity.id());
         this.lastProtestEndedAt.put(polity.id(), now);
         this.protestDemands.remove(polity.id());
         this.crackdownUntil.remove(polity.id());
         this.lowApprovalStreak.remove(polity.id());
         this.clearStrike(polity, "Demand met (" + active.label() + ")");
         SettlementState cur = this.settlements.get(polity);

         try {
            this.settlements
               .replace(cur.withStability(Math.min(100, cur.stability() + 6), Math.max(0, cur.unrest() - 14)).withApproval(Math.min(100, cur.approval() + 14)));
         } catch (SQLException var11) {
            this.plugin.getLogger().warning("Politics state write failed: " + var11.getMessage());
         }

         if (helper != null && this.standing != null) {
            this.standing.reduceCrime(polity, helper.getUniqueId(), 2);
            helper.sendActionBar(
               Component.text("Demand met in " + polity.name() + ": " + active.label(), NamedTextColor.GREEN)
            );
         }

         this.store.logEvent(polity.id(), "PROTEST_RESOLVED", active.label() + (helper != null ? " (by " + helper.getName() + ")" : ""));
         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (this.signBoard != null) {
            this.signBoard.refreshPolity(polity);
         }

         if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
            Location plaza = this.protestRallySpot(polity, world);
            world.playSound(plaza, Sound.ENTITY_VILLAGER_YES, 1.2F, 1.1F);
            world.spawnParticle(Particle.HAPPY_VILLAGER, plaza.clone().add(0.0, 1.6, 0.0), 16, 2.2, 0.9, 2.2, 0.0);
         }

         this.persistPolityState(polity.id());
         return true;
      } else {
         return false;
      }
   }

   public void onLeaderDiedNaturally(Polity polity, World world) {
      if (polity != null && !this.ruinedPolities.contains(polity.id()) && !this.isRioting(polity.id())) {
         if (this.pendingSuccessionElection.add(polity.id())) {
            String fallenName = this.leadership.get(polity).leaderName();
            if (this.chainOfCommand != null) {
               this.chainOfCommand.triggerLeaderDisarray(polity, world, fallenName);
            }

            this.store.logEvent(polity.id(), "LEADER_DIED", "Emergency succession called");
            this.persistPolityState(polity.id());
            if (this.chronicle != null) {
               this.chronicle.refreshPolity(polity);
            }
         }
      }
   }

   public long remainingRiotSeconds(long polityId) {
      Long until = this.riotUntil.get(polityId);
      return until == null ? 0L : Math.max(0L, (until - System.currentTimeMillis()) / 1000L);
   }

   public Location protestRallySpot(Polity polity, World world) {
      if (this.construction != null) {
         BuildFootprint spot = this.construction
            .findFootprint(polity.id(), "town-square")
            .or(() -> this.construction.findFootprint(polity.id(), "grand-plaza"))
            .or(() -> this.construction.findFootprint(polity.id(), "notice-kiosk"))
            .or(() -> this.construction.findFootprint(polity.id(), "well-fountain"))
            .orElse(null);
         if (spot != null && world.isChunkLoaded(spot.centerX() >> 4, spot.centerZ() >> 4)) {
            return new Location(world, spot.centerX() + 0.5, spot.baseY() + 1, spot.centerZ() + 0.5);
         }
      }

      int cx = (polity.centerChunkX() << 4) + 8;
      int cz = (polity.centerChunkZ() << 4) + 8;
      return new Location(world, cx + 0.5, ConstructionService.naturalGroundY(world, cx, cz), cz + 0.5);
   }

   public void startRiot(Polity polity, World world, long durationMillis, String cause) {
      if (!this.ruinedPolities.contains(polity.id())) {
         if (this.protestStartedAt.remove(polity.id()) != null) {
            this.lastProtestEndedAt.put(polity.id(), System.currentTimeMillis());
         }

         this.crackdownUntil.remove(polity.id());
         this.lowApprovalStreak.remove(polity.id());
         this.activeStrikes.remove(polity.id());
         this.strikeStreak.remove(polity.id());
         this.strikeStartedAt.remove(polity.id());
         this.strikeWarningUntil.remove(polity.id());
         this.strikeDemands.remove(polity.id());
         this.lastStrikeEndedAt.put(polity.id(), System.currentTimeMillis());
         long secs = Math.max(20L, durationMillis / 1000L);
         long now = System.currentTimeMillis();
         long until = now + secs * 1000L;
         this.riotUntil.put(polity.id(), until);
         this.lastRiotAt.put(polity.id(), now);
         this.leaderHouseFireHits.remove(polity.id());
         this.riotArrestCounts.remove(polity.id());
         this.leaderResidenceCompromised.remove(polity.id());
         this.pendingEmergencyElection.add(polity.id());
         this.store.logEvent(polity.id(), "RIOT_STARTED", cause + " (" + secs + "s)");
         if (this.migration != null && world != null) {
            this.migration.dispatchRefugees(polity, world, 1, "Riot in " + polity.name());
         }

         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
            int x = (polity.centerChunkX() << 4) + 8;
            int z = (polity.centerChunkZ() << 4) + 8;
            int y = ConstructionService.naturalGroundY(world, x, z);
            Location center = new Location(world, x + 0.5, y + 1, z + 0.5);
            world.playSound(center, Sound.BLOCK_BELL_USE, 2.0F, 0.55F);
            world.playSound(center, Sound.ITEM_GOAT_HORN_SOUND_0, 1.6F, 0.65F);
            world.spawnParticle(Particle.LARGE_SMOKE, center, 36, 4.0, 2.0, 4.0, 0.05);
            this.broadcastPolity(
               polity,
               world,
               24,
               "RIOT · " + polity.name(),
               "Unrest " + this.settlements.get(polity).unrest() + "%; anarchy at threshold",
               NamedTextColor.DARK_RED,
               "[PolityCraft] RIOT in " + polity.name() + " (" + secs + "s) — extinguish fires or supply food/wood to save it.",
               "RIOT",
               30000L
            );
         }

         this.persistPolityState(polity.id());
      }
   }

   public void adminStartProtest(Polity polity, World world) {
      if (!this.ruinedPolities.contains(polity.id())) {
         SettlementState cur = this.settlements.get(polity);
         int lowApproval = Math.min(cur.approval(), 26);

         try {
            this.settlements.replace(cur.withApproval(lowApproval));
         } catch (SQLException var8) {
            this.plugin.getLogger().warning("Politics state write failed: " + var8.getMessage());
         }

         FactionState fs = this.getFactions(polity.id());
         boolean atWar = this.warfare != null && this.warfare.isAtWarAny(polity.id());
         PoliticsService.ProtestDemand demand = pickProtestDemand(cur.food(), cur.taxRate(), atWar, fs.tradeOpen(), 0);
         this.beginProtest(polity, world, "Civic grievance", demand);
      }
   }

   private void beginProtest(Polity polity, World world, String cause, PoliticsService.ProtestDemand demand) {
      if (this.protestStartedAt.putIfAbsent(polity.id(), System.currentTimeMillis()) == null) {
         this.protestDemands.put(polity.id(), demand);
         Location plaza = world != null ? this.protestRallySpot(polity, world) : null;
         String coords = plaza != null ? "[" + plaza.getBlockX() + ", " + plaza.getBlockY() + ", " + plaza.getBlockZ() + "]" : "[Town Center]";
         this.store.logEvent(polity.id(), "PROTEST_STARTED", cause + " [" + demand.label() + "] at " + coords);
         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (this.signBoard != null) {
            this.signBoard.refreshPolity(polity);
         }

         this.pendingProtestNotify.put(polity.id(), cause + " — Demand: " + demand.label());
         this.persistPolityState(polity.id());
      }
   }

   public void announceProtestIfReady(Polity polity, World world, Location plaza, int gatheredCount, int eligibleCount) {
      String note = this.pendingProtestNotify.get(polity.id());
      if (note != null && world != null && plaza != null) {
         if (!this.isProtesting(polity.id())) {
            this.pendingProtestNotify.remove(polity.id());
         } else {
            int needed = Math.min(3, Math.max(1, (eligibleCount + 1) / 2));
            if (gatheredCount >= needed) {
               if (this.pendingProtestNotify.remove(polity.id()) != null) {
                  if (world.isChunkLoaded(plaza.getBlockX() >> 4, plaza.getBlockZ() >> 4)) {
                     String coords = "[" + plaza.getBlockX() + ", " + plaza.getBlockY() + ", " + plaza.getBlockZ() + "]";
                     PoliticsService.ProtestDemand demand = this.protestDemands.getOrDefault(polity.id(), PoliticsService.ProtestDemand.FAIR_RULE);
                     world.playSound(plaza, Sound.BLOCK_BELL_USE, 1.1F, 0.9F);
                     world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, plaza.clone().add(0.0, 2.0, 0.0), 18, 0.5, 2.5, 0.5, 0.03);
                     world.spawnParticle(Particle.ANGRY_VILLAGER, plaza.clone().add(0.0, 2.2, 0.0), 12, 1.5, 0.6, 1.5, 0.0);
                     this.broadcastPolity(
                        polity,
                        world,
                        24,
                        "PROTEST · " + polity.name(),
                        "Square " + coords + " · " + demand.label(),
                        NamedTextColor.GOLD,
                        "[PolityCraft] Citizens in " + polity.name() + " are protesting at Town Square " + coords + " (" + note + ").",
                        "PROTEST",
                        60000L
                     );
                  }
               }
            }
         }
      }
   }

   public void onRegicide(Polity polity, World world) {
      if (!this.ruinedPolities.contains(polity.id())) {
         SettlementState current = this.settlements.get(polity);
         int newStability = Math.max(0, current.stability() - 32);
         int newUnrest = Math.min(100, current.unrest() + 38);
         long now = System.currentTimeMillis();
         SettlementState updated = current.withPolitics(
               newStability,
               newUnrest,
               current.government(),
               current.rulingFaction(),
               current.taxRate(),
               now,
               current.lastElectionAt(),
               current.nextElectionAt()
            )
            .withApproval(Math.max(8, current.approval() - 22));

         try {
            this.settlements.replace(updated);
            this.store.logEvent(polity.id(), "REGICIDE_RIOT", "Leader slain; stab=" + newStability + " unrest=" + newUnrest);
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not save regicide unrest for " + polity.name() + ": " + exception.getMessage());
         }

         int riotMinPop = Math.max(6, this.plugin.getConfig().getInt("politics.riot-min-population", 8));
         int residentCount = 0;
         if (world != null) {
            for (Villager v : world.getEntitiesByClass(Villager.class)) {
               if (!v.isDead() && this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == polity.id()) {
                  residentCount++;
               }
            }
         }

         if (polity.tier().level() >= 2 && residentCount >= riotMinPop) {
            long riotSecs = Math.max(30L, this.plugin.getConfig().getLong("politics.riot-duration-seconds", 100L));
            this.startRiot(polity, world, riotSecs * 1000L, "Regicide");
         } else {
            this.pendingEmergencyElection.add(polity.id());
            this.persistPolityState(polity.id());
         }
      }
   }

   public boolean recordRescueAction(Polity polity, World world, Player rescuer, String reason) {
      if (!this.ruinedPolities.contains(polity.id()) && this.isRioting(polity.id())) {
         SettlementState current = this.settlements.get(polity);
         int newStability = Math.min(100, current.stability() + 6);
         int newUnrest = Math.max(0, current.unrest() - 9);

         try {
            this.settlements.replace(current.withStability(newStability, newUnrest).withApproval(Math.min(100, current.approval() + 5)));
         } catch (SQLException ignored) {
            return false;
         }

         if (rescuer != null) {
            rescuer.sendActionBar(
               Component.text(polity.name() + " calmed: " + reason + " (S:" + newStability + "% U:" + newUnrest + "%)", NamedTextColor.GREEN)
            );
         }

         if (newStability >= 30 && newUnrest <= 65) {
            this.saveFromRuin(polity, world, rescuer != null ? rescuer.getName() : "Citizens");
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public void saveFromRuin(Polity polity, World world, String savior) {
      boolean restoredFromAnarchy = this.ruinedPolities.remove(polity.id());
      if (restoredFromAnarchy) {
         try {
            this.store.setPolityRuined(polity.id(), false);
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not clear anarchy state for " + polity.name() + ": " + exception.getMessage());
         }
      }

      this.riotUntil.remove(polity.id());
      if (this.protestStartedAt.remove(polity.id()) != null) {
         this.lastProtestEndedAt.put(polity.id(), System.currentTimeMillis());
      }

      this.protestDemands.remove(polity.id());
      this.crackdownUntil.remove(polity.id());
      this.lowApprovalStreak.remove(polity.id());
      int jailedCount = this.riotArrestCounts.getOrDefault(polity.id(), 0);
      int fireHits = this.leaderHouseFireHits.getOrDefault(polity.id(), 0);
      boolean burnedOut = this.leaderResidenceCompromised.remove(polity.id());
      UUID curLeaderId = this.leadership.get(polity).leaderId();
      boolean missingLeader = this.isLeaderVacant(polity.id(), curLeaderId, System.currentTimeMillis());
      if (burnedOut || missingLeader) {
         this.pendingEmergencyElection.add(polity.id());
      }

      this.postRiotCleanupUntil.put(polity.id(), System.currentTimeMillis() + 75000L);
      this.leaderHouseFireHits.remove(polity.id());
      this.riotArrestCounts.remove(polity.id());
      if (this.chainOfCommand != null) {
         this.chainOfCommand.onOrderRestored(polity.id());
      }

      SettlementState current = this.settlements.get(polity);

      try {
         int nextStab = burnedOut ? Math.max(30, current.stability() - 4) : Math.max(45, current.stability());
         int nextApproval = burnedOut ? Math.max(35, current.approval()) : Math.max(58, current.approval());
         this.settlements.replace(current.withStability(nextStab, Math.min(30, current.unrest())).withApproval(nextApproval));
      } catch (SQLException var14) {
         this.plugin.getLogger().warning("Politics state write failed: " + var14.getMessage());
      }

      String suffix = (jailedCount > 0 ? " (" + jailedCount + " rioters jailed)" : "") + (fireHits > 0 ? " · Fire brigade deployed" : "");
      this.store.logEvent(polity.id(), "SAVED_FROM_RUIN", "Saved by " + savior + suffix);
      if (restoredFromAnarchy) {
         this.store.logEvent(polity.id(), "RESTORED_FROM_ANARCHY", "Returned to order by " + savior);
      }

      if (this.expansion != null && world != null) {
         this.expansion.scheduleMemorial(polity, world);
      }

      if (this.chronicle != null) {
         this.chronicle.refreshPolity(polity);
      }

      if (world != null) {
         int x = (polity.centerChunkX() << 4) + 8;
         int z = (polity.centerChunkZ() << 4) + 8;
         Location center = new Location(world, x + 0.5, ConstructionService.naturalGroundY(world, x, z), z + 0.5);
         this.broadcastPolity(
            polity,
            world,
            24,
            polity.name() + " Saved",
            "Order restored by " + savior,
            NamedTextColor.GREEN,
            "[PolityCraft] " + polity.name() + " was saved from anarchy by " + savior + ".",
            "SAVED",
            30000L
         );
         world.playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
      }

      this.persistPolityState(polity.id());
   }

   public void fallToAnarchy(Polity polity, World world, String reason) {
      if (this.ruinedPolities.add(polity.id())) {
         this.lastAnarchyAt.put(polity.id(), System.currentTimeMillis());
         this.clearPolityRuntimeState(polity.id());
         this.persistPolityState(polity.id());

         try {
            this.store.setPolityRuined(polity.id(), true);
            this.leadership.change(polity, UUID.randomUUID(), "Anarchy", Faction.CIVIC_COUNCIL, System.currentTimeMillis(), 0L);
            this.settlements.replace(this.settlements.get(polity).withStability(0, 100).withApproval(0));
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not persist anarchy state for " + polity.name() + ": " + exception.getMessage());
         }

         if (this.tickets != null) {
            this.tickets.releasePolity(polity.id());
         }

         this.store.logEvent(polity.id(), "FELL_TO_ANARCHY", reason);
         if (this.migration != null && world != null) {
            this.migration.dispatchRefugees(polity, world, 2, "Fall of " + polity.name());
         }

         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (world != null) {
            int x = (polity.centerChunkX() << 4) + 8;
            int z = (polity.centerChunkZ() << 4) + 8;
            Location center = new Location(world, x + 0.5, ConstructionService.naturalGroundY(world, x, z), z + 0.5);
            this.broadcastPolity(
               polity,
               world,
               28,
               polity.name() + " Has Fallen",
               "Collapsed into anarchy",
               NamedTextColor.DARK_RED,
               "[PolityCraft] " + polity.name() + " has collapsed into anarchy (" + reason + "). Its chronicle remains at the archive.",
               "ANARCHY",
               30000L
            );
            world.playSound(center, Sound.ENTITY_WITHER_SPAWN, 0.8F, 0.7F);
            world.spawnParticle(Particle.LARGE_SMOKE, center.clone().add(0.0, 2.0, 0.0), 48, 5.0, 2.5, 5.0, 0.04);
         }
      }
   }

   public void adminStartRiot(Polity polity, World world) {
      SettlementState cur = this.settlements.get(polity);

      try {
         this.settlements.replace(cur.withStability(Math.min(cur.stability(), 20), Math.max(cur.unrest(), 75)).withApproval(Math.min(cur.approval(), 20)));
      } catch (SQLException var6) {
         this.plugin.getLogger().warning("Politics state write failed: " + var6.getMessage());
      }

      long riotSecs = Math.max(30L, this.plugin.getConfig().getLong("politics.riot-duration-seconds", 100L));
      this.startRiot(polity, world, riotSecs * 1000L, "Unrest outbreak");
   }

   public static boolean canProtest(int population, int minPopulation, int approval, int approvalThreshold, int unrest) {
      return population >= minPopulation && (approval <= approvalThreshold || unrest >= 78);
   }

   public static boolean canRiot(int population, int minPopulation, int tierLevel, int approval, int unrest, int stability) {
      return population >= minPopulation && approval <= 20 && unrest >= 68 && stability <= 32;
   }

   public static boolean shouldCollapseToAnarchy(
      boolean enabled,
      int population,
      int minPopulation,
      int tierLevel,
      int stability,
      int anarchyStabilityThreshold,
      int unrest,
      int approval,
      boolean leaderAlive
   ) {
      return enabled && population >= minPopulation && !leaderAlive && stability <= anarchyStabilityThreshold && unrest >= 75 && approval <= 25;
   }

   public static int calculateApprovalDelta(
      int food,
      int stability,
      int unrest,
      int crimePressure,
      long treasury,
      int taxRate,
      boolean atWar,
      boolean reformer,
      boolean voxPopuli,
      boolean paranoid,
      boolean kind
   ) {
      int delta = 0;
      if (food >= 16 && stability >= 55 && unrest <= 30) {
         delta += 2;
      } else if (food >= 8 && stability >= 40 && unrest <= 45) {
         delta++;
      }

      if (food < 4) {
         delta -= 2;
      }

      if (treasury == 0L && (taxRate >= 15 || atWar)) {
         delta--;
      }

      if (taxRate >= 18) {
         delta -= 2;
      }

      if (crimePressure > 0) {
         delta -= Math.min(3, crimePressure);
      }

      if (unrest >= 65) {
         delta -= 2;
      }

      if (atWar && unrest >= 45) {
         delta--;
      }

      if (voxPopuli) {
         delta += 2;
      }

      if (kind) {
         delta += 2;
      }

      if (reformer && stability < 55) {
         delta += 2;
      }

      if (paranoid && stability < 45) {
         delta--;
      }

      return delta;
   }

   public static PoliticsService.ProtestDemand pickProtestDemand(int food, int taxRate, boolean atWar, boolean tradeOpen, int recentCrime) {
      if (food < 12) {
         return PoliticsService.ProtestDemand.FEED_TOWN;
      } else if (atWar) {
         return PoliticsService.ProtestDemand.END_WAR;
      } else if (taxRate >= 15) {
         return PoliticsService.ProtestDemand.CUT_TAXES;
      } else if (!tradeOpen) {
         return PoliticsService.ProtestDemand.OPEN_TRADE;
      } else {
         return PoliticsService.ProtestDemand.FAIR_RULE;
      }
   }

   public static FactionState driftFactions(FactionState current, int food, int unrest, int stability, int tradeVolume, boolean atWar, int crimePressure) {
      int civic = current.civicCouncil();
      int merchant = current.merchantCompact();
      int wardens = current.ironWardens();
      if (stability >= 65 && food >= 24) {
         civic += 2;
      }

      if (unrest >= 35 || crimePressure > 0 || atWar) {
         wardens += 3;
      }

      if (tradeVolume > 0 && !atWar) {
         merchant += 2;
      }

      if (food < 10) {
         civic -= 2;
         wardens += 2;
      }

      return current.normalized(civic, merchant, wardens);
   }

   public static PoliticsService.VoteResult tallyVotes(
      FactionState state, int producers, int builders, int couriers, int combat, int magistrates, int food, int unrest, boolean atWar
   ) {
      int civicVotes = state.civicCouncil() + builders * 4 + magistrates * 6 + producers * 2 + (food >= 20 ? 10 : 0);
      int merchantVotes = state.merchantCompact() + couriers * 8 + producers * 2 + (!atWar ? 10 : -8);
      int wardenVotes = state.ironWardens() + combat * 8 + (atWar ? 16 : 0) + (unrest >= 40 ? 12 : 0);
      Faction winner = Faction.CIVIC_COUNCIL;
      int best = civicVotes;
      if (merchantVotes > best) {
         winner = Faction.MERCHANT_COMPACT;
         best = merchantVotes;
      }

      if (wardenVotes > best) {
         winner = Faction.IRON_WARDENS;
      }

      return new PoliticsService.VoteResult(winner, Math.max(0, civicVotes), Math.max(0, merchantVotes), Math.max(0, wardenVotes));
   }

   public void tick(Polity polity, World world, List<Villager> residents, Map<RoleType, Integer> roleCounts, int tradeVolume, boolean atWar, int recentCrime) {
      if (!this.ruinedPolities.contains(polity.id())) {
         long now = System.currentTimeMillis();
         boolean nightNow = NightRules.isNight(world.getTime());
         boolean asleepNow = false;

         for (Villager resident : residents) {
            if (resident.isSleeping()) {
               asleepNow = true;
               break;
            }
         }

         boolean quietHours = nightNow || asleepNow;
         if (now - this.lastNotifyPruneAt >= 60000L) {
            this.lastNotifyPruneAt = now;
            this.lastPlayerNotifyAt.entrySet().removeIf(entry -> now - entry.getValue() > 600000L);
         }
         SettlementState preState = this.settlements.get(polity);
         Leadership lead = this.leadership.get(polity);
         boolean celebrating = celebrationBoostActive(this.isCelebrating(polity.id()), this.isProtesting(polity.id()), this.isOnStrike(polity.id()));
         boolean hasChapel = this.construction != null && this.construction.countCompleted(polity.id(), "chapel") > 0;
         boolean hasLibrary = this.construction != null
            && (this.construction.countCompleted(polity.id(), "library") > 0 || this.construction.countCompleted(polity.id(), "archive-hall") > 0);
         int approvalDelta = calculateApprovalDelta(
               preState.food(),
               preState.stability(),
               preState.unrest(),
               recentCrime,
               polity.treasury(),
               preState.taxRate(),
               atWar,
               lead.hasTrait(RulerTrait.REFORMER),
               lead.hasTrait(RulerTrait.VOX_POPULI),
               lead.hasTrait(RulerTrait.PARANOID),
               lead.hasTrait(RulerTrait.KIND)
            )
            + preState.government().approvalBonus()
            + (celebrating ? 2 : 0)
            + (hasChapel && preState.approval() < 90 ? 1 : 0);
         int nextApproval = Math.max(0, Math.min(100, preState.approval() + approvalDelta));
         int stabBonus = (preState.government().stabilityBonus() > 0 && preState.stability() < 85 ? 1 : 0)
            + (hasLibrary && preState.stability() < 90 ? 1 : 0)
            + (celebrating && preState.stability() < 95 ? 1 : 0);
         int nextStability = Math.max(0, Math.min(100, preState.stability() + stabBonus));
         int nextUnrest = celebrating ? Math.max(0, preState.unrest() - 2) : preState.unrest();
         if (nextApproval != preState.approval() || nextStability != preState.stability() || nextUnrest != preState.unrest()) {
            try {
               this.settlements.replace(preState.withApproval(nextApproval).withStability(nextStability, nextUnrest));
            } catch (SQLException var48) {
               this.plugin.getLogger().warning("Politics state write failed: " + var48.getMessage());
            }
         }

         if (celebrating) {
            this.lowApprovalStreak.remove(polity.id());
         } else if (!this.isProtesting(polity.id())
            && !this.isRioting(polity.id())
            && !atWar
            && preState.food() >= 45
            && nextApproval >= 82
            && nextStability >= 80
            && nextUnrest <= 12
            && residents.size() >= 6
            && now - this.lastHarvestFestivalAt.getOrDefault(polity.id(), 0L) >= 900000L
            && Math.random() < 0.25) {
            this.lastHarvestFestivalAt.put(polity.id(), now);
            this.triggerCelebration(polity, world, "Harvest & Prosperity Feast", 40L);
         }

         FactionState beforeDrift = this.getFactions(polity.id());
         FactionState drifted = driftFactions(
            beforeDrift,
            this.settlements.get(polity).food(),
            this.settlements.get(polity).unrest(),
            this.settlements.get(polity).stability(),
            tradeVolume,
            atWar,
            recentCrime
         );
         drifted = drifted.withDecrees(
            FactionState.taxLevelFor(this.settlements.get(polity).taxRate()), drifted.tradeOpen(), drifted.warPosture(), drifted.buildFocus()
         );

         try {
            this.store.saveFactionState(drifted);
            this.factions.put(polity.id(), drifted);
            if (beforeDrift.dominant() != drifted.dominant()) {
               this.store.logEvent(polity.id(), "BLOC_SHIFT", beforeDrift.dominant().name() + " -> " + drifted.dominant().name());
            }
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Faction save failed for " + polity.name() + ": " + exception.getMessage());
         }

         SettlementState state = this.settlements.get(polity);
         long termMillis = Math.max(300L, this.plugin.getConfig().getLong("politics.term-seconds", 7200L)) * 1000L;
         int coupThreshold = this.plugin.getConfig().getInt("politics.coup-stability-threshold", 14);
         long coupCooldown = Math.max(300L, this.plugin.getConfig().getLong("politics.coup-cooldown-seconds", 2400L)) * 1000L;
         int anarchyThreshold = this.plugin.getConfig().getInt("politics.anarchy-stability-threshold", 5);
         int anarchyMinPop = Math.max(6, this.plugin.getConfig().getInt("politics.anarchy-min-population", 10));
         PoliticsService.RulerDecree desiredDecree = this.selectDecree(state, polity, drifted, atWar);
         PoliticsService.RulerDecree prevDecree = this.activeDecrees.getOrDefault(polity.id(), PoliticsService.RulerDecree.STANDARD_RULE);
         if (desiredDecree != prevDecree) {
            this.activeDecrees.put(polity.id(), desiredDecree);
            this.store.logEvent(polity.id(), "DECREE_ISSUED", state.government().displayName() + " issued " + desiredDecree.label());
            if (this.signBoard != null) {
               this.signBoard.refreshPolity(polity);
            }
         }

         int strikeStreakReq = Math.max(1, this.plugin.getConfig().getInt("politics.strike-streak-required", 2));
         long strikeWarningMs = Math.max(5L, this.plugin.getConfig().getLong("politics.strike-warning-seconds", 45L)) * 1000L;
         long strikeEscalateMs = Math.max(15L, this.plugin.getConfig().getLong("politics.strike-escalation-seconds", 180L)) * 1000L;
         long strikeCooldownMs = Math.max(30L, this.plugin.getConfig().getLong("politics.strike-cooldown-seconds", 300L)) * 1000L;
         int strikeThresh = state.government().strikeThreshold();
         if (!this.isRioting(polity.id()) && residents.size() >= 4) {
            boolean strikePressure = state.approval() <= strikeThresh || state.unrest() >= 62;
            if (this.isOnStrike(polity.id())) {
               PoliticsService.StrikeDemand demand = this.activeStrikeDemand(polity.id());
               if (isStrikeDemandMet(demand, state.food(), state.taxRate(), state.approval(), state.unrest(), atWar)) {
                  this.settleStrikeDemand(polity, world, state, demand);
               } else if (shouldEscalateStrike(this.activeStrike(polity.id()), this.strikeStartedAt.getOrDefault(polity.id(), now), now, strikeEscalateMs)) {
                  this.activeStrikes.put(polity.id(), PoliticsService.StrikeKind.GENERAL);
                  this.store.logEvent(polity.id(), "STRIKE_ESCALATED", "General Strike (" + demand.label() + " unresolved)");
                  this.broadcastPolity(
                     polity,
                     world,
                     32,
                     "GENERAL STRIKE",
                     demand.label() + " unresolved",
                     NamedTextColor.DARK_RED,
                     "[PolityCraft] Strike in " + polity.name() + " escalated to a General Strike — demand: " + demand.label() + ".",
                     "STRIKE_ESCALATED",
                     45000L
                  );
                  if (this.signBoard != null) {
                     this.signBoard.refreshPolity(polity);
                  }

                  if (this.chronicle != null) {
                     this.chronicle.refreshPolity(polity);
                  }
               } else if (!strikePressure && state.approval() >= strikeThresh + 8 && state.unrest() <= 52) {
                  this.clearStrike(polity, "Conditions improved");
               }
            } else if (this.hasStrikeThreat(polity.id())) {
               PoliticsService.StrikeDemand demand = this.activeStrikeDemand(polity.id());
               if (isStrikeDemandMet(demand, state.food(), state.taxRate(), state.approval(), state.unrest(), atWar)) {
                  this.clearStrike(polity, "Demand met (" + demand.label() + ")");
               } else if (!quietHours && now >= this.strikeWarningUntil.getOrDefault(polity.id(), Long.MAX_VALUE)) {
                  this.beginStrike(polity, world, state, demand, atWar);
               }
            } else if (strikePressure) {
               int sCount = this.strikeStreak.merge(polity.id(), 1, Integer::sum);
               if (sCount >= strikeStreakReq
                  && !quietHours
                  && !this.isOnStrike(polity.id())
                  && now - this.lastStrikeEndedAt.getOrDefault(polity.id(), 0L) >= strikeCooldownMs) {
                  if (state.government() == Government.MERCHANT_GUILD && this.economy != null && polity.treasury() >= 22L) {
                     this.economy.addTreasury(polity, -10L);
                     this.strikeStreak.remove(polity.id());

                     try {
                        this.settlements
                           .replace(state.withApproval(Math.min(100, state.approval() + 10)).withStability(state.stability(), Math.max(0, state.unrest() - 10)));
                     } catch (SQLException var46) {
                        this.plugin.getLogger().warning("Politics state write failed: " + var46.getMessage());
                     }

                     this.store.logEvent(polity.id(), "STRIKE_BUYOUT", "Guild paid 10 coins to avert strike");
                  } else {
                     this.beginStrikeThreat(polity, world, state, strikeWarningMs, atWar);
                  }
               }
            } else {
               this.strikeStreak.remove(polity.id());
               if (state.approval() >= strikeThresh + 8 && state.unrest() <= 52) {
                  this.clearStrike(polity, "Conditions improved");
               }
            }
         }

         UUID currentLeaderId = lead.leaderId();
         boolean missingLeader = this.isLeaderVacant(polity.id(), currentLeaderId, now);

         Long rUntil = this.riotUntil.get(polity.id());
         if (rUntil != null && now >= rUntil) {
            this.riotUntil.remove(polity.id());
            boolean anarchyEnabled = this.plugin.getConfig().getBoolean("politics.anarchy-enabled", true);
            if (shouldCollapseToAnarchy(
               anarchyEnabled,
               residents.size(),
               anarchyMinPop,
               polity.tier().level(),
               state.stability(),
               anarchyThreshold,
               state.unrest(),
               state.approval(),
               !missingLeader
            )) {
               this.fallToAnarchy(polity, world, "Leadership & order collapsed");
               return;
            }

            this.saveFromRuin(polity, world, "Loyalist Militia");
            state = this.settlements.get(polity);
         }

         int protestMinPop = Math.max(4, this.plugin.getConfig().getInt("politics.protest-min-population", 6));
         int protestThreshold = Math.max(15, this.plugin.getConfig().getInt("politics.protest-approval-threshold", 30));
         long protestCooldownMs = Math.max(120L, this.plugin.getConfig().getLong("politics.protest-cooldown-seconds", 720L)) * 1000L;
         int streakNeeded = Math.max(3, this.plugin.getConfig().getInt("politics.protest-streak-required", 5));
         if (!this.isRioting(polity.id())) {
            if (!this.isProtesting(polity.id())) {
               long sinceLastProtest = now - this.lastProtestEndedAt.getOrDefault(polity.id(), 0L);
               if (sinceLastProtest >= protestCooldownMs && canProtest(residents.size(), protestMinPop, state.approval(), protestThreshold, state.unrest())) {
                  int streak = this.lowApprovalStreak.merge(polity.id(), 1, Integer::sum);
                  if (streak >= streakNeeded || state.unrest() >= 82) {
                     PoliticsService.ProtestDemand demand = pickProtestDemand(state.food(), state.taxRate(), atWar, drifted.tradeOpen(), recentCrime);
                     this.beginProtest(polity, world, "Approval fell to " + state.approval() + "%", demand);
                  }
               } else {
                  this.lowApprovalStreak.remove(polity.id());
               }
            } else if (state.approval() >= protestThreshold + 10) {
               this.protestStartedAt.remove(polity.id());
               this.lastProtestEndedAt.put(polity.id(), now);
               this.protestDemands.remove(polity.id());
               this.crackdownUntil.remove(polity.id());
               this.lowApprovalStreak.remove(polity.id());
               this.clearStrike(polity, "Approval recovered");
               this.store.logEvent(polity.id(), "PROTEST_ENDED", "Reforms & calm restored approval");
               if (this.chronicle != null) {
                  this.chronicle.refreshPolity(polity);
               }

               if (this.signBoard != null) {
                  this.signBoard.refreshPolity(polity);
               }
            } else {
               this.resolveOngoingProtest(polity, world, state, lead, residents, roleCounts, atWar, termMillis, now);
            }
         }

         if (!residents.isEmpty()) {
            boolean anyAdult = residents.stream().anyMatch(Ageable::isAdult);
            if (missingLeader) {
               int missed = this.missingLeaderTicks.merge(polity.id(), 1, Integer::sum);
               if (missed >= 3 && !this.isRioting(polity.id()) && anyAdult) {
                  this.missingLeaderTicks.remove(polity.id());
                  this.pendingSuccessionElection.add(polity.id());
                  this.store.logEvent(polity.id(), "LEADER_DIED", "Seat vacant; holding succession vote");
                  this.persistPolityState(polity.id());
               }
            } else {
               this.missingLeaderTicks.remove(polity.id());
            }

            boolean pendingEmergency = this.pendingEmergencyElection.contains(polity.id());
            boolean pendingSuccession = this.pendingSuccessionElection.contains(polity.id());
            if (!this.isRioting(polity.id()) && (pendingEmergency || pendingSuccession)) {
               if (anyAdult) {
                  boolean emergency = this.pendingEmergencyElection.remove(polity.id());
                  this.pendingSuccessionElection.remove(polity.id());
                  this.missingLeaderTicks.remove(polity.id());
                  this.runElection(polity, world, residents, roleCounts, atWar, emergency ? "EMERGENCY" : "SUCCESSION", termMillis);
               }
            } else if (!pendingEmergency && !pendingSuccession) {
               String currentLeaderName = this.leadership.get(polity).leaderName();
               boolean needsRealLeader = NameCatalog.isLegacyHexName(currentLeaderName);
               boolean coupTriggered = false;
               if (state.stability() <= coupThreshold && now - state.lastPoliticalEvent() >= coupCooldown) {
                  Long lastRoll = this.lastCoupRollAt.get(polity.id());
                  if (lastRoll == null || now - lastRoll >= COUP_ROLL_INTERVAL_MS) {
                     this.lastCoupRollAt.put(polity.id(), now);
                     coupTriggered = Math.random() > this.coupResistanceOf(polity.id());
                     if (!coupTriggered) {
                        this.store.logEvent(polity.id(), "COUP_AVERTED", "Coup plot suppressed (resistance " + Math.round(this.coupResistanceOf(polity.id()) * 100.0) + "%)");
                     }
                  }
               } else if (state.stability() > coupThreshold + 10) {
                  this.lastCoupRollAt.remove(polity.id());
               }

               if (coupTriggered) {
                  this.runElection(polity, world, residents, roleCounts, atWar, "COUP", termMillis);
               } else if (state.nextElectionAt() > 0L && now >= state.nextElectionAt()) {
                  this.runElection(polity, world, residents, roleCounts, atWar, "TERM_EXPIRY", termMillis);
               } else if (state.nextElectionAt() == 0L || needsRealLeader) {
                  this.runElection(polity, world, residents, roleCounts, atWar, "INITIAL_TERM", termMillis);
               } else if (currentLeaderId != null) {
                  for (Villager v : residents) {
                     if (v.getUniqueId().equals(currentLeaderId)) {
                        this.ensureLeaderBodyguard(polity, world, v);
                        break;
                     }
                  }
               }
            }
         }

         this.persistPolityState(polity.id());
      }
   }

   public static boolean canRestoreFromAnarchy(
      boolean ruined, int population, int minPopulation, int food, int minFood, long sinceAnarchyMillis, long cooldownMillis
   ) {
      return ruined && population >= minPopulation && food >= minFood && sinceAnarchyMillis >= cooldownMillis;
   }

   public void tickComeback(Polity polity, World world) {
      if (this.ruinedPolities.contains(polity.id()) && world != null) {
         int residents = 0;

         for (Villager v : world.getEntitiesByClass(Villager.class)) {
            if (!v.isDead() && this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == polity.id()) {
               residents++;
            }
         }

         long now = System.currentTimeMillis();
         long cooldownMs = Math.max(30L, this.plugin.getConfig().getLong("politics.comeback-cooldown-seconds", 600L)) * 1000L;
         int minPop = Math.max(3, this.plugin.getConfig().getInt("politics.comeback-population", 5));
         int minFood = Math.max(0, this.plugin.getConfig().getInt("politics.comeback-food", 12));
         long since = now - this.lastAnarchyAt.getOrDefault(polity.id(), 0L);
         SettlementState state = this.settlements.get(polity);
         if (canRestoreFromAnarchy(true, residents, minPop, state.food(), minFood, since, cooldownMs)) {
            this.saveFromRuin(polity, world, "Returning citizens");
         }
      }
   }

   private PoliticsService.RulerDecree selectDecree(SettlementState state, Polity polity, FactionState fs, boolean atWar) {
      int martialUnrest = state.government() != Government.WARLORD && state.government() != Government.FEUDAL_BARONY ? 68 : 60;
      if (!this.isRioting(polity.id()) && (!state.government().allowsCrackdown() || state.unrest() < martialUnrest)) {
         if (atWar) {
            return PoliticsService.RulerDecree.EMERGENCY_DRAFT;
         } else if (state.food() < 12) {
            return PoliticsService.RulerDecree.GRAIN_RATION;
         } else if (polity.treasury() < 6L && state.taxRate() >= 12) {
            return PoliticsService.RulerDecree.WAR_TAX;
         } else if (fs.tradeOpen() && polity.treasury() >= 18L && state.government() == Government.MERCHANT_GUILD) {
            return PoliticsService.RulerDecree.FREE_TRADE_CHARTER;
         } else {
            return state.wood() + state.stone() >= 70 && state.stability() >= 45
               ? PoliticsService.RulerDecree.PUBLIC_WORKS
               : PoliticsService.RulerDecree.STANDARD_RULE;
         }
      } else {
         return PoliticsService.RulerDecree.MARTIAL_LAW;
      }
   }

   private void resolveOngoingProtest(
      Polity polity,
      World world,
      SettlementState state,
      Leadership lead,
      List<Villager> residents,
      Map<RoleType, Integer> roleCounts,
      boolean atWar,
      long termMillis,
      long now
   ) {
      long started = this.protestStartedAt.getOrDefault(polity.id(), now);
      long elapsedSecs = (now - started) / 1000L;
      PoliticsService.ProtestDemand demand = this.protestDemands.getOrDefault(polity.id(), PoliticsService.ProtestDemand.FAIR_RULE);

      boolean resolvedByReality = switch (demand) {
         case CUT_TAXES -> state.taxRate() <= 9;
         case END_WAR -> !atWar;
         case FEED_TOWN -> state.food() >= 24;
         case OPEN_TRADE -> this.getFactions(polity.id()).tradeOpen() && elapsedSecs >= 15L;
         case FAIR_RULE -> false;
      };
      if (resolvedByReality) {
         this.onDemandSatisfied(polity, world, null, demand.name());
         return;
      }

      double crackdownChance = this.plugin.getConfig().getDouble("politics.authoritarian-crackdown-chance", 0.16);
      long lastCrack = this.lastCrackdownAt.getOrDefault(polity.id(), 0L);
      if (state.government().allowsCrackdown()
         && lead.hasTrait(RulerTrait.AUTHORITARIAN)
         && elapsedSecs >= 25L
         && now - lastCrack >= 90000L
         && Math.random() < crackdownChance) {
         this.lastCrackdownAt.put(polity.id(), now);
         this.crackdownUntil.put(polity.id(), now + 22000L);
         this.store.logEvent(polity.id(), "PROTEST_CRACKDOWN", lead.leaderName() + " ordered guards to disperse protesters");
         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (world != null) {
            Location plaza = this.protestRallySpot(polity, world);
            world.playSound(plaza, Sound.ITEM_GOAT_HORN_SOUND_0, 1.3F, 0.7F);
            this.broadcastPolity(
               polity,
               world,
               20,
               "CRACKDOWN · " + polity.name(),
               "Guards ordered to clear the square!",
               NamedTextColor.RED,
               "[PolityCraft] Guards in " + polity.name() + " began cracking down on protesters!",
               "CRACKDOWN",
               30000L
            );
         }

         this.persistPolityState(polity.id());
         return;
      }

      long concedeDelay = state.government() == Government.REPUBLIC ? 25L : 35L;
      if (elapsedSecs >= concedeDelay && !lead.hasTrait(RulerTrait.AUTHORITARIAN) && !lead.hasTrait(RulerTrait.PARANOID) && state.approval() >= 14) {
         this.applyProtestConcessions(polity, world, demand);
         this.clearProtestState(polity, now);
         return;
      }

      int riotMinPop = Math.max(8, this.plugin.getConfig().getInt("politics.riot-min-population", 8));
      if (elapsedSecs >= 75L && state.approval() <= 24) {
         boolean riotingNow = canRiot(residents.size(), riotMinPop, polity.tier().level(), state.approval(), state.unrest(), state.stability());
         this.clearProtestState(polity, now);
         if (riotingNow) {
            long riotSecs = Math.max(30L, this.plugin.getConfig().getLong("politics.riot-duration-seconds", 100L));
            this.startRiot(polity, world, riotSecs * 1000L, "Protesters stormed town hall");
         } else {
            this.applyProtestConcessions(polity, world, demand);
            if (state.approval() <= 16 || lead.hasTrait(RulerTrait.AUTHORITARIAN)) {
               this.runElection(polity, world, residents, roleCounts, atWar, "RECALL", termMillis);
            }
         }

         return;
      }

      if (elapsedSecs >= 120L) {
         this.applyProtestConcessions(polity, world, demand);
         this.clearProtestState(polity, now);
         this.runElection(polity, world, residents, roleCounts, atWar, "RECALL", termMillis);
      }
   }

   private void clearProtestState(Polity polity, long now) {
      this.protestStartedAt.remove(polity.id());
      this.lastProtestEndedAt.put(polity.id(), now);
      this.protestDemands.remove(polity.id());
      this.crackdownUntil.remove(polity.id());
      this.lowApprovalStreak.remove(polity.id());
      this.persistPolityState(polity.id());
   }

   private void applyProtestConcessions(Polity polity, World world, PoliticsService.ProtestDemand demand) {
      SettlementState cur = this.settlements.get(polity);
      FactionState fs = this.getFactions(polity.id());

      try {
         switch (demand) {
            case CUT_TAXES: {
               int lowerTax = Math.min(cur.taxRate(), 6);
               SettlementState next = cur.withPolitics(
                     Math.min(100, cur.stability() + 6),
                     Math.max(0, cur.unrest() - 12),
                     cur.government(),
                     cur.rulingFaction(),
                     lowerTax,
                     cur.lastPoliticalEvent(),
                     cur.lastElectionAt(),
                     cur.nextElectionAt()
                  )
                  .withApproval(Math.min(100, cur.approval() + 14));
               this.settlements.replace(next);
               FactionState nextF = fs.withDecrees("LOW", fs.tradeOpen(), fs.warPosture(), fs.buildFocus());
               this.store.saveFactionState(nextF);
               this.factions.put(polity.id(), nextF);
               break;
            }
            case END_WAR:
               if (this.warfare != null) {
                  for (WarState w : this.warfare.activeWars()) {
                     if (w.firstPolityId() == polity.id() || w.secondPolityId() == polity.id()) {
                        this.warfare.endWar(w.firstPolityId(), w.secondPolityId(), "PROTEST_PEACE");
                     }
                  }
               }

               this.settlements
                  .replace(
                     cur.withStability(Math.min(100, cur.stability() + 6), Math.max(0, cur.unrest() - 15)).withApproval(Math.min(100, cur.approval() + 14))
                  );
               break;
            case FEED_TOWN:
               this.settlements
                  .replace(
                     this.settlements
                        .get(polity)
                        .withStability(Math.min(100, cur.stability() + 5), Math.max(0, cur.unrest() - 10))
                        .withApproval(Math.min(100, cur.approval() + 12))
                  );
               break;
            case OPEN_TRADE: {
               FactionState nextF = fs.withDecrees(fs.taxLevel(), true, fs.warPosture(), "TRADE");
               this.store.saveFactionState(nextF);
               this.factions.put(polity.id(), nextF);
               this.settlements.replace(cur.withApproval(Math.min(100, cur.approval() + 12)));
               break;
            }
            case FAIR_RULE:
               this.settlements
                  .replace(
                     cur.withStability(Math.min(100, cur.stability() + 10), Math.max(0, cur.unrest() - 18)).withApproval(Math.min(100, cur.approval() + 14))
                  );
         }

         this.store.logEvent(polity.id(), "PROTEST_CONCESSION", demand.label());
         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (this.signBoard != null) {
            this.signBoard.refreshPolity(polity);
         }

         if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
            Location plaza = this.protestRallySpot(polity, world);
            world.playSound(plaza, Sound.ENTITY_VILLAGER_YES, 1.1F, 1.0F);
            world.spawnParticle(Particle.HAPPY_VILLAGER, plaza.clone().add(0.0, 1.5, 0.0), 12, 2.0, 0.8, 2.0, 0.0);
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not apply protest concession in " + polity.name() + ": " + exception.getMessage());
      }
   }

   public ElectionRecord forceElection(Polity polity, World world, List<Villager> residents, Map<RoleType, Integer> roleCounts, boolean atWar, String cause) {
      long termMillis = Math.max(300L, this.plugin.getConfig().getLong("politics.term-seconds", 7200L)) * 1000L;
      return this.runElection(polity, world, residents, roleCounts, atWar, cause, termMillis);
   }

   private ElectionRecord runElection(
      Polity polity, World world, List<Villager> residents, Map<RoleType, Integer> roleCounts, boolean atWar, String cause, long termMillis
   ) {
      long now = System.currentTimeMillis();
      SettlementState current = this.settlements.get(polity);
      FactionState factionState = this.getFactions(polity.id());
      int producers = roleCounts.getOrDefault(RoleType.FARMER, 0)
         + roleCounts.getOrDefault(RoleType.LUMBERJACK, 0)
         + roleCounts.getOrDefault(RoleType.MINER, 0)
         + roleCounts.getOrDefault(RoleType.SMITH, 0);
      int builders = roleCounts.getOrDefault(RoleType.BUILDER, 0);
      int couriers = roleCounts.getOrDefault(RoleType.COURIER, 0) + roleCounts.getOrDefault(RoleType.HAULER, 0);
      int combat = roleCounts.getOrDefault(RoleType.MILITIA, 0) + roleCounts.getOrDefault(RoleType.GUARD, 0);
      int magistrates = roleCounts.getOrDefault(RoleType.MAGISTRATE, 0);
      int guildBonus = this.construction != null ? this.construction.countCompleted(polity.id(), "guild-hall") * 10 : 0;
      int civicCulturalBonus = this.construction != null
         ? (this.construction.countCompleted(polity.id(), "chapel") + this.construction.countCompleted(polity.id(), "library")) * 6
         : 0;
      int fortWardenBonus = this.construction != null
         ? (this.construction.countCompleted(polity.id(), "town-gate-keep") + this.construction.countCompleted(polity.id(), "barracks")) * 6
         : 0;
      FactionState weightedFactions = factionState.normalized(
         factionState.civicCouncil() + civicCulturalBonus, factionState.merchantCompact() + guildBonus, factionState.ironWardens() + fortWardenBonus
      );
      PoliticsService.VoteResult tally = tallyVotes(
         weightedFactions, producers, builders, couriers, combat, magistrates, current.food(), current.unrest(), atWar
      );
      Faction winner = tally.winner();
      boolean oustOld = "COUP".equals(cause) || "RESIGNED".equals(cause) || "RECALL".equals(cause);
      if (("COUP".equals(cause) || "RESIGNED".equals(cause)) && winner == current.rulingFaction()) {
         winner = winner == Faction.IRON_WARDENS ? Faction.CIVIC_COUNCIL : Faction.MERCHANT_COMPACT;
      }

      Leadership priorLead = this.leadership.get(polity);
      UUID previousLeaderId = priorLead.leaderId();
      Faction previousFaction = priorLead.faction();
      List<Villager> adults = residents.stream().filter(Ageable::isAdult).toList();
      if (adults.isEmpty()) {
         return new ElectionRecord(
            0L, polity.id(), now, winner, previousLeaderId, priorLead.leaderName(), tally.civicVotes(), tally.merchantVotes(), tally.wardenVotes(), cause
         );
      }

      Villager incumbent = previousLeaderId == null
         ? null
         : adults.stream().filter(v -> v.getUniqueId().equals(previousLeaderId)).findFirst().orElse(null);
      boolean incumbentKeepsSeat = incumbent != null && !oustOld && winner == previousFaction && current.approval() >= 50;
      Villager chosen;
      if (incumbentKeepsSeat) {
         chosen = incumbent;
      } else {
         List<Villager> challengers = adults.stream()
            .filter(v -> incumbent == null || !v.getUniqueId().equals(incumbent.getUniqueId()))
            .toList();
         List<Villager> pool = challengers.isEmpty() ? adults : challengers;
         chosen = pool.get((int)Math.floorMod((now ^ polity.id() * 31L) >>> 1, (long)pool.size()));
      }

      if (previousLeaderId != null && !previousLeaderId.equals(chosen.getUniqueId())) {
         for (Villager v : residents) {
            if (v.getUniqueId().equals(previousLeaderId)) {
               this.roles.assign(v, RoleType.HAULER, polity.id());
               v.setCustomName(NameCatalog.pickVillagerName(v.getUniqueId()));
               break;
            }
         }
      }

      UUID leaderId = chosen.getUniqueId();
      this.leaderSeenAt.put(polity.id(), now);
      List<RulerTrait> rolledTraits = RulerTrait.rollTraits(now ^ leaderId.getMostSignificantBits(), winner);
      boolean pious = this.construction != null
         && (
            this.construction.buildingTier(polity.id(), "memorial-obelisk") > 0
               || this.construction.buildingTier(polity.id(), "chapel") > 0
               || this.construction.buildingTier(polity.id(), "cathedral") > 0
         );
      long regimeCooldownMs = Math.max(600L, this.plugin.getConfig().getLong("politics.regime-change-cooldown-seconds", 3600L)) * 1000L;
      boolean initialFounding = "INITIAL_TERM".equals(cause) && now - polity.createdAt() < 30000L;
      boolean regimeEligible = initialFounding
         || ("COUP".equals(cause) || "REVOLUTION".equals(cause))
            && now - this.lastRegimeChangeAt.getOrDefault(polity.id(), polity.createdAt()) >= regimeCooldownMs;
      Government gov = current.government();
      if (regimeEligible) {
         Government candidateGov = winner.selectGovernment(
            polity.tier().level(),
            pious,
            rolledTraits.contains(RulerTrait.REFORMER),
            rolledTraits.contains(RulerTrait.AUTHORITARIAN),
            rolledTraits.contains(RulerTrait.CONQUEROR),
            atWar
         );
         if (candidateGov != gov) {
            gov = candidateGov;
            this.lastRegimeChangeAt.put(polity.id(), now);
            if (!initialFounding) {
               this.store.logEvent(polity.id(), "REGIME_CHANGE", gov.displayName() + " established (" + cause + ")");
            }
         }
      }

      int newTax = "RECALL".equals(cause) ? Math.min(gov.baseTaxRate(), Math.max(5, current.taxRate() - 2)) : gov.baseTaxRate();
      String title = polity.tier().leaderTitle(gov);
      String leaderName = NameCatalog.pickLeaderName(title, leaderId);
      if (rolledTraits.contains(RulerTrait.FRUGAL)) {
         newTax = Math.max(4, newTax - 2);
      }

      if (rolledTraits.contains(RulerTrait.AUTHORITARIAN) && !"RECALL".equals(cause)) {
         newTax = Math.min(22, newTax + 3);
      }

      boolean openTrade = winner != Faction.IRON_WARDENS || rolledTraits.contains(RulerTrait.TRADE_MEGALOMANIAC) || "RECALL".equals(cause);
      String posture = rolledTraits.contains(RulerTrait.CONQUEROR) ? "EXPANSIONIST" : (winner == Faction.MERCHANT_COMPACT ? "CONCILIATORY" : "DEFENSIVE");
      String focus = rolledTraits.contains(RulerTrait.CONQUEROR) ? "MILITARY" : (rolledTraits.contains(RulerTrait.TRADE_MEGALOMANIAC) ? "TRADE" : "BALANCED");
      FactionState updatedFactions = factionState.withDecrees(FactionState.taxLevelFor(newTax), openTrade, posture, focus);
      if (chosen != null) {
         this.roles.assign(chosen, RoleType.MAGISTRATE, polity.id());
         chosen.setCustomName(leaderName);
         chosen.setCustomNameVisible(true);
         this.ensureLeaderBodyguard(polity, world, chosen);
      }

      boolean genuineChange = !incumbentKeepsSeat;
      int newStability = "COUP".equals(cause)
         ? 40
         : (
            !genuineChange
               ? current.stability()
               : (
                  !"EMERGENCY".equals(cause) && !"RESIGNED".equals(cause) && !"RECALL".equals(cause) && !"SUCCESSION".equals(cause)
                     ? Math.min(100, current.stability() + 8)
                     : Math.min(100, current.stability() + 14)
               )
         );
      int newUnrest = "COUP".equals(cause)
         ? 45
         : (
            !genuineChange
               ? current.unrest()
               : (
                  !"EMERGENCY".equals(cause) && !"RESIGNED".equals(cause) && !"RECALL".equals(cause) && !"SUCCESSION".equals(cause)
                     ? Math.max(0, current.unrest() - 12)
                     : Math.max(0, current.unrest() - 22)
               )
         );
      int newApproval = !"RESIGNED".equals(cause) && !"RECALL".equals(cause)
         ? (incumbentKeepsSeat ? current.approval() : Math.max(50, current.approval()))
         : Math.max(58, current.approval() + 16);
      SettlementState updatedState = current.withPolitics(newStability, newUnrest, gov, winner, newTax, now, now, now + termMillis).withApproval(newApproval);
      ElectionRecord record = new ElectionRecord(
         0L, polity.id(), now, winner, leaderId, leaderName, tally.civicVotes(), tally.merchantVotes(), tally.wardenVotes(), cause
      );

      try {
         this.store.saveFactionState(updatedFactions);
         this.factions.put(polity.id(), updatedFactions);
         this.settlements.replace(updatedState);
         this.leadership.change(polity, leaderId, leaderName, winner, now, now + termMillis, rolledTraits);
         this.leadership.recordElection(record);
         if ("COUP".equals(cause)) {
            Polity rebannered = polity.withHeraldry(polity.heraldry().swappedForCoup());
            this.store.saveHeraldry(rebannered);
            this.registry.replace(rebannered);
            this.heraldry.recolorStandards(rebannered);
            playCue(world, polity, Sound.ITEM_GOAT_HORN_SOUND_0, 0.7F);
         } else {
            playCue(world, polity, Sound.BLOCK_BELL_USE, 1.0F);
         }

         this.store
            .logEvent(
               polity.id(),
               "ELECTION_" + cause,
               leaderName + " (" + winner.name().split("_")[0] + ") C:" + tally.civicVotes() + "/M:" + tally.merchantVotes() + "/W:" + tally.wardenVotes()
            );
         if (this.chronicle != null) {
            this.chronicle.refreshPolity(polity);
         }

         if (this.signBoard != null) {
            this.signBoard.refreshPolity(polity);
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().severe("Election save failed for " + polity.name() + ": " + exception.getMessage());
      }

      this.persistPolityState(polity.id());
      return record;
   }

   public void ensureLeaderBodyguard(Polity polity, World world, Villager leader) {
      if (this.plugin.getConfig().getBoolean("politics.leader-bodyguard-enabled", true)) {
         if (world != null && leader != null && !leader.isDead()) {
            for (IronGolem g : world.getEntitiesByClass(IronGolem.class)) {
               if (!g.isDead() && this.roles.hasRole(g, RoleType.GUARD, polity.id()) && this.roles.isLeaderBodyguard(g)) {
                  return;
               }
            }

            IronGolem existing = world.getEntitiesByClass(IronGolem.class)
               .stream()
               .filter(g -> !g.isDead() && this.roles.hasRole(g, RoleType.GUARD, polity.id()))
               .min(Comparator.comparingDouble(g -> g.getLocation().distanceSquared(leader.getLocation())))
               .orElse(null);
            if (existing != null) {
               this.roles.setLeaderBodyguard(existing, true);
               existing.setCustomName("Bodyguard");
               existing.setCustomNameVisible(true);
            } else if (!this.ruinedPolities.contains(polity.id()) && !this.isRioting(polity.id())) {
               SettlementState st = this.settlements.get(polity);
               if (st.unrest() < 75 && st.stability() > 15) {
                  Location spawnLoc = leader.getLocation().clone().add(1.5, 0.2, 1.5);
                  if (world.isChunkLoaded(spawnLoc.getBlockX() >> 4, spawnLoc.getBlockZ() >> 4)) {
                     IronGolem bodyguard = (IronGolem)world.spawn(spawnLoc, IronGolem.class, g -> {
                        g.setPlayerCreated(false);
                        this.roles.assign(g, RoleType.GUARD, polity.id());
                        this.roles.setLeaderBodyguard(g, true);
                        g.setCustomName("Bodyguard");
                        g.setCustomNameVisible(true);
                     });
                     world.spawnParticle(Particle.TOTEM_OF_UNDYING, bodyguard.getLocation().add(0.0, 1.0, 0.0), 8, 0.4, 0.5, 0.4, 0.05);
                  }
               }
            }
         }
      }
   }

   private void broadcastPolity(
      Polity polity, World world, int bufferBlocks, String titleText, String subText, NamedTextColor color, String chatMsg, String eventTag, long cooldownMs
   ) {
      if (world != null && polity != null) {
         long now = System.currentTimeMillis();
         Title title = Title.title(
            Component.text(titleText, color),
            Component.text(subText, NamedTextColor.GRAY),
            Times.times(Duration.ofMillis(150L), Duration.ofSeconds(3L), Duration.ofMillis(500L))
         );

         for (Player p : world.getPlayers()) {
            if (this.isInsideOrNearPolity(p.getLocation(), polity, bufferBlocks)) {
               String key = p.getUniqueId() + ":" + polity.id() + ":" + eventTag;
               if (now - this.lastPlayerNotifyAt.getOrDefault(key, 0L) >= cooldownMs) {
                  this.lastPlayerNotifyAt.put(key, now);
                  p.showTitle(title);
                  p.sendMessage(Component.text(chatMsg, color));
               }
            }
         }
      }
   }

   private boolean isInsideOrNearPolity(Location loc, Polity polity, int bufferBlocks) {
      if (loc == null || loc.getWorld() == null || !loc.getWorld().getUID().equals(polity.worldId())) {
         return false;
      } else {
         return this.registry.at(loc).filter(p -> p.id() == polity.id()).isPresent()
            ? true
            : this.registry.near(loc, Math.max(8, bufferBlocks)).filter(p -> p.id() == polity.id()).isPresent();
      }
   }

   private static void playCue(World world, Polity polity, Sound sound, float pitch) {
      if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         int x = (polity.centerChunkX() << 4) + 8;
         int z = (polity.centerChunkZ() << 4) + 8;
         world.playSound(new Location(world, x, world.getHighestBlockYAt(x, z) + 1, z), sound, 1.2F, pitch);
      }
   }

   private record CelebrationState(long until, String reason) {
   }

   public enum ProtestDemand {
      CUT_TAXES("CUT TAXES"),
      END_WAR("END THE WAR"),
      FEED_TOWN("FEED TOWN"),
      OPEN_TRADE("OPEN TRADE"),
      FAIR_RULE("FAIR RULE");

      private final String label;

      ProtestDemand(String label) {
         this.label = label;
      }

      public String label() {
         return this.label;
      }
   }

   public enum RulerDecree {
      STANDARD_RULE("Standard Rule", "Balanced taxes and steady civic work"),
      EMERGENCY_DRAFT("Emergency Draft", "+18% guard force, -15% build speed"),
      GRAIN_RATION("Grain Rationing", "Protects food stores during shortage"),
      PUBLIC_WORKS("Public Works Push", "+25% building speed across town"),
      FREE_TRADE_CHARTER("Free Trade Charter", "Boosts caravan prosperity & approval"),
      WAR_TAX("Treasury Levy", "Extra coin collection to refill treasury"),
      MARTIAL_LAW("Martial Law", "+18% guard force, strict street control");

      private final String label;
      private final String effect;

      RulerDecree(String label, String effect) {
         this.label = label;
         this.effect = effect;
      }

      public String label() {
         return this.label;
      }

      public String effect() {
         return this.effect;
      }
   }

   public enum StrikeKind {
      NONE("None"),
      BUILDERS_MINERS("Builders & Miners Strike"),
      FARMERS_HAULERS("Farmers & Haulers Strike"),
      GENERAL("General Strike");

      private final String label;

      StrikeKind(String label) {
         this.label = label;
      }

      public String label() {
         return this.label;
      }
   }

   public enum StrikeDemand {
      CUT_TAXES("CUT TAXES"),
      FEED_TOWN("FEED TOWN"),
      END_WAR("END THE WAR"),
      FAIR_TREATMENT("FAIR TREATMENT");

      private final String label;

      StrikeDemand(String label) {
         this.label = label;
      }

      public String label() {
         return this.label;
      }
   }

   public record VoteResult(Faction winner, int civicVotes, int merchantVotes, int wardenVotes) {
   }
}
