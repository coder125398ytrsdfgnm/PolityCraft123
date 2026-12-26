package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.CitizenTrait;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Polity;
import dev.politycraft.model.SettlementState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Visible, motive-driven NPC crime. Instead of rolling dice, every incident starts from a concrete
 * grievance or temptation, and the culprit physically walks to the target before anything happens.
 * Organized rings run rackets, heists and arson as a crew.
 */
public final class NpcCrimeDirector {
   private static final long SCAN_INTERVAL_MILLIS = 5000L;
   private static final long ACT_DELAY_MILLIS = 5000L;
   private static final long INCIDENT_TIMEOUT_MILLIS = 45000L;
   private static final long DRIVE_INTERVAL_MILLIS = 1100L;
   private static final long BASE_CRIME_COOLDOWN_MILLIS = 110000L;
   private static final long UNREST_CRIME_COOLDOWN_MILLIS = 55000L;
   private static final long ARSON_COOLDOWN_MILLIS = 210000L;
   private static final long RING_COOLDOWN_MILLIS = 150000L;
   private static final int MIN_PRESSURE = 30;

   private enum Act {
      THEFT,
      ROBBERY,
      ASSAULT,
      MANSLAUGHTER,
      VANDALISM,
      ARSON,
      EXTORTION,
      HEIST
   }

   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final RoleService roles;
   private final StorageService storage;
   private final ConstructionService construction;
   private final SettlementLedger settlements;
   private CrimeResponse crimeResponse;
   private PolityStore store;
   private JailService jail;
   private EconomyService economy;
   private VanillaVillageScanner vanillaScanner;

   private final Map<Long, Long> lastScanAt = new HashMap<>();
   private final Map<Long, Long> lastCrimeAt = new HashMap<>();
   private final Map<Long, Long> lastArsonAt = new HashMap<>();
   private final Map<Long, Long> lastRingActAt = new HashMap<>();
   private final Map<Long, Ring> rings = new HashMap<>();
   private final Map<UUID, Long> lastDriveAt = new HashMap<>();
   private final List<Incident> incidents = new ArrayList<>();

   public NpcCrimeDirector(
      JavaPlugin plugin,
      PolityRegistry registry,
      RoleService roles,
      StorageService storage,
      ConstructionService construction,
      SettlementLedger settlements
   ) {
      this.plugin = plugin;
      this.registry = registry;
      this.roles = roles;
      this.storage = storage;
      this.construction = construction;
      this.settlements = settlements;
   }

   public void setCrimeResponse(CrimeResponse crimeResponse) {
      this.crimeResponse = crimeResponse;
   }

   public void setStore(PolityStore store) {
      this.store = store;
   }

