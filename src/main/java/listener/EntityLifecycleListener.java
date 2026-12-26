package dev.politycraft.listener;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.service.ChainOfCommandService;
import dev.politycraft.service.LeadershipLedger;
import dev.politycraft.service.PoliticsService;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.RoleService;
import dev.politycraft.service.VanillaVillageScanner;
import dev.politycraft.service.VillagerBehaviorService;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Villager;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityTransformEvent.TransformReason;
import org.bukkit.util.Vector;

public final class EntityLifecycleListener implements Listener {
   private final PolityRegistry registry;
   private final RoleService roles;
   private LeadershipLedger leadership;
   private PoliticsService politics;
   private PolityStore store;
   private VanillaVillageScanner vanillaScanner;
   private CrimeListener crimeListener;
   private VillagerBehaviorService routines;
   private ChainOfCommandService chainOfCommand;

   public EntityLifecycleListener(PolityRegistry registry, RoleService roles) {
      this.registry = registry;
      this.roles = roles;
   }

   public void wirePolitics(LeadershipLedger leadership, PoliticsService politics) {
      this.leadership = leadership;
      this.politics = politics;
   }

   public void wireV9(PolityStore store, VanillaVillageScanner vanillaScanner) {
      this.store = store;
      this.vanillaScanner = vanillaScanner;
   }

   public void setCrimeListener(CrimeListener crimeListener) {
      this.crimeListener = crimeListener;
   }

   public void setRoutines(VillagerBehaviorService routines) {
      this.routines = routines;
   }

   public void setChainOfCommand(ChainOfCommandService chainOfCommand) {
      this.chainOfCommand = chainOfCommand;
   }

