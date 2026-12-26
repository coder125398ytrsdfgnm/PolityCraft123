package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Government;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.TradeRoute;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public final class TradeRouteService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final StorageService storage;
   private final RelationsLedger relations;
   private final CourierService couriers;
   private LeadershipLedger leadership;
   private ChronicleService chronicle;
   private SignBoardService signBoard;
   private ConstructionService construction;
   private TradeRoadService tradeRoads;
   private PoliticsService politics;
   private EconomyService economy;
   private final Map<Long, TradeRoute> routes = new ConcurrentHashMap<>();
   private final Map<String, Long> lastDiplomacyAt = new ConcurrentHashMap<>();

   public TradeRouteService(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      SettlementLedger settlements,
      StorageService storage,
      RelationsLedger relations,
      CourierService couriers
   ) throws SQLException {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.storage = storage;
      this.relations = relations;
      this.couriers = couriers;

      for (TradeRoute route : store.loadTradeRoutes()) {
         this.routes.put(route.id(), route);
      }

      couriers.attachRouteService(this);
   }

   public void setLeadership(LeadershipLedger leadership) {
      this.leadership = leadership;
   }

   public void wireAlerts(ChronicleService chronicle, SignBoardService signBoard) {
      this.chronicle = chronicle;
      this.signBoard = signBoard;
   }

   public void setConstruction(ConstructionService construction) {
      this.construction = construction;
   }

   public boolean hasRoadBetween(long a, long b) {
      return this.tradeRoads != null && this.tradeRoads.hasCompletedRoad(a, b);
   }

   public void setTradeRoads(TradeRoadService tradeRoads) {
      this.tradeRoads = tradeRoads;
   }

   public void setPoliticsAndEconomy(PoliticsService politics, EconomyService economy) {
      this.politics = politics;
      this.economy = economy;
   }

   public Collection<TradeRoute> all() {
      return List.copyOf(this.routes.values());
   }

   public List<TradeRoute> routesFor(long polityId) {
      List<TradeRoute> list = new ArrayList<>();

      for (TradeRoute r : this.routes.values()) {
         if (r.sourcePolityId() == polityId || r.targetPolityId() == polityId) {
            list.add(r);
         }
      }

      return list;
   }

   public static String matchResource(
      int sFood, int sWood, int sStone, int sIron, int tFood, int tWood, int tStone, int tIron, int surplusThreshold, int deficitThreshold
   ) {
      int[] src = new int[]{sFood, sWood, sStone, sIron};
      int[] dst = new int[]{tFood, tWood, tStone, tIron};
      String[] names = new String[]{"food", "wood", "stone", "iron"};
      String best = null;
      int bestGap = 0;

      for (int i = 0; i < names.length; i++) {
         if (src[i] >= surplusThreshold && dst[i] <= deficitThreshold) {
            int gap = src[i] - dst[i];
            if (gap > bestGap) {
               bestGap = gap;
               best = names[i];
            }
         }
      }

      if (best != null) {
         return best;
      }

      int minComp = Math.max(16, surplusThreshold - 6);

      for (int i = 0; i < names.length; i++) {
         if (src[i] >= minComp && src[i] - dst[i] >= 12) {
            int gap = src[i] - dst[i];
            if (gap > bestGap) {
               bestGap = gap;
               best = names[i];
            }
         }
      }

      return best;
   }

   public void tickDiplomacy(Polity source, World world, String warPosture) {
      if (world != null) {
         int maxDist = Math.max(128, this.plugin.getConfig().getInt("trade.max-distance-blocks", 1200));
         long maxDistChunksSq = (long)(maxDist / 16) * (maxDist / 16);
         long now = System.currentTimeMillis();
         SettlementState srcState = this.settlements.get(source);
         Leadership lead = this.leadership == null ? null : this.leadership.get(source);
         boolean aggressive = "EXPANSIONIST".equals(warPosture)
            || srcState.government() == Government.WARLORD
            || lead != null && (lead.hasTrait(RulerTrait.CONQUEROR) || lead.hasTrait(RulerTrait.PARANOID));
         boolean friendly = srcState.government() == Government.MERCHANT_GUILD
            || lead != null && (lead.hasTrait(RulerTrait.KIND) || lead.hasTrait(RulerTrait.TRADE_MEGALOMANIAC) || lead.hasTrait(RulerTrait.PIOUS));
         Iterator var13 = this.registry.all().iterator();

         while (true) {
            Polity target;
            while (true) {
               if (!var13.hasNext()) {
                  return;
               }

               target = (Polity)var13.next();
               if (target.id() > source.id() && target.worldId().equals(source.worldId())) {
                  long dx = (long)target.centerChunkX() - source.centerChunkX();
                  long dz = (long)target.centerChunkZ() - source.centerChunkZ();
                  if (dx * dx + dz * dz <= maxDistChunksSq) {
                     try {
                        this.relations.ensureNeutral(source.id(), target.id());
                        break;
                     } catch (SQLException ignored) {
                     }
                  }
               }
            }

            if (!this.relations.isAtWar(source.id(), target.id())) {
               String pairKey = source.id() + ":" + target.id();
               if (now - this.lastDiplomacyAt.getOrDefault(pairKey, 0L) >= 120000L) {
                  this.lastDiplomacyAt.put(pairKey, now);
                  Relation rel = this.relations.get(source.id(), target.id());

                  try {
                     if (aggressive && !friendly && rel.trust() > -30) {
                        int before = rel.trust();
                        this.relations.adjustTrust(source.id(), target.id(), -7);
                        int after = Math.max(-100, before - 7);
                        this.store.logEvent(source.id(), "BORDER_DISPUTE", "With " + target.name());
                        this.store.logEvent(target.id(), "BORDER_DISPUTE", "With " + source.name());
                        if (after <= -15) {
                           this.adjustCivicMood(source, -1, 2, -1);
                           this.adjustCivicMood(target, -1, 2, -1);
                        }

                        if (before >= 0 && after < 0 || before > -25 && after <= -25) {
                           String msg = after <= -25
                              ? "[PolityCraft] Trade embargo imposed between " + source.name() + " and " + target.name() + "!"
                              : "[PolityCraft] Border tensions flared between " + source.name() + " and " + target.name() + ".";
                           this.announceDiplomacy(world, source, target, msg, NamedTextColor.RED);
                        }
                     } else {
                        int boost = friendly ? 7 : 4;
                        int before = rel.trust();
                        this.relations.adjustTrust(source.id(), target.id(), boost);
                        int after = Math.min(100, before + boost);
                        if (before < 25 && after >= 25) {
                           this.store.logEvent(source.id(), "TRADE_PACT", target.name());
                           this.store.logEvent(target.id(), "TRADE_PACT", source.name());
                           this.adjustCivicMood(source, 3, -3, 3);
                           this.adjustCivicMood(target, 3, -3, 3);
                           if (this.tradeRoads != null) {
                              this.tradeRoads.scheduleRoad(source, target, world);
                           }

                           if (this.politics != null) {
                              this.politics.onDemandSatisfied(source, world, null, "OPEN_TRADE");
                              this.politics.onDemandSatisfied(target, world, null, "OPEN_TRADE");
                              this.politics.triggerCelebration(source, world, "Trade Pact with " + target.name(), 24L);
                              this.politics.triggerCelebration(target, world, "Trade Pact with " + source.name(), 24L);
                           }

                           this.announceDiplomacy(
                              world, source, target, "[PolityCraft] " + source.name() + " and " + target.name() + " signed a Trade Pact!", NamedTextColor.AQUA
                           );
                           boolean srcOpen = this.politics == null || this.politics.getFactions(source.id()).tradeOpen();
                           this.evaluate(source, world, srcOpen);
                        } else if (before < 60 && after >= 60) {
                           this.store.logEvent(source.id(), "ALLIANCE_FORMED", target.name());
                           this.store.logEvent(target.id(), "ALLIANCE_FORMED", source.name());
                           this.adjustCivicMood(source, 4, -5, 5);
                           this.adjustCivicMood(target, 4, -5, 5);
                           if (this.politics != null) {
                              this.politics.triggerCelebration(source, world, "Alliance with " + target.name(), 45L);
                              this.politics.triggerCelebration(target, world, "Alliance with " + source.name(), 45L);
                           }

                           if (srcState.food() >= 24 && this.settlements.get(target).food() < 22 && this.storage.withdraw(source, "food", 6)) {
                              this.storage.deposit(target, "food", 6);
                           }

                           this.announceDiplomacy(
                              world, source, target, "[PolityCraft] " + source.name() + " and " + target.name() + " formed an Alliance!", NamedTextColor.GREEN
                           );
                        } else if (srcState.food() >= 28 && this.settlements.get(target).food() < 16 && this.storage.withdraw(source, "food", 6)) {
                           this.storage.deposit(target, "food", 6);
                           this.store.logEvent(source.id(), "DIPLOMATIC_GIFT", target.name() + ":foodx6");
                           this.store.logEvent(target.id(), "DIPLOMATIC_GIFT", "From " + source.name() + ":foodx6");
                        }
                     }
                  } catch (SQLException var26) {
                  }
               }
            }
         }
      }
   }

   private void adjustCivicMood(Polity polity, int stabDelta, int unrestDelta, int approvalDelta) {
      try {
         SettlementState cur = this.settlements.get(polity);
         this.settlements
            .replace(
               cur.withStability(Math.max(0, Math.min(100, cur.stability() + stabDelta)), Math.max(0, Math.min(100, cur.unrest() + unrestDelta)))
                  .withApproval(Math.max(0, Math.min(100, cur.approval() + approvalDelta)))
            );
      } catch (SQLException var6) {
      }
   }

   private void announceDiplomacy(World world, Polity a, Polity b, String msg, NamedTextColor color) {
      if (this.chronicle != null) {
         this.chronicle.refreshPolity(a);
         this.chronicle.refreshPolity(b);
      }

      if (this.signBoard != null) {
         this.signBoard.refreshPolity(a);
         this.signBoard.refreshPolity(b);
      }

      for (Player player : world.getPlayers()) {
         Location loc = player.getLocation();
         boolean nearA = this.registry.at(loc).filter(p -> p.id() == a.id()).isPresent()
            || this.registry.near(loc, 24).filter(p -> p.id() == a.id()).isPresent();
         boolean nearB = this.registry.at(loc).filter(p -> p.id() == b.id()).isPresent()
            || this.registry.near(loc, 24).filter(p -> p.id() == b.id()).isPresent();
         if (nearA || nearB) {
            player.sendMessage(Component.text(msg, color));
         }
      }
   }

   public void evaluate(Polity source, World world, boolean tradeOpen) {
      if (this.plugin.getConfig().getBoolean("trade.enabled", true) && tradeOpen) {
         boolean megalomaniac = this.leadership != null && this.leadership.get(source).hasTrait(RulerTrait.TRADE_MEGALOMANIAC);
         int maxDist = Math.max(64, this.plugin.getConfig().getInt("trade.max-distance-blocks", 1200));
         if (megalomaniac) {
            maxDist += 192;
         }

         int guildTier = this.construction != null ? this.construction.buildingTier(source.id(), "guild-hall") : 0;
         if (guildTier > 0) {
            maxDist += 160;
         }

         long maxDistChunksSq = (long)(maxDist / 16) * (maxDist / 16);
         int surplus = this.plugin.getConfig().getInt("trade.surplus-threshold", 22);
         int deficit = this.plugin.getConfig().getInt("trade.deficit-threshold", 22);
         int stableBonus = this.construction != null && this.construction.countCompleted(source.id(), "stable-post") > 0 ? 4 : 0;
         int baseBatch = Math.max(4, this.plugin.getConfig().getInt("trade.batch-size", 12)) + (megalomaniac ? 6 : 0) + stableBonus + guildTier * 4;
         long baseCooldown = Math.max(30L, this.plugin.getConfig().getLong("trade.dispatch-cooldown-seconds", 90L)) * 1000L;
         if (megalomaniac) {
            baseCooldown = (long)(baseCooldown * 0.7);
         }

         if (guildTier > 0) {
            baseCooldown = (long)(baseCooldown * 0.85);
         }

         long now = System.currentTimeMillis();
         SettlementState srcState = this.settlements.get(source);
         int dispatchFloor = Math.max(14, surplus - 6);

         for (TradeRoute route : this.routesFor(source.id())) {
            if (route.sourcePolityId() == source.id() && route.active() && !"IN_TRANSIT".equals(route.state())) {
               Polity target = this.registry.byId(route.targetPolityId()).orElse(null);
               if (target != null && target.worldId().equals(source.worldId()) && !this.relations.isAtWar(source.id(), target.id())) {
                  Relation rel = this.relations.get(source.id(), target.id());
                  if (rel.trust() > -25) {
                     boolean allied = rel.trust() >= 60;
                     boolean pacted = rel.trust() >= 25;
                     long partnerCooldown = (long)(baseCooldown * (allied ? 0.6 : (pacted ? 0.75 : 1.0)));
                     if (now - route.lastDispatchAt() >= partnerCooldown) {
                        int partnerFloor = Math.max(10, dispatchFloor - (allied ? 5 : (pacted ? 3 : 0)));
                        if (srcState.resource(route.resource()) >= partnerFloor) {
                           int partnerBatch = baseBatch + (allied ? 6 : (pacted ? 4 : 0));
                           if (this.tryDispatch(route, source, target, world, partnerBatch, now)) {
                              return;
                           }
                        }
                     }
                  }
               }
            }
         }

         String[] scarceOrder = new String[]{"wood", "food", "stone", "iron"};
         int[] scarceFloor = new int[]{18, 16, 14, 6};

         for (int i = 0; i < scarceOrder.length; i++) {
            String needed = scarceOrder[i];
            if (srcState.resource(needed) < scarceFloor[i]) {
               for (Polity supplier : this.registry.all()) {
                  if (supplier.id() != source.id() && supplier.worldId().equals(source.worldId())) {
                     long dx = (long)supplier.centerChunkX() - source.centerChunkX();
                     long dz = (long)supplier.centerChunkZ() - source.centerChunkZ();
                     if (dx * dx + dz * dz <= maxDistChunksSq
                        && !this.relations.isAtWar(source.id(), supplier.id())
                        && this.relations.get(source.id(), supplier.id()).trust() > -25) {
                        SettlementState supState = this.settlements.get(supplier);
                        if (supState.resource(needed) >= 18) {
                           boolean hasRoute = this.routes
                              .values()
                              .stream()
                              .anyMatch(
                                 r -> r.sourcePolityId() == supplier.id() && r.targetPolityId() == source.id() && r.resource().equals(needed) && r.active()
                              );
                           if (!hasRoute) {
                              try {
                                 TradeRoute importRoute = this.store.createTradeRoute(supplier.id(), source.id(), needed, Math.min(12, baseBatch));
                                 this.routes.put(importRoute.id(), importRoute);
                                 this.store.logEvent(source.id(), "IMPORT_REQUEST", needed + " from " + supplier.name());
                                 if (this.economy != null && source.treasury() >= 2L) {
                                    this.economy.addTreasury(source, -2L);
                                    this.economy.addTreasury(supplier, 2L);
                                 }

                                 this.tryDispatch(importRoute, supplier, source, world, Math.min(12, supState.resource(needed) / 2), now);
                                 return;
                              } catch (SQLException var37) {
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         for (Polity target : this.registry.all()) {
            if (target.id() != source.id() && target.worldId().equals(source.worldId())) {
               long dx = (long)target.centerChunkX() - source.centerChunkX();
               long dz = (long)target.centerChunkZ() - source.centerChunkZ();
               if (dx * dx + dz * dz <= maxDistChunksSq && !this.relations.isAtWar(source.id(), target.id())) {
                  Relation rel = this.relations.get(source.id(), target.id());
                  if (rel.trust() > -25) {
                     boolean allied = rel.trust() >= 60;
                     boolean pacted = rel.trust() >= 25;
                     int partnerSurplus = Math.max(12, surplus - (allied ? 6 : (pacted ? 4 : 0)) - guildTier * 2);
                     int partnerDeficit = deficit + (pacted ? 4 : 0);
                     int partnerBatch = baseBatch + (allied ? 6 : (pacted ? 4 : 0));
                     SettlementState dstState = this.settlements.get(target);
                     String resource = matchResource(
                        srcState.food(),
                        srcState.wood(),
                        srcState.stone(),
                        srcState.iron(),
                        dstState.food(),
                        dstState.wood(),
                        dstState.stone(),
                        dstState.iron(),
                        partnerSurplus,
                        partnerDeficit
                     );
                     if (resource != null) {
                        boolean exists = this.routes
                           .values()
                           .stream()
                           .anyMatch(r -> r.sourcePolityId() == source.id() && r.targetPolityId() == target.id() && r.resource().equals(resource));
                        if (!exists) {
                           try {
                              TradeRoute created = this.store.createTradeRoute(source.id(), target.id(), resource, partnerBatch);
                              this.routes.put(created.id(), created);
                              this.store.logEvent(source.id(), "TRADE_ROUTE_OPEN", target.name() + ":" + resource);
                              if (this.tradeRoads != null) {
                                 this.tradeRoads.scheduleRoad(source, target, world);
                              }

                              this.tryDispatch(created, source, target, world, partnerBatch, now);
                              return;
                           } catch (SQLException exception) {
                              this.plugin.getLogger().warning("Could not create trade route: " + exception.getMessage());
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private boolean tryDispatch(TradeRoute route, Polity source, Polity target, World world, int batch, long now) {
      Villager courier = this.couriers.findIdleCourier(world, source);
      if (courier == null) {
         return false;
      }

      if (!this.storage.withdraw(source, route.resource(), batch)) {
         return false;
      }

      boolean escort = this.plugin.getConfig().getBoolean("trade.escort-enabled", true);
      boolean sent = this.couriers
         .dispatch(route.id(), courier, source, target, route.resource(), batch, StorageService.representativeMaterial(route.resource()), escort);
      if (!sent) {
         this.storage.deposit(source, route.resource(), batch);
         return false;
      }

      TradeRoute updated = route.withDispatch(courier.getUniqueId(), now);
      this.routes.put(updated.id(), updated);

      try {
         this.store.saveTradeRoute(updated);
         this.store.logEvent(source.id(), "CARAVAN_DISPATCH", target.name() + ":" + route.resource() + "x" + batch);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not save dispatched route: " + exception.getMessage());
      }

      return true;
   }

   public void markDelivered(long routeId, int amount) {
      TradeRoute route = this.routes.get(routeId);
      if (route != null) {
         TradeRoute updated = route.withCompleted(amount, System.currentTimeMillis());

         try {
            this.store.saveTradeRoute(updated);
            this.routes.put(updated.id(), updated);
            this.store.logEvent(route.sourcePolityId(), "CARAVAN_ARRIVED", "to=#" + route.targetPolityId() + ":" + route.resource() + "x" + amount);
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not save trade completion: " + exception.getMessage());
         }
      }
   }

   public void markRaided(long routeId) {
      TradeRoute route = this.routes.get(routeId);
      if (route != null) {
         TradeRoute updated = route.withState("RAIDED", null);

         try {
            this.store.saveTradeRoute(updated);
            this.routes.put(updated.id(), updated);
            this.relations.adjustTrust(route.sourcePolityId(), route.targetPolityId(), -8);
            this.registry.byId(route.sourcePolityId()).ifPresent(src -> this.adjustCivicMood(src, -1, 4, -3));
            this.store.logEvent(route.sourcePolityId(), "CARAVAN_RAIDED", "route=#" + routeId);
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not record raided route: " + exception.getMessage());
         }
      }
   }

   public void markAborted(long routeId, String state) {
      TradeRoute route = this.routes.get(routeId);
      if (route != null) {
         TradeRoute updated = route.withState(state, null);

         try {
            this.store.saveTradeRoute(updated);
            this.routes.put(updated.id(), updated);
         } catch (SQLException var7) {
         }
      }
   }
}