   public void setJail(JailService jail) {
      this.jail = jail;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public void setVanillaScanner(VanillaVillageScanner vanillaScanner) {
      this.vanillaScanner = vanillaScanner;
   }

   public boolean isParticipant(long polityId, UUID villagerId) {
      for (Incident inc : this.incidents) {
         if (inc.polityId == polityId && inc.crew.contains(villagerId)) {
            return true;
         }
      }

      return false;
   }

   public void tick(Polity polity, World world, Location center, List<Villager> citizens, long now, boolean allowNew) {
      this.updateIncidents(polity, world, center, now);
      if (!allowNew || citizens.size() < 2 || !this.plugin.getConfig().getBoolean("crime.npc-crime-enabled", true)) {
         return;
      }

      Long lastScan = this.lastScanAt.get(polity.id());
      if (lastScan != null && now - lastScan < SCAN_INTERVAL_MILLIS) {
         return;
      }

      this.lastScanAt.put(polity.id(), now);
      if (this.hasActiveIncident(polity.id())) {
         return;
      }

      SettlementState state = this.settlements.get(polity);
      long cooldown = state.unrest() >= 30 || state.food() <= 8 || state.approval() < 55 ? UNREST_CRIME_COOLDOWN_MILLIS : BASE_CRIME_COOLDOWN_MILLIS;
      if (now - this.lastCrimeAt.getOrDefault(polity.id(), 0L) < cooldown) {
         return;
      }

      if (now - this.lastRingActAt.getOrDefault(polity.id(), 0L) >= RING_COOLDOWN_MILLIS && this.startRingAction(polity, world, center, citizens, state, now)) {
         return;
      }

      Candidate best = this.pickIndividual(polity, world, center, citizens, state, now);
      if (best == null) {
         return;
      }

      Incident incident = new Incident(
         polity.id(),
         best.act,
         best.offense,
         null,
         best.motive,
         best.culprit.getUniqueId(),
         List.of(best.culprit.getUniqueId()),
         best.targetLabel,
         best.target,
         best.victimId,
         now,
         now + ACT_DELAY_MILLIS,
         false,
         null
      );
      this.incidents.add(incident);
      this.lastCrimeAt.put(polity.id(), now);
      this.noticeStart(incident, world, best.culprit, now);
   }

   private void updateIncidents(Polity polity, World world, Location center, long now) {
      Iterator<Incident> iterator = this.incidents.iterator();

      while (iterator.hasNext()) {
         Incident inc = iterator.next();
         if (inc.polityId != polity.id()) {
            continue;
         }

         if (now - inc.startedAt > INCIDENT_TIMEOUT_MILLIS) {
            iterator.remove();
            continue;
         }

         Villager leader = this.entity(inc.leaderId);
         if (leader == null || leader.isDead() || !world.equals(leader.getWorld())) {
            iterator.remove();
            continue;
         }

         if (inc.act == Act.ASSAULT || inc.act == Act.MANSLAUGHTER) {
            Villager victim = inc.victimId == null ? null : this.entity(inc.victimId);
            if (victim == null || victim.isDead()) {
               iterator.remove();
               continue;
            }

            inc.target = victim.getLocation();
         }

         for (UUID member : inc.crew) {
            Villager v = this.entity(member);
            if (v != null && !v.isDead() && world.equals(v.getWorld())) {
               this.drive(v, inc.target, now);
            }
         }

         double distanceSq = leader.getLocation().distanceSquared(inc.target);
         if (now >= inc.executeAt && distanceSq <= 25.0) {
            this.execute(inc, polity, world, leader, now);
            iterator.remove();
         } else if (now >= inc.executeAt + 12000L) {
            iterator.remove();
         }
      }
   }

   private void drive(Villager v, Location target, long now) {
      long last = this.lastDriveAt.getOrDefault(v.getUniqueId(), 0L);
      if (now - last >= DRIVE_INTERVAL_MILLIS) {
         this.lastDriveAt.put(v.getUniqueId(), now);
         if (v.getLocation().distanceSquared(target) > 6.25) {
            v.getPathfinder().moveTo(target, 0.62);
         }
      }

      if (v.getWorld() != null && now % 400L < 130L) {
         v.getWorld().spawnParticle(Particle.SMOKE, v.getLocation().add(0.0, 0.15, 0.0), 1, 0.18, 0.05, 0.18, 0.004);
      }
   }

   private boolean hasActiveIncident(long polityId) {
      for (Incident inc : this.incidents) {
         if (inc.polityId == polityId) {
            return true;
         }
      }

      return false;
   }

   private Candidate pickIndividual(Polity polity, World world, Location center, List<Villager> citizens, SettlementState state, long now) {
      Candidate best = null;

      for (Villager v : citizens) {
         if (v == null || v.isDead() || !v.isAdult()) {
            continue;
         }

         if (this.roles.isFugitive(v) || this.crimeResponse != null && this.crimeResponse.isWantedVillager(v.getUniqueId())) {
            continue;
         }

         if (this.isParticipant(polity.id(), v.getUniqueId())) {
            continue;
         }

         Candidate candidate = this.bestIdeaFor(polity, world, center, v, state, citizens, now);
         if (candidate != null && (best == null || candidate.pressure > best.pressure
            || candidate.pressure == best.pressure && candidate.culprit.getUniqueId().compareTo(best.culprit.getUniqueId()) < 0)) {
            best = candidate;
         }
      }

      return best != null && best.pressure >= MIN_PRESSURE ? best : null;
   }

   private Candidate bestIdeaFor(
      Polity polity, World world, Location center, Villager v, SettlementState state, List<Villager> citizens, long now
   ) {
      CitizenTrait trait = this.roles.getOrCreateTrait(v);
      boolean lawful = trait == CitizenTrait.LAWFUL;
      boolean violent = trait == CitizenTrait.HOTHEAD || trait == CitizenTrait.RECKLESS;
      int grudge = this.roles.grudgeLevel(v);
      boolean homeless = this.vanillaScanner != null && this.vanillaScanner.isHomeless(v.getUniqueId());
      int unrest = state.unrest();
      int approval = state.approval();
      int tax = state.taxRate();
      int stored = state.wood() + state.stone() + state.iron();
      boolean watched = this.hasDefender(world, polity.id(), v.getLocation(), 14.0)
         || this.construction.countCompleted(polity.id(), "watchtower") > 0
         || this.construction.countCompleted(polity.id(), "town-gate-keep") > 0;
      Candidate best = null;

      if (state.food() <= 10) {
         Location chest = this.nearestContainer(world, polity, v.getLocation(), ContainerRole.GRANARY);
         if (chest != null) {
            int pressure = 30 + (12 - Math.min(12, state.food())) * 4 - (lawful ? 20 : 0);
            best = better(best, new Candidate(v, Act.THEFT, state.food() <= 4 ? OffenseType.ROBBERY : OffenseType.PETTY_THEFT, pressure, "Hunger (food " + state.food() + " of " + Math.max(12, citizens.size() / 2) + " needed)", chest, null, "the granary"));
         }
      }

      if (grudge >= 5 && citizens.size() >= 3 && (unrest >= 25 || approval < 60 || violent)) {
         Villager victim = nearestOtherCitizen(v, citizens, 20.0);
         if (victim != null && !this.roles.isFugitive(victim) && !this.roles.hasRole(victim, dev.politycraft.model.RoleType.MILITIA, polity.id())) {
            int pressure = grudge * 6 + (violent ? 8 : 0) + (unrest >= 30 ? 8 : 0) - (lawful ? 40 : 0);
            OffenseType offense = trait.allowsManslaughter(grudge) && unrest >= 40 ? OffenseType.MANSLAUGHTER : OffenseType.ASSAULT;
            String victimName = victim.getCustomName() != null ? victim.getCustomName() : "a neighbour";
            best = better(best, new Candidate(v, offense == OffenseType.MANSLAUGHTER ? Act.MANSLAUGHTER : Act.ASSAULT, offense, pressure, "Grudge against " + victimName + " (lvl " + grudge + ")", victim.getLocation(), victim.getUniqueId(), victimName));
         }
      }

      int grievance = 0;
      if (unrest >= 20) {
         grievance += unrest;
      }

      if (tax >= 14 && approval < 65) {
         grievance += (tax - 12) * 3;
      }

      if (approval < 50) {
         grievance += 50 - approval;
      }

      if (homeless) {
         grievance += 12;
      }

      if (grievance > 0 && !lawful) {
         if (violent && unrest >= 45 && now - this.lastArsonAt.getOrDefault(polity.id(), 0L) >= ARSON_COOLDOWN_MILLIS) {
            BuildFootprint target = this.pickBurnTarget(polity, world, v.getLocation());
            if (target != null) {
               Location spot = new Location(world, target.centerX(), target.baseY(), target.centerZ());
               best = better(best, new Candidate(v, Act.ARSON, OffenseType.ARSON, grievance + 24, "Spite over " + this.grievanceLabel(unrest, tax, approval), spot, null, this.blueprintLabel(target.blueprint())));
            }
         }

         if (grievance >= 14) {
            Location fixture = this.nearestFixture(polity, world, v.getLocation());
            if (fixture != null) {
               best = better(best, new Candidate(v, Act.VANDALISM, OffenseType.VANDALISM, grievance - 8, this.grievanceLabel(unrest, tax, approval), fixture, null, "the town fixtures"));
            }
         }
      }

      if (!lawful && stored >= 50 && !watched) {
         Location chest = this.nearestContainer(world, polity, v.getLocation(), ContainerRole.WAREHOUSE);
         if (chest != null) {
            int pressure = 14 + Math.min(18, stored / 10) + (trait == CitizenTrait.SHREWD ? 10 : 0) + unrest / 4;
            best = better(best, new Candidate(v, Act.ROBBERY, OffenseType.ROBBERY, pressure, "Unwatched stores (" + stored + " stock)", chest, null, "the storehouse"));
         }
      }

      if (homeless && state.food() >= 12) {
         Location chest = this.nearestContainer(world, polity, v.getLocation(), null);
         if (chest != null) {
            int pressure = 16 + (approval < 70 ? 10 : 0) - (lawful ? 20 : 0);
            best = better(best, new Candidate(v, Act.THEFT, OffenseType.PETTY_THEFT, pressure, "Homeless and resentful", chest, null, "the stores"));
         }
      }

      return best;
   }

   private static Candidate better(Candidate current, Candidate next) {
      return current == null || next.pressure > current.pressure ? next : current;
   }

   private boolean startRingAction(Polity polity, World world, Location center, List<Villager> citizens, SettlementState state, long now) {
      Ring ring = this.rings.get(polity.id());
      if (ring == null) {
         if (citizens.size() < 10 || (state.unrest() < 20 && state.approval() >= 65)) {
            return false;
         }

         List<Villager> gang = new ArrayList<>();

         for (Villager c : citizens) {
            if (c.isDead() || !c.isAdult() || this.roles.isFugitive(c) || this.roles.getOrCreateTrait(c) == CitizenTrait.LAWFUL) {
               continue;
            }

            if (this.crimeResponse != null && this.crimeResponse.isWantedVillager(c.getUniqueId())) {
               continue;
            }

            gang.add(c);
         }

         if (gang.size() < 3) {
            return false;
         }

         gang.sort(
            Comparator.<Villager>comparingDouble(c -> this.roles.getOrCreateTrait(c).offenseWeight() * 10.0 + this.roles.grudgeLevel(c))
               .reversed()
               .thenComparing(c -> c.getUniqueId().toString())
         );
         List<Villager> core = new ArrayList<>(gang.subList(0, Math.min(3, gang.size())));
         List<UUID> ids = new ArrayList<>();

         for (Villager member : core) {
            ids.add(member.getUniqueId());
         }

         String name = this.ringName(polity, core.get(0));
         ring = new Ring(ids.get(0), ids, name);
         this.rings.put(polity.id(), ring);
      }

      List<UUID> alive = new ArrayList<>();
      List<Villager> present = new ArrayList<>();

      for (UUID id : ring.members) {
         Villager member = this.entity(id);
         if (member != null && !member.isDead()) {
            alive.add(id);
            if (world.equals(member.getWorld())) {
               present.add(member);
            }
         }
      }

      ring.members.removeIf(id -> !alive.contains(id));
      if (ring.members.size() < 3 || present.size() < 2) {
         this.rings.remove(polity.id());
         return false;
      }

      Villager leader = this.entity(ring.leaderId);
      if (leader == null || leader.isDead()) {
         leader = present.get(0);
         ring.leaderId = leader.getUniqueId();
      }

      if (now - this.lastRingActAt.getOrDefault(polity.id(), 0L) < RING_COOLDOWN_MILLIS) {
         return false;
      }

      int treasury = polity.treasury() >= 30L ? 1 : 0;
      int stock = state.wood() + state.stone() + state.iron() + state.food();
      Act act;
      Location target;
      String label;
      OffenseType leaderOffense;
      OffenseType crewOffense;
      String motive;

      if (treasury == 1) {
         act = Act.EXTORTION;
         leaderOffense = OffenseType.EXTORTION;
         crewOffense = OffenseType.CONSPIRACY;
         Location seat = this.nearestSeat(polity, world, leader.getLocation());
         target = seat != null ? seat : center;
         label = seat != null ? "the seat of government" : "the town square";
         motive = "Protection racket (" + ring.name + ")";
      } else if (stock >= 40) {
         act = Act.HEIST;
         leaderOffense = OffenseType.ORGANIZED_CRIME;
         crewOffense = OffenseType.CONSPIRACY;
         Location chest = this.nearestContainer(world, polity, leader.getLocation(), ContainerRole.WAREHOUSE);
         if (chest == null) {
            chest = this.nearestContainer(world, polity, leader.getLocation(), null);
         }

         if (chest == null) {
            return false;
         }

         target = chest;
         label = "the storehouse";
         motive = "Organized heist (" + ring.name + ")";
      } else {
         return false;
      }

      Incident incident = new Incident(
         polity.id(), act, leaderOffense, crewOffense, motive, ring.leaderId, List.copyOf(ring.members), label, target, null, now, now + ACT_DELAY_MILLIS + 1500L, true, ring.name
      );
      this.incidents.add(incident);
      this.lastRingActAt.put(polity.id(), now);
      this.lastCrimeAt.put(polity.id(), now);
      this.recordCrime(polity, "NPC_GANG", "ring", ring.name, "members", String.valueOf(ring.members.size()), "target", label);
      world.playSound(leader.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 0.55F, 0.65F);
      return true;
   }

   private String ringName(Polity polity, Villager leader) {
      String surname = this.roles.getFamilySurname(leader);
      if (surname == null || surname.isBlank()) {
         String full = leader.getCustomName() != null ? leader.getCustomName() : "the Alley";
         String[] parts = full.split(" ");
         surname = parts.length >= 2 ? parts[parts.length - 1] : full;
      }

      return "The " + surname + " Ring";
   }

   private void noticeStart(Incident inc, World world, Villager suspect, long now) {
      String name = suspect.getCustomName() != null ? suspect.getCustomName() : "A villager";
      this.recordCrime(this.registry.byId(inc.polityId).orElse(null), "NPC_SIGHTING", "name", name, "target", inc.targetLabel, "motive", inc.motive);
   }

   private void execute(Incident inc, Polity polity, World world, Villager leader, long now) {
      boolean success = switch (inc.act) {
         case THEFT -> this.commitTheft(inc, polity, world, 8, true);
         case ROBBERY -> this.commitTheft(inc, polity, world, 10, false);
         case VANDALISM -> this.commitVandalism(inc, world);
         case ARSON -> this.commitArson(inc, polity, world, now);
         case ASSAULT, MANSLAUGHTER -> this.commitAssault(inc, world, leader);
         case EXTORTION -> this.commitExtortion(inc, polity, world);
         case HEIST -> this.commitHeist(inc, polity, world);
      };

      if (!success) {
         return;
      }

      if ((inc.act == Act.ASSAULT || inc.act == Act.MANSLAUGHTER) && inc.leaderId != null) {
         Villager attacker = this.entity(inc.leaderId);
         if (attacker != null) {
            this.roles.setGrudge(attacker, Math.max(0, this.roles.grudgeLevel(attacker) - 4));
         }
      }

      Location where = inc.target;

      for (UUID member : inc.crew) {
         Villager v = this.entity(member);
         if (v != null && !v.isDead()) {
            OffenseType offense = member.equals(inc.leaderId) ? inc.leaderOffense : inc.crewOffense != null ? inc.crewOffense : inc.leaderOffense;
            if (offense != null && this.crimeResponse != null) {
               this.crimeResponse.reportVillagerCrime(polity, v, offense, v.getLocation(), inc.motive);
            }
         }
      }

      world.playSound(where, Sound.BLOCK_BELL_USE, 1.1F, 0.8F);
   }

   private boolean commitTheft(Incident inc, Polity polity, World world, int max, boolean preferFood) {
      SettlementState state = this.settlements.get(polity);
      String resource = preferFood ? "food" : this.richestResource(state);
      int available = state.resource(resource);
      int amount = Math.min(max, available);
      if (amount <= 0) {
         return false;
      }

      boolean taken;
      try {
         taken = this.storage.withdraw(polity, resource, amount);
      } catch (Exception exception) {
         return false;
      }

      if (taken) {
         this.fxSteal(world, inc.target);
         this.recordCrime(polity, "NPC_THEFT", "name", this.culpritName(inc), "amount", String.valueOf(amount), "resource", resource, "target", inc.targetLabel, "motive", inc.motive);
      }

      return taken;
   }

   private boolean commitHeist(Incident inc, Polity polity, World world) {
      SettlementState state = this.settlements.get(polity);
      int taken = 0;
      String[] resources = {"food", "wood", "stone"};

      for (String resource : resources) {
         int amount = Math.min(6, state.resource(resource));
         if (amount > 0) {
            try {
               if (this.storage.withdraw(polity, resource, amount)) {
                  taken += amount;
               }
            } catch (Exception ignored) {
            }
         }
      }

      if (taken <= 0) {
         return false;
      }

      this.fxSteal(world, inc.target);
      this.recordCrime(polity, "NPC_HEIST", "ring", String.valueOf(inc.ringName), "amount", String.valueOf(taken), "target", inc.targetLabel);
      return true;
   }

   private boolean commitExtortion(Incident inc, Polity polity, World world) {
      long treasury = polity.treasury();
      if (treasury < 20L) {
         return false;
      }

      long amount = Math.min(40L, Math.max(8L, treasury / 10L));
      if (this.economy != null) {
         this.economy.addTreasury(polity, -amount);
      } else {
         return false;
      }

      world.playSound(inc.target, Sound.ENTITY_PIGLIN_ADMIRING_ITEM, 0.9F, 0.8F);
      world.spawnParticle(Particle.HAPPY_VILLAGER, inc.target.clone().add(0.0, 1.5, 0.0), 10, 0.5, 0.4, 0.5, 0.02);
      this.recordCrime(polity, "NPC_EXTORTION", "ring", String.valueOf(inc.ringName), "coins", String.valueOf(amount));
      return true;
   }

   private boolean commitAssault(Incident inc, World world, Villager leader) {
      Villager victim = inc.victimId == null ? null : this.entity(inc.victimId);
      if (victim == null || victim.isDead() || !victim.getWorld().equals(world)) {
         return false;
      }

      if (leader.getLocation().distanceSquared(victim.getLocation()) > 49.0) {
         return false;
      }

      boolean lethal = inc.act == Act.MANSLAUGHTER;
      leader.swingMainHand();
      victim.damage(lethal ? Math.max(4.0, victim.getHealth() + 1.0) : 2.5, leader);
      world.spawnParticle(Particle.DAMAGE_INDICATOR, victim.getEyeLocation(), 8, 0.3, 0.3, 0.3, 0.05);
      world.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1.0F, 0.9F);
      Polity polity = this.registry.byId(inc.polityId).orElse(null);
      String victimName = victim.getCustomName() != null ? victim.getCustomName() : "a neighbour";

      if (lethal) {
         this.roles.setFugitive(leader, true);
         this.roles.addGrudge(leader, 2);
      }

      if (polity != null) {
         this.recordCrime(polity, assaultCrimeCode(lethal), "name", this.culpritName(inc), "victim", victimName, "motive", inc.motive);
      }

      return true;
   }

