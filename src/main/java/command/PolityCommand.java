package dev.politycraft.command;

import dev.politycraft.bridge.StrataBridge;
import dev.politycraft.data.PolityStore;
import dev.politycraft.model.BuildFootprint;
import dev.politycraft.model.BuildJob;
import dev.politycraft.model.CitizenTrait;
import dev.politycraft.model.ElectionRecord;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.Polity;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.SettlementState;
import dev.politycraft.model.TradeRoute;
import dev.politycraft.model.WantedEntry;
import dev.politycraft.model.WarState;
import dev.politycraft.service.BlueprintPlanner;
import dev.politycraft.service.ChainOfCommandService;
import dev.politycraft.service.ChronicleService;
import dev.politycraft.service.ChunkTicketManager;
import dev.politycraft.service.ConstructionService;
import dev.politycraft.service.CrimeResponse;
import dev.politycraft.service.EconomyService;
import dev.politycraft.service.ExpansionService;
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
import dev.politycraft.service.TradeRouteService;
import dev.politycraft.service.VanillaVillageScanner;
import dev.politycraft.service.VillageSaveService;
import dev.politycraft.service.VillageSimulation;
import dev.politycraft.service.VillagerBehaviorService;
import dev.politycraft.service.WantedLedger;
import dev.politycraft.service.WarfareService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TextComponent.Builder;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class PolityCommand implements CommandExecutor, TabCompleter {
   static final List<String> STATE_NAMESPACES = List.of("alarm_gates", "aqueduct", "economy", "industry", "jail_labor", "jail_pits", "land_clearing", "mill", "politics", "purse", "road_dirt_tiles", "sign_removals", "trade_road_pairs", "trade_road_projects", "wall_bounds");
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final StandingLedger standing;
   private final WantedLedger wanted;
   private final SettlementLedger settlements;
   private final StorageService storage;
   private final RelationsLedger relations;
   private final LeadershipLedger leadership;
   private final PoliticsService politics;
   private final TradeRouteService tradeRoutes;
   private final WarfareService warfare;
   private final ConstructionService construction;
   private final ExpansionService expansion;
   private final RoleService roles;
   private final ChunkTicketManager tickets;
   private final VillageSimulation simulation;
   private final SignBoardService signBoard;
   private final VillagerBehaviorService routines;
   private final ChronicleService chronicle;
   private final EconomyService economy;
   private final MigrationService migration;
   private JailService jail;
   private VanillaVillageScanner vanillaScanner;
   private CrimeResponse crimeResponse;
   private RoleAllocator roleAllocator;
   private VillageSaveService villageSaves;
   private ChainOfCommandService chainOfCommand;
   private StrataBridge strataBridge;
   private final Map<UUID, Long> reparationPaidAt = new java.util.HashMap<>();

   public void setChainOfCommand(ChainOfCommandService chainOfCommand) {
      this.chainOfCommand = chainOfCommand;
   }

   public void setStrataBridge(StrataBridge strataBridge) {
      this.strataBridge = strataBridge;
   }

   public void setCrimeResponse(CrimeResponse crimeResponse) {
      this.crimeResponse = crimeResponse;
   }

   public void setRoleAllocatorAndSaves(RoleAllocator roleAllocator, VillageSaveService villageSaves) {
      this.roleAllocator = roleAllocator;
      this.villageSaves = villageSaves;
   }

   public PolityCommand(
      JavaPlugin plugin,
      PolityStore store,
      PolityRegistry registry,
      StandingLedger standing,
      WantedLedger wanted,
      SettlementLedger settlements,
      StorageService storage,
      RelationsLedger relations,
      LeadershipLedger leadership,
      PoliticsService politics,
      TradeRouteService tradeRoutes,
      WarfareService warfare,
      ConstructionService construction,
      ExpansionService expansion,
      RoleService roles,
      ChunkTicketManager tickets,
      VillageSimulation simulation,
      SignBoardService signBoard,
      VillagerBehaviorService routines,
      ChronicleService chronicle,
      EconomyService economy,
      MigrationService migration
   ) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.standing = standing;
      this.wanted = wanted;
      this.settlements = settlements;
      this.storage = storage;
      this.relations = relations;
      this.leadership = leadership;
      this.politics = politics;
      this.tradeRoutes = tradeRoutes;
      this.warfare = warfare;
      this.construction = construction;
      this.expansion = expansion;
      this.roles = roles;
      this.tickets = tickets;
      this.simulation = simulation;
      this.signBoard = signBoard;
      this.routines = routines;
      this.chronicle = chronicle;
      this.economy = economy;
      this.migration = migration;
   }

   public void setJail(JailService jail) {
      this.jail = jail;
   }

   public void setVanillaScanner(VanillaVillageScanner vanillaScanner) {
      this.vanillaScanner = vanillaScanner;
   }

   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (args.length > 0 && args[0].equalsIgnoreCase("admin")) {
         this.admin(sender, args);
         return true;
      }

      if (sender instanceof Player player) {
         if (args.length == 0) {
            player.sendMessage(
               Component.text(
                  "Usage: /polity <info|gov|government|chronicle|repay|politics|economy|history|trade|diplomacy|war|donate|buy|hire|bail|parley|appease|admin>",
                  NamedTextColor.AQUA
               )
            );
            return true;
         }

         try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
               case "info":
                  this.info(player);
                  break;
               case "gov":
               case "government":
                  this.govInfo(player, args);
                  break;
               case "chronicle":
                  this.chronicleBook(player, args);
                  break;
               case "repay":
                  this.repay(player);
                  break;
               case "politics":
                  this.politicsInfo(player);
                  break;
               case "economy":
                  this.economyInfo(player);
                  break;
               case "history":
                  this.historyInfo(player);
                  break;
               case "trade":
                  this.tradeInfo(player);
                  break;
               case "diplomacy":
                  this.diplomacyInfo(player);
                  break;
               case "war":
                  this.warInfo(player);
                  break;
               case "donate":
                  this.donate(player, args);
                  break;
               case "buy":
                  this.buy(player, args);
                  break;
               case "hire":
                  this.hire(player, args);
                  break;
               case "bail":
                  this.bail(player, args);
                  break;
               case "parley":
                  this.parley(player);
                  break;
               case "appease":
                  this.appease(player);
                  break;
               default:
                  player.sendMessage(
                     Component.text(
                        "Usage: /polity <info|gov|government|chronicle|repay|politics|economy|history|trade|diplomacy|war|donate|buy|hire|bail|parley|appease|admin>",
                        NamedTextColor.AQUA
                     )
                  );
            }
         } catch (RuntimeException exception) {
            this.plugin.getLogger().log(Level.WARNING, "/polity " + args[0] + " failed", exception);
            player.sendMessage(Component.text("Command failed: " + exception.getMessage(), NamedTextColor.RED));
         }

         return true;
      } else {
         sender.sendMessage("Player-only command. Use /polity admin.");
         return true;
      }
   }

   private void appease(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("Stand inside a town to negotiate.", NamedTextColor.GRAY));
      } else if (!this.politics.isProtesting(polity.id()) && !this.politics.isOnStrike(polity.id())) {
         player.sendMessage(Component.text(polity.name() + " has no active strike or protest to appease.", NamedTextColor.GREEN));
      } else {
         ItemStack cost = new ItemStack(Material.EMERALD, 2);
         if (!player.getInventory().containsAtLeast(cost, 2)) {
            player.sendMessage(Component.text("Bring 2 Emeralds to appease the crowd in " + polity.name() + ".", NamedTextColor.RED));
         } else {
            player.getInventory().removeItem(new ItemStack[]{cost});
            if (this.politics.appeaseUnrest(polity, player.getWorld(), player)) {
               if (this.economy != null) {
                  this.economy.addTreasury(polity, 2L);
               }
               player.sendMessage(Component.text("Paid 2 Emeralds to settle grievances in " + polity.name() + ".", NamedTextColor.GREEN));
            } else {
               refund(player, Material.EMERALD, 2);
               player.sendMessage(Component.text(polity.name() + " could not be appeased right now; 2 Emeralds refunded.", NamedTextColor.RED));
            }
         }
      }
   }

   private void info(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         SettlementState s = this.settlements.get(polity);
         Leadership l = this.leadership.get(polity);
         long now = System.currentTimeMillis();
         long termSec = l.termEndsAt() > now ? (l.termEndsAt() - now) / 1000L : 0L;
         String status = this.politics.isRuined(polity.id())
            ? "FALLEN (ANARCHY)"
            : (
               this.politics.isRioting(polity.id())
                  ? "RIOT (" + this.politics.remainingRiotSeconds(polity.id()) + "s)"
                  : (this.politics.isProtesting(polity.id()) ? "PROTESTING" : "ORDER")
            );
         NamedTextColor statusColor = this.politics.isRuined(polity.id())
            ? NamedTextColor.DARK_RED
            : (
               this.politics.isRioting(polity.id())
                  ? NamedTextColor.RED
                  : (this.politics.isProtesting(polity.id()) ? NamedTextColor.GOLD : NamedTextColor.GREEN)
            );
         String title = polity.tier().leaderTitle(s.government());
         player.sendMessage(
            ((TextComponent)Component.text("=== " + polity.name() + " (", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD})
                  .append(Component.text(polity.tier().name(), NamedTextColor.AQUA, new TextDecoration[]{TextDecoration.BOLD})))
               .append(Component.text(") ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}))
         );
         player.sendMessage(
            ((TextComponent)Component.text("Status: ", NamedTextColor.AQUA).append(Component.text(status, statusColor)))
               .append(
                  Component.text(
                     " | Chunks="
                        + this.registry.chunkCount(polity.id())
                        + " | Active="
                        + this.tickets.isActive(polity.id())
                        + " | Crest="
                        + polity.heraldry().signature(),
                     NamedTextColor.GRAY
                  )
               )
         );
         player.sendMessage(
            ((TextComponent)Component.text("Ruler: ", NamedTextColor.AQUA).append(Component.text(rulerLabel(title, l.leaderName()), NamedTextColor.YELLOW)))
               .append(Component.text(" (" + s.government().displayName() + " / " + s.rulingFaction() + ") | Term " + formatSpan(termSec), NamedTextColor.WHITE))
         );
         player.sendMessage(
            ((TextComponent)Component.text("Civic: ", NamedTextColor.AQUA)
                  .append(Component.text("Approval " + s.approval() + "%", s.approval() < 35 ? NamedTextColor.RED : NamedTextColor.GREEN)))
               .append(Component.text(" | Stability " + s.stability() + "% | Unrest " + s.unrest() + "% | Tax " + s.taxRate() + "%", NamedTextColor.WHITE))
         );
         player.sendMessage(
            Component.text("Stores: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Food="
                        + s.food()
                        + " Wood="
                        + s.wood()
                        + " Stone="
                        + s.stone()
                        + " Iron="
                        + s.iron()
                        + " | Treasury="
                        + polity.treasury()
                        + " coins (+"
                        + this.economy.lastTaxOf(polity.id())
                        + "/-"
                        + this.economy.lastUpkeepOf(polity.id())
                        + ")",
                     NamedTextColor.GOLD
                  )
               )
         );
         World infoWorld = this.plugin.getServer().getWorld(polity.worldId());
         boolean infoLoaded = infoWorld != null && infoWorld.isChunkLoaded(polity.centerChunkX(), polity.centerChunkZ());
         int popCount = 0;
         int horseGuards = 0;
         int golemCount = 0;
         if (infoLoaded) {
            List<Villager> res = this.simulation.residentsOf(infoWorld, polity);
            popCount = res.size();

            for (Villager v : res) {
               if (this.roles.hasRole(v, RoleType.HORSE_GUARD, polity.id())) {
                  horseGuards++;
               }
            }

            golemCount = (int)infoWorld.getEntitiesByClass(IronGolem.class)
               .stream()
               .filter(g -> !g.isDead() && this.roles.hasRole(g, RoleType.GUARD, polity.id()))
               .count();
         }

         String homeSummary = this.vanillaScanner != null
            ? this.vanillaScanner.assignedHomeCount(polity.id()) + "/" + this.vanillaScanner.homesOf(polity.id()).size() + " assigned"
            : this.migration.housingCapacity(polity.id()) + " cap";
         player.sendMessage(
            Component.text("People: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     (infoLoaded ? popCount + " citizens" : "unloaded") + " | Golems=" + golemCount + " | Horse Guards=" + horseGuards, NamedTextColor.GREEN
                  )
               )
         );
         player.sendMessage(
            Component.text("Growth: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Homes="
                        + homeSummary
                        + " | Migrants="
                        + this.migration.totalArrived(polity.id())
                        + " | Builds="
                        + this.construction.activeJobs(polity.id())
                        + " | Repairs="
                        + this.construction.pendingRepairCount(polity.id()),
                     NamedTextColor.WHITE
                  )
               )
         );
         if (infoLoaded) {
            player.sendMessage(
               Component.text("Upgrade: ", NamedTextColor.AQUA)
                  .append(Component.text(this.expansion.describeTierProgress(polity, popCount), NamedTextColor.GRAY))
            );
         }

         player.sendMessage(
            Component.text("Archive: ", NamedTextColor.AQUA)
               .append(
                  Component.text(this.chronicle.describeLocation(polity.id()) + " — Right-click floating book or /polity chronicle", NamedTextColor.YELLOW)
               )
         );
         player.sendMessage(
            Component.text("Contract: ", NamedTextColor.AQUA).append(Component.text(this.economy.formatContractLine(polity.id()), NamedTextColor.LIGHT_PURPLE))
         );
         player.sendMessage(
            Component.text("Market prices: ", NamedTextColor.AQUA).append(Component.text(this.economy.marketLine(polity), NamedTextColor.WHITE))
         );
         player.sendMessage(
            Component.text("Industry: ", NamedTextColor.AQUA).append(Component.text(this.economy.industryLine(polity), NamedTextColor.WHITE))
         );
         int crime = this.standing.crime(polity, player.getUniqueId());
         long wantedRem = this.wanted.remainingMillis(polity.id(), player.getUniqueId(), now);
         if (crime > 0 || wantedRem > 0L) {
            String summary = wantedRem > 0L ? " [" + this.wanted.compactSummary(polity.id(), player.getUniqueId()) + "]" : "";
            player.sendMessage(
               Component.text("Standing: ", NamedTextColor.RED)
                  .append(Component.text("offenses=" + crime + " wanted=" + Math.max(0L, wantedRem / 1000L) + "s" + summary, NamedTextColor.YELLOW))
            );
         }
      }
   }

   private void govInfo(Player player, String[] args) {
      Polity polity = args.length >= 2
         ? this.findPolity(String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim()).orElse(null)
         : this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("=== PolityCraft Governments (8 Types) ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));

         for (Government g : Government.values()) {
            player.sendMessage(
               Component.text("• " + g.displayName() + " ", NamedTextColor.AQUA)
                  .append(
                     Component.text(
                        "(tax "
                           + g.baseTaxRate()
                           + "%, crackdowns="
                           + (g.allowsCrackdown() ? "YES" : "NO")
                           + ", rep "
                           + (int)Math.round(g.reparationMultiplier() * 100.0)
                           + "%) — "
                           + g.summary(),
                        NamedTextColor.GRAY
                     )
                  )
            );
         }
      } else {
         SettlementState s = this.settlements.get(polity);
         Government g = s.government();
         String title = polity.tier().leaderTitle(g);
         player.sendMessage(Component.text("=== " + polity.name() + " Government ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         player.sendMessage(
            Component.text("System: ", NamedTextColor.AQUA)
               .append(Component.text(g.displayName() + " (" + rulerLabel(title, this.leadership.get(polity).leaderName()) + ")", NamedTextColor.YELLOW))
         );
         player.sendMessage(Component.text("Effects: ", NamedTextColor.AQUA).append(Component.text(g.summary(), NamedTextColor.WHITE)));
         player.sendMessage(
            Component.text("Modifiers: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Tax="
                        + g.baseTaxRate()
                        + "% (now "
                        + s.taxRate()
                        + "%) | Income="
                        + Math.round(g.taxIncomeMultiplier() * 100.0)
                        + "% | Build="
                        + Math.round(this.politics.buildSpeedMultiplier(polity.id()) * 100.0)
                        + "% | Guards="
                        + Math.round(this.politics.guardDamageMultiplier(polity.id()) * 100.0)
                        + "% | CoupRes="
                        + Math.round(this.politics.coupResistanceOf(polity.id()) * 100.0)
                        + "% | Crackdowns="
                        + (g.allowsCrackdown() ? "Allowed" : "Banned"),
                     NamedTextColor.GREEN
                  )
               )
         );
         PoliticsService.RulerDecree decree = this.politics.activeDecree(polity.id());
         player.sendMessage(
            ((TextComponent)Component.text("Active Decree: ", NamedTextColor.AQUA).append(Component.text(decree.label(), NamedTextColor.GOLD)))
               .append(Component.text(" — " + decree.effect(), NamedTextColor.GRAY))
         );
         List<String> landmarks = new ArrayList<>();
         if (this.construction.hasBlueprint(polity.id(), "war-hq")) {
            landmarks.add("War HQ");
         }

         if (this.construction.hasBlueprint(polity.id(), "builders-hq")) {
            landmarks.add("Builders HQ");
         }

         if (this.construction.hasBlueprint(polity.id(), "grand-library")) {
            landmarks.add("Grand Library");
         }

         if (this.construction.hasBlueprint(polity.id(), "cathedral")) {
            landmarks.add("Cathedral");
         }

         if (this.construction.hasBlueprint(polity.id(), "treasury-hall")) {
            landmarks.add("Treasury");
         }

         player.sendMessage(
            ((TextComponent)((TextComponent)Component.text("Residence: ", NamedTextColor.AQUA)
                     .append(Component.text(this.politics.leaderResidenceLabel(polity.id()), NamedTextColor.WHITE)))
                  .append(Component.text(" | Landmarks: ", NamedTextColor.AQUA)))
               .append(Component.text(landmarks.isEmpty() ? "None yet" : String.join(", ", landmarks), NamedTextColor.YELLOW))
         );
         if (this.chainOfCommand != null) {
            player.sendMessage(
               Component.text("Command: ", NamedTextColor.AQUA).append(Component.text(this.chainOfCommand.summaryLine(polity.id()), NamedTextColor.YELLOW))
            );
         }
      }
   }

   private void politicsInfo(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         FactionState f = this.politics.getFactions(polity.id());
         player.sendMessage(Component.text("=== " + polity.name() + " Politics ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         player.sendMessage(
            ((TextComponent)((TextComponent)Component.text("Council blocs: ", NamedTextColor.AQUA)
                     .append(Component.text("Civic " + f.civicCouncil(), NamedTextColor.GREEN)))
                  .append(Component.text(" | Merchant " + f.merchantCompact(), NamedTextColor.GOLD)))
               .append(Component.text(" | Warden " + f.ironWardens(), NamedTextColor.RED))
         );
         player.sendMessage(
            Component.text("Dominant bloc: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     switch (f.dominant()) {
                        case CIVIC_COUNCIL -> "Civic (public works, civic posts)";
                        case MERCHANT_COMPACT -> "Merchant (open trade, guilds)";
                        case IRON_WARDENS -> "Warden (defence, war posture)";
                     },
                     NamedTextColor.LIGHT_PURPLE
                  )
               )
         );
         player.sendMessage(
            Component.text("Decrees: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Tax=" + f.taxLevel() + " | TradeOpen=" + f.tradeOpen() + " | WarPosture=" + f.warPosture() + " | Focus=" + f.buildFocus(),
                     NamedTextColor.WHITE
                  )
               )
         );
         PoliticsService.RulerDecree decree = this.politics.activeDecree(polity.id());
         PoliticsService.StrikeKind strike = this.politics.activeStrike(polity.id());
         boolean strikeThreat = this.politics.isStrikeThreat(polity.id());
         String strikeText = strike == PoliticsService.StrikeKind.NONE
            ? (strikeThreat ? "Threat: " + this.politics.activeStrikeDemand(polity.id()).label() + " (" + this.politics.strikeThreatSeconds(polity.id()) + "s)" : "None")
            : strike.label() + " · " + this.politics.activeStrikeDemand(polity.id()).label() + " · " + this.politics.strikeElapsedSeconds(polity.id()) + "s";
         player.sendMessage(
            ((TextComponent)((TextComponent)Component.text("Ruler Decree: ", NamedTextColor.AQUA).append(Component.text(decree.label(), NamedTextColor.GOLD)))
                  .append(Component.text(" | Strike: ", NamedTextColor.AQUA)))
               .append(
                  Component.text(
                     strikeText,
                     strike == PoliticsService.StrikeKind.NONE ? (strikeThreat ? NamedTextColor.GOLD : NamedTextColor.GREEN) : NamedTextColor.RED
                  )
               )
         );
         if (this.politics.isRioting(polity.id())) {
            player.sendMessage(
               Component.text("Riot Status: ", NamedTextColor.RED)
                  .append(
                     Component.text(
                        this.politics.remainingRiotSeconds(polity.id())
                           + "s left | Jailed="
                           + this.politics.riotArrestsCount(polity.id())
                           + " | Estate Fire Hits="
                           + this.politics.leaderHouseFireDamage(polity.id()),
                        NamedTextColor.YELLOW
                     )
                  )
            );
         }

         if (this.politics.isProtesting(polity.id())) {
            player.sendMessage(
               ((TextComponent)Component.text("Protest Stage: ", NamedTextColor.AQUA)
                     .append(
                        Component.text(
                           this.politics.protestStageLabel(polity.id()) + " (" + this.politics.protestDemandLabel(polity.id()) + ")", NamedTextColor.GOLD
                        )
                     ))
                  .append(Component.text(" — use /polity appease (2 Emeralds)", NamedTextColor.GRAY))
            );
         }

         if (this.chainOfCommand != null) {
            boolean disarray = this.chainOfCommand.isInDisarray(polity.id());
            player.sendMessage(
               Component.text("Chain of Command: ", NamedTextColor.AQUA)
                  .append(Component.text(this.chainOfCommand.summaryLine(polity.id()), disarray ? NamedTextColor.RED : NamedTextColor.YELLOW))
            );
         }

         try {
            for (ElectionRecord r : this.leadership.recentElections(polity.id(), 3)) {
               player.sendMessage(
                  ((TextComponent)Component.text("• " + r.cause() + ": ", NamedTextColor.GRAY).append(Component.text(r.leaderName(), NamedTextColor.YELLOW)))
                     .append(
                        Component.text(
                           " (" + r.winningFaction() + ") votes " + r.civicVotes() + "/" + r.merchantVotes() + "/" + r.wardenVotes(), NamedTextColor.WHITE
                        )
                     )
               );
            }
         } catch (SQLException exception) {
            player.sendMessage(Component.text("Could not load election history.", NamedTextColor.RED));
         }
      }
   }

   private void economyInfo(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         SettlementState s = this.settlements.get(polity);
         player.sendMessage(Component.text("=== " + polity.name() + " Economy ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         player.sendMessage(
            ((TextComponent)Component.text("Treasury: ", NamedTextColor.AQUA).append(Component.text(polity.treasury() + " coins", NamedTextColor.GOLD)))
               .append(
                  Component.text(
                     " | Tax=" + s.taxRate() + "% | +" + this.economy.lastTaxOf(polity.id()) + " / -" + this.economy.lastUpkeepOf(polity.id()),
                     NamedTextColor.WHITE
                  )
               )
         );
         player.sendMessage(
            Component.text("Contract: ", NamedTextColor.AQUA).append(Component.text(this.economy.formatContractLine(polity.id()), NamedTextColor.LIGHT_PURPLE))
         );
         player.sendMessage(
            Component.text("Market prices: ", NamedTextColor.AQUA).append(Component.text(this.economy.marketLine(polity), NamedTextColor.WHITE))
         );
         player.sendMessage(
            Component.text("Housing: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     this.migration.housingCapacity(polity.id()) + " beds | " + this.migration.totalArrived(polity.id()) + " migrants settled",
                     NamedTextColor.GREEN
                  )
               )
         );
         player.sendMessage(
            Component.text("Spend Coins: ", NamedTextColor.AQUA)
               .append(Component.text("/polity buy <food|wood|stone|iron> [emeralds]  |  /polity hire <guard|builder|feast>", NamedTextColor.YELLOW))
         );
      }
   }

   private void chronicleBook(Player player, String[] args) {
      Polity polity;
      if (args.length >= 2) {
         String raw = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
         polity = this.findPolity(raw).orElse(null);
         if (polity == null) {
            player.sendMessage(Component.text("Unknown town: " + raw, NamedTextColor.RED));
            return;
         }
      } else {
         polity = this.registry.at(player.getLocation()).orElse(null);
         if (polity == null) {
            player.sendMessage(Component.text("Stand inside a town or pass a name: /polity chronicle <town>", NamedTextColor.GRAY));
            return;
         }
      }

      player.openBook(this.chronicle.buildBook(polity));
      player.sendActionBar(Component.text("Chronicle of " + polity.name() + " · Use /polity history for the short timeline", NamedTextColor.GOLD));
   }

   private void historyInfo(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         List<String> lines = this.chronicle.formatLines(polity, 20);
         String state = this.politics.isRuined(polity.id()) ? " [FALLEN]" : (this.politics.isRioting(polity.id()) ? " [IN RIOT]" : "");
         player.sendMessage(
            Component.text("=== " + polity.name() + " History" + state + " ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD})
         );
         if (lines.isEmpty()) {
            player.sendMessage(Component.text("No recorded events yet.", NamedTextColor.GRAY));
         } else {
            for (String line : lines) {
               player.sendMessage(Component.text("• " + line, NamedTextColor.WHITE));
            }

            player.sendMessage(Component.text("Full chronicle: /polity chronicle", NamedTextColor.GRAY));
         }
      }
   }

   private void tradeInfo(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         List<TradeRoute> list = this.tradeRoutes.routesFor(polity.id());
         player.sendMessage(Component.text("=== " + polity.name() + " Trade Routes ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         if (list.isEmpty()) {
            player.sendMessage(Component.text("No active trade routes yet.", NamedTextColor.GRAY));
         } else {
            for (TradeRoute r : list) {
               String src = this.registry.byId(r.sourcePolityId()).map(Polity::name).orElse("#" + r.sourcePolityId());
               String dst = this.registry.byId(r.targetPolityId()).map(Polity::name).orElse("#" + r.targetPolityId());
               NamedTextColor stColor = "IN_TRANSIT".equals(r.state())
                  ? NamedTextColor.GREEN
                  : ("RAIDED".equals(r.state()) ? NamedTextColor.RED : NamedTextColor.YELLOW);
               player.sendMessage(
                  ((TextComponent)((TextComponent)((TextComponent)Component.text("#" + r.id() + " ", NamedTextColor.DARK_GRAY)
                              .append(Component.text(src + " -> " + dst, NamedTextColor.WHITE)))
                           .append(Component.text(" | " + r.resource() + " x" + r.batchSize(), NamedTextColor.AQUA)))
                        .append(Component.text(" | " + r.state(), stColor)))
                     .append(Component.text(" (vol " + r.completedVolume() + ")", NamedTextColor.GRAY))
               );
            }
         }
      }
   }

   private void diplomacyInfo(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         player.sendMessage(Component.text("=== " + polity.name() + " Diplomacy ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         boolean any = false;

         for (Relation r : this.relations.all()) {
            long otherId = r.firstPolityId() == polity.id() ? r.secondPolityId() : (r.secondPolityId() == polity.id() ? r.firstPolityId() : -1L);
            if (otherId >= 0L) {
               String otherName = this.registry.byId(otherId).map(Polity::name).orElse("#" + otherId);
               String band = r.trust() >= 60 ? "allied" : (r.trust() >= 30 ? "friendly" : (r.trust() >= 10 ? "cordial" : (r.trust() <= -40 ? "hostile" : (r.trust() <= -10 ? "tense" : "neutral"))));
               NamedTextColor c = "WAR".equals(r.state())
                  ? NamedTextColor.RED
                  : (
                     "allied".equals(band) || "friendly".equals(band)
                        ? NamedTextColor.GREEN
                        : ("hostile".equals(band) || "tense".equals(band) ? NamedTextColor.RED : NamedTextColor.YELLOW)
                  );
               player.sendMessage(
                  ((TextComponent)Component.text("• " + otherName + ": ", NamedTextColor.WHITE).append(Component.text(r.state(), c)))
                     .append(Component.text(" | " + band + " (trust " + r.trust() + ") | trade=" + r.tradeVolume(), NamedTextColor.GRAY))
               );
               any = true;
            }
         }

         if (!any) {
            player.sendMessage(Component.text("No diplomatic relations yet.", NamedTextColor.GRAY));
         }

         java.util.List<dev.politycraft.model.Treaty> treaties = this.relations.treatiesOf(polity.id());
         if (!treaties.isEmpty()) {
            player.sendMessage(Component.text("Treaties:", NamedTextColor.AQUA));
            long now = System.currentTimeMillis();

            for (dev.politycraft.model.Treaty treaty : treaties) {
               long otherId = treaty.firstPolityId() == polity.id() ? treaty.secondPolityId() : treaty.firstPolityId();
               String otherName = this.registry.byId(otherId).map(Polity::name).orElse("#" + otherId);
               long minutes = Math.max(1L, (treaty.expiresAt() - now) / 60000L);
               String label = switch (treaty.kind()) {
                  case dev.politycraft.model.Treaty.TRADE_PACT -> "Trade Pact";
                  case dev.politycraft.model.Treaty.NON_AGGRESSION -> "Non-Aggression Pact";
                  case dev.politycraft.model.Treaty.ALLIANCE -> "Alliance";
                  default -> treaty.kind();
               };
               NamedTextColor color = dev.politycraft.model.Treaty.ALLIANCE.equals(treaty.kind()) ? NamedTextColor.GOLD : NamedTextColor.GREEN;
               player.sendMessage(
                  ((TextComponent)Component.text("• " + label + " with ", NamedTextColor.WHITE).append(Component.text(otherName, color)))
                     .append(Component.text(" (" + minutes + "m left)", NamedTextColor.GRAY))
               );
            }
         }
      }
   }

   private void warInfo(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("You are in unclaimed territory.", NamedTextColor.GRAY));
      } else {
         player.sendMessage(Component.text("=== " + polity.name() + " Wars ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         boolean any = false;

         for (WarState w : this.warfare.activeWars()) {
            if (w.firstPolityId() == polity.id() || w.secondPolityId() == polity.id()) {
               String atk = this.registry.byId(w.attackerId()).map(Polity::name).orElse("#" + w.attackerId());
               String def = this.registry.byId(w.defenderId()).map(Polity::name).orElse("#" + w.defenderId());
               int exhPct = (int)Math.round(this.warfare.exhaustionProgress(w) * 100.0);
               player.sendMessage(
                  Component.text("• " + atk + " vs " + def, NamedTextColor.RED, new TextDecoration[]{TextDecoration.BOLD})
                     .append(
                        Component.text(
                           " | Score="
                              + w.warScore()
                              + " | Casualties="
                              + w.firstCasualties()
                              + "/"
                              + w.secondCasualties()
                              + " | Breached="
                              + w.breachedBlocks()
                              + " | Age="
                              + Math.max(0L, (System.currentTimeMillis() - w.startedAt()) / 1000L)
                              + "s | Exhaustion="
                              + exhPct
                              + "%",
                           NamedTextColor.WHITE
                        )
                     )
               );
               any = true;
            }
         }

         if (!any) {
            player.sendMessage(Component.text("At peace.", NamedTextColor.GREEN));
         }
      }
   }

   private void donate(Player player, String[] args) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("Stand inside a town to donate.", NamedTextColor.RED));
      } else if (args.length != 3) {
         player.sendMessage(Component.text("Usage: /polity donate <food|wood|stone|iron|emeralds> <amount>", NamedTextColor.YELLOW));
      } else {
         String res = args[1].toLowerCase(Locale.ROOT);

         int amount;
         try {
            amount = Integer.parseInt(args[2]);
         } catch (NumberFormatException ignored) {
            player.sendMessage(Component.text("Amount must be a positive integer.", NamedTextColor.RED));
            return;
         }

         if (amount > 0 && amount <= 128) {
            Material mat = switch (res) {
               case "food" -> Material.BREAD;
               case "wood" -> Material.OAK_LOG;
               case "stone" -> Material.COBBLESTONE;
               case "iron" -> Material.IRON_INGOT;
               case "emeralds", "emerald" -> Material.EMERALD;
               default -> null;
            };
            if (mat == null) {
               player.sendMessage(Component.text("Resource must be food, wood, stone, iron, or emeralds.", NamedTextColor.RED));
            } else if (!consumeItems(player, mat, amount)) {
               player.sendMessage(Component.text("You need " + amount + "x " + mat.name() + " in your inventory.", NamedTextColor.RED));
            } else {
               try {
                  boolean stored;
                  if (mat == Material.EMERALD) {
                     this.economy.addTreasury(polity, amount);
                     stored = true;
                  } else {
                     stored = this.settlements.deposit(polity, res, amount);
                  }

                  if (!stored) {
                     refund(player, mat, amount);
                     player.sendMessage(Component.text(polity.name() + "'s stores cannot accept that donation right now.", NamedTextColor.RED));
                     return;
                  }

                  this.store.logEvent(polity.id(), "PLAYER_DONATION", player.getName() + ":" + res + "x" + amount);
                  this.economy.markPatron(player.getUniqueId());
                  if ("food".equals(res)) {
                     this.politics.onDemandSatisfied(polity, player.getWorld(), player, "FEED_TOWN");
                  }

                  if (this.politics.isRioting(polity.id())) {
                     this.politics.recordRescueAction(polity, player.getWorld(), player, "Donated " + res + "x" + amount);
                  }

                  this.signBoard.refreshPolity(polity);
                  player.sendMessage(
                     Component.text(
                        "Donated " + amount + "x " + res + " to " + polity.name() + ". (Patron trade bonus active)", NamedTextColor.GREEN
                     )
                  );
               } catch (SQLException exception) {
                  refund(player, mat, amount);
                  player.sendMessage(Component.text("Donation failed: " + exception.getMessage(), NamedTextColor.RED));
               }
            }
         } else {
            player.sendMessage(Component.text("Donation amount must be between 1 and 128.", NamedTextColor.RED));
         }
      }
   }

   private void buy(Player player, String[] args) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("Stand inside a town to trade with its market.", NamedTextColor.GRAY));
      } else if (args.length >= 2 && args.length <= 3) {
         String res = args[1].toLowerCase(Locale.ROOT);
         if (!res.equals("food") && !res.equals("wood") && !res.equals("stone") && !res.equals("iron")) {
            player.sendMessage(Component.text("Resource must be food, wood, stone, or iron.", NamedTextColor.RED));
         } else {
            int emeralds = 1;
            if (args.length == 3) {
               try {
                  emeralds = Integer.parseInt(args[2]);
               } catch (NumberFormatException ignored) {
                  player.sendMessage(Component.text("Emerald amount must be a positive integer.", NamedTextColor.RED));
                  return;
               }
            }

            if (emeralds > 0 && emeralds <= 32) {
               SettlementState st = this.settlements.get(polity);
               int perEmerald = Math.max(1, this.economy.effectiveBuyBatch(polity, res, st.resource(res), player.getUniqueId()));
               int totalGoods = perEmerald * emeralds;
               if (st.resource(res) < totalGoods) {
                  player.sendMessage(
                     Component.text(polity.name() + " only has " + st.resource(res) + " " + res + " in stock (need " + totalGoods + ").", NamedTextColor.RED)
                  );
               } else if (!consumeItems(player, Material.EMERALD, emeralds)) {
                  player.sendMessage(Component.text("You need " + emeralds + "x Emeralds.", NamedTextColor.RED));
               } else {
                  Material mat = StorageService.representativeMaterial(res);

                  try {
                     if (!this.settlements.withdraw(polity, res, totalGoods)) {
                        refund(player, Material.EMERALD, emeralds);
                        player.sendMessage(Component.text("Village stock ran out before purchase completed.", NamedTextColor.RED));
                        return;
                     }

                     this.economy.addTreasury(polity, emeralds);
                     this.economy.markPatron(player.getUniqueId());
                     Map<Integer, ItemStack> leftover = player.getInventory().addItem(new ItemStack[]{new ItemStack(mat, totalGoods)});

                     for (ItemStack extra : leftover.values()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), extra);
                     }

                     this.store.logEvent(polity.id(), "MARKET_BUY", player.getName() + ":" + res + "x" + totalGoods + " for " + emeralds + "em");
                     this.signBoard.refreshPolity(polity);
                     player.sendMessage(
                        Component.text(
                           "Bought " + totalGoods + "x " + res + " for " + emeralds + " emerald(s) from " + polity.name() + ".", NamedTextColor.GREEN
                        )
                     );
                  } catch (SQLException exception) {
                     refund(player, Material.EMERALD, emeralds);
                     player.sendMessage(Component.text("Purchase failed: " + exception.getMessage(), NamedTextColor.RED));
                  }
               }
            } else {
               player.sendMessage(Component.text("Purchase size must be between 1 and 32 emeralds.", NamedTextColor.RED));
            }
         }
      } else {
         player.sendMessage(Component.text("Usage: /polity buy <food|wood|stone|iron> [emeralds]", NamedTextColor.YELLOW));
      }
   }

   private void hire(Player player, String[] args) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("Stand inside a town to spend emeralds on civic services.", NamedTextColor.GRAY));
      } else if (args.length != 2) {
         player.sendMessage(Component.text("Usage: /polity hire <guard (12em) | builder (8em) | feast (6em)>", NamedTextColor.YELLOW));
      } else {
         String service = args[1].toLowerCase(Locale.ROOT);
         switch (service) {
            case "guard":
               if (this.roleAllocator == null) {
                  player.sendMessage(Component.text("Guard hiring service unavailable.", NamedTextColor.RED));
                  return;
               }

               int guardCost = 12;
               if (this.politics.isRuined(polity.id())) {
                  player.sendMessage(Component.text(polity.name() + " is in anarchy and cannot hire guards.", NamedTextColor.RED));
                  return;
               }

               int guardCount = this.countGuardGolems(polity);
               int guardCap = Math.max(1, polity.tier().maxGuards());
               if (guardCount >= guardCap) {
                  player.sendMessage(
                     Component.text("Hiring refused: " + polity.name() + " already fields " + guardCount + "/" + guardCap + " guard golems.", NamedTextColor.YELLOW)
                  );
                  return;
               }

               if (!consumeItems(player, Material.EMERALD, guardCost)) {
                  player.sendMessage(Component.text("Hiring an Iron Golem guard costs " + guardCost + "x Emeralds.", NamedTextColor.YELLOW));
                  return;
               }

               if (!this.roleAllocator.spawnHiredGolem(polity, player.getWorld())) {
                  refund(player, Material.EMERALD, guardCost);
                  player.sendMessage(Component.text("Village center must be loaded to summon a hired guard.", NamedTextColor.RED));
                  return;
               }

               this.economy.addTreasury(polity, guardCost);
               this.economy.markPatron(player.getUniqueId());
               this.standing.reduceCrime(polity, player.getUniqueId(), 1);
               this.signBoard.refreshPolity(polity);
               player.sendMessage(Component.text("Hired a new Iron Golem guard for " + polity.name() + " (" + guardCost + "em).", NamedTextColor.GREEN));
               break;
            case "builder":
               int builderCost = 8;
               if (this.construction.activeJobs(polity.id()) <= 0) {
                  player.sendMessage(Component.text(polity.name() + " has no active construction job to rush right now.", NamedTextColor.YELLOW));
                  return;
               }

               if (!consumeItems(player, Material.EMERALD, builderCost)) {
                  player.sendMessage(Component.text("Hiring extra builders costs " + builderCost + "x Emeralds.", NamedTextColor.YELLOW));
                  return;
               }

               int placed = this.construction.rushActiveBuild(polity, player.getWorld(), 40);
               if (placed <= 0) {
                  refund(player, Material.EMERALD, builderCost);
                  player.sendMessage(Component.text("No blocks placed: requires daytime, a loaded site, and a builder within work radius.", NamedTextColor.RED));
                  return;
               }

               this.economy.addTreasury(polity, builderCost);
               this.economy.markPatron(player.getUniqueId());
               this.store.logEvent(polity.id(), "BUILDER_HIRED", player.getName() + " rushed " + placed + " blocks (" + builderCost + "em)");
               this.signBoard.refreshPolity(polity);
               player.sendMessage(
                  Component.text("Hired builders rushed +" + placed + " blocks on " + polity.name() + "'s project (" + builderCost + "em).", NamedTextColor.GREEN)
               );
               break;
            case "feast":
               int feastCost = 6;
               if (!consumeItems(player, Material.EMERALD, feastCost)) {
                  player.sendMessage(Component.text("Sponsoring a town feast costs " + feastCost + "x Emeralds.", NamedTextColor.YELLOW));
                  return;
               }

               try {
                  if (!this.settlements.withdraw(polity, "food", 16)) {
                     refund(player, Material.EMERALD, feastCost);
                     player.sendMessage(Component.text(polity.name() + " has less than 16 Food in store; a feast needs real food.", NamedTextColor.RED));
                     return;
                  }

                  this.economy.addTreasury(polity, feastCost);
                  this.economy.markPatron(player.getUniqueId());
                  SettlementState updated = this.settlements.get(polity);
                  updated = updated.withStability(Math.min(100, updated.stability() + 8), Math.max(0, updated.unrest() - 12))
                     .withApproval(Math.min(100, updated.approval() + 10));
                  this.settlements.replace(updated);
                  this.politics.triggerCelebration(polity, player.getWorld(), "Sponsored Feast", 40L);
                  this.store.logEvent(polity.id(), "FEAST_SPONSORED", player.getName() + " hosted feast (" + feastCost + "em -16 food)");
                  this.standing.reduceCrime(polity, player.getUniqueId(), 1);
                  this.signBoard.refreshPolity(polity);
                  player.sendMessage(Component.text("Sponsored a town feast in " + polity.name() + ". (-16 Food, +8 Stability, -12 Unrest, +10 Approval)", NamedTextColor.GREEN));
               } catch (SQLException exception) {
                  refund(player, Material.EMERALD, feastCost);
                  player.sendMessage(Component.text("Feast failed: " + exception.getMessage(), NamedTextColor.RED));
               }
               break;
            default:
               player.sendMessage(Component.text("Usage: /polity hire <guard (12em) | builder (8em) | feast (6em)>", NamedTextColor.YELLOW));
         }
      }
   }

   private void repay(Player player) {
      if (this.crimeResponse == null) {
         player.sendMessage(Component.text("Reparations service unavailable.", NamedTextColor.RED));
      } else {
         Polity polity = this.registry.at(player.getLocation()).or(() -> this.registry.near(player.getLocation(), 24)).orElse(null);
         if (polity == null) {
            player.sendMessage(Component.text("Stand inside or near the town to pay reparations.", NamedTextColor.GRAY));
         } else if (this.jail != null && this.jail.isEscapedConvict(polity.id(), player.getUniqueId())) {
            player.sendMessage(Component.text("Escaped convicts cannot pay reparations.", NamedTextColor.DARK_RED));
         } else if (!this.wanted.isWanted(polity.id(), player.getUniqueId(), System.currentTimeMillis())) {
            player.sendMessage(Component.text("You have no active charges in " + polity.name() + ".", NamedTextColor.GREEN));
         } else if (this.reparationCooldownRemaining(player) > 0L) {
            player.sendMessage(
               Component.text("Reparations cooldown: " + this.reparationCooldownRemaining(player) + "s remaining.", NamedTextColor.YELLOW)
            );
         } else {
            CrimeResponse.ReparationPlan plan = this.crimeResponse.reparationsFor(polity, player.getUniqueId());
            if (plan == null) {
               player.sendMessage(
                  Component.text("These charges cannot be settled with reparations (repeat offense = forced labor, serious crime = jail).", NamedTextColor.RED)
               );
            } else if (!consumeItems(player, plan.material(), plan.amount())) {
               player.sendMessage(
                  Component.text(
                     "Reparations require " + plan.amount() + "x " + plan.material().name().replace('_', ' ').toLowerCase(Locale.ROOT) + " in your inventory.",
                     NamedTextColor.YELLOW
                  )
               );
            } else {
               try {
                  boolean stored = true;
                  switch (plan.material()) {
                     case EMERALD:
                        this.economy.addTreasury(polity, plan.amount());
                        break;
                     case BREAD:
                        stored = this.settlements.deposit(polity, "food", plan.amount());
                        break;
                     case OAK_LOG:
                        stored = this.settlements.deposit(polity, "wood", plan.amount());
                        break;
                     case COBBLESTONE:
                        stored = this.settlements.deposit(polity, "stone", plan.amount());
                        break;
                     case IRON_INGOT:
                        stored = this.settlements.deposit(polity, "iron", plan.amount());
                        break;
                     default:
                        break;
                  }

                  if (!stored) {
                     refund(player, plan.material(), plan.amount());
                     player.sendMessage(Component.text(polity.name() + "'s stores cannot accept the settlement right now.", NamedTextColor.RED));
                     return;
                  }

                  long now = System.currentTimeMillis();
                  this.reparationPaidAt.entrySet().removeIf(e -> now - e.getValue() > 3_600_000L);
                  this.reparationPaidAt.put(player.getUniqueId(), now);
                  this.crimeResponse.clearOnReparationsPaid(polity, player.getUniqueId());
                  this.store.logEvent(polity.id(), "REPARATIONS_PAID", player.getName() + " paid " + plan.amount() + "x " + plan.material().name());
                  this.signBoard.refreshPolity(polity);
                  boolean courthouse = this.construction.countCompleted(polity.id(), "courthouse") > 0;
                  player.sendMessage(
                     Component.text(
                        "Reparations accepted by "
                           + polity.name()
                           + (courthouse ? " (-20% Courthouse leniency)" : "")
                           + ". Wanted status cleared. Repeat offense forces labor.",
                        NamedTextColor.GREEN
                     )
                  );
               } catch (SQLException exception) {
                  refund(player, plan.material(), plan.amount());
                  player.sendMessage(Component.text("Reparations failed: " + exception.getMessage(), NamedTextColor.RED));
               }
            }
         }
      }
   }

   private void bail(Player player, String[] args) {
      if (this.jail == null) {
         player.sendMessage(Component.text("Jail service unavailable.", NamedTextColor.RED));
      } else if (args.length != 2) {
         player.sendMessage(Component.text("Usage: /polity bail <player>", NamedTextColor.YELLOW));
      } else {
         Player target = this.plugin.getServer().getPlayerExact(args[1]);
         if (target == null || !this.jail.isJailed(target.getUniqueId())) {
            player.sendMessage(Component.text("No online jailed player named " + args[1] + ".", NamedTextColor.RED));
         } else if (target.getUniqueId().equals(player.getUniqueId())) {
            player.sendMessage(Component.text("You cannot bail yourself out.", NamedTextColor.RED));
         } else if (!this.jail.isBailable(target.getUniqueId())) {
            player.sendMessage(Component.text(target.getName() + " is held for a non-bailable serious crime.", NamedTextColor.RED));
         } else if (!this.isInJailTown(player, target)) {
            player.sendMessage(Component.text("Bail must be paid inside the town that holds " + target.getName() + ".", NamedTextColor.RED));
         } else {
            int cost = this.jail.bailCost(target.getUniqueId());
            if (!consumeItems(player, Material.EMERALD, cost)) {
               player.sendMessage(Component.text("Bail requires " + cost + "x Emeralds.", NamedTextColor.YELLOW));
            } else {
               Polity polity = this.jail.bailOutPlayer(target.getUniqueId(), player.getName(), cost);
               if (polity != null) {
                  this.economy.addTreasury(polity, cost);
                  this.signBoard.refreshPolity(polity);
                  player.sendMessage(
                     Component.text("Paid " + cost + " emeralds to bail out " + target.getName() + " in " + polity.name() + ".", NamedTextColor.GREEN)
                  );
               } else {
                  refund(player, Material.EMERALD, cost);
                  player.sendMessage(Component.text("Could not complete bail.", NamedTextColor.RED));
               }
            }
         }
      }
   }

   private void parley(Player player) {
      Polity polity = this.registry.at(player.getLocation()).orElse(null);
      if (polity == null) {
         player.sendMessage(Component.text("Stand inside a town at war to parley.", NamedTextColor.RED));
      } else if (this.politics.isRuined(polity.id())) {
         player.sendMessage(Component.text(polity.name() + " is in anarchy; parleys are unavailable.", NamedTextColor.RED));
      } else {
         long now = System.currentTimeMillis();
         long minMillis = Math.max(60L, this.plugin.getConfig().getLong("politics.parley-min-seconds", 300L)) * 1000L;
         List<WarState> wars = new ArrayList<>();

         for (WarState w : this.warfare.activeWars()) {
            if (w.firstPolityId() == polity.id() || w.secondPolityId() == polity.id()) {
               wars.add(w);
            }
         }

         if (wars.isEmpty()) {
            player.sendMessage(Component.text(polity.name() + " is already at peace.", NamedTextColor.GREEN));
         } else {
            WarState war = null;

            for (WarState w : wars) {
               if (now - w.startedAt() >= minMillis) {
                  war = w;
                  break;
               }
            }

            if (war == null) {
               player.sendMessage(Component.text("Parley requires " + minMillis / 1000L + "s of war.", NamedTextColor.YELLOW));
               return;
            }

            int cost = Math.max(4, this.plugin.getConfig().getInt("politics.parley-emerald-cost", 12));
            if (!consumeItems(player, Material.EMERALD, cost)) {
               player.sendMessage(Component.text("Parley envoy fee requires " + cost + "x Emeralds.", NamedTextColor.YELLOW));
            } else {
               try {
                  this.warfare.endWar(war.firstPolityId(), war.secondPolityId(), "PARLEY");
                  this.economy.addTreasury(polity, cost);
                  this.economy.markPatron(player.getUniqueId());
                  this.standing.reduceCrime(polity, player.getUniqueId(), 2);
                  this.store.logEvent(polity.id(), "PARLEY_PEACE", player.getName() + " brokered truce (" + cost + "em)");
                  this.signBoard.refreshPolity(polity);
                  player.sendMessage(Component.text("Peace parley concluded for " + polity.name() + ". (+2 standing, patron bonus)", NamedTextColor.GREEN));
               } catch (SQLException exception) {
                  refund(player, Material.EMERALD, cost);
                  player.sendMessage(Component.text("Parley failed: " + exception.getMessage(), NamedTextColor.RED));
               }
            }
         }
      }
   }

   private static void refund(Player player, Material mat, int amount) {
      if (amount <= 0) {
         return;
      }

      for (ItemStack extra : player.getInventory().addItem(new ItemStack[]{new ItemStack(mat, amount)}).values()) {
         player.getWorld().dropItemNaturally(player.getLocation(), extra);
      }
   }

   private static String formatSpan(long seconds) {
      if (seconds <= 0L) {
         return "0s";
      }

      long h = seconds / 3600L;
      long m = seconds % 3600L / 60L;
      long s = seconds % 60L;
      if (h > 0L) {
         return h + "h " + m + "m";
      }

      return m > 0L ? m + "m " + s + "s" : s + "s";
   }

   private int countGuardGolems(Polity polity) {
      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world == null) {
         return 0;
      }

      int count = 0;

      for (IronGolem g : world.getEntitiesByClass(IronGolem.class)) {
         if (!g.isDead() && this.roles.hasRole(g, RoleType.GUARD, polity.id())) {
            count++;
         }
      }

      return count;
   }

   private boolean isInJailTown(Player payer, Player prisoner) {
      OptionalLong jailPolity = this.jail.jailedPolity(prisoner.getUniqueId());
      if (jailPolity.isEmpty()) {
         return false;
      }

      Polity here = this.registry.at(payer.getLocation()).orElse(null);
      return here != null && here.id() == jailPolity.getAsLong();
   }

   private long reparationCooldownRemaining(Player player) {
      long cooldownMs = Math.max(0L, this.plugin.getConfig().getLong("crime.reparations-cooldown-seconds", 60L)) * 1000L;
      if (cooldownMs <= 0L) {
         return 0L;
      }

      Long last = this.reparationPaidAt.get(player.getUniqueId());
      if (last == null) {
         return 0L;
      }

      long remaining = last + cooldownMs - System.currentTimeMillis();
      return remaining <= 0L ? 0L : (remaining + 999L) / 1000L;
   }

   private static boolean consumeItems(Player player, Material mat, int amount) {
      if (!player.getInventory().contains(mat, amount)) {
         return false;
      }

      int remaining = amount;
      ItemStack[] contents = player.getInventory().getContents();

      for (int i = 0; i < contents.length && remaining > 0; i++) {
         ItemStack item = contents[i];
         if (item != null && item.getType() == mat) {
            int take = Math.min(remaining, item.getAmount());
            if (take >= item.getAmount()) {
               contents[i] = null;
            } else {
               item.setAmount(item.getAmount() - take);
            }

            remaining -= take;
         }
      }

      player.getInventory().setContents(contents);
      return true;
   }

   private void admin(CommandSender sender, String[] args) {
      if (!sender.hasPermission("politycraft.admin")) {
         sender.sendMessage("No permission.");
      } else if (args.length < 2) {
         sender.sendMessage(Component.text("=== PolityCraft Admin ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));
         sender.sendMessage(Component.text("/polity admin list | inspect <id> | villagers <id> | history <id>", NamedTextColor.AQUA));
         sender.sendMessage(Component.text("/polity admin migrate <id> | expand <id> | treasury <id> <amt> | stores <id> <res> <amt>", NamedTextColor.GRAY));
         sender.sendMessage(Component.text("/polity admin government <id> <gov> | election <id> | protest <id> | riot <id> | strike <id> | save <id>", NamedTextColor.GRAY));
         sender.sendMessage(
            Component.text(
               "/polity admin war <atk> <def> | peace <a> <b> | rename <id> <name> | wanted <list|clear <p>> | ticket | standard <id> | rescan | saveall | recover | state <namespace> | bridge [publish] | blueprint <bp> <pid> <x> <y> <z> [facing] | debug <name-or-uuid>",
               NamedTextColor.GRAY
            )
         );
      } else {
         try {
            switch (args[1].toLowerCase(Locale.ROOT)) {
               case "bridge":
                  this.adminBridge(sender, args);
                  break;
               case "list":
                  this.adminList(sender);
                  break;
               case "inspect":
                  this.adminInspect(sender, args);
                  break;
               case "villagers":
                  this.adminVillagers(sender, args);
                  break;
               case "history":
                  this.adminHistory(sender, args);
                  break;
               case "treasury":
                  this.adminTreasury(sender, args);
                  break;
               case "migrate":
                  this.adminMigrate(sender, args);
                  break;
               case "rename":
                  this.adminRename(sender, args);
                  break;
               case "stores":
                  this.adminStores(sender, args);
                  break;
               case "government":
                  this.adminGovernment(sender, args);
                  break;
               case "election":
                  this.adminElection(sender, args);
                  break;
               case "protest":
                  this.adminProtest(sender, args);
                  break;
               case "riot":
                  this.adminRiot(sender, args);
                  break;
               case "strike":
                  this.adminStrike(sender, args);
                  break;
               case "save":
                  this.adminSave(sender, args);
                  break;
               case "expand":
                  this.adminExpand(sender, args);
                  break;
               case "war":
                  this.adminWar(sender, args);
                  break;
               case "peace":
                  this.adminPeace(sender, args);
                  break;
               case "ticket":
                  this.tickets.rebalance();
                  sender.sendMessage("tickets: activePolities=" + this.tickets.activePolityCount() + " totalChunks=" + this.tickets.totalTicketedChunks());
                  break;
               case "standard":
                  this.adminStandard(sender, args);
                  break;
               case "wanted":
                  this.adminWanted(sender, args);
                  break;
               case "rescan":
                  this.simulation.discoverLoadedBellSites();
                  sender.sendMessage("rescan done.");
                  break;
               case "saveall":
                  if (this.villageSaves == null) {
                     sender.sendMessage("save service unavailable.");
                  } else {
                     int saved = this.villageSaves.saveAll();
                     sender.sendMessage("Saved " + saved + " village(s) to villages-backup.yml and world PDC.");
                  }
                  break;
               case "recover":
                  if (this.villageSaves == null) {
                     sender.sendMessage("save service unavailable.");
                  } else {
                     int recovered = this.villageSaves.restoreMissing();
                     sender.sendMessage("Recovered " + recovered + " missing village(s) from persistent backups.");
                  }
                  break;
               case "state":
                  this.adminState(sender, args);
                  break;
               case "debug":
                  this.adminDebug(sender, args);
                  break;
               case "blueprint":
                  this.adminBlueprint(sender, args);
                  break;
               default:
                  sender.sendMessage(Component.text("Unknown admin subcommand. Use /polity admin for help.", NamedTextColor.RED));
            }
         } catch (SQLException | IllegalArgumentException exception) {
            sender.sendMessage(Component.text("Error: " + exception.getMessage(), NamedTextColor.RED));
         } catch (RuntimeException exception) {
            this.plugin.getLogger().log(Level.WARNING, "/polity admin " + args[1] + " failed", exception);
            sender.sendMessage(Component.text("Command failed: " + exception.getMessage(), NamedTextColor.RED));
         }
      }
   }

   private void adminBridge(CommandSender sender, String[] args) {
      if (this.strataBridge == null) {
         sender.sendMessage(Component.text("Strata bridge is not wired.", NamedTextColor.RED));
         return;
      }

      if (args.length >= 3 && args[2].equalsIgnoreCase("publish")) {
         this.strataBridge.publishClaims();
         sender.sendMessage(Component.text("Strata bridge: settlement claims republished.", NamedTextColor.GREEN));
         return;
      }

      sender.sendMessage(Component.text("Strata bridge: " + this.strataBridge.status(), NamedTextColor.AQUA));
   }

   static String rulerLabel(String title, String leaderName) {
      if (leaderName == null || leaderName.isBlank()) {
         return title == null ? "" : title;
      }

      if (title == null || title.isBlank() || leaderName.startsWith(title + " ")) {
         return leaderName;
      }

      return title + " " + leaderName;
   }

   private void adminList(CommandSender sender) {
      Collection<Polity> all = this.registry.all();
      if (all.isEmpty()) {
         sender.sendMessage(Component.text("No polities founded yet. Use /polity admin rescan near a village bell.", NamedTextColor.YELLOW));
      } else {
         sender.sendMessage(Component.text("=== Polities (" + all.size() + ") ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD}));

         for (Polity p : all) {
            SettlementState s = this.settlements.get(p);
            World world = this.plugin.getServer().getWorld(p.worldId());
            boolean loaded = world != null && world.isChunkLoaded(p.centerChunkX(), p.centerChunkZ());
            int pop = loaded ? this.simulation.residentsOf(world, p).size() : -1;
            int cap = this.migration.housingCapacity(p.id());
            int activeJobs = this.construction.activeJobs(p.id());
            boolean atWar = this.warfare.isAtWarAny(p.id());
            NamedTextColor statusColor = NamedTextColor.GREEN;
            String status = "CALM";
            if (this.politics.isRuined(p.id())) {
               statusColor = NamedTextColor.DARK_RED;
               status = "FALLEN";
            } else if (this.politics.isRioting(p.id())) {
               statusColor = NamedTextColor.RED;
               status = "RIOT " + this.politics.remainingRiotSeconds(p.id()) + "s";
            } else if (this.politics.isProtesting(p.id())) {
               statusColor = NamedTextColor.GOLD;
               status = "PROTEST";
            } else if (atWar) {
               statusColor = NamedTextColor.YELLOW;
               status = "AT WAR";
            }

            String popStr = loaded ? pop + "/" + cap : "?/" + cap + " (unloaded)";
            sender.sendMessage(
               ((Builder)((Builder)((Builder)((Builder)((Builder)((Builder)((Builder)((Builder)((Builder)((Builder)Component.text()
                                                .append(Component.text("#" + p.id() + " ", NamedTextColor.DARK_GRAY)))
                                             .append(Component.text(p.name(), NamedTextColor.WHITE, new TextDecoration[]{TextDecoration.BOLD})))
                                          .append(Component.text(" [" + p.tier().name() + "]", NamedTextColor.AQUA)))
                                       .append(Component.text(" | Pop " + popStr, NamedTextColor.GREEN)))
                                    .append(Component.text(" | Chunks " + this.registry.chunkCount(p.id()), NamedTextColor.GRAY)))
                                 .append(Component.text(" | Appr " + s.approval() + "%", s.approval() < 35 ? NamedTextColor.RED : NamedTextColor.YELLOW)))
                              .append(Component.text(" | Stab " + s.stability() + "%", NamedTextColor.WHITE)))
                           .append(Component.text(" | Coins " + p.treasury(), NamedTextColor.GOLD)))
                        .append(Component.text(activeJobs > 0 ? " | Builds " + activeJobs : "", NamedTextColor.LIGHT_PURPLE)))
                     .append(Component.text(" | " + status, statusColor)))
                  .build()
            );
         }
      }
   }

   private void adminInspect(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         SettlementState s = this.settlements.get(p);
         Leadership lead = this.leadership.get(p);
         World world = this.plugin.getServer().getWorld(p.worldId());
         boolean loaded = world != null && world.isChunkLoaded(p.centerChunkX(), p.centerChunkZ());
         List<Villager> residents = loaded ? this.simulation.residentsOf(world, p) : List.of();
         int cap = this.migration.housingCapacity(p.id());
         int bx = (p.centerChunkX() << 4) + 8;
         int bz = (p.centerChunkZ() << 4) + 8;
         String title = p.tier().leaderTitle(s.government());
         long now = System.currentTimeMillis();
         long termRem = lead.termEndsAt() > now ? (lead.termEndsAt() - now) / 1000L : 0L;
         int completedBuilds = 0;
         int t1 = 0;
         int t2 = 0;
         int t3 = 0;

         for (BuildFootprint fp : this.construction.footprintsOf(p.id())) {
            if (fp.completed()) {
               completedBuilds++;
               if (fp.tier() >= 3) {
                  t3++;
               } else if (fp.tier() == 2) {
                  t2++;
               } else {
                  t1++;
               }
            }
         }

         int jailedNpcs = this.jail != null ? this.jail.jailedVillagerCount(p.id()) : 0;
         String status = this.politics.isRuined(p.id())
            ? "FALLEN (ANARCHY)"
            : (
               this.politics.isRioting(p.id())
                  ? "RIOT (" + this.politics.remainingRiotSeconds(p.id()) + "s)"
                  : (this.politics.isProtesting(p.id()) ? "PROTESTING" : (this.politics.isCrackdownActive(p.id()) ? "CRACKDOWN" : "ORDER"))
            );
         sender.sendMessage(
            Component.text("=== #" + p.id() + " " + p.name() + " (" + p.tier().name() + ") ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD})
         );
         sender.sendMessage(
            Component.text("Location: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "x="
                        + bx
                        + " z="
                        + bz
                        + " (chunk "
                        + p.centerChunkX()
                        + ","
                        + p.centerChunkZ()
                        + ") | Chunks="
                        + this.registry.chunkCount(p.id())
                        + " | Ticketed="
                        + this.tickets.isActive(p.id())
                        + " | Crest="
                        + p.heraldry().signature(),
                     NamedTextColor.WHITE
                  )
               )
         );
         sender.sendMessage(
            Component.text("Population: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     (loaded ? String.valueOf(residents.size()) : "unloaded")
                        + " / "
                        + cap
                        + " homes | Migrants="
                        + this.migration.totalArrived(p.id())
                        + " | JailedNPCs="
                        + jailedNpcs
                        + " | Status="
                        + status,
                     NamedTextColor.GREEN
                  )
               )
         );
         sender.sendMessage(
            Component.text("Ruler: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     rulerLabel(title, lead.leaderName())
                        + " ("
                        + s.government()
                        + " / "
                        + s.rulingFaction()
                        + ") | TermRem="
                        + formatSpan(termRem)
                        + " | Traits=["
                        + lead.traitsCsv()
                        + "]",
                     NamedTextColor.YELLOW
                  )
               )
         );
         sender.sendMessage(
            Component.text("Civic Health: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Approval=" + s.approval() + "% | Stability=" + s.stability() + "% | Unrest=" + s.unrest() + "% | Tax=" + s.taxRate() + "%",
                     NamedTextColor.WHITE
                  )
               )
         );
         sender.sendMessage(
            Component.text("Economy & Stock: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Coins="
                        + p.treasury()
                        + " (+"
                        + this.economy.lastTaxOf(p.id())
                        + "/-"
                        + this.economy.lastUpkeepOf(p.id())
                        + ") | Food="
                        + s.food()
                        + " Wood="
                        + s.wood()
                        + " Stone="
                        + s.stone()
                        + " Iron="
                        + s.iron()
                        + " | Chests="
                        + this.storage.countContainers(p.id()),
                     NamedTextColor.GOLD
                  )
               )
         );
         sender.sendMessage(
            Component.text("Architecture: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Completed="
                        + completedBuilds
                        + " (T1:"
                        + t1
                        + " T2:"
                        + t2
                        + " T3:"
                        + t3
                        + ") | Signs="
                        + this.signBoard.countSigns(p.id())
                        + " | Repairs="
                        + this.construction.pendingRepairCount(p.id()),
                     NamedTextColor.WHITE
                  )
               )
         );
         List<BuildJob> active = this.construction.activeJobsFor(p.id());
         if (!active.isEmpty()) {
            StringBuilder jb = new StringBuilder();

            for (BuildJob job : active) {
               if (jb.length() > 0) {
                  jb.append(", ");
               }

               int pct = job.plan().isEmpty() ? 100 : job.nextBlock() * 100 / job.plan().size();
               jb.append(BlueprintPlanner.displayName(job.blueprint()))
                  .append(" ")
                  .append(pct)
                  .append("% (")
                  .append(job.nextBlock())
                  .append("/")
                  .append(job.plan().size())
                  .append(")");
            }

            sender.sendMessage(Component.text("Active Builds: ", NamedTextColor.LIGHT_PURPLE).append(Component.text(jb.toString(), NamedTextColor.WHITE)));
         }

         if (loaded && !residents.isEmpty()) {
            Map<RoleType, Integer> roleCounts = new EnumMap<>(RoleType.class);
            Map<String, Integer> taskCounts = new TreeMap<>();

            for (Villager v : residents) {
               this.roles.roleOf(v).ifPresent(rx -> roleCounts.merge(rx, 1, Integer::sum));
               taskCounts.merge(this.routines.describeTask(v.getUniqueId()), 1, Integer::sum);
            }

            sender.sendMessage(Component.text("Roles: ", NamedTextColor.AQUA).append(Component.text(roleCounts.toString(), NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("Routines: ", NamedTextColor.AQUA).append(Component.text(taskCounts.toString(), NamedTextColor.GRAY)));
         }

         List<String> relParts = new ArrayList<>();

         for (Relation r : this.relations.all()) {
            long otherId = r.firstPolityId() == p.id() ? r.secondPolityId() : (r.secondPolityId() == p.id() ? r.firstPolityId() : -1L);
            if (otherId >= 0L) {
               String otherName = this.registry.byId(otherId).map(Polity::name).orElse("#" + otherId);
               relParts.add(otherName + ":" + r.state() + "(" + r.trust() + ")");
            }
         }

         int routesCount = this.tradeRoutes.routesFor(p.id()).size();
         sender.sendMessage(
            Component.text("Diplomacy & Trade: ", NamedTextColor.AQUA)
               .append(
                  Component.text(
                     "Routes=" + routesCount + (relParts.isEmpty() ? " | Relations=none" : " | " + String.join(", ", relParts)), NamedTextColor.WHITE
                  )
               )
         );
      }
   }

   private void adminVillagers(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         World world = this.plugin.getServer().getWorld(p.worldId());
         if (world != null && world.isChunkLoaded(p.centerChunkX(), p.centerChunkZ())) {
            List<Villager> residents = this.simulation.residentsOf(world, p);
            sender.sendMessage(
               Component.text("=== " + p.name() + " Residents (" + residents.size() + ") ===", NamedTextColor.GOLD, new TextDecoration[]{TextDecoration.BOLD})
            );
            if (residents.isEmpty()) {
               sender.sendMessage(Component.text("No loaded residents.", NamedTextColor.YELLOW));
            } else {
               int idx = 1;

               for (Villager v : residents) {
                  RoleType role = this.roles.roleOf(v).orElse(null);
                  String task = this.routines.describeTask(v.getUniqueId());
                  String citizenName = this.roles.getOrCreateCitizenName(v);
                  CitizenTrait trait = this.roles.getOrCreateTrait(v);
                  int grudge = this.roles.grudgeLevel(v);
                  Location l = v.getLocation();
                  String fugitiveTag = this.roles.isFugitive(v) ? " [OUTLAW]" : "";
                  String roleText = role != null ? role.name() : (v.isAdult() ? "UNASSIGNED" : "CHILD");
                  sender.sendMessage(
                     ((Builder)((Builder)((Builder)((Builder)((Builder)((Builder)Component.text()
                                          .append(Component.text("#" + idx++ + " ", NamedTextColor.DARK_GRAY)))
                                       .append(Component.text(citizenName + " ", NamedTextColor.YELLOW)))
                                    .append(Component.text("[" + trait.label() + (grudge > 0 ? " g" + grudge : "") + "] ", NamedTextColor.LIGHT_PURPLE)))
                                 .append(Component.text(roleText + fugitiveTag, NamedTextColor.AQUA)))
                              .append(Component.text(" -> " + task, NamedTextColor.WHITE)))
                           .append(Component.text(" @ " + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ(), NamedTextColor.GRAY)))
                        .build()
                  );
               }
            }
         } else {
            sender.sendMessage(Component.text(p.name() + " chunks are unloaded.", NamedTextColor.RED));
         }
      }
   }

   private void adminHistory(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         List<String> lines = this.chronicle.formatLines(p, 16);
         sender.sendMessage("=== #" + p.id() + " " + p.name() + " Chronicle ===");
         if (lines.isEmpty()) {
            sender.sendMessage("No recorded events yet.");
         } else {
            for (String line : lines) {
               sender.sendMessage(line);
            }
         }
      }
   }

   private void adminProtest(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         if (this.politics.isRuined(p.id())) {
            sender.sendMessage(p.name() + " has already fallen to anarchy.");
         } else {
            World world = this.plugin.getServer().getWorld(p.worldId());
            this.politics.adminStartProtest(p, world);
            sender.sendMessage("protest started in " + p.name());
         }
      }
   }

   private void adminStrike(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         if (this.politics.isRuined(p.id())) {
            sender.sendMessage(p.name() + " has already fallen to anarchy.");
         } else if (this.politics.isOnStrike(p.id())) {
            sender.sendMessage("a strike is already active in " + p.name() + " (" + this.politics.activeStrike(p.id()).label() + ")");
         } else if (this.politics.isStrikeThreat(p.id())) {
            sender.sendMessage("a strike threat is already pending in " + p.name() + " (demand " + this.politics.activeStrikeDemand(p.id()).label() + ")");
         } else {
            World world = this.plugin.getServer().getWorld(p.worldId());
            boolean started = this.politics.adminStartStrike(p, world);
            sender.sendMessage(
               started
                  ? "strike threat started in " + p.name() + " (demand " + this.politics.activeStrikeDemand(p.id()).label() + ")"
                  : "strike threat was not started in " + p.name()
            );
         }
      }
   }

   private void adminRiot(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         if (this.politics.isRuined(p.id())) {
            sender.sendMessage(p.name() + " has already fallen to anarchy.");
         } else {
            World world = this.plugin.getServer().getWorld(p.worldId());
            this.politics.adminStartRiot(p, world);
            sender.sendMessage("riot started in " + p.name());
         }
      }
   }

   private void adminTreasury(CommandSender sender, String[] args) {
      if (args.length != 4) {
         sender.sendMessage("Usage: /polity admin treasury <id> <amount>");
      } else {
         Polity p = this.argPolity(sender, args, 2);
         if (p != null) {
            long amt;
            try {
               amt = Long.parseLong(args[3]);
            } catch (NumberFormatException exception) {
               sender.sendMessage("Amount must be a whole number.");
               return;
            }
            if (amt < 0L) {
               sender.sendMessage("Amount must be 0 or greater.");
               return;
            }
            this.economy.setTreasury(p, amt);
            sender.sendMessage(p.name() + " treasury=" + amt);
         }
      }
   }

   private void adminMigrate(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         World world = this.plugin.getServer().getWorld(p.worldId());
         boolean ok = this.migration.forceMigrate(p, world, "Settler invited by " + sender.getName());
         sender.sendMessage(ok ? "migrant arrived in " + p.name() : "could not spawn migrant (chunk unloaded).");
      }
   }

   private void adminSave(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         World world = this.plugin.getServer().getWorld(p.worldId());
         this.politics.saveFromRuin(p, world, sender.getName());
         sender.sendMessage("order restored in " + p.name());
      }
   }

   private void adminRename(CommandSender sender, String[] args) throws SQLException {
      if (args.length < 4) {
         sender.sendMessage("Usage: /polity admin rename <id> <name>");
      } else {
         Polity p = this.findPolity(args[2]).orElseThrow(() -> new IllegalArgumentException("Unknown polity."));
         String name = String.join(" ", Arrays.copyOfRange(args, 3, args.length)).trim();
         if (name.length() >= 3 && name.length() <= 32 && name.matches("[\\p{L}\\p{N} _'-]+")) {
            if (this.registry.named(name).filter(other -> other.id() != p.id()).isPresent()) {
               throw new IllegalArgumentException("A polity with that name already exists.");
            }
            this.store.renamePolity(p.id(), name);
            this.registry.replace(p.withName(name));
            sender.sendMessage("renamed #" + p.id() + " -> " + name);
         } else {
            throw new IllegalArgumentException("Name must be 3-32 safe characters.");
         }
      }
   }

   private void adminStores(CommandSender sender, String[] args) throws SQLException {
      if (args.length != 5) {
         sender.sendMessage("Usage: /polity admin stores <id> <food|wood|stone|iron> <amt>");
      } else {
         Polity p = this.findPolity(args[2]).orElseThrow(() -> new IllegalArgumentException("Unknown polity."));
         String res = args[3].toLowerCase(Locale.ROOT);
         if (!res.equals("food") && !res.equals("wood") && !res.equals("stone") && !res.equals("iron")) {
            sender.sendMessage("Resource must be food, wood, stone, or iron.");
            return;
         }
         int amount;
         try {
            amount = Integer.parseInt(args[4]);
         } catch (NumberFormatException invalidAmount) {
            sender.sendMessage("Amount must be a whole number.");
            return;
         }
         if (amount < 0) {
            sender.sendMessage("Amount must be 0 or greater.");
            return;
         }
         this.settlements.setResource(p, res, amount);
         this.storage.syncPolity(p);
         sender.sendMessage(p.name() + " " + res + "=" + amount);
      }
   }

   private void adminGovernment(CommandSender sender, String[] args) throws SQLException {
      if (args.length != 4) {
         sender.sendMessage("Usage: /polity admin government <id> <COUNCIL|MERCHANT_GUILD|WARLORD|THEOCRACY|REPUBLIC|FEUDAL_BARONY|MONARCHY|ANARCHO_COMMUNE>");
      } else {
         Polity p = this.findPolity(args[2]).orElseThrow(() -> new IllegalArgumentException("Unknown polity."));
         Government g;
         try {
            g = Government.valueOf(args[3].toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException invalidGovernment) {
            sender.sendMessage(
               Component.text(
                  "Unknown government. Valid: " + String.join(", ", Arrays.stream(Government.values()).map(Enum::name).toList()), NamedTextColor.RED
               )
            );
            return;
         }
         if (this.politics.isRuined(p.id())) {
            sender.sendMessage(p.name() + " is in anarchy; restore order before changing its government.");
            return;
         }
         this.settlements.setGovernment(p, g);
         sender.sendMessage(p.name() + " gov=" + g.displayName());
      }
   }

   private void adminElection(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         World world = this.plugin.getServer().getWorld(p.worldId());
         if (world == null) {
            sender.sendMessage("World unloaded.");
         } else {
            List<Villager> residents = this.simulation.residentsOf(world, p);
            Map<RoleType, Integer> counts = new EnumMap<>(RoleType.class);

            for (Villager v : residents) {
               this.roles.roleOf(v).ifPresent(r -> counts.merge(r, 1, Integer::sum));
            }

            ElectionRecord rec = this.politics.forceElection(p, world, residents, counts, this.warfare.isAtWarAny(p.id()), "ADMIN");
            sender.sendMessage("election winner=" + rec.winningFaction() + " leader=" + rec.leaderName());
         }
      }
   }

   private void adminExpand(CommandSender sender, String[] args) {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         World world = this.plugin.getServer().getWorld(p.worldId());
         if (world != null) {
            int maxRadius = this.plugin.getConfig().getInt("territory.max-radius-chunks", 7);
            boolean ok = this.expansion.expandBorderChunk(p, world, maxRadius);
            sender.sendMessage(ok ? "expanded chunks=" + this.registry.chunkCount(p.id()) : "no expansion candidate.");
         }
      }
   }

   private void adminWar(CommandSender sender, String[] args) throws SQLException {
      if (args.length != 4) {
         sender.sendMessage("Usage: /polity admin war <atk> <def>");
      } else {
         Polity atk = this.findPolity(args[2]).orElseThrow(() -> new IllegalArgumentException("Unknown attacker."));
         Polity def = this.findPolity(args[3]).orElseThrow(() -> new IllegalArgumentException("Unknown defender."));
         if (atk.id() == def.id()) {
            sender.sendMessage("Cannot declare war on the same polity.");
            return;
         }
         this.warfare.declareWar(atk, def);
         sender.sendMessage("war: " + atk.name() + " -> " + def.name());
      }
   }

   private void adminPeace(CommandSender sender, String[] args) throws SQLException {
      if (args.length != 4) {
         sender.sendMessage("Usage: /polity admin peace <a> <b>");
      } else {
         Polity a = this.findPolity(args[2]).orElseThrow(() -> new IllegalArgumentException("Unknown polity."));
         Polity b = this.findPolity(args[3]).orElseThrow(() -> new IllegalArgumentException("Unknown polity."));
         this.warfare.endWar(a.id(), b.id(), "ADMIN");
         sender.sendMessage("peace: " + a.name() + " <-> " + b.name());
      }
   }

   private void adminStandard(CommandSender sender, String[] args) throws SQLException {
      Polity p = this.argPolity(sender, args, 2);
      if (p != null) {
         World world = this.plugin.getServer().getWorld(p.worldId());
         if (world != null && world.isChunkLoaded(p.centerChunkX(), p.centerChunkZ())) {
            int x = (p.centerChunkX() << 4) + 8;
            int z = (p.centerChunkZ() << 4) + 8;
            boolean ok = this.construction.installStandard(p, new Location(world, x, world.getHighestBlockYAt(x, z) + 1, z));
            sender.sendMessage(ok ? "standard placed." : "no clear spot.");
         } else {
            sender.sendMessage("Center chunk unloaded.");
         }
      }
   }

   private void adminWanted(CommandSender sender, String[] args) {
      long now = System.currentTimeMillis();
      String action = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
      if ("list".equals(action)) {
         List<WantedEntry> active = this.wanted.active(now);
         if (active.isEmpty()) {
            sender.sendMessage("wanted: 0");
         } else {
            for (WantedEntry e : active) {
               String pname = this.plugin.getServer().getOfflinePlayer(e.playerId()).getName();
               String pol = this.registry.byId(e.polityId()).map(Polity::name).orElse("#" + e.polityId());
               sender.sendMessage(
                  (pname == null ? e.playerId() : pname)
                     + " @ "
                     + pol
                     + " rem="
                     + Math.max(1L, (e.expiresAt() - now) / 1000L)
                     + "s charges=["
                     + this.wanted.compactSummary(e.polityId(), e.playerId())
                     + "]"
               );
            }
         }
      } else if ("clear".equals(action) && args.length == 4) {
         UUID id = null;
         try {
            id = UUID.fromString(args[3]);
         } catch (IllegalArgumentException ignored) {
            Player online = this.plugin.getServer().getPlayerExact(args[3]);
            OfflinePlayer cached = this.plugin.getServer().getOfflinePlayerIfCached(args[3]);
            if (online != null) {
               id = online.getUniqueId();
            } else if (cached != null) {
               id = cached.getUniqueId();
            } else {
               OfflinePlayer offline = this.plugin.getServer().getOfflinePlayer(args[3]);
               if (offline != null && offline.hasPlayedBefore()) {
                  id = offline.getUniqueId();
               }
            }
         }
         if (id == null) {
            sender.sendMessage("Unknown player.");
         } else {
            int cleared = this.wanted.clearPlayer(id).size();
            sender.sendMessage("cleared=" + cleared);
         }
      } else {
         sender.sendMessage("Usage: /polity admin wanted <list|clear <player>>");
      }
   }

   private void adminState(CommandSender sender, String[] args) throws SQLException {
      if (args.length != 3) {
         sender.sendMessage("Usage: /polity admin state <" + String.join("|", STATE_NAMESPACES) + ">");
         return;
      }

      String namespace = args[2].toLowerCase(Locale.ROOT);
      Map<String, String> entries = this.store.loadRuntimeState(namespace);
      if (entries.isEmpty()) {
         sender.sendMessage("runtime_state[" + namespace + "]: 0 entries");
         return;
      }

      sender.sendMessage("runtime_state[" + namespace + "]: " + entries.size() + " entries");
      int shown = 0;

      for (Map.Entry<String, String> entry : entries.entrySet()) {
         if (++shown > 40) {
            sender.sendMessage("  ... and " + (entries.size() - 40) + " more");
            break;
         }

         sender.sendMessage("  " + entry.getKey() + " = " + entry.getValue());
      }
   }

   private void adminBlueprint(CommandSender sender, String[] args) {
      if (args.length < 7) {
         sender.sendMessage("Usage: /polity admin blueprint <blueprint> <polityId> <x> <y> <z> [north|east|south|west]");
         return;
      }

      String bp = args[2];
      if (!BlueprintPlanner.supported(bp)) {
         sender.sendMessage("Unknown blueprint: " + bp);
         return;
      }

      long pid;
      int bx;
      int by;
      int bz;

      try {
         pid = Long.parseLong(args[3]);
         bx = Integer.parseInt(args[4]);
         by = Integer.parseInt(args[5]);
         bz = Integer.parseInt(args[6]);
      } catch (NumberFormatException exception) {
         sender.sendMessage("Expected numbers: <polityId> <x> <y> <z>");
         return;
      }

      Polity polity = this.registry.byId(pid).orElse(null);
      if (polity == null) {
         sender.sendMessage("Unknown polity: " + pid);
         return;
      }

      org.bukkit.World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world == null) {
         sender.sendMessage("World not loaded.");
         return;
      }

      org.bukkit.block.BlockFace facing = org.bukkit.block.BlockFace.SOUTH;
      if (args.length >= 8) {
         try {
            facing = org.bukkit.block.BlockFace.valueOf(args[7].toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException exception) {
            sender.sendMessage("Facing must be north, east, south, or west.");
            return;
         }
         if (facing != org.bukkit.block.BlockFace.NORTH
            && facing != org.bukkit.block.BlockFace.EAST
            && facing != org.bukkit.block.BlockFace.SOUTH
            && facing != org.bukkit.block.BlockFace.WEST) {
            sender.sendMessage("Facing must be north, east, south, or west.");
            return;
         }
      }

      List<dev.politycraft.model.BlockTask> plan = BlueprintPlanner.plan(polity, new org.bukkit.Location(world, bx, by, bz), bp, facing);
      int placed = 0;

      for (dev.politycraft.model.BlockTask task : plan) {
         org.bukkit.block.Block block = world.getBlockAt(task.x(), task.y(), task.z());
         if (task.material() == org.bukkit.Material.AIR) {
            block.setType(org.bukkit.Material.AIR, false);
            continue;
         }

         boolean dataSet = false;
         if (task.blockData() != null && !task.blockData().isBlank()) {
            try {
               String spec = "minecraft:" + task.material().name().toLowerCase(Locale.ROOT) + "[" + task.blockData() + "]";
               block.setBlockData(org.bukkit.Bukkit.createBlockData(spec), false);
               dataSet = true;
            } catch (IllegalArgumentException ignored) {
            }
         }

         if (!dataSet) {
            block.setType(task.material(), false);
         }

         placed++;
      }

      sender.sendMessage("Placed blueprint " + bp + " at " + bx + " " + by + " " + bz + " (" + placed + " blocks)");
   }

   private void adminDebug(CommandSender sender, String[] args) {
      if (args.length < 3) {
         sender.sendMessage("Usage: /polity admin debug <name-or-uuid>");
      } else {
         UUID id = null;

         try {
            id = UUID.fromString(args[2]);
         } catch (IllegalArgumentException ignored) {
         }

         if (id == null) {
            String query = args[2].toLowerCase(Locale.ROOT);

            for (World world : this.plugin.getServer().getWorlds()) {
               for (Villager v : world.getEntitiesByClass(Villager.class)) {
                  String citizen = this.roles.getOrCreateCitizenName(v).toLowerCase(Locale.ROOT);
                  String custom = v.getCustomName() != null ? v.getCustomName().toLowerCase(Locale.ROOT) : "";

                  if (citizen.contains(query) || custom.contains(query)) {
                     id = v.getUniqueId();
                     break;
                  }
               }

               if (id != null) {
                  break;
               }
            }
         }

         if (id == null) {
            sender.sendMessage("No villager matching: " + args[2]);
            return;
         }

         String state = this.routines != null ? this.routines.debugState(id) : "routines unavailable";
         sender.sendMessage("villager " + id + ": " + state);
      }
   }

   private Polity argPolity(CommandSender sender, String[] args, int index) {
      if (args.length <= index) {
         sender.sendMessage("Polity id/name required.");
         return null;
      }

      Polity p = this.findPolity(args[index]).orElse(null);
      if (p == null) {
         sender.sendMessage("Unknown polity: " + args[index]);
      }

      return p;
   }

   private Optional<Polity> findPolity(String raw) {
      if (raw.startsWith("#")) {
         try {
            return this.registry.byId(Long.parseLong(raw.substring(1)));
         } catch (NumberFormatException ignored) {
            return Optional.empty();
         }
      } else {
         try {
            long numericId = Long.parseLong(raw);
            Optional<Polity> byNum = this.registry.byId(numericId);
            if (byNum.isPresent()) {
               return byNum;
            }
         } catch (NumberFormatException var6) {
         }

         return this.registry.named(raw).or(() -> this.registry.named(raw.replace('_', ' ')));
      }
   }

   public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
      if (args.length == 1) {
         List<String> root = new ArrayList<>(
            List.of(
               "info",
               "gov",
               "government",
               "chronicle",
               "repay",
               "politics",
               "economy",
               "history",
               "trade",
               "diplomacy",
               "war",
               "donate",
               "buy",
               "hire",
               "bail",
               "parley",
               "appease"
            )
         );
         if (sender.hasPermission("politycraft.admin")) {
            root.add("admin");
         }

         return filter(root, args[0]);
      } else if (args.length != 2 || !args[0].equalsIgnoreCase("chronicle") && !args[0].equalsIgnoreCase("gov") && !args[0].equalsIgnoreCase("government")) {
         if (args.length == 2 && args[0].equalsIgnoreCase("donate")) {
            return filter(List.of("food", "wood", "stone", "iron", "emeralds"), args[1]);
         }

         if (args.length == 2 && args[0].equalsIgnoreCase("buy")) {
            return filter(List.of("food", "wood", "stone", "iron"), args[1]);
         }

         if (args.length == 2 && args[0].equalsIgnoreCase("hire")) {
            return filter(List.of("guard", "builder", "feast"), args[1]);
         }

         if (args.length == 2 && args[0].equalsIgnoreCase("bail")) {
            return filter(this.plugin.getServer().getOnlinePlayers().stream().<String>map(Player::getName).toList(), args[1]);
         }

         if (args.length == 2 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("politycraft.admin")) {
            return filter(
               List.of(
                  "list",
                  "inspect",
                  "bridge",
                  "villagers",
                  "history",
                  "treasury",
                  "migrate",
                  "rename",
                  "stores",
                  "government",
                  "election",
                  "protest",
                  "riot",
                  "strike",
                  "save",
                  "saveall",
                  "recover",
                  "expand",
                  "war",
                  "peace",
                  "ticket",
                  "standard",
                  "wanted",
                  "rescan",
                  "state",
                  "blueprint",
                  "debug"
               ),
               args[1]
            );
         }

         if (args.length == 3 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("politycraft.admin")) {
            String sub = args[1].toLowerCase(Locale.ROOT);
            if ("wanted".equals(sub)) {
               return filter(List.of("list", "clear"), args[2]);
            }

            if ("state".equals(sub)) {
               return filter(STATE_NAMESPACES, args[2]);
            }

            if ("bridge".equals(sub)) {
               return filter(List.of("publish"), args[2]);
            }

            if (List.of("list", "rescan", "saveall", "recover", "ticket", "blueprint").contains(sub)) {
               return List.of();
            }

            return filter(this.polityTabOptions(), args[2]);
         }

         if (args.length == 4 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("politycraft.admin")) {
            String sub = args[1].toLowerCase(Locale.ROOT);
            if ("war".equals(sub) || "peace".equals(sub)) {
               return filter(this.polityTabOptions(), args[3]);
            }

            if ("government".equals(sub)) {
               return filter(Arrays.stream(Government.values()).map(Enum::name).toList(), args[3]);
            }

            if ("stores".equals(sub)) {
               return filter(List.of("food", "wood", "stone", "iron"), args[3]);
            }

            if ("wanted".equals(sub) && "clear".equalsIgnoreCase(args[2])) {
               return filter(this.plugin.getServer().getOnlinePlayers().stream().<String>map(Player::getName).toList(), args[3]);
            }
         }

         if (args.length == 8 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("politycraft.admin") && "blueprint".equalsIgnoreCase(args[1])) {
            return filter(List.of("north", "east", "south", "west"), args[7]);
         }

         return List.of();
      } else {
         return filter(this.polityTabOptions(), args[1]);
      }
   }

   private List<String> polityTabOptions() {
      List<String> opts = new ArrayList<>();

      for (Polity p : this.registry.all()) {
         opts.add(String.valueOf(p.id()));
         opts.add(p.name().replace(' ', '_'));
      }

      return opts;
   }

   private static List<String> filter(List<String> options, String prefix) {
      String lower = prefix.toLowerCase(Locale.ROOT);
      return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
   }
}
