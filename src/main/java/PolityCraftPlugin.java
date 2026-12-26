package dev.politycraft;

import dev.politycraft.bridge.StrataBridge;
import dev.politycraft.command.PolityCommand;
import dev.politycraft.data.PolityStore;
import dev.politycraft.listener.ConstructionListener;
import dev.politycraft.listener.ContainerSyncListener;
import dev.politycraft.listener.CrimeListener;
import dev.politycraft.listener.FoundingBellListener;
import dev.politycraft.listener.EntityLifecycleListener;
import dev.politycraft.listener.HarvestContributionListener;
import dev.politycraft.listener.TerritoryListener;
import dev.politycraft.listener.WarListener;
import dev.politycraft.service.AvatarService;
import dev.politycraft.service.ChainOfCommandService;
import dev.politycraft.service.ChronicleService;
import dev.politycraft.service.ChunkTicketManager;
import dev.politycraft.service.ConstructionService;
import dev.politycraft.service.CourierService;
import dev.politycraft.service.CrimeResponse;
import dev.politycraft.service.EconomyService;
import dev.politycraft.service.MarketService;
import dev.politycraft.service.IndustryService;
import dev.politycraft.service.ExpansionService;
import dev.politycraft.service.HeraldryService;
import dev.politycraft.service.JailService;
import dev.politycraft.service.LeadershipLedger;
import dev.politycraft.service.MigrationService;
import dev.politycraft.service.PoliticsService;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.RelationsLedger;
import dev.politycraft.service.RoleAllocator;
import dev.politycraft.service.RoleService;
import dev.politycraft.service.SettlementLedger;
import dev.politycraft.service.SignBoardService;
import dev.politycraft.service.StandingLedger;
import dev.politycraft.service.StorageService;
import dev.politycraft.service.TradeRoadService;
import dev.politycraft.service.RoadModernizationService;
import dev.politycraft.service.TradeRouteService;
import dev.politycraft.service.VanillaVillageScanner;
import dev.politycraft.service.VillageSaveService;
import dev.politycraft.service.VillageSimulation;
import dev.politycraft.service.VillagerBehaviorService;
import dev.politycraft.service.WantedLedger;
import dev.politycraft.service.WarfareService;
import java.sql.SQLException;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;

public final class PolityCraftPlugin extends JavaPlugin {
   private PolityStore store;
   private ChunkTicketManager tickets;
   private VillagerBehaviorService routines;
   private VillageSaveService villageSaves;
   private ConstructionService construction;
   private MarketService market;
   private IndustryService industry;
   private StrataBridge strataBridge;