   private boolean commitVandalism(Incident inc, World world) {
      Location t = inc.target;
      int broken = 0;

      for (int dx = -2; dx <= 2 && broken < 3; dx++) {
         for (int dz = -2; dz <= 2 && broken < 3; dz++) {
            for (int dy = 0; dy <= 2 && broken < 3; dy++) {
               Block b = world.getBlockAt(t.getBlockX() + dx, t.getBlockY() + dy, t.getBlockZ() + dz);
               if (isVandalTarget(b.getType())) {
                  b.setType(Material.AIR, false);
                  if (this.construction != null) {
                     this.construction.queueRepair(b.getLocation(), 20000L);
                  }

                  world.spawnParticle(Particle.CRIT, b.getLocation().add(0.5, 0.5, 0.5), 8, 0.25, 0.25, 0.25, 0.05);
                  world.playSound(b.getLocation(), Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 0.8F, 1.1F);
                  broken++;
               }
            }
         }
      }

      Polity polity = this.registry.byId(inc.polityId).orElse(null);
      if (polity != null && broken > 0) {
         this.recordCrime(polity, "NPC_VANDALISM", "name", this.culpritName(inc), "broken", String.valueOf(broken), "target", inc.targetLabel, "motive", inc.motive);
      }

      return broken > 0;
   }

