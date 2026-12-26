package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public final class MigrationService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final ConstructionService construction;
   private final RoleService roles;
   private LeadershipLedger leadership;
   private VanillaVillageScanner vanillaScanner;
   private VillagerBehaviorService routines;
   private PoliticsService politics;
   private MillService mill;
   private final Map<Long, Long> lastMigrantAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastBreedAt = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastMarriageAt = new ConcurrentHashMap<>();
   private final Map<String, Long> lastCoupleBirthAt = new ConcurrentHashMap<>();
   private final Map<String, Integer> coupleChildrenCount = new ConcurrentHashMap<>();
   private final Map<Long, Integer> totalArrived = new ConcurrentHashMap<>();

   public MigrationService(
      JavaPlugin plugin, PolityStore store, PolityRegistry registry, SettlementLedger settlements, ConstructionService construction, RoleService roles
   ) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.construction = construction;
      this.roles = roles;
   }

   public void setLeadership(LeadershipLedger leadership) {
      this.leadership = leadership;
   }

   public void setVanillaScanner(VanillaVillageScanner vanillaScanner) {
      this.vanillaScanner = vanillaScanner;
   }

   public void setRoutines(VillagerBehaviorService routines) {
      this.routines = routines;
   }

   public void setPolitics(PoliticsService politics) {
      this.politics = politics;
   }

   public void setMill(MillService mill) {
      this.mill = mill;
   }

   private int effectiveFood(Polity polity, SettlementState st) {
      return st.food() + (this.mill != null ? this.mill.foodUnitsOf(polity) : 0);
   }

   public static boolean canAcceptMigrant(int currentPop, int housingCap, int food, int stability, boolean rioting, boolean ruined) {
      if (ruined || rioting) {
         return false;
      }

      if (currentPop >= housingCap) {
         return false;
      }

      if (stability <= 15) {
         return false;
      }

      if (currentPop <= 2) {
         return stability >= 25;
      }

      int minFood = currentPop <= 4 ? 2 : 4;
      int minStability = currentPop <= 4 ? 20 : 28;
      return food >= minFood && stability >= minStability;
   }

   public static boolean canBreed(int currentPop, int housingCap, int food, int stability, boolean rioting, boolean ruined) {
      if (ruined || rioting) {
         return false;
      }

      if (currentPop < 2 || currentPop >= housingCap) {
         return false;
      }

      if (stability <= 15) {
         return false;
      }

      int minFood = currentPop <= 4 ? 4 : 6;
      int minStability = currentPop <= 4 ? 22 : 30;
      return food >= minFood && stability >= minStability;
   }

   public static boolean canBreed(int adultCount, int childCount, int housingCap, int food, int stability, boolean rioting, boolean ruined) {
      if (!canBreed(adultCount + childCount, housingCap, food, stability, rioting, ruined)) {
         return false;
      }

      if (adultCount < 2) {
         return false;
      }

      int maxChildren = Math.max(2, adultCount / 2 + 1);
      return childCount < maxChildren;
   }

   public int totalArrived(long polityId) {
      return this.totalArrived.getOrDefault(polityId, 0);
   }

   public int housingCapacity(long polityId) {
      int cap = Math.max(0, this.plugin.getConfig().getInt("migration.base-housing-cap", 2));
      List<BuildFootprint> completed = new ArrayList<>();

      for (BuildFootprint fp : this.construction.footprintsOf(polityId)) {
         if (fp.completed() && housingValue(fp) > 0) {
            completed.add(fp);
         }
      }

      Set<Integer> counted = new HashSet<>();

      for (int i = 0; i < completed.size(); i++) {
         if (!counted.add(i)) {
            continue;
         }

         BuildFootprint site = completed.get(i);
         int siteCap = housingValue(site);

         for (int j = i + 1; j < completed.size(); j++) {
            BuildFootprint other = completed.get(j);
            if (!counted.contains(j) && site.overlaps(other.minX(), other.minZ(), other.maxX(), other.maxZ(), 2)) {
               counted.add(j);
               siteCap = Math.max(siteCap, housingValue(other));
            }
         }

         cap += siteCap;
      }

      int ownedBeds = 0;
      if (this.vanillaScanner != null) {
         for (HomeRecord home : this.vanillaScanner.homesOf(polityId)) {
            ownedBeds++;
         }
      }

      return Math.max(cap, ownedBeds);
   }

   private static int housingValue(BuildFootprint fp) {
      if (!fp.completed()) {
         return 0;
      }

      return switch (fp.blueprint()) {
         case "cottage" -> 3 + fp.tier();
         case "house" -> 4 + fp.tier();
         case "longhouse" -> 6 + fp.tier();
         case "townhouse" -> 4 + fp.tier();
         case "manor" -> 5 + fp.tier();
         case "tavern-inn" -> 4 + fp.tier();
         case "leader-house" -> 2;
         case "leader-villa" -> 3;
         case "leader-estate" -> 4;
         case "barracks" -> 2 + fp.tier();
         case "chapel", "cathedral" -> 1;
         case "guild-hall", "builders-hq", "war-hq" -> 2;
         case "town-hall", "council-hall" -> 3;
         case "senate-chamber" -> 4;
         case "palace-keep" -> 6;
         default -> 0;
      };
   }

   public void tick(Polity polity, World world, int currentPop, boolean rioting, boolean ruined) {
      this.tick(polity, world, null, currentPop, rioting, ruined);
   }

   public void tick(Polity polity, World world, List<Villager> preloadedResidents, int currentPop, boolean rioting, boolean ruined) {
      if (this.plugin.getConfig().getBoolean("migration.enabled", true)) {
         long gameTickNow = world != null ? Math.max(1L, world.getFullTime()) : System.currentTimeMillis() / 50L;
         if (gameTickNow % 600L < 2L) {
            this.pruneStaleState();
         }

         int adultCount = 0;
         int childCount = 0;
         List<Villager> adults = new ArrayList<>();
         if (preloadedResidents != null) {
            for (Villager v : preloadedResidents) {
               if (!v.isDead()) {
                  if (v.isAdult()) {
                     adultCount++;
                     adults.add(v);
                  } else {
                     childCount++;
                  }
               }
            }
         } else if (world != null) {
            for (Villager v : world.getEntitiesByClass(Villager.class)) {
               if (!v.isDead() && this.registry.at(v.getLocation()).filter(polity::equals).isPresent()) {
                  if (v.isAdult()) {
                     adultCount++;
                     adults.add(v);
                  } else {
                     childCount++;
                  }
               }
            }
         }

         if (adultCount + childCount > 0) {
            currentPop = adultCount + childCount;
         }

         SettlementState st = this.settlements.get(polity);
         int cap = this.housingCapacity(polity.id());
         double fillRatio = (double)currentPop / Math.max(1, cap);
         boolean kindLeader = this.leadership != null && this.leadership.get(polity).hasTrait(RulerTrait.KIND);
         boolean voxPopuli = this.leadership != null && this.leadership.get(polity).hasTrait(RulerTrait.VOX_POPULI);
         boolean celebrating = this.politics != null && this.politics.isCelebrating(polity.id());
         if (!rioting && !ruined && adults.size() >= 2) {
            long marryCdTicks = Math.max(45L, this.plugin.getConfig().getLong("migration.marriage-cooldown-seconds", 90L)) * 20L;
            if (celebrating) {
               marryCdTicks = (long)(marryCdTicks * 0.6);
            }

            Long prevMarry = this.lastMarriageAt.get(polity.id());
            long elapsedMarry = prevMarry != null && gameTickNow >= prevMarry ? gameTickNow - prevMarry : marryCdTicks;
            if (elapsedMarry >= marryCdTicks && this.tryMarryCompatiblePair(polity, world, adults)) {
               this.lastMarriageAt.put(polity.id(), gameTickNow);
            }
         }

         int availableFood = this.effectiveFood(polity, st);
         int minFoodBreed = !kindLeader && childCount != 0 && !(fillRatio < 0.55) ? 8 : 6;
         if (st.unrest() < 70
            && canBreed(adultCount, childCount, cap, availableFood, st.stability(), rioting, ruined)
            && availableFood >= minFoodBreed
            && adults.size() >= 2) {
            long breedCdSecs = Math.max(45L, this.plugin.getConfig().getLong("migration.breed-cooldown-seconds", 90L));
            long breedCdTicks = breedCdSecs * 20L;
            if (childCount == 0) {
               breedCdTicks = (long)(breedCdTicks * 0.75);
            }

            if (kindLeader || voxPopuli) {
               breedCdTicks = (long)(breedCdTicks * 0.85);
            }

            Long prevBreed = this.lastBreedAt.get(polity.id());
            long elapsedBreed = prevBreed != null && gameTickNow >= prevBreed ? gameTickNow - prevBreed : breedCdTicks;
            if (elapsedBreed >= breedCdTicks) {
               long coupleCdTicks = Math.max(180L, breedCdSecs * 3L) * 20L;
               int maxPerCouple = Math.max(1, this.plugin.getConfig().getInt("migration.max-children-per-couple", 2));
               Villager[] pair = this.pickReadyMarriedPair(polity, adults, gameTickNow, coupleCdTicks, maxPerCouple);
               if (pair != null) {
                  Villager parentA = pair[0];
                  Villager parentB = pair[1];
                  String familySurname = this.resolveFamilySurname(polity, parentA, parentB);
                  HomeRecord homeA = this.vanillaScanner != null ? this.vanillaScanner.homeOf(parentA.getUniqueId()).orElse(null) : null;
                  Location nearHome = homeA != null && world != null
                     ? new Location(world, homeA.centerX() + 0.5, homeA.baseY(), homeA.centerZ() + 0.5)
                     : parentA.getLocation();

                  try {
                     int birthFood = kindLeader ? 1 : 2;
                     boolean birthPaid = this.settlements.spend(polity, Map.of("food", birthFood));
                     if (!birthPaid && this.mill != null) {
                        birthPaid = this.mill.consumeFoodUnits(polity, birthFood) >= birthFood;
                     }

                     if (birthPaid
                        && this.spawnResidentNear(
                           polity,
                           world,
                           nearHome,
                           true,
                           familySurname,
                           "VILLAGER_BORN",
                           "[BORN] " + familySurname + " " + polity.name()
                        )) {
                        this.roles.assignFamilySurname(parentA, familySurname);
                        this.roles.assignFamilySurname(parentB, familySurname);
                        if (this.routines != null) {
                           this.routines.setTemporaryActivity(parentA.getUniqueId(), "With Family", 18000L);
                           this.routines.setTemporaryActivity(parentB.getUniqueId(), "With Family", 18000L);
                        }

                        if (world != null) {
                           world.spawnParticle(Particle.HEART, parentA.getEyeLocation().add(0.0, 0.35, 0.0), 4, 0.3, 0.25, 0.3, 0.02);
                           world.spawnParticle(Particle.HEART, parentB.getEyeLocation().add(0.0, 0.35, 0.0), 4, 0.3, 0.25, 0.3, 0.02);
                        }

                        String key = coupleKey(parentA.getUniqueId(), parentB.getUniqueId());
                        this.lastCoupleBirthAt.put(key, gameTickNow);
                        this.coupleChildrenCount.merge(key, 1, Integer::sum);
                        this.lastBreedAt.put(polity.id(), gameTickNow);
                        currentPop++;
                     }
                  } catch (SQLException var40) {
                  }
               }
            }
         }

         if (st.unrest() < 70 && canAcceptMigrant(currentPop, cap, availableFood, st.stability(), rioting, ruined)) {
            long baseCdSecs = currentPop <= 2
               ? Math.max(15L, this.plugin.getConfig().getLong("migration.emergency-rescue-cooldown-seconds", 20L))
               : Math.max(20L, this.plugin.getConfig().getLong("migration.arrival-cooldown-seconds", 45L));
            long cooldownTicks = baseCdSecs * 20L;
            if (fillRatio < 0.45 && currentPop < 10) {
               cooldownTicks = (long)(cooldownTicks * 0.5);
            } else if (fillRatio < 0.75) {
               cooldownTicks = (long)(cooldownTicks * 0.75);
            }

            if (kindLeader) {
               cooldownTicks = (long)(cooldownTicks * 0.8);
            }

            if (celebrating) {
               cooldownTicks = (long)(cooldownTicks * 0.7);
            }

            Long prevMigrant = this.lastMigrantAt.get(polity.id());
            long elapsedMigrant = prevMigrant != null && gameTickNow >= prevMigrant ? gameTickNow - prevMigrant : cooldownTicks;
            if (elapsedMigrant >= cooldownTicks) {
               int wave = cap - currentPop >= 5 && fillRatio < 0.45 ? 2 : 1;
               String code = currentPop <= 2 ? "RESCUE_MIGRANT" : "MIGRANT_ARRIVED";
               int spawned = 0;

               for (int i = 0; i < wave; i++) {
                  String msg = "[SETTLED] " + polity.name();
                  if (this.spawnResident(polity, world, false, code, msg)) {
                     spawned++;
                  }
               }

               if (spawned > 0) {
                  this.lastMigrantAt.put(polity.id(), gameTickNow);
               }
            }
         }
      }
   }

   public boolean dispatchRefugees(Polity source, World world, int count, String reason) {
      if (this.plugin.getConfig().getBoolean("migration.enabled", true) && world != null) {
         List<Polity> candidates = this.registry
            .all()
            .stream()
            .filter(p -> p.id() != source.id() && p.worldId().equals(source.worldId()))
            .sorted(
               Comparator.comparingDouble(
                  p -> Math.pow(p.centerChunkX() - source.centerChunkX(), 2.0) + Math.pow(p.centerChunkZ() - source.centerChunkZ(), 2.0)
               )
            )
            .toList();
         Polity host = null;
         int hostPop = 0;

         for (Polity candidate : candidates) {
            boolean candidateRioting = this.politics != null && this.politics.isRioting(candidate.id());
            boolean candidateRuined = this.politics != null && this.politics.isRuined(candidate.id());
            int pop = this.residentCount(candidate, world);
            SettlementState st = this.settlements.get(candidate);
            if (canAcceptMigrant(pop, this.housingCapacity(candidate.id()), this.effectiveFood(candidate, st), st.stability(), candidateRioting, candidateRuined)) {
               host = candidate;
               hostPop = pop;
               break;
            }
         }

         if (host == null) {
            return false;
         }

         int spawned = 0;
         List<Villager> emigrants = this.refugeeCandidates(source, world);
         int wanted = Math.min(Math.max(1, Math.min(3, count)), emigrants.size());
         int cap = this.housingCapacity(host.id());
         SettlementState st = this.settlements.get(host);

         for (int i = 0; i < wanted; i++) {
            boolean hostRioting = this.politics != null && this.politics.isRioting(host.id());
            boolean hostRuined = this.politics != null && this.politics.isRuined(host.id());
            if (!canAcceptMigrant(hostPop, cap, this.effectiveFood(host, st), st.stability(), hostRioting, hostRuined)) {
               break;
            }

            if (this.spawnResident(host, world, false, "REFUGEE_ARRIVED", "Refugee from " + source.name() + " (" + reason + ")")) {
               Villager emigrant = emigrants.remove(0);
               this.roles.clearRoleOnly(emigrant, source.id());
               emigrant.remove();
               this.store.logEvent(source.id(), "REFUGEE_LEFT", "Fled to " + host.name() + " (" + reason + ")");
               spawned++;
               hostPop++;
            }
         }

         return spawned > 0;
      } else {
         return false;
      }
   }

   private List<Villager> refugeeCandidates(Polity source, World world) {
      List<Villager> candidates = new ArrayList<>();
      UUID leaderId = this.leadership != null ? this.leadership.get(source).leaderId() : null;

      for (Villager v : world.getEntitiesByClass(Villager.class)) {
         boolean fromSource = this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == source.id();
         if (canEmigrate(v.isDead(), !v.isAdult(), v.getUniqueId().equals(leaderId), fromSource)) {
            candidates.add(v);
         }
      }

      return candidates;
   }

   static boolean canEmigrate(boolean dead, boolean baby, boolean leader, boolean fromSource) {
      return !dead && !baby && !leader && fromSource;
   }

   private int residentCount(Polity polity, World world) {
      int count = 0;

      for (Villager v : world.getEntitiesByClass(Villager.class)) {
         if (!v.isDead()) {
            if (this.registry.at(v.getLocation()).filter(polity::equals).isPresent()) {
               count++;
            } else if (this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == polity.id()) {
               count++;
            }
         }
      }

      return count;
   }

   public boolean forceMigrate(Polity polity, World world, String sourceLabel) {
      return this.spawnResident(polity, world, false, "MIGRANT_ARRIVED", sourceLabel);
   }

   private boolean clearStaleSpouse(Villager v) {
      UUID spouseId = this.roles.getSpouseId(v);
      if (spouseId == null) {
         return true;
      }

      org.bukkit.entity.Entity spouse = this.plugin.getServer().getEntity(spouseId);
      if (spouse == null || spouse.isDead()) {
         this.roles.setSpouseId(v, null);
         return true;
      }

      return false;
   }

   private boolean tryMarryCompatiblePair(Polity polity, World world, List<Villager> adults) {
      List<Villager> singles = new ArrayList<>();

      for (Villager v : adults) {
         if (v != null
            && !v.isDead()
            && this.clearStaleSpouse(v)
            && (this.routines == null || !"JAILED".equals(this.routines.describeTask(v.getUniqueId())))) {
            singles.add(v);
         }
      }

      if (singles.size() < 2) {
         return false;
      }

      Villager bestA = null;
      Villager bestB = null;
      double bestDistSq = 324.0;

      for (int i = 0; i < singles.size(); i++) {
         Villager a = singles.get(i);

         for (int j = i + 1; j < singles.size(); j++) {
            Villager b = singles.get(j);
            if (a.getWorld().equals(b.getWorld())) {
               double dSq = a.getLocation().distanceSquared(b.getLocation());
               if (dSq < bestDistSq) {
                  bestDistSq = dSq;
                  bestA = a;
                  bestB = b;
               }
            }
         }
      }

      if (bestA != null && bestB != null) {
         String familySurname = this.resolveFamilySurname(polity, bestA, bestB);
         String firstA = firstNameOf(this.roles.getOrCreateCitizenName(bestA));
         String firstB = firstNameOf(this.roles.getOrCreateCitizenName(bestB));
         this.roles.setSpouseId(bestA, bestB.getUniqueId());
         this.roles.setSpouseId(bestB, bestA.getUniqueId());
         this.roles.assignFamilySurname(bestA, familySurname);
         this.roles.assignFamilySurname(bestB, familySurname);
         boolean housedTogether = this.vanillaScanner != null && this.vanillaScanner.tryHouseCoupleTogether(polity, bestA.getUniqueId(), bestB.getUniqueId());
         if (this.routines != null) {
            this.routines.setTemporaryActivity(bestA.getUniqueId(), "Married " + firstB, 14000L);
            this.routines.setTemporaryActivity(bestB.getUniqueId(), "Married " + firstA, 14000L);
         }

         boolean hasChapel = this.construction.countCompleted(polity.id(), "chapel") > 0;
         if (world != null) {
            world.spawnParticle(Particle.HEART, bestA.getEyeLocation().add(0.0, 0.4, 0.0), hasChapel ? 8 : 4, 0.3, 0.25, 0.3, 0.02);
            world.spawnParticle(Particle.HEART, bestB.getEyeLocation().add(0.0, 0.4, 0.0), hasChapel ? 8 : 4, 0.3, 0.25, 0.3, 0.02);
            if (hasChapel) {
               world.spawnParticle(Particle.HAPPY_VILLAGER, bestA.getEyeLocation().add(0.0, 0.6, 0.0), 8, 0.5, 0.4, 0.5, 0.02);
               world.playSound(bestA.getLocation(), Sound.BLOCK_BELL_USE, 0.8F, 1.25F);
            } else {
               world.playSound(bestA.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.6F, 1.15F);
            }
         }

         if (hasChapel) {
            try {
               SettlementState st = this.settlements.get(polity);
               this.settlements.replace(st.withApproval(Math.min(100, st.approval() + 3)));
            } catch (SQLException var15) {
            }
         }

         String note = housedTogether
            ? "[MARRIED] " + firstA + "+" + firstB + " -> " + familySurname
            : "[MARRIED] " + firstA + "+" + firstB + " -> " + familySurname + " (no shared home)";
         this.store.logEvent(polity.id(), "CITIZEN_MARRIED", note);
         return true;
      } else {
         return false;
      }
   }

   private Villager[] pickReadyMarriedPair(Polity polity, List<Villager> adults, long gameTickNow, long coupleCdTicks, int maxPerCouple) {
      Map<UUID, Villager> byId = new HashMap<>();

      for (Villager v : adults) {
         if (v != null && !v.isDead()) {
            byId.put(v.getUniqueId(), v);
         }
      }

      Iterator var16 = adults.iterator();

      while (true) {
         Villager b;
         Villager a;
         while (true) {
            if (!var16.hasNext()) {
               return null;
            }

            a = (Villager)var16.next();
            if (a != null && !a.isDead()) {
               UUID spouseId = this.roles.getSpouseId(a);
               if (spouseId != null) {
                  b = byId.get(spouseId);
                  if (b != null
                     && !b.getUniqueId().equals(a.getUniqueId())
                     && a.getUniqueId().compareTo(b.getUniqueId()) < 0
                     && a.getWorld().equals(b.getWorld())
                     && (
                        this.vanillaScanner == null
                           || this.vanillaScanner.sharesSameBuilding(a.getUniqueId(), b.getUniqueId())
                           || this.vanillaScanner.tryHouseCoupleTogether(polity, a.getUniqueId(), b.getUniqueId())
                     )
                     && !(a.getLocation().distanceSquared(b.getLocation()) > 100.0)) {
                     if (this.vanillaScanner != null) {
                        HomeRecord ha = this.vanillaScanner.homeOf(a.getUniqueId()).orElse(null);
                        if (ha != null) {
                           boolean aHome = a.isSleeping() || ha.containsXZ(a.getLocation().getBlockX(), a.getLocation().getBlockZ(), 5);
                           boolean bHome = b.isSleeping() || ha.containsXZ(b.getLocation().getBlockX(), b.getLocation().getBlockZ(), 5);
                           if (aHome && bHome) {
                              break;
                           }
                        }
                     } else if (a.isSleeping() || b.isSleeping()) {
                        break;
                     }
                  }
               }
            }
         }

         String key = coupleKey(a.getUniqueId(), b.getUniqueId());
         if (this.coupleChildrenCount.getOrDefault(key, 0) < maxPerCouple) {
            Long prev = this.lastCoupleBirthAt.get(key);
            if (prev == null || gameTickNow < prev || gameTickNow - prev >= coupleCdTicks) {
               return new Villager[]{a, b};
            }
         }
      }
   }

   private void pruneStaleState() {
      java.util.Set<Long> liveIds = new java.util.HashSet<>();

      for (Polity p : this.registry.all()) {
         liveIds.add(p.id());
      }

      this.lastMigrantAt.keySet().retainAll(liveIds);
      this.lastBreedAt.keySet().retainAll(liveIds);
      this.lastMarriageAt.keySet().retainAll(liveIds);
      this.totalArrived.keySet().retainAll(liveIds);
      this.coupleChildrenCount.keySet().removeIf(key -> !this.coupleAlive(key));
      this.lastCoupleBirthAt.keySet().retainAll(this.coupleChildrenCount.keySet());
   }

   private boolean coupleAlive(String key) {
      String[] parts = key.split(":");

      for (String part : parts) {
         try {
            org.bukkit.entity.Entity entity = this.plugin.getServer().getEntity(UUID.fromString(part));
            if (entity != null && !entity.isDead()) {
               return true;
            }
         } catch (IllegalArgumentException ignored) {
            return false;
         }
      }

      return false;
   }

   private int statureScore(Polity polity, Villager v) {
      if (this.leadership != null && v.getUniqueId().equals(this.leadership.get(polity).leaderId())) {
         return 100;
      }

      RoleType role = this.roles.roleOf(v).orElse(null);
      if (role == null) {
         return 20;
      }

      return switch (role) {
         case MAGISTRATE -> 80;
         case HORSE_GUARD, MILITIA -> 60;
         case SMITH, BUILDER -> 50;
         case FARMER, MINER, LUMBERJACK, COURIER -> 40;
         case HAULER -> 25;
         default -> 25;
      };
   }

   private String resolveFamilySurname(Polity polity, Villager parentA, Villager parentB) {
      int scoreA = this.statureScore(polity, parentA);
      int scoreB = this.statureScore(polity, parentB);
      Villager primary = scoreB > scoreA ? parentB : parentA;
      Villager secondary = primary == parentA ? parentB : parentA;
      String sPrimary = this.roles.getFamilySurname(primary);
      if (sPrimary != null && !sPrimary.isBlank()) {
         return sPrimary;
      }

      String extractedPrimary = NameCatalog.extractLastName(this.roles.getOrCreateCitizenName(primary));
      if (!extractedPrimary.isBlank()) {
         return extractedPrimary;
      }

      String sSecondary = this.roles.getFamilySurname(secondary);
      if (sSecondary != null && !sSecondary.isBlank()) {
         return sSecondary;
      }

      String extractedSecondary = NameCatalog.extractLastName(this.roles.getOrCreateCitizenName(secondary));
      return !extractedSecondary.isBlank() ? extractedSecondary : NameCatalog.pickLastName(primary.getUniqueId());
   }

   private static String firstNameOf(String fullName) {
      if (fullName != null && !fullName.isBlank()) {
         String trimmed = fullName.trim();
         int sp = trimmed.indexOf(32);
         return sp > 0 ? trimmed.substring(0, sp) : trimmed;
      } else {
         return "Citizen";
      }
   }

   private static String coupleKey(UUID a, UUID b) {
      return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
   }

   private boolean spawnResident(Polity polity, World world, boolean baby, String eventCode, String payload) {
      return this.spawnResidentNear(polity, world, null, baby, null, eventCode, payload);
   }

   private boolean spawnResidentNear(Polity polity, World world, Location nearAnchor, boolean baby, String eventCode, String payload) {
      return this.spawnResidentNear(polity, world, nearAnchor, baby, null, eventCode, payload);
   }

   private boolean spawnResidentNear(Polity polity, World world, Location nearAnchor, boolean baby, String familySurname, String eventCode, String payload) {
      if (world != null && world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ())) {
         int cx = (polity.centerChunkX() << 4) + 8;
         int cz = (polity.centerChunkZ() << 4) + 8;
         int ax = nearAnchor != null && world.equals(nearAnchor.getWorld()) ? nearAnchor.getBlockX() : cx;
         int az = nearAnchor != null && world.equals(nearAnchor.getWorld()) ? nearAnchor.getBlockZ() : cz;
         Location spawnLoc = null;

         for (int attempt = 0; attempt < 10; attempt++) {
            double angle = Math.random() * Math.PI * 2.0;
            int radius = baby ? 1 + (int)(Math.random() * 4.0) : 8 + (int)(Math.random() * 12.0);
            int x = ax + (int)Math.round(Math.cos(angle) * radius);
            int z = az + (int)Math.round(Math.sin(angle) * radius);
            if (world.isChunkLoaded(x >> 4, z >> 4)) {
               int y = ConstructionService.naturalGroundY(world, x, z);
               if (VillagerBehaviorService.isSafeStandSpot(world, x, y, z)) {
                  spawnLoc = new Location(world, x + 0.5, y, z + 0.5);
                  break;
               }
            }
         }

         if (spawnLoc == null) {
            int y = ConstructionService.naturalGroundY(world, cx, cz);
            spawnLoc = new Location(world, cx + 0.5, y, cz + 0.5);
         }

         Villager newcomer = (Villager)world.spawn(spawnLoc, Villager.class, v -> {
            if (baby) {
               v.setBaby();
               this.roles.clearRoleOnly(v, polity.id());
               if (familySurname != null && !familySurname.isBlank()) {
                  this.roles.getOrCreateCitizenNameWithSurname(v, familySurname);
               } else {
                  this.roles.getOrCreateCitizenName(v);
               }
            } else {
               v.setAdult();
               this.roles.assign(v, RoleType.HAULER, polity.id());
               this.roles.getOrCreateCitizenName(v);
            }
         });
         world.spawnParticle(baby ? Particle.HEART : Particle.HAPPY_VILLAGER, newcomer.getLocation().add(0.0, 1.0, 0.0), 8, 0.3, 0.4, 0.3, 0.04);
         world.playSound(spawnLoc, Sound.ENTITY_VILLAGER_YES, 0.7F, baby ? 1.35F : 1.05F);
         this.totalArrived.merge(polity.id(), 1, Integer::sum);
         this.store.logEvent(polity.id(), eventCode, payload);
         return true;
      } else {
         return false;
      }
   }
}