   @EventHandler(ignoreCancelled = true)
   public void onCreatureSpawn(CreatureSpawnEvent event) {
      if (!(event.getEntity() instanceof ZombieVillager zv)) {
         if (event.getEntity() instanceof IronGolem golem) {
            if (!golem.isPlayerCreated()) {
               Polity polity = this.registry.at(golem.getLocation()).orElse(null);
               if (polity != null && this.roles.polityOf(golem).isEmpty()) {
                  this.roles.assign(golem, RoleType.GUARD, polity.id());
               }
            }
         } else {
            if (event.getEntity() instanceof Villager villager) {
               Polity polity = this.registry.at(villager.getLocation()).orElse(null);
               if (polity != null && this.roles.polityOf(villager).isEmpty()) {
                  if (villager.isAdult()) {
                     this.roles.assign(villager, RoleType.HAULER, polity.id());
                  } else {
                     this.roles.clearRoleOnly(villager, polity.id());
                  }
               }
            }
         }
      } else {
         if (this.roles.polityOf(zv).isPresent() || this.roles.roleOf(zv).isPresent()) {
            this.roles.clearInfected(zv);
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onVillagerBreed(EntityBreedEvent event) {
      if (event.getEntity() instanceof Villager) {
         boolean polityInvolved = this.roles.polityOf(event.getEntity()).isPresent()
            || event.getMother() != null && this.roles.polityOf(event.getMother()).isPresent()
            || event.getFather() != null && this.roles.polityOf(event.getFather()).isPresent()
            || this.registry.at(event.getEntity().getLocation()).isPresent();
         if (polityInvolved) {
            event.setCancelled(true);
         }
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onVillagerTransformed(EntityTransformEvent event) {
      if (event.getTransformReason() == TransformReason.INFECTION) {
         if (event.getEntity() instanceof Villager oldV) {
            if (event.getTransformedEntity() instanceof ZombieVillager zv) {
               long polityId = this.roles.polityOf(oldV).isPresent() ? this.roles.polityOf(oldV).getAsLong() : -1L;
               this.roles.clearInfected(zv);
               if (this.vanillaScanner != null) {
                  this.vanillaScanner.unassignOwner(oldV.getUniqueId());
               }

               if (polityId > 0L) {
                  Polity polity = this.registry.byId(polityId).orElse(null);
                  if (polity != null) {
                     String victimName = oldV.getCustomName() != null ? oldV.getCustomName() : "Citizen";
                     if (this.store != null) {
                        this.store.logEvent(polity.id(), "CITIZEN_INFECTED", victimName + " turned");
                     }

                     if (this.chainOfCommand != null) {
                        this.chainOfCommand.onEntityDied(polity, zv.getWorld(), oldV.getUniqueId(), victimName);
                     }

                     if (this.leadership != null && this.politics != null && oldV.getUniqueId().equals(this.leadership.get(polity).leaderId())) {
                        this.politics.onLeaderDiedNaturally(polity, zv.getWorld());
                     }

                     if (this.routines != null) {
                        this.routines.reportThreatAlarm(polity.id(), zv);
                     }

                     for (Entity e : zv.getWorld().getNearbyEntities(zv.getLocation(), 32.0, 12.0, 32.0)) {
                        if (e instanceof IronGolem golem && !golem.isDead() && this.roles.hasRole(golem, RoleType.GUARD, polity.id())) {
                           golem.setTarget(zv);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onZombieBreakDoor(EntityBreakDoorEvent event) {
      Block block = event.getBlock();
      Polity polity = this.registry.at(block.getLocation()).orElse(null);
      if (polity != null) {
         event.setCancelled(true);
         if (block.getBlockData() instanceof Openable openable && openable.isOpen()) {
            openable.setOpen(false);
            block.setBlockData(openable, true);
         }

         Entity entity = event.getEntity();
         Vector push = entity.getLocation().toVector().subtract(block.getLocation().toVector().add(new Vector(0.5, 0.0, 0.5))).setY(0.0);
         if (push.lengthSquared() > 1.0E-4) {
            push.normalize().multiply(0.45);
         } else {
            push = new Vector(0.35, 0.0, 0.0);
         }

         push.setY(0.18);
         entity.setVelocity(push);
         if (this.routines != null && entity instanceof LivingEntity threat) {
            this.routines.reportThreatAlarm(polity.id(), threat);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onMonsterAttackResident(EntityDamageByEntityEvent event) {
      if (this.routines != null) {
         Entity victim = event.getEntity();
         long polityId = -1L;
         if ((victim instanceof Villager || victim instanceof IronGolem) && this.roles.polityOf(victim).isPresent()) {
            polityId = this.roles.polityOf(victim).getAsLong();
         } else if (victim instanceof Horse && this.roles.isHorseGuardMount(victim)) {
            Long mountPolity = this.roles.horseGuardMountPolity(victim);
            if (mountPolity != null) {
               polityId = mountPolity;
            }
         }

         if (polityId > 0L) {
            Entity damager = event.getDamager();
            LivingEntity threat = null;
            if (damager instanceof LivingEntity le) {
               threat = le;
            } else if (damager instanceof Projectile proj && proj.getShooter() instanceof LivingEntity shooter) {
               threat = shooter;
            }

            if (threat instanceof Monster) {
               if (victim instanceof Villager v) {
                  this.routines.recordVillagerAttackedEntity(v.getUniqueId(), threat.getUniqueId());
               }

               this.routines.reportThreatAlarm(polityId, threat);
            }
         }
      }
   }

   @EventHandler
   public void onVillagerDeath(EntityDeathEvent event) {
      if (event.getEntity() instanceof Villager v) {
         if (this.vanillaScanner != null) {
            this.vanillaScanner.unassignOwner(v.getUniqueId());
         }

         long polityId = this.roles.polityOf(v).isPresent() ? this.roles.polityOf(v).getAsLong() : -1L;
         if (polityId > 0L) {
            Polity polity = this.registry.byId(polityId).orElse(null);
            if (polity != null) {
               String victimName = v.getCustomName() != null ? v.getCustomName() : "Citizen";
               if (this.chainOfCommand != null) {
                  this.chainOfCommand.onEntityDied(polity, v.getWorld(), v.getUniqueId(), victimName);
               }

               if (this.leadership != null && this.politics != null) {
                  if (v.getKiller() == null) {
                     if (v.getUniqueId().equals(this.leadership.get(polity).leaderId())) {
                        this.politics.onLeaderDiedNaturally(polity, v.getWorld());
                     }
                  }
               }
            }
         }

         this.roles.forget(v.getUniqueId());
      }
   }

   @EventHandler(ignoreCancelled = false)
   public void onEntitySuffocate(EntityDamageEvent event) {
      Entity entity = event.getEntity();
      boolean isPolityNpc = (entity instanceof Villager || entity instanceof IronGolem) && this.roles.polityOf(entity).isPresent();
      boolean isGuardMount = entity instanceof Horse && this.roles.isHorseGuardMount(entity);
      if (isPolityNpc || isGuardMount) {
         DamageCause cause = event.getCause();
         boolean suffocation = cause == DamageCause.SUFFOCATION || cause == DamageCause.CRAMMING;
         boolean accidentalHazard = cause == DamageCause.FALL
            || cause == DamageCause.DROWNING
            || cause == DamageCause.CONTACT
            || cause == DamageCause.HOT_FLOOR
            || cause == DamageCause.FREEZE
            || cause == DamageCause.DRYOUT
            || cause == DamageCause.FALLING_BLOCK;
         if (suffocation || accidentalHazard) {
            if (suffocation || this.crimeListener == null || !this.crimeListener.hasActivePlayerHazard(entity.getUniqueId())) {
               event.setCancelled(true);
               if (cause == DamageCause.FALL) {
                  entity.setFallDistance(0.0F);
               } else {
                  if (cause == DamageCause.FREEZE) {
                     entity.setFreezeTicks(0);
                  }

                  if (cause == DamageCause.DROWNING && entity instanceof LivingEntity le) {
                     le.setRemainingAir(le.getMaximumAir());
                  }

                  if (entity instanceof Mob m) {
                     m.getPathfinder().stopPathfinding();
                  }

                  World w = entity.getWorld();
                  Location cur = entity.getLocation();
                  int bx = cur.getBlockX();
                  int by = cur.getBlockY();
                  int bz = cur.getBlockZ();
                  int minHeightReq = isGuardMount ? 3 : 2;
                  Vector bestPush = null;
                  int[][] offsets = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}};

                  for (int[] off : offsets) {
                     int nx = bx + off[0];
                     int nz = bz + off[1];
                     if (w.isChunkLoaded(nx >> 4, nz >> 4)) {
                        boolean clear = true;

                        for (int dy = 0; dy < minHeightReq; dy++) {
                           Block blk = w.getBlockAt(nx, by + dy, nz);
                           if (!blk.isPassable()
                              || blk.isLiquid()
                              || blk.getType() == Material.SWEET_BERRY_BUSH
                              || blk.getType() == Material.CAMPFIRE
                              || blk.getType() == Material.FIRE) {
                              clear = false;
                              break;
                           }
                        }

                        if (clear) {
                           bestPush = new Vector(off[0], 0, off[1]).normalize().multiply(0.32);
                           break;
                        }
                     }
                  }

                  if (bestPush == null) {
                     bestPush = new Vector(0.0, cause == DamageCause.DROWNING ? 0.35 : 0.25, 0.0);
                  } else {
                     bestPush.setY(cause != DamageCause.DROWNING && cause != DamageCause.LAVA ? 0.14 : 0.32);
                  }

                  entity.setVelocity(bestPush);
               }
            }
         }
      }
   }
}