   private boolean commitArson(Incident inc, Polity polity, World world, long now) {
      Location t = inc.target;
      BuildFootprint fp = this.footprintAt(polity, t);
      int minX = fp != null ? fp.minX() : t.getBlockX() - 4;
      int maxX = fp != null ? fp.maxX() : t.getBlockX() + 4;
      int minZ = fp != null ? fp.minZ() : t.getBlockZ() - 4;
      int maxZ = fp != null ? fp.maxZ() : t.getBlockZ() + 4;
      int minY = fp != null ? Math.max(world.getMinHeight(), fp.baseY()) : t.getBlockY();
      int maxY = fp != null ? Math.min(world.getMaxHeight() - 1, fp.baseY() + 24) : t.getBlockY() + 5;
      int lit = 0;

      for (int x = minX; x <= maxX && lit < 3; x++) {
         for (int z = minZ; z <= maxZ && lit < 3; z++) {
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
               continue;
            }

            for (int y = minY; y <= maxY && lit < 3; y++) {
               Block b = world.getBlockAt(x, y, z);
               Block above = b.getRelative(0, 1, 0);
               if (isFlammable(b.getType()) && above.getType().isAir() && lit < 3) {
                  above.setType(Material.FIRE, false);
                  if (this.construction != null) {
                     this.construction.queueRepair(b.getLocation(), 25000L);
                  }

                  world.playSound(above.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, 1.0F, 0.9F);
                  world.spawnParticle(Particle.FLAME, above.getLocation().add(0.5, 0.3, 0.5), 8, 0.3, 0.2, 0.3, 0.02);
                  world.spawnParticle(Particle.LARGE_SMOKE, above.getLocation().add(0.5, 0.6, 0.5), 6, 0.3, 0.3, 0.3, 0.02);
                  lit++;
               }
            }
         }
      }