   public void onEnable() {
      this.saveDefaultConfig();

      try {
         this.store = new PolityStore(this);
         PolityRegistry registry = new PolityRegistry();
         this.store.loadPolities().forEach(registry::add);
         this.store.loadChunks().forEach(row -> registry.loadClaim(row.worldId(), row.chunkX(), row.chunkZ(), row.polityId(), row.isCapital()));
         long decayMillis = Math.max(1L, this.getConfig().getLong("crime.decay-seconds", 86400L)) * 1000L;
         StandingLedger standing = new StandingLedger(this.store, decayMillis);
         this.store.loadStanding().forEach(standing::load);
         SettlementLedger settlements = new SettlementLedger(this.store, Math.max(1, this.getConfig().getInt("economy.stock-cap", 1000000)));
         this.store.loadSettlementStates().forEach(settlements::load);
         StorageService storage = new StorageService(this, this.store, settlements);
         RelationsLedger relations = new RelationsLedger(this.store);
         this.store.loadRelations().forEach(relations::load);
         this.store.loadTreaties().forEach(relations::loadTreaty);
         LeadershipLedger leadership = new LeadershipLedger(this.store);
         this.store.loadLeadership().forEach(leadership::load);
         WantedLedger wanted = new WantedLedger(this.store::saveWanted, this.store::deleteWanted, this.store::saveWantedCharge, this.store::deleteWantedCharges);
         this.store.loadWanted().forEach(wanted::load);
         this.store.loadWantedCharges().forEach(wanted::loadCharge);
         this.tickets = new ChunkTicketManager(this, registry, relations);
         HeraldryService heraldry = new HeraldryService(this, this.store);
         RoleService roles = new RoleService(this);
         VanillaVillageScanner vanillaScanner = new VanillaVillageScanner(this, this.store);
         vanillaScanner.setRegistry(registry);
         SignBoardService signBoard = new SignBoardService(this, this.store, registry, settlements, leadership, wanted);
         ConstructionService construction = new ConstructionService(this, this.store, registry, settlements, storage, roles, heraldry, signBoard);
         construction.setLeadership(leadership);
         construction.setVanillaScanner(vanillaScanner);
         TradeRoadService tradeRoads = new TradeRoadService(this, construction, vanillaScanner);
         tradeRoads.wire(this.store, this.tickets);
         RoadModernizationService roadModernization = new RoadModernizationService(this, registry, construction, vanillaScanner);
         roadModernization.wire(this.store);
         tradeRoads.setModernization(roadModernization);
         construction.setRoadModernization(roadModernization);
         RoleAllocator roleAllocator = new RoleAllocator(this, this.store, registry, settlements, roles, construction);
         roleAllocator.setLeadership(leadership);
         ExpansionService expansion = new ExpansionService(this, this.store, registry, settlements, construction, this.tickets);
         expansion.setLeadership(leadership);
         expansion.setVanillaScanner(vanillaScanner);
         expansion.setRoadModernization(roadModernization);
         PoliticsService politics = new PoliticsService(this, this.store, registry, settlements, leadership, roles, heraldry);
         construction.setPolitics(politics);
         expansion.setPolitics(politics);
         EconomyService economy = new EconomyService(this, this.store, registry, settlements);
         economy.setLeadership(leadership);
         MarketService market = new MarketService(this, this.store, settlements, construction, roles);
         market.setEconomy(economy);
         economy.setMarket(market);
         IndustryService industry = new IndustryService(this, this.store, settlements, construction);
         economy.setIndustry(industry);
         this.construction = construction;
         this.market = market;
         this.industry = industry;
         MigrationService migration = new MigrationService(this, this.store, registry, settlements, construction, roles);
         migration.setLeadership(leadership);
         migration.setPolitics(politics);
         migration.setMill(market.mill());
         ChronicleService chronicle = new ChronicleService(this, this.store, leadership);
         chronicle.wire(construction, politics);
         chronicle.wireV9(settlements, vanillaScanner);
         politics.wireExtras(this.tickets, chronicle, expansion);
         politics.setMigration(migration);
         politics.setConstruction(construction);
         politics.setSignBoard(signBoard);
         politics.setStanding(standing);
         ChainOfCommandService chainOfCommand = new ChainOfCommandService(this.store, roles, leadership, settlements);
         chainOfCommand.setVanillaScanner(vanillaScanner);
         chainOfCommand.setConstruction(construction);
         construction.setChainOfCommand(chainOfCommand);
         politics.setChainOfCommand(chainOfCommand);
         politics.setEconomy(economy);
         economy.setDiplomacyAndTown(relations, politics, construction, standing);
         construction.setEconomy(economy);
         expansion.setEconomy(economy);
         expansion.setReclaimCollaborators(storage, signBoard, heraldry);
         roleAllocator.setEconomy(economy);
         signBoard.wire(politics, construction);
         signBoard.setEconomy(economy);
         signBoard.setStorage(storage);
         JailService jail = new JailService(this, registry, construction, wanted);
         jail.setStoreAndRoles(this.store, roles);
         jail.setStanding(standing);
         jail.setPoliticsAndSettlements(politics, settlements);
         jail.loadPersisted();
         CourierService couriers = new CourierService(this, registry, settlements, storage, relations, roles, this.tickets);
         couriers.setEconomy(economy);
         couriers.setConstruction(construction);
         TradeRouteService tradeRoutes = new TradeRouteService(this, this.store, registry, settlements, storage, relations, couriers);
         tradeRoutes.setLeadership(leadership);
         tradeRoutes.setConstruction(construction);
         tradeRoutes.setTradeRoads(tradeRoads);
         tradeRoutes.setPoliticsAndEconomy(politics, economy);
         tradeRoutes.wireAlerts(chronicle, signBoard);
         WarfareService warfare = new WarfareService(this, this.store, registry, relations, settlements, roles, construction, storage, heraldry, this.tickets);
         warfare.setSignBoard(signBoard);
         warfare.setPolitics(politics);
         warfare.setChronicle(chronicle);
         politics.setWarfare(warfare);
         signBoard.wireDiplomacy(relations, warfare, tradeRoutes);
         CrimeResponse crimeResponse = new CrimeResponse(this, registry, wanted, roles);
         crimeResponse.setSignBoard(signBoard);
         crimeResponse.setJail(jail);
         crimeResponse.setPolitics(politics);
         crimeResponse.setStore(this.store);
         crimeResponse.setStanding(standing);
         crimeResponse.setSettlements(settlements);
         crimeResponse.setConstruction(construction);
         jail.setCrimeResponse(crimeResponse);
         AvatarService avatars = new AvatarService(this);
         avatars.setRoles(roles);
         this.routines = new VillagerBehaviorService(this, registry, roles, storage, construction, expansion, wanted, relations, leadership, settlements);
         this.routines.wire(jail, politics, crimeResponse, signBoard);
         this.routines.setCrimeStore(this.store);
         this.routines.wireV6(avatars, economy);
         this.routines.setCouriers(couriers);
         this.routines.setWarfare(warfare);
         this.routines.setVanillaScanner(vanillaScanner);
         this.routines.setRoleAllocator(roleAllocator);
         this.routines.setChainOfCommand(chainOfCommand);
         migration.setVanillaScanner(vanillaScanner);
         migration.setRoutines(this.routines);
         VillageSimulation simulation = new VillageSimulation(
            this,
            this.store,
            registry,
            settlements,
            storage,
            relations,
            leadership,
            roles,
            roleAllocator,
            construction,
            expansion,
            politics,
            tradeRoutes,
            warfare,
            crimeResponse,
            this.tickets,
            signBoard
         );
         simulation.setEconomyAndMigration(economy, migration);
         simulation.setMarket(market);
         simulation.setIndustry(industry);
         warfare.setIndustry(industry);
         simulation.setVanillaScanner(vanillaScanner);
         simulation.setChainOfCommand(chainOfCommand);
         this.villageSaves = new VillageSaveService(this, this.store, registry, settlements, leadership, politics, this.tickets);
         if (this.getConfig().getBoolean("villages.restore-missing-enabled", false)) {
            this.villageSaves.restoreMissing();
         }
         simulation.setVillageSaves(this.villageSaves);
         PluginManager pm = this.getServer().getPluginManager();
         CrimeListener crimeListener = new CrimeListener(
            this, registry, standing, roles, construction, storage, wanted, crimeResponse, leadership, politics, jail
         );
         crimeListener.setEconomy(economy);
         crimeListener.setSignBoard(signBoard);
         crimeListener.wireV9(vanillaScanner, couriers, chronicle);
         crimeListener.setRoutines(this.routines);
         pm.registerEvents(crimeListener, this);
         ContainerSyncListener containerSync = new ContainerSyncListener(this, registry, storage, signBoard);
         pm.registerEvents(containerSync, this);
         ConstructionListener constructionListener = new ConstructionListener(this, construction);
         constructionListener.setJail(jail);
         pm.registerEvents(constructionListener, this);
         pm.registerEvents(couriers, this);
         pm.registerEvents(new HarvestContributionListener(registry, storage), this);
         pm.registerEvents(new FoundingBellListener(), this);
         TerritoryListener territoryListener = new TerritoryListener(
            registry, this.tickets, Math.max(0, this.getConfig().getInt("territory.buffer-blocks", 24))
         );
         territoryListener.wireDiscovery(this.store, settlements, leadership, politics);
         pm.registerEvents(territoryListener, this);
         pm.registerEvents(new WarListener(registry, relations, roles, warfare), this);
         EntityLifecycleListener lifecycleListener = new EntityLifecycleListener(registry, roles);
         lifecycleListener.wirePolitics(leadership, politics);
         lifecycleListener.wireV9(this.store, vanillaScanner);
         lifecycleListener.setCrimeListener(crimeListener);
         lifecycleListener.setRoutines(this.routines);
         lifecycleListener.setChainOfCommand(chainOfCommand);
         pm.registerEvents(lifecycleListener, this);
         PolityCommand commandHandler = new PolityCommand(
            this,
            this.store,
            registry,
            standing,
            wanted,
            settlements,
            storage,
            relations,
            leadership,
            politics,
            tradeRoutes,
            warfare,
            construction,
            expansion,
            roles,
            this.tickets,
            simulation,
            signBoard,
            this.routines,
            chronicle,
            economy,
            migration
         );
         commandHandler.setJail(jail);
         commandHandler.setVanillaScanner(vanillaScanner);
         commandHandler.setCrimeResponse(crimeResponse);
         commandHandler.setRoleAllocatorAndSaves(roleAllocator, this.villageSaves);
         commandHandler.setChainOfCommand(chainOfCommand);
         this.strataBridge = new StrataBridge(this, this.store, registry, construction);
         commandHandler.setStrataBridge(this.strataBridge);
         PluginCommand cmd = this.getCommand("polity");
         if (cmd != null) {
            cmd.setExecutor(commandHandler);
            cmd.setTabCompleter(commandHandler);
         }

         this.strataBridge.start();
         if (!this.strataBridge.hooked()) {
            final StrataBridge bridge = this.strataBridge;
            final int[] tries = {0};
            final org.bukkit.scheduler.BukkitTask[] retry = new org.bukkit.scheduler.BukkitTask[1];
            retry[0] = this.getServer().getScheduler().runTaskTimer(this, () -> {
               if (this.strataBridge != bridge || bridge.hooked() || !this.isEnabled() || tries[0]++ >= 60) {
                  retry[0].cancel();
                  return;
               }
               org.bukkit.plugin.Plugin strata = this.getServer().getPluginManager().getPlugin("Strata");
               if (strata != null && strata.isEnabled()) {
                  bridge.start();
               }
            }, 40L, 100L);
         }

         this.tickets.rebalance();
         signBoard.refreshAllLoaded();
         chronicle.refreshAllLoaded(registry);
         long buildTicks = Math.max(5L, this.getConfig().getLong("simulation.construction-interval-ticks", 10L));
         long routineTicks = Math.max(5L, this.getConfig().getLong("simulation.routine-interval-ticks", 8L));
         long tacticalTicks = Math.max(10L, this.getConfig().getLong("simulation.tactical-interval-ticks", 16L));
         long economyTicks = Math.max(60L, this.getConfig().getLong("simulation.economy-interval-ticks", 200L));
         long civicTicks = Math.max(200L, this.getConfig().getLong("simulation.interval-ticks", 400L));
         long auditTicks = Math.max(400L, this.getConfig().getLong("simulation.audit-interval-ticks", 1200L));
         long signTicks = Math.max(100L, this.getConfig().getLong("politics.noticeboard-refresh-seconds", 25L) * 20L);
         BukkitScheduler scheduler = this.getServer().getScheduler();
         scheduler.runTaskTimer(this, construction::tick, buildTicks, buildTicks);
         scheduler.runTaskTimer(this, this.routines::tick, routineTicks, routineTicks);
         scheduler.runTaskTimer(this, this.routines::syncAvatarPositions, 2L, 2L);
         scheduler.runTaskTimer(this, () -> {
            couriers.tick();
            crimeResponse.tick();
            jail.tick();
            warfare.tick();
         }, tacticalTicks, tacticalTicks);
         scheduler.runTaskTimer(this, tradeRoads::tick, 20L, 20L);
         scheduler.runTaskTimer(this, roadModernization::tick, 100L, 100L);
         scheduler.runTaskTimer(this, simulation::runEconomyTick, economyTicks, economyTicks);
         scheduler.runTaskTimer(this, simulation::runCycle, civicTicks, civicTicks);
         scheduler.runTaskTimer(this, () -> {
            signBoard.refreshAllLoaded();
            chronicle.refreshAllLoaded(registry);
         }, signTicks, signTicks);
         scheduler.runTaskTimer(this, this.tickets::rebalance, auditTicks, auditTicks);
         scheduler.runTaskTimer(this, containerSync::sweepOrphans, auditTicks, auditTicks);
         this.getLogger().info("PolityCraft 1.0.0 enabled: polities=" + registry.all().size() + " activeTickets=" + this.tickets.totalTicketedChunks());
      } catch (SQLException exception) {
         this.getLogger().severe("SQLite initialization failed: " + exception.getMessage());
         this.getServer().getPluginManager().disablePlugin(this);
      }
   }

