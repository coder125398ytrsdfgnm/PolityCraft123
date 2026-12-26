package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildJob;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.model.PolitySign;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.SignRole;
import dev.politycraft.model.TradeRoute;
import dev.politycraft.model.WantedEntry;
import dev.politycraft.model.WarState;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.plugin.java.JavaPlugin;

public final class SignBoardService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private final LeadershipLedger leadership;
   private final WantedLedger wanted;
   private final Map<String, PolitySign> signs = new ConcurrentHashMap<>();
   private final Map<Long, java.util.Set<String>> signsByPolity = new ConcurrentHashMap<>();
   private final Map<Long, java.util.Set<SignRole>> pendingRoleRemovals = new ConcurrentHashMap<>();
   private PoliticsService politics;
   private ConstructionService construction;
   private EconomyService economy;
   private StorageService storage;
   private RelationsLedger relations;
   private WarfareService warfare;
   private TradeRouteService tradeRoutes;

   public SignBoardService(
      JavaPlugin plugin, PolityStore store, PolityRegistry registry, SettlementLedger settlements, LeadershipLedger leadership, WantedLedger wanted
   ) throws SQLException {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.leadership = leadership;
      this.wanted = wanted;

      for (PolitySign sign : store.loadSigns()) {
         this.signs.put(sign.key(), sign);
         this.indexSign(sign);
      }

      for (Map.Entry<String, String> entry : store.loadRuntimeState(REMOVALS_NAMESPACE).entrySet()) {
         try {
            long polityId = Long.parseLong(entry.getKey());
            java.util.Set<SignRole> roles = ConcurrentHashMap.newKeySet();
            for (String name : entry.getValue().split(",")) {
               if (name.isBlank()) {
                  continue;
               }

               try {
                  roles.add(SignRole.valueOf(name.trim()));
               } catch (IllegalArgumentException ignored) {
               }
            }

            if (!roles.isEmpty()) {
               this.pendingRoleRemovals.put(polityId, roles);
            }
         } catch (NumberFormatException ignored) {
         }
      }
   }

   private static final String REMOVALS_NAMESPACE = "sign_removals";

   private void persistPendingRemovals(long polityId) {
      java.util.Set<SignRole> roles = this.pendingRoleRemovals.get(polityId);
      if (roles == null || roles.isEmpty()) {
         this.store.deleteRuntimeState(REMOVALS_NAMESPACE, java.util.List.of(Long.toString(polityId)));
         return;
      }

      java.util.List<String> names = new java.util.ArrayList<>();
      for (SignRole role : roles) {
         names.add(role.name());
      }

      this.store.saveRuntimeState(REMOVALS_NAMESPACE, Map.of(Long.toString(polityId), String.join(",", names)));
   }

   public void wire(PoliticsService politics, ConstructionService construction) {
      this.politics = politics;
      this.construction = construction;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public void setStorage(StorageService storage) {
      this.storage = storage;
   }

   public void wireDiplomacy(RelationsLedger relations, WarfareService warfare, TradeRouteService tradeRoutes) {
      this.relations = relations;
      this.warfare = warfare;
      this.tradeRoutes = tradeRoutes;
   }

   private void indexSign(PolitySign sign) {
      this.signsByPolity.computeIfAbsent(sign.polityId(), k -> ConcurrentHashMap.newKeySet()).add(sign.key());
   }

   private void unindexSign(PolitySign sign) {
      java.util.Set<String> keys = this.signsByPolity.get(sign.polityId());
      if (keys != null) {
         keys.remove(sign.key());
         if (keys.isEmpty()) {
            this.signsByPolity.remove(sign.polityId());
         }
      }
   }

   private java.util.Set<String> keysOf(long polityId) {
      java.util.Set<String> keys = this.signsByPolity.get(polityId);
      return keys == null ? java.util.Set.of() : keys;
   }

   public void register(PolitySign sign) {
      this.signs.put(sign.key(), sign);
      this.indexSign(sign);

      try {
         this.store.saveSign(sign);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not persist sign: " + exception.getMessage());
      }
   }

   public int removeSignsByRole(long polityId, SignRole role) {
      return this.removeSignsByRole(polityId, role, true);
   }

   private int removeSignsByRole(long polityId, SignRole role, boolean deferUnloaded) {
      int removed = 0;
      java.util.List<PolitySign> matches = new java.util.ArrayList<>();

      for (String key : java.util.List.copyOf(this.keysOf(polityId))) {
         PolitySign sign = this.signs.get(key);
         if (sign != null && sign.role() == role) {
            matches.add(sign);
         }
      }

      for (PolitySign sign : matches) {
         World world = this.plugin.getServer().getWorld(sign.worldId());
         boolean loaded = world != null && world.isChunkLoaded(sign.x() >> 4, sign.z() >> 4);
         if (!loaded && deferUnloaded) {
            this.pendingRoleRemovals.computeIfAbsent(polityId, k -> ConcurrentHashMap.newKeySet()).add(role);
            this.persistPendingRemovals(polityId);
            continue;
         }

         if (world != null) {
            Block block = world.getBlockAt(sign.x(), sign.y(), sign.z());
            if (org.bukkit.Tag.ALL_SIGNS.isTagged(block.getType())) {
               block.setType(org.bukkit.Material.AIR, false);
            }
         }

         this.signs.remove(sign.key());
         this.unindexSign(sign);

         try {
            this.store.deleteSign(sign.worldId(), sign.x(), sign.y(), sign.z());
         } catch (SQLException ignored) {
         }

         removed++;
      }

      return removed;
   }

   public void unregister(Location location) {
      if (location != null && location.getWorld() != null) {
         String key = location.getWorld().getUID() + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
         PolitySign removed = this.signs.remove(key);
         if (removed != null) {
            this.unindexSign(removed);

            try {
               this.store.deleteSign(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
            } catch (SQLException var4) {
            }
         }
      }
   }

   public int countSigns(long polityId) {
      int n = 0;

      for (String key : this.keysOf(polityId)) {
         PolitySign s = this.signs.get(key);
         if (s != null && s.polityId() == polityId) {
            n++;
         }
      }

      return n;
   }

   public void transferChunkSigns(UUID worldId, int chunkX, int chunkZ, long fromId, long toId) {
      int minX = chunkX << 4;
      int minZ = chunkZ << 4;
      java.util.List<PolitySign> moving = new java.util.ArrayList<>();

      for (String key : java.util.List.copyOf(this.keysOf(fromId))) {
         PolitySign s = this.signs.get(key);
         if (s != null && s.worldId().equals(worldId) && s.polityId() == fromId && s.x() >= minX && s.x() <= minX + 15 && s.z() >= minZ && s.z() <= minZ + 15) {
            moving.add(s);
         }
      }

      for (PolitySign s : moving) {
         PolitySign moved = new PolitySign(s.worldId(), s.x(), s.y(), s.z(), toId, s.role(), s.label());
         this.signs.put(moved.key(), moved);
         this.unindexSign(s);
         this.indexSign(moved);

         try {
            this.store.saveSign(moved);
         } catch (SQLException exception) {
            this.plugin.getLogger().warning("Could not persist transferred sign: " + exception.getMessage());
         }
      }
   }

   public void updateBuildSiteSign(Polity polity, Location signLoc, BuildJob job, String status) {
      World world = signLoc.getWorld();
      if (world != null && world.isChunkLoaded(signLoc.getBlockX() >> 4, signLoc.getBlockZ() >> 4)) {
         int pct = job.plan().isEmpty() ? 100 : Math.min(100, job.nextBlock() * 100 / job.plan().size());
         String name = trim15(BlueprintPlanner.displayName(job.blueprint()));
         writeSign(world, signLoc.getBlockX(), signLoc.getBlockY(), signLoc.getBlockZ(), "BUILDING:", name, pct + "% complete", trim15(status));
      }
   }

   public void promoteSiteSignToPlaque(Polity polity, Location signLoc, String blueprint) {
      World world = signLoc.getWorld();
      if (world != null && world.isChunkLoaded(signLoc.getBlockX() >> 4, signLoc.getBlockZ() >> 4)) {
         String name = trim15(BlueprintPlanner.displayName(blueprint));
         writeSign(world, signLoc.getBlockX(), signLoc.getBlockY(), signLoc.getBlockZ(), trim15(polity.name()), name, polity.tier().name(), "Built");
         this.register(
            new PolitySign(world.getUID(), signLoc.getBlockX(), signLoc.getBlockY(), signLoc.getBlockZ(), polity.id(), SignRole.STRUCTURE_PLAQUE, name)
         );
      }
   }

   public void refreshAllLoaded() {
      for (Polity polity : this.registry.all()) {
         this.refreshPolity(polity);
      }
   }

   public void refreshPolity(Polity polity) {
      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world != null) {
         this.processPendingRemovals(polity);
         java.util.Set<String> keys = this.signsByPolity.get(polity.id());
         if (keys == null || keys.isEmpty()) {
            return;
         }

         for (String key : java.util.List.copyOf(keys)) {
            PolitySign sign = this.signs.get(key);
            if (sign == null || sign.polityId() != polity.id() || !sign.worldId().equals(world.getUID()) || !world.isChunkLoaded(sign.x() >> 4, sign.z() >> 4)) {
               continue;
            }

            Block block = world.getBlockAt(sign.x(), sign.y(), sign.z());
            if (!org.bukkit.Tag.ALL_SIGNS.isTagged(block.getType())) {
               this.signs.remove(key);
               this.unindexSign(sign);

               try {
                  this.store.deleteSign(sign.worldId(), sign.x(), sign.y(), sign.z());
               } catch (SQLException ignored) {
               }

               continue;
            }

            switch (sign.role()) {
               case NOTICE_POLITICS:
                  this.renderPolitics(world, polity, sign);
                  break;
               case NOTICE_DECREES:
                  this.renderDecrees(world, polity, sign);
                  break;
               case NOTICE_WANTED:
                  this.renderWanted(world, polity, sign);
                  break;
               case NOTICE_BUILDS:
                  this.renderBuilds(world, polity, sign);
                  break;
               case NOTICE_DIPLOMACY:
                  this.renderDiplomacy(world, polity, sign);
                  break;
               case MARKET_PRICE:
                  this.renderMarketPrice(world, polity, sign);
                  break;
               case PROTEST_SIGN:
                  this.renderProtest(world, polity, sign);
                  break;
               case STRIKE_SIGN:
                  this.renderStrike(world, polity, sign);
                  break;
               case STRUCTURE_PLAQUE:
                  writeSign(world, sign.x(), sign.y(), sign.z(), trim15(polity.name()), trim15(sign.label()), polity.tier().name(), "Standing");
               case BUILD_SITE:
            }
         }
      }
   }

   private void processPendingRemovals(Polity polity) {
      java.util.Set<SignRole> pending = this.pendingRoleRemovals.get(polity.id());
      if (pending == null) {
         return;
      }

      for (SignRole role : java.util.List.copyOf(pending)) {
         this.removeSignsByRole(polity.id(), role, false);
         boolean remaining = false;

         for (String key : this.keysOf(polity.id())) {
            PolitySign sign = this.signs.get(key);
            if (sign != null && sign.role() == role) {
               remaining = true;
               break;
            }
         }

         if (!remaining) {
            pending.remove(role);
         }
      }

      if (pending.isEmpty()) {
         this.pendingRoleRemovals.remove(polity.id());
         this.persistPendingRemovals(polity.id());
      }
   }

   private void renderPolitics(World world, Polity polity, PolitySign sign) {
      SettlementState st = this.settlements.get(polity);
      Leadership lead = this.leadership.get(polity);
      String title = polity.tier().leaderTitle(st.government());
      String leaderName = lead == null ? "None" : trim15(lead.leaderName());
      if (this.politics != null && this.politics.isRuined(polity.id())) {
         writeSign(world, sign.x(), sign.y(), sign.z(), "[!! ANARCHY !!]", "Status: RUINED", trim15(polity.tier().name()), trim15(polity.name()));
      } else if (this.politics != null && this.politics.isRioting(polity.id())) {
         writeSign(
            world,
            sign.x(),
            sign.y(),
            sign.z(),
            "[!! RIOTING !!]",
            "Unrest: " + st.unrest() + "%",
            "App: " + st.approval() + "%",
            this.politics.remainingRiotSeconds(polity.id()) + "s left"
         );
      } else if (this.politics != null && this.politics.isProtesting(polity.id())) {
         String demand = this.politics.protestDemandLabel(polity.id());
         String stage = this.politics.protestStageLabel(polity.id());
         writeSign(
            world, sign.x(), sign.y(), sign.z(), "[!! PROTEST !!]", trim15(stage.isEmpty() ? demand : stage), trim15(demand), "U:" + st.unrest() + " /appease"
         );
      } else if (this.politics != null && this.politics.isOnStrike(polity.id())) {
         PoliticsService.StrikeKind sk = this.politics.activeStrike(polity.id());
         String demand = this.politics.activeStrikeDemand(polity.id()).label();
         writeSign(
            world,
            sign.x(),
            sign.y(),
            sign.z(),
            "[!! STRIKE !!]",
            trim15(sk.label()),
            trim15(demand),
            trim15("/polity appease " + this.politics.strikeElapsedSeconds(polity.id()) + "s")
         );
      } else if (this.politics != null && this.politics.isStrikeThreat(polity.id())) {
         String demand = this.politics.activeStrikeDemand(polity.id()).label();
         writeSign(
            world,
            sign.x(),
            sign.y(),
            sign.z(),
            "[STRIKE THREAT]",
            trim15(demand),
            this.politics.strikeThreatSeconds(polity.id()) + "s to act",
            "/polity appease"
         );
      } else if (this.politics != null && this.politics.needsPostRiotCleanup(polity.id())) {
         writeSign(world, sign.x(), sign.y(), sign.z(), "[REBUILDING]", "Status: REBUILDING", "App:" + st.approval() + "% S:" + st.stability(), "Unrest: " + st.unrest() + "%");
      } else if (this.politics != null && this.politics.isCelebrating(polity.id())) {
         String reason = this.politics.celebrationReason(polity.id());
         writeSign(
            world,
            sign.x(),
            sign.y(),
            sign.z(),
            "[FESTIVAL!]",
            trim15(reason.isBlank() ? "Status: FESTIVAL" : reason),
            "App:" + st.approval() + "% S:" + st.stability(),
            "Unrest: " + st.unrest() + "%"
         );
      } else {
         String faction = trim15(title + ":" + leaderName);
         long secs = Math.max(0L, (st.nextElectionAt() - System.currentTimeMillis()) / 1000L);
         String term = secs >= 60L ? secs / 60L + "m" : secs + "s";
         writeSign(
            world,
            sign.x(),
            sign.y(),
            sign.z(),
            "[POLITICS]",
            faction,
            "App:" + st.approval() + "% S:" + st.stability(),
            trim15(st.rulingFaction().name().replace('_', ' ')) + " " + term
         );
      }
   }

   private void renderDecrees(World world, Polity polity, PolitySign sign) {
      if (this.politics != null) {
         FactionState fs = this.politics.getFactions(polity.id());
         String line2 = this.economy != null && this.economy.activeContract(polity.id()) != null
            ? "Need:" + this.economy.formatContractLine(polity.id())
            : "Trade:" + (fs.tradeOpen() ? "OPEN" : "SHUT");
         String line3;
         if (this.warfare != null && this.warfare.isAtWarAny(polity.id())) {
            WarState w = this.warfare
               .activeWars()
               .stream()
               .filter(war -> war.firstPolityId() == polity.id() || war.secondPolityId() == polity.id())
               .findFirst()
               .orElse(null);
            long foeId = w == null ? -1L : (w.firstPolityId() == polity.id() ? w.secondPolityId() : w.firstPolityId());
            String foe = foeId > 0L ? this.registry.byId(foeId).map(Polity::name).orElse("#" + foeId) : "Rival";
            line3 = "WAR:" + foe;
         } else {
            line3 = this.economy != null
               ? "Coins:" + polity.treasury() + " " + fs.taxLevel().substring(0, Math.min(3, fs.taxLevel().length()))
               : trim15(fs.warPosture() + "/" + fs.buildFocus());
         }

         PoliticsService.RulerDecree decree = this.politics.activeDecree(polity.id());
         String decLine = decree == PoliticsService.RulerDecree.STANDARD_RULE ? "Tax:" + fs.taxLevel() : trim15(decree.label());
         writeSign(world, sign.x(), sign.y(), sign.z(), "[DECREES]", decLine, trim15(line2), trim15(line3));
      }
   }

   private void renderDiplomacy(World world, Polity polity, PolitySign sign) {
      String l1 = "No Neighbors";
      String l2 = "Routes: 0";
      String l3 = this.politics != null ? this.politics.getFactions(polity.id()).warPosture() : "DEFENSIVE";
      if (this.warfare != null && this.warfare.isAtWarAny(polity.id())) {
         WarState w = this.warfare
            .activeWars()
            .stream()
            .filter(war -> war.firstPolityId() == polity.id() || war.secondPolityId() == polity.id())
            .findFirst()
            .orElse(null);
         if (w != null) {
            long foeId = w.firstPolityId() == polity.id() ? w.secondPolityId() : w.firstPolityId();
            String foe = this.registry.byId(foeId).map(Polity::name).orElse("#" + foeId);
            int ourScore = w.firstPolityId() == polity.id() ? w.warScore() : -w.warScore();
            l1 = "WAR:" + foe;
            l2 = "Score: " + (ourScore >= 0 ? "+" : "") + ourScore;
            l3 = "Cas:" + (w.firstPolityId() == polity.id() ? w.firstCasualties() : w.secondCasualties());
         }
      } else if (this.relations != null) {
         Relation best = null;
         int count = 0;

         for (Relation r : this.relations.all()) {
            if (r.firstPolityId() == polity.id() || r.secondPolityId() == polity.id()) {
               count++;
               if (best == null || r.trust() > best.trust()) {
                  best = r;
               }
            }
         }

         if (best != null) {
            long otherId = best.firstPolityId() == polity.id() ? best.secondPolityId() : best.firstPolityId();
            String other = this.registry.byId(otherId).map(Polity::name).orElse("#" + otherId);
            String tag = best.trust() >= 60 ? "ALLY:" : (best.trust() >= 25 ? "PACT:" : (best.trust() <= -25 ? "EMBARGO:" : "REL:"));
            l1 = tag + other;
            l3 = "Neighbors: " + count;
         }

         if (this.tradeRoutes != null) {
            List<TradeRoute> routes = this.tradeRoutes.routesFor(polity.id());
            long active = routes.stream().filter(r -> "IN_TRANSIT".equals(r.state())).count();
            l2 = active > 0L
               ? "Caravans: " + active + " live"
               : (this.politics != null && !this.politics.getFactions(polity.id()).tradeOpen() ? "Trade: CLOSED" : "Routes: " + routes.size());
         }
      }

      writeSign(world, sign.x(), sign.y(), sign.z(), "[DIPLOMACY]", trim15(l1), trim15(l2), trim15(l3));
   }

   private void renderWanted(World world, Polity polity, PolitySign sign) {
      long now = System.currentTimeMillis();
      java.util.List<WantedEntry> active = new java.util.ArrayList<>(this.wanted.active(now).stream().filter(e -> e.polityId() == polity.id()).toList());
      active.sort(java.util.Comparator.comparingLong(WantedEntry::expiresAt).reversed());
      if (active.isEmpty()) {
         writeSign(world, sign.x(), sign.y(), sign.z(), "[WANTED]", "None", "Charges: 0", trim15(polity.name()));
      } else {
         WantedEntry top = active.get(0);
         String playerName = this.plugin.getServer().getOfflinePlayer(top.playerId()).getName();
         if (playerName == null || playerName.isBlank()) {
            playerName = "Outlaw";
         }

         String charges = this.wanted.compactSummary(polity.id(), top.playerId());
         long secs = this.wanted.remainingMillis(polity.id(), top.playerId(), now) / 1000L;
         writeSign(world, sign.x(), sign.y(), sign.z(), "[WANTED]", trim15(playerName), trim15(charges), secs + "s remaining");
      }
   }

   private void renderBuilds(World world, Polity polity, PolitySign sign) {
      int active = this.construction == null ? 0 : this.construction.activeJobs(polity.id());
      int repairs = this.construction == null ? 0 : this.construction.pendingRepairCount(polity.id());
      int chunks = this.registry.chunkCount(polity.id());
      boolean clearing = this.construction != null && this.construction.hasActiveClearTask(polity.id());
      writeSign(
         world,
         sign.x(),
         sign.y(),
         sign.z(),
         "[WORKS]",
         clearing ? "Clearing Land" : "Tier: " + polity.tier().name(),
         "Jobs:" + active + " Rep:" + repairs,
         "Chunks: " + chunks
      );
   }

   private void renderMarketPrice(World world, Polity polity, PolitySign sign) {
      String resource = null;
      if (this.storage != null) {
         PolityContainer chest = this.storage.at(new Location(world, sign.x(), sign.y() - 1, sign.z())).orElse(null);
         if (chest != null && chest.role().marketResource() != null) {
            resource = chest.role().marketResource();
         }
      }

      SettlementState st = this.settlements.get(polity);
      MillService mill = this.economy != null ? this.economy.mill() : null;
      int bread = mill != null ? mill.breadOf(polity) : 0;
      int grain = mill != null ? mill.grainOf(polity) : 0;
      if (resource == null) {
         writeSign(
            world,
            sign.x(),
            sign.y(),
            sign.z(),
            "[MARKET]",
            "F:" + st.food() + (bread > 0 ? " B:" + bread : ""),
            "W:" + st.wood() + " S:" + st.stone(),
            "I:" + st.iron() + (grain > 0 ? " G:" + grain : "")
         );
         return;
      }

      Leadership lead = this.leadership.get(polity);
      boolean tradeBuff = lead != null && lead.hasTrait(RulerTrait.TRADE_MEGALOMANIAC);
      int stock = st.resource(resource);
      int buyBatch = this.economy != null
         ? this.economy.effectiveBuyBatch(polity, resource, stock, null)
         : EconomyService.dynamicBuyBatch(resource, stock, tradeBuff);
      int sellBatch = this.economy != null ? this.economy.effectiveSellBatch(polity, resource, stock) : EconomyService.dynamicSellBatch(resource, stock);
      String stockLine = "Stock: " + stock;
      if ("food".equals(resource) && bread > 0) {
         stockLine = "S:" + stock + " B:" + bread;
      } else if ("food".equals(resource) && grain > 0) {
         stockLine = "S:" + stock + " G:" + grain;
      }

      writeSign(
         world,
         sign.x(),
         sign.y(),
         sign.z(),
         "[" + resource.toUpperCase() + " STALL]",
         "Buy " + buyBatch + ": 1 Em",
         "Sell " + sellBatch + ": 1 Em",
         stockLine
      );
   }

   private void renderProtest(World world, Polity polity, PolitySign sign) {
      SettlementState st = this.settlements.get(polity);
      String demand = this.politics != null ? this.politics.protestDemandLabel(polity.id()) : null;
      String slogan = demand != null && !demand.isBlank() ? demand : (sign.label() != null && !sign.label().isBlank() ? sign.label() : "Demand: n/a");
      writeSign(world, sign.x(), sign.y(), sign.z(), "[PROTEST]", trim15(slogan), "Approval: " + st.approval() + "%", "Unrest: " + st.unrest() + "%");
   }

   private void renderStrike(World world, Polity polity, PolitySign sign) {
      if (this.politics == null || !this.politics.isOnStrike(polity.id())) {
         writeSign(world, sign.x(), sign.y(), sign.z(), "[STRIKE]", "No strike", "", "");
         return;
      }

      PoliticsService.StrikeKind kind = this.politics.activeStrike(polity.id());
      String demand = this.politics.activeStrikeDemand(polity.id()).label();
      writeSign(
         world,
         sign.x(),
         sign.y(),
         sign.z(),
         "[ON STRIKE]",
         trim15(demand),
         trim15(kind.label()),
         this.politics.strikeElapsedSeconds(polity.id()) + "s out"
      );
   }

   public static void writeSign(World world, int x, int y, int z, String l0, String l1, String l2, String l3) {
      Block block = world.getBlockAt(x, y, z);
      if (block.getState(false) instanceof Sign sign) {
         SignSide front = sign.getSide(Side.FRONT);
         String t0 = trim15(l0);
         String t1 = trim15(l1);
         String t2 = trim15(l2);
         String t3 = trim15(l3);
         if (sameLine(front.line(0), t0) && sameLine(front.line(1), t1) && sameLine(front.line(2), t2) && sameLine(front.line(3), t3)) {
            return;
         }

         front.line(0, Component.text(t0));
         front.line(1, Component.text(t1));
         front.line(2, Component.text(t2));
         front.line(3, Component.text(t3));
         sign.update(false, false);
      }
   }

   private static boolean sameLine(Component line, String text) {
      return line == null ? text.isEmpty() : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(line).equals(text);
   }

   private static String trim15(String text) {
      if (text == null) {
         return "";
      } else {
         return text.length() <= 15 ? text : text.substring(0, 15);
      }
   }
}