      if (lit > 0) {
         this.lastArsonAt.put(polity.id(), now);
         this.recordCrime(polity, "NPC_ARSON", "name", this.culpritName(inc), "tiles", String.valueOf(lit), "target", inc.targetLabel, "motive", inc.motive);
         world.playSound(t, Sound.ENTITY_BLAZE_SHOOT, 1.2F, 0.7F);
      }

      return lit > 0;
   }

   private void fxSteal(World world, Location where) {
      world.playSound(where, Sound.ENTITY_ITEM_PICKUP, 0.9F, 0.7F);
      world.spawnParticle(Particle.CLOUD, where.clone().add(0.0, 0.8, 0.0), 10, 0.35, 0.3, 0.35, 0.02);
      world.spawnParticle(Particle.SMOKE, where.clone().add(0.0, 0.6, 0.0), 8, 0.3, 0.3, 0.3, 0.01);
   }

   private void recordCrime(Polity polity, String code, String... keyValues) {
      if (polity != null && this.store != null) {
         this.store.logEvent(polity.id(), code, eventPayload(keyValues));
      }
   }

   public static String eventPayload(String... keyValues) {
      StringBuilder sb = new StringBuilder();

      for (int i = 0; i + 1 < keyValues.length; i += 2) {
         if (i > 0) {
            sb.append(' ');
         }

         sb.append(keyValues[i]).append('=').append(keyValues[i + 1] == null ? "" : keyValues[i + 1]);
      }

      return sb.toString();
   }

   public static String assaultCrimeCode(boolean lethal) {
      return lethal ? "NPC_MURDER" : "NPC_ASSAULT";
   }

   private String culpritName(Incident inc) {
      Villager v = this.entity(inc.leaderId);
      if (v != null && v.getCustomName() != null) {
         return v.getCustomName();
      }

      return inc.organized && inc.ringName != null ? inc.ringName : "A villager";
   }

   private String richestResource(SettlementState state) {
      String resource = "food";
      int amount = state.food();

      if (state.wood() > amount) {
         resource = "wood";
         amount = state.wood();
      }

      if (state.stone() > amount) {
         resource = "stone";
         amount = state.stone();
      }

      if (state.iron() > amount) {
         resource = "iron";
      }

      return resource;
   }

   private String grievanceLabel(int unrest, int tax, int approval) {
      if (tax >= 14 && approval < 65) {
         return "crushing taxes (" + tax + "%)";
      } else if (unrest >= 20) {
         return "unrest (" + unrest + "%)";
      } else {
         return "low approval (" + approval + "%)";
      }
   }

   private String blueprintLabel(String blueprint) {
      String[] words = blueprint.replace('-', ' ').split(" ");
      StringBuilder out = new StringBuilder();

      for (String word : words) {
         if (!word.isEmpty()) {
            if (out.length() > 0) {
               out.append(' ');
            }

            out.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
         }
      }

      return out.toString();
   }

   private boolean hasDefender(World world, long polityId, Location near, double radius) {
      for (org.bukkit.entity.Entity e : world.getNearbyEntities(near, radius, radius, radius)) {
         if (e instanceof Villager villager
            && !villager.isDead()
            && (this.roles.hasRole(villager, dev.politycraft.model.RoleType.MILITIA, polityId)
               || this.roles.hasRole(villager, dev.politycraft.model.RoleType.HORSE_GUARD, polityId))) {
            return true;
         }
      }

      return false;
   }

   private Location nearestContainer(World world, Polity polity, Location near, ContainerRole role) {
      return this.storage.findNearestContainer(world, polity.id(), near, role).or(() -> role != null ? this.storage.findNearestContainer(world, polity.id(), near, null) : java.util.Optional.empty()).orElse(null);
   }

   private Location nearestFixture(Polity polity, World world, Location near) {
      Location best = null;
      double bestDist = Double.MAX_VALUE;
      Set<String> fixtures = Set.of("street-lamp", "notice-kiosk", "market-stall", "well-fountain", "town-square", "granary", "lumberyard");

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (!fp.completed() || !fixtures.contains(fp.blueprint())) {
            continue;
         }

         Location loc = new Location(world, fp.centerX(), fp.baseY(), fp.centerZ());
         double dist = loc.distanceSquared(near);
         if (dist < bestDist) {
            bestDist = dist;
            best = loc;
         }
      }

      return best;
   }

   private Location nearestSeat(Polity polity, World world, Location near) {
      Location best = null;
      double bestDist = Double.MAX_VALUE;
      Set<String> seats = Set.of("town-hall", "council-hall", "senate-chamber", "palace-keep", "courthouse", "leader-house", "leader-villa", "leader-estate", "treasury-hall", "trade-hall");

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (!fp.completed() || !seats.contains(fp.blueprint())) {
            continue;
         }

         Location loc = new Location(world, fp.centerX(), fp.baseY(), fp.centerZ());
         double dist = loc.distanceSquared(near);
         if (dist < bestDist) {
            bestDist = dist;
            best = loc;
         }
      }

      if (best != null) {
         return best;
      }

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (fp.completed() && fp.blueprint().equals("grand-plaza")) {
            return new Location(world, fp.centerX(), fp.baseY(), fp.centerZ());
         }
      }

      return null;
   }

   private BuildFootprint footprintAt(Polity polity, Location at) {
      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (fp.completed() && fp.centerX() == at.getBlockX() && fp.centerZ() == at.getBlockZ() && fp.baseY() == at.getBlockY()) {
            return fp;
         }
      }

      return null;
   }

   private BuildFootprint pickBurnTarget(Polity polity, World world, Location near) {
      BuildFootprint best = null;
      double bestDist = Double.MAX_VALUE;

      for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
         if (!fp.completed() || fp.minX() > fp.maxX()) {
            continue;
         }

         String bp = fp.blueprint();
         if (bp.endsWith("-wall") || bp.equals("palisade") || bp.equals("gatehouse") || bp.equals("town-gate-keep") || bp.equals("town-entrance") || bp.equals("border-post") || bp.equals("street-lamp") || bp.equals("well-fountain") || bp.equals("farm-plot") || bp.equals("apiary-garden") || bp.equals("grand-plaza") || bp.equals("town-square") || bp.equals("memorial-obelisk") || bp.equals("viewing-platform") || bp.equals("dock-pier") || bp.equals("training-yard") || bp.equals("stable-post") || bp.equals("granary-mill")) {
            continue;
         }

         if (BlueprintPlanner.cost(bp).getOrDefault("wood", 0) < 12) {
            continue;
         }

         Location loc = new Location(world, fp.centerX(), fp.baseY(), fp.centerZ());
         double dist = loc.distanceSquared(near);
         if (dist < bestDist) {
            bestDist = dist;
            best = fp;
         }
      }

      return best;
   }

   private Villager entity(UUID id) {
      if (id == null) {
         return null;
      }

      org.bukkit.entity.Entity e = this.plugin.getServer().getEntity(id);
      return e instanceof Villager v ? v : null;
   }

   private static Villager nearestOtherCitizen(Villager self, List<Villager> citizens, double maxDist) {
      Villager best = null;
      double bestSq = maxDist * maxDist;

      for (Villager v : citizens) {
         if (!v.equals(self) && !v.isDead() && v.isAdult()) {
            double d = v.getLocation().distanceSquared(self.getLocation());
            if (d < bestSq) {
               bestSq = d;
               best = v;
            }
         }
      }

      return best;
   }

   private static boolean isFlammable(Material m) {
      if (m == Material.CHEST || m == Material.BARREL || m == Material.LECTERN || Tag.ALL_SIGNS.isTagged(m)) {
         return false;
      }

      return Tag.PLANKS.isTagged(m)
         || Tag.WOODEN_SLABS.isTagged(m)
         || Tag.WOODEN_STAIRS.isTagged(m)
         || Tag.WOODEN_FENCES.isTagged(m)
         || Tag.FENCES.isTagged(m)
         || Tag.WOOL.isTagged(m)
         || m == Material.HAY_BLOCK || Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m);
   }

   private static boolean isVandalTarget(Material m) {
      return m == Material.LANTERN
         || m == Material.SOUL_LANTERN
         || m == Material.FLOWER_POT
         || m == Material.GLASS
         || m == Material.GLASS_PANE
         || Tag.FENCES.isTagged(m)
         || Tag.ALL_SIGNS.isTagged(m)
         || Tag.DOORS.isTagged(m);
   }

   private record Candidate(Villager culprit, Act act, OffenseType offense, int pressure, String motive, Location target, UUID victimId, String targetLabel) {
   }

   private static final class Ring {
      UUID leaderId;
      final List<UUID> members = new ArrayList<>();
      final String name;

      Ring(UUID leaderId, List<UUID> members, String name) {
         this.leaderId = leaderId;
         this.members.addAll(members);
         this.name = name;
      }
   }

   private static final class Incident {
      final long polityId;
      final Act act;
      final OffenseType leaderOffense;
      final OffenseType crewOffense;
      final String motive;
      final UUID leaderId;
      final List<UUID> crew;
      final String targetLabel;
      Location target;
      final UUID victimId;
      final long startedAt;
      final long executeAt;
      final boolean organized;
      final String ringName;

      Incident(
         long polityId,
         Act act,
         OffenseType leaderOffense,
         OffenseType crewOffense,
         String motive,
         UUID leaderId,
         List<UUID> crew,
         String targetLabel,
         Location target,
         UUID victimId,
         long startedAt,
         long executeAt,
         boolean organized,
         String ringName
      ) {
         this.polityId = polityId;
         this.act = act;
         this.leaderOffense = leaderOffense;
         this.crewOffense = crewOffense;
         this.motive = motive;
         this.leaderId = leaderId;
         this.crew = new ArrayList<>(crew);
         this.targetLabel = targetLabel;
         this.target = target;
         this.victimId = victimId;
         this.startedAt = startedAt;
         this.executeAt = executeAt;
         this.organized = organized;
         this.ringName = ringName;
      }
   }
}