   public void onDisable() {
      this.shutdownStep("Strata bridge", () -> {
         if (this.strataBridge != null) {
            this.strataBridge.stop();
         }
      });
      this.shutdownStep("village save", () -> {
         if (this.villageSaves != null) {
            this.villageSaves.saveAll();
         }
      });
      this.shutdownStep("display cleanup", () -> {
         if (this.routines != null) {
            this.routines.cleanupDisplays();
         }
      });
      this.shutdownStep("chunk tickets", () -> {
         if (this.tickets != null) {
            this.tickets.releaseAll();
         }
      });
      this.shutdownStep("industry flush", () -> {
         if (this.industry != null) {
            this.industry.flush();
         }
      });
      this.shutdownStep("market flush", () -> {
         if (this.market != null) {
            this.market.flush();
         }
      });
      this.shutdownStep("construction flush", () -> {
         if (this.construction != null) {
            this.construction.flushRuntimeState();
         }
      });
      if (this.store != null) {
         try {
            this.store.close();
         } catch (SQLException exception) {
            this.getLogger().severe("Could not close SQLite cleanly: " + exception.getMessage());
         }
      }
   }

   private void shutdownStep(String label, Runnable step) {
      try {
         step.run();
      } catch (RuntimeException exception) {
         this.getLogger().warning("Could not finish " + label + " on disable: " + exception.getMessage());
      }
   }
}
