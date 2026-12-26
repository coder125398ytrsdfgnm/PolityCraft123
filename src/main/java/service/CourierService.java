package dev.politycraft.service;

import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.Polity;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.TradeRoute;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Donkey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class CourierService implements Listener {
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final StorageService storage;
   private final RelationsLedger relations;
   private final RoleService roles;
   private final ChunkTicketManager tickets;
   private final NamespacedKey routeIdKey;
   private final NamespacedKey sourceKey;
   private final NamespacedKey targetKey;
   private final NamespacedKey resourceKey;
   private final NamespacedKey amountKey;
   private final NamespacedKey packIdKey;
   private final NamespacedKey escortIdKey;
   private final NamespacedKey packRouteKey;
   private final NamespacedKey packSourceKey;
   private final NamespacedKey packTargetKey;
   private final NamespacedKey stageKey;
   private final Map<UUID, Long> lastPathRequest = new HashMap<>();
   private final Map<UUID, Location> lastPackPath = new HashMap<>();
   private final Map<UUID, Location> lastEscortPath = new HashMap<>();
   private final Set<UUID> activeCouriers = ConcurrentHashMap.newKeySet();
   private TradeRouteService routeService;
   private EconomyService economy;
   private ConstructionService construction;
   private long tick;

   public CourierService(
      JavaPlugin plugin,
      PolityRegistry registry,
      SettlementLedger settlements,
      StorageService storage,
      RelationsLedger relations,
      RoleService roles,
      ChunkTicketManager tickets
   ) {
      this.plugin = plugin;
      this.registry = registry;
      this.settlements = settlements;
      this.storage = storage;
      this.relations = relations;
      this.roles = roles;
      this.tickets = tickets;
      this.routeIdKey = new NamespacedKey(plugin, "courier_route_id");
      this.sourceKey = new NamespacedKey(plugin, "courier_source");
      this.targetKey = new NamespacedKey(plugin, "courier_target");
      this.resourceKey = new NamespacedKey(plugin, "courier_resource");
      this.amountKey = new NamespacedKey(plugin, "courier_amount");
      this.packIdKey = new NamespacedKey(plugin, "caravan_pack_id");
      this.escortIdKey = new NamespacedKey(plugin, "caravan_escort_id");
      this.packRouteKey = new NamespacedKey(plugin, "pack_route_id");
      this.packSourceKey = new NamespacedKey(plugin, "pack_source_id");
      this.packTargetKey = new NamespacedKey(plugin, "pack_target_id");
      this.stageKey = new NamespacedKey(plugin, "caravan_stage");
   }

   public void attachRouteService(TradeRouteService routeService) {
      this.routeService = routeService;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public void setConstruction(ConstructionService construction) {
      this.construction = construction;
   }

   public boolean isBusy(Villager courier) {
      return courier.getPersistentDataContainer().has(this.targetKey, PersistentDataType.LONG);
   }

   public String carryingResourceOf(Villager courier) {
      return (String)courier.getPersistentDataContainer().get(this.resourceKey, PersistentDataType.STRING);
   }

   public boolean isTradeDonkey(Entity entity) {
      return entity != null && entity.getPersistentDataContainer().has(this.packRouteKey, PersistentDataType.LONG);
   }

   public Long tradeDonkeyRouteId(Entity entity) {
      return entity == null ? null : (Long)entity.getPersistentDataContainer().get(this.packRouteKey, PersistentDataType.LONG);
   }

   public Long tradeDonkeySourceId(Entity entity) {
      return entity == null ? null : (Long)entity.getPersistentDataContainer().get(this.packSourceKey, PersistentDataType.LONG);
   }

   public boolean isCaravanCourier(Entity entity) {
      return entity instanceof Villager v && this.isBusy(v);
   }

   public Long courierSourceId(Entity entity) {
      return entity == null ? null : (Long)entity.getPersistentDataContainer().get(this.sourceKey, PersistentDataType.LONG);
   }

   public void reportCaravanRaided(Entity entity) {
      if (entity != null && this.routeService != null) {
         Long routeId = this.tradeDonkeyRouteId(entity);
         if (routeId == null) {
            routeId = (Long)entity.getPersistentDataContainer().get(this.routeIdKey, PersistentDataType.LONG);
         }

         if (routeId != null) {
            this.routeService.markRaided(routeId);
         }
      }
   }

   public boolean dispatch(
      long routeId, Villager courier, Polity source, Polity target, String resource, int amount, Material cargoMaterial, boolean sendEscort
   ) {
      if (source.worldId().equals(target.worldId())
         && courier.getWorld().getUID().equals(source.worldId())
         && !this.relations.isAtWar(source.id(), target.id())) {
         PersistentDataContainer data = courier.getPersistentDataContainer();
         if (data.has(this.targetKey, PersistentDataType.LONG)) {
            return false;
         }

         World world = courier.getWorld();
         Location targetHub = this.marketHub(target, world);
         Location sourceExit = this.nearestEntrance(source, world, targetHub);
         int initialStage = sourceExit != null ? 0 : (this.nearestEntrance(target, world, courier.getLocation()) != null ? 1 : 2);

         Location initialWaypoint = switch (initialStage) {
            case 0 -> sourceExit;
            case 1 -> this.nearestEntrance(target, world, courier.getLocation());
            default -> targetHub;
         };
         data.set(this.routeIdKey, PersistentDataType.LONG, routeId);
         data.set(this.sourceKey, PersistentDataType.LONG, source.id());
         data.set(this.targetKey, PersistentDataType.LONG, target.id());
         data.set(this.resourceKey, PersistentDataType.STRING, resource);
         data.set(this.amountKey, PersistentDataType.INTEGER, amount);
         data.set(this.stageKey, PersistentDataType.INTEGER, initialStage);
         Location packSpot = safePackSpot(world, courier.getLocation());
         Animals packAnimal = (Animals)world.spawn(packSpot, Donkey.class, d -> {
            d.setAdult();
            d.setTamed(true);
            d.setCarryingChest(true);
            d.setCustomName(source.name() + " Trade Donkey");
            d.setCustomNameVisible(true);
            d.getInventory().addItem(new ItemStack[]{new ItemStack(cargoMaterial, Math.min(64, amount))});
            d.setLeashHolder(courier);
         });
         PersistentDataContainer packData = packAnimal.getPersistentDataContainer();
         packData.set(this.packRouteKey, PersistentDataType.LONG, routeId);
         packData.set(this.packSourceKey, PersistentDataType.LONG, source.id());
         packData.set(this.packTargetKey, PersistentDataType.LONG, target.id());
         data.set(this.packIdKey, PersistentDataType.STRING, packAnimal.getUniqueId().toString());
         double speed = this.caravanSpeed(source.id(), target.id());
         if (sendEscort) {
            Villager escort = world.getNearbyEntities(courier.getLocation(), 32.0, 12.0, 32.0)
               .stream()
               .filter(Villager.class::isInstance)
               .map(Villager.class::cast)
               .filter(v -> !v.equals(courier) && this.roles.hasRole(v, RoleType.MILITIA, source.id()))
               .findFirst()
               .orElse(null);
            if (escort != null) {
               data.set(this.escortIdKey, PersistentDataType.STRING, escort.getUniqueId().toString());
               escort.getPathfinder().moveTo(courier.getLocation(), speed);
            }
         }

         this.tickets.updateCorridor(routeId, world.getUID(), courier.getLocation().getBlockX() >> 4, courier.getLocation().getBlockZ() >> 4);
         courier.getPathfinder().moveTo(initialWaypoint, speed);
         this.lastPathRequest.put(courier.getUniqueId(), this.tick);
         this.activeCouriers.add(courier.getUniqueId());
         return true;
      } else {
         return false;
      }
   }

   private double caravanSpeed(long sourcePolityId, long targetPolityId) {
      double spd = this.construction != null && this.construction.countCompleted(sourcePolityId, "stable-post") > 0 ? 0.64 : 0.54;
      if (this.construction != null && this.construction.countCompleted(sourcePolityId, "guild-hall") > 0) {
         spd += 0.04;
      }

      if (targetPolityId > 0L && this.relations.get(sourcePolityId, targetPolityId).trust() >= 60) {
         spd += 0.05;
      }

      if (this.routeService != null && sourcePolityId > 0L && targetPolityId > 0L && this.routeService.hasRoadBetween(sourcePolityId, targetPolityId)) {
         spd += 0.10;
      }

      return Math.min(0.86, spd);
   }

   public Villager findIdleCourier(World world, Polity polity) {
      Location center = center(polity, world);
      List<Villager> nearby = world.getNearbyEntities(center, 56.0, 20.0, 56.0)
         .stream()
         .filter(Villager.class::isInstance)
         .map(Villager.class::cast)
         .filter(v -> this.roles.polityOf(v).isPresent() && this.roles.polityOf(v).getAsLong() == polity.id())
         .filter(v -> !this.isBusy(v))
         .toList();
      Villager dedicated = nearby.stream().filter(v -> this.roles.hasRole(v, RoleType.COURIER, polity.id())).findFirst().orElse(null);
      return dedicated == null && nearby.size() >= 4
         ? nearby.stream()
            .filter(v -> this.roles.hasRole(v, RoleType.HAULER, polity.id()) || this.roles.hasRole(v, RoleType.FARMER, polity.id()))
            .findFirst()
            .orElse(null)
         : dedicated;
   }

   public void tick() {
      this.tick++;
      if (this.tick == 1L || this.tick % 30L == 0L) {
         for (World world : this.plugin.getServer().getWorlds()) {
            for (Villager v : world.getEntitiesByClass(Villager.class)) {
               if (v.getPersistentDataContainer().has(this.targetKey, PersistentDataType.LONG)) {
                  this.activeCouriers.add(v.getUniqueId());
               }
            }
         }

         this.lastPackPath.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
         this.lastEscortPath.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
         this.lastPathRequest.keySet().removeIf(id -> this.plugin.getServer().getEntity(id) == null);
         if (this.routeService != null) {
            this.reconcileInTransitRoutes();
         }
      }

      if (!this.activeCouriers.isEmpty()) {
         Iterator<UUID> it = this.activeCouriers.iterator();

         while (it.hasNext()) {
            UUID cid = it.next();
            Entity entity = this.plugin.getServer().getEntity(cid);
            if (entity instanceof Villager courier && !courier.isDead() && courier.isValid()) {
               World world = courier.getWorld();
               PersistentDataContainer data = courier.getPersistentDataContainer();
               Long targetId = (Long)data.get(this.targetKey, PersistentDataType.LONG);
               if (targetId == null) {
                  it.remove();
               } else {
                  Long routeId = (Long)data.get(this.routeIdKey, PersistentDataType.LONG);
                  Long sourceId = (Long)data.get(this.sourceKey, PersistentDataType.LONG);
                  String resource = (String)data.get(this.resourceKey, PersistentDataType.STRING);
                  Integer amount = (Integer)data.get(this.amountKey, PersistentDataType.INTEGER);
                  if (sourceId != null && resource != null && amount != null) {
                     Polity target = this.registry.byId(targetId).orElse(null);
                     Polity source = this.registry.byId(sourceId).orElse(null);
                     if (target != null && source != null && !this.relations.isAtWar(sourceId, targetId)) {
                        boolean courierNight = NightRules.isNight(world.getTime());
                        if (!courierNight) {
                           this.syncPackAnimal(world, courier, data);
                           this.syncEscort(world, courier, data);
                        }
                        if (routeId != null) {
                           this.tickets.updateCorridor(routeId, world.getUID(), courier.getLocation().getBlockX() >> 4, courier.getLocation().getBlockZ() >> 4);
                        }

                        int stage = (Integer)data.getOrDefault(this.stageKey, PersistentDataType.INTEGER, 2);
                        Location hub = this.marketHub(target, world);
                        Location waypoint = hub;
                        if (stage == 0) {
                           Location exit = this.nearestEntrance(source, world, hub);
                           if (exit != null && !(courier.getLocation().distanceSquared(exit) <= 144.0)) {
                              waypoint = exit;
                           } else {
                              stage = this.nearestEntrance(target, world, courier.getLocation()) != null ? 1 : 2;
                              data.set(this.stageKey, PersistentDataType.INTEGER, stage);
                           }
                        }

                        if (stage == 1) {
                           Location gate = this.nearestEntrance(target, world, courier.getLocation());
                           if (gate != null && !(courier.getLocation().distanceSquared(gate) <= 196.0)) {
                              waypoint = gate;
                           } else {
                              stage = 2;
                              data.set(this.stageKey, PersistentDataType.INTEGER, stage);
                           }
                        }

                        if (stage >= 2
                           && this.registry.at(courier.getLocation()).filter(target::equals).isPresent()
                           && courier.getLocation().distanceSquared(hub) <= 196.0) {
                           this.deliver(courier, routeId, source, target, resource, amount);
                        } else if (!courierNight && this.tick - this.lastPathRequest.getOrDefault(courier.getUniqueId(), 0L) >= 24L) {
                           courier.getPathfinder().moveTo(waypoint, this.caravanSpeed(sourceId, targetId));
                           this.lastPathRequest.put(courier.getUniqueId(), this.tick);
                        }
                     } else {
                        dropCargo(courier.getLocation(), resource, amount);
                        if (this.routeService != null && routeId != null) {
                           this.routeService.markAborted(routeId, "SUSPENDED");
                        }

                        this.clearRoute(courier, routeId, true);
                     }
                  } else {
                     this.clearRoute(courier, routeId, true);
                  }
               }
            } else if (entity != null) {
               it.remove();
            }
         }
      }
   }

   private void syncPackAnimal(World world, Villager courier, PersistentDataContainer data) {
      String idRaw = (String)data.get(this.packIdKey, PersistentDataType.STRING);
      if (idRaw != null) {
         try {
            if (this.plugin.getServer().getEntity(UUID.fromString(idRaw)) instanceof Mob pack && !pack.isDead()) {
               double distSq = pack.getLocation().distanceSquared(courier.getLocation());
               if (distSq > 9.0) {
                  Location lastDest = this.lastPackPath.get(pack.getUniqueId());
                  if (!pack.getPathfinder().hasPath()
                     || lastDest == null
                     || lastDest.getWorld() != courier.getWorld()
                     || lastDest.distanceSquared(courier.getLocation()) > 16.0) {
                     pack.getPathfinder().moveTo(courier.getLocation(), distSq > 196.0 ? 0.92 : 0.68);
                     this.lastPackPath.put(pack.getUniqueId(), courier.getLocation().clone());
                  }

                  if (distSq > 256.0) {
                     Vector pull = courier.getLocation().toVector().subtract(pack.getLocation().toVector()).setY(0);
                     if (pull.lengthSquared() > 0.1) {
                        pull.normalize().multiply(0.32);
                        pull.setY(pack.getVelocity().getY());
                        pack.setVelocity(pull);
                     }
                  }
               }

               if (!pack.isLeashed() && distSq <= 64.0) {
                  pack.setLeashHolder(courier);
               }
            }
         } catch (IllegalArgumentException var10) {
         }
      }
   }

   private void syncEscort(World world, Villager courier, PersistentDataContainer data) {
      String idRaw = (String)data.get(this.escortIdKey, PersistentDataType.STRING);
      if (idRaw != null) {
         try {
            if (this.plugin.getServer().getEntity(UUID.fromString(idRaw)) instanceof Villager escort
               && !escort.isDead()
               && escort.getLocation().distanceSquared(courier.getLocation()) > 16.0) {
               Location lastDest = this.lastEscortPath.get(escort.getUniqueId());
               if (!escort.getPathfinder().hasPath()
                  || lastDest == null
                  || lastDest.getWorld() != courier.getWorld()
                  || lastDest.distanceSquared(courier.getLocation()) > 16.0) {
                  escort.getPathfinder().moveTo(courier.getLocation(), 0.56);
                  this.lastEscortPath.put(escort.getUniqueId(), courier.getLocation().clone());
               }
            }
         } catch (IllegalArgumentException var7) {
         }
      }
   }

   private void deliver(Villager courier, Long routeId, Polity source, Polity target, String resource, int amount) {
      try {
         Relation updatedRelation = this.relations.tradeOffer(source.id(), target.id(), amount);
         if (!this.settlements.deliverTrade(target, resource, amount, updatedRelation)) {
            this.storage.deposit(source, resource, amount);
            this.storage.syncPolity(source);
            if (this.routeService != null && routeId != null) {
               this.routeService.markAborted(routeId, "IDLE");
            }

            this.clearRoute(courier, routeId, true);
            return;
         }

         this.relations.acceptTrade(updatedRelation);
         this.storage.syncPolity(target);
         if (this.economy != null) {
            this.economy.onCaravanCompleted(source, target, resource, amount);
         }

         if (this.routeService != null && routeId != null) {
            this.routeService.markDelivered(routeId, amount);
         }

         this.clearRoute(courier, routeId, true);
         World w = courier.getWorld();
         w.playSound(courier.getLocation(), Sound.ENTITY_VILLAGER_YES, 1.0F, 1.0F);
         w.spawnParticle(Particle.HAPPY_VILLAGER, courier.getLocation().clone().add(0.0, 1.5, 0.0), 10, 0.4, 0.4, 0.4, 0.0);
         courier.getPathfinder().moveTo(this.marketHub(source, w), 0.52);
      } catch (SQLException | IllegalStateException exception) {
         this.plugin.getLogger().severe("Caravan delivery failed: " + exception.getMessage());
         dropCargo(courier.getLocation(), resource, amount);
         if (this.routeService != null && routeId != null) {
            this.routeService.markAborted(routeId, "IDLE");
         }

         this.clearRoute(courier, routeId, true);
      }
   }

   private void reconcileInTransitRoutes() {
      for (TradeRoute route : this.routeService.all()) {
         if (!route.active() || !"IN_TRANSIT".equals(route.state())) {
            continue;
         }

         UUID courierId = route.courierId();
         Entity entity = courierId == null ? null : this.plugin.getServer().getEntity(courierId);
         boolean live = entity instanceof Villager villager
            && !villager.isDead()
            && villager.isValid()
            && this.roles.hasRole(villager, RoleType.COURIER, route.sourcePolityId())
            && Long.valueOf(route.id()).equals(villager.getPersistentDataContainer().get(this.routeIdKey, PersistentDataType.LONG));
         if (!live) {
            this.routeService.markAborted(route.id(), "IDLE");
            this.tickets.releaseCorridor(route.id());
         }
      }
   }

   private Villager courierHoldingRoute(Long routeId) {
      if (routeId == null) {
         return null;
      }

      for (UUID cid : Set.copyOf(this.activeCouriers)) {
         Entity entity = this.plugin.getServer().getEntity(cid);
         if (entity instanceof Villager villager
            && !villager.isDead()
            && routeId.equals(villager.getPersistentDataContainer().get(this.routeIdKey, PersistentDataType.LONG))) {
            return villager;
         }
      }

      return null;
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onTradeDonkeyInteract(PlayerInteractEntityEvent event) {
      Player player = event.getPlayer();
      if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
         return;
      }

      Entity target = event.getRightClicked();
      if (!this.isTradeDonkey(target)) {
         return;
      }

      Long packRoute = this.tradeDonkeyRouteId(target);
      Villager courier = this.courierHoldingRoute(packRoute);
      if (this.routeService != null && packRoute != null) {
         this.routeService.markRaided(packRoute);
      }

      if (courier != null) {
         Long routeId = (Long)courier.getPersistentDataContainer().get(this.routeIdKey, PersistentDataType.LONG);
         this.clearRoute(courier, routeId, true);
      } else if (target instanceof Mob mob) {
         mob.remove();
      }
   }

   @EventHandler
   public void onCaravanKilled(EntityDeathEvent event) {
      Entity entity = event.getEntity();
      if (entity instanceof Villager courier) {
         PersistentDataContainer data = courier.getPersistentDataContainer();
         if (data.has(this.targetKey, PersistentDataType.LONG)) {
            Long routeId = (Long)data.get(this.routeIdKey, PersistentDataType.LONG);
            String res = (String)data.get(this.resourceKey, PersistentDataType.STRING);
            Integer amt = (Integer)data.get(this.amountKey, PersistentDataType.INTEGER);
            if (res != null && amt != null) {
               event.getDrops().add(new ItemStack(StorageService.representativeMaterial(res), Math.min(64, amt)));
            }

            if (this.routeService != null && routeId != null) {
               this.routeService.markRaided(routeId);
            }

            this.clearRoute(courier, routeId, true);
         }
      } else {
         Long packRoute = (Long)entity.getPersistentDataContainer().get(this.packRouteKey, PersistentDataType.LONG);
         if (packRoute != null) {
            if (this.routeService != null) {
               this.routeService.markRaided(packRoute);
            }

            Villager courier = this.courierHoldingRoute(packRoute);
            if (courier != null) {
               Long routeId = (Long)courier.getPersistentDataContainer().get(this.routeIdKey, PersistentDataType.LONG);
               this.clearRoute(courier, routeId, false);
            }
         }
      }
   }

   private static void dropCargo(Location where, String resource, int amount) {
      if (where.getWorld() != null && resource != null && amount > 0) {
         Item item = where.getWorld().dropItemNaturally(where, new ItemStack(StorageService.representativeMaterial(resource), Math.min(64, amount)));
         item.setPickupDelay(10);
      }
   }

   private void clearRoute(Villager courier, Long routeId, boolean despawnPack) {
      PersistentDataContainer data = courier.getPersistentDataContainer();
      String packRaw = (String)data.get(this.packIdKey, PersistentDataType.STRING);
      String escortRaw = (String)data.get(this.escortIdKey, PersistentDataType.STRING);
      try {
         if (packRaw != null) {
            this.lastPackPath.remove(UUID.fromString(packRaw));
         }

         if (escortRaw != null) {
            this.lastEscortPath.remove(UUID.fromString(escortRaw));
         }
      } catch (IllegalArgumentException ignored) {
      }

      if (despawnPack && packRaw != null) {
         try {
            if (this.plugin.getServer().getEntity(UUID.fromString(packRaw)) instanceof Mob pack && pack.isValid()) {
               if (pack instanceof Donkey d) {
                  d.getInventory().clear();
               }

               pack.remove();
            }
         } catch (IllegalArgumentException var9) {
         }
      }

      data.remove(this.routeIdKey);
      data.remove(this.sourceKey);
      data.remove(this.targetKey);
      data.remove(this.resourceKey);
      data.remove(this.amountKey);
      data.remove(this.packIdKey);
      data.remove(this.escortIdKey);
      data.remove(this.stageKey);
      this.lastPathRequest.remove(courier.getUniqueId());
      this.activeCouriers.remove(courier.getUniqueId());
      if (routeId != null) {
         this.tickets.releaseCorridor(routeId);
      }
   }

   private Location marketHub(Polity polity, World world) {
      if (this.construction != null) {
         for (String bp : new String[]{"trade-hall", "guild-hall", "market-stall", "dock-pier", "warehouse", "grand-plaza"}) {
            BuildFootprint fp = this.construction.findFootprint(polity.id(), bp).orElse(null);
            if (fp != null && fp.worldId().equals(world.getUID())) {
               int y = world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)
                  ? ConstructionService.naturalGroundY(world, fp.centerX(), fp.centerZ())
                  : fp.baseY();
               return new Location(world, fp.centerX() + 0.5, y, fp.centerZ() + 0.5);
            }
         }
      }

      return center(polity, world);
   }

   private Location nearestEntrance(Polity polity, World world, Location from) {
      if (this.construction != null && from != null) {
         Location best = null;
         double bestSq = Double.MAX_VALUE;

         for (BuildFootprint fp : this.construction.footprintsOf(polity.id())) {
            if (fp.completed()
               && fp.worldId().equals(world.getUID())
               && (fp.blueprint().equals("town-entrance") || fp.blueprint().equals("gatehouse") || fp.blueprint().equals("town-gate-keep"))) {
               int y = world.isChunkLoaded(fp.centerX() >> 4, fp.centerZ() >> 4)
                  ? ConstructionService.naturalGroundY(world, fp.centerX(), fp.centerZ())
                  : fp.baseY();
               Location loc = new Location(world, fp.centerX() + 0.5, y, fp.centerZ() + 0.5);
               double dSq = loc.distanceSquared(from);
               if (dSq < bestSq) {
                  bestSq = dSq;
                  best = loc;
               }
            }
         }

         return best;
      } else {
         return null;
      }
   }

   static Location safePackSpot(World world, Location from) {
      double[][] offsets = {
         {1.2, 1.2}, {-1.2, 1.2}, {1.2, -1.2}, {-1.2, -1.2},
         {1.2, 0.0}, {-1.2, 0.0}, {0.0, 1.2}, {0.0, -1.2}, {0.0, 0.0}
      };

      for (double[] offset : offsets) {
         Location candidate = from.clone().add(offset[0], 0.0, offset[1]);

         if (isPackStandable(world, candidate)) {
            return candidate;
         }
      }

      return from.clone();
   }

   private static boolean isPackStandable(World world, Location loc) {
      if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
         return false;
      }

      org.bukkit.block.Block feet = world.getBlockAt(loc);
      org.bukkit.block.Block head = feet.getRelative(0, 1, 0);
      org.bukkit.block.Block ground = feet.getRelative(0, -1, 0);
      return packSpotIsSafe(feet.isPassable(), feet.isLiquid(), head.isPassable(), head.isLiquid(), !ground.isPassable());
   }

   static boolean packSpotIsSafe(boolean feetPassable, boolean feetLiquid, boolean headPassable, boolean headLiquid, boolean groundSolid) {
      return feetPassable && !feetLiquid && headPassable && !headLiquid && groundSolid;
   }

   private static Location center(Polity polity, World world) {
      int x = (polity.centerChunkX() << 4) + 8;
      int z = (polity.centerChunkZ() << 4) + 8;
      int y = world.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ()) ? ConstructionService.naturalGroundY(world, x, z) : 64;
      return new Location(world, x + 0.5, y, z + 0.5);
   }
}
