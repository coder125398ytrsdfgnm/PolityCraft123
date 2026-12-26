package dev.politycraft.listener;

import dev.politycraft.model.HomeRecord;
import dev.politycraft.model.Leadership;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Polity;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.model.RoleType;
import dev.politycraft.service.ChronicleService;
import dev.politycraft.service.ConstructionService;
import dev.politycraft.service.CourierService;
import dev.politycraft.service.CrimeResponse;
import dev.politycraft.service.EconomyService;
import dev.politycraft.service.JailService;
import dev.politycraft.service.LeadershipLedger;
import dev.politycraft.service.PoliticsService;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.RoleService;
import dev.politycraft.service.SignBoardService;
import dev.politycraft.service.StandingLedger;
import dev.politycraft.service.StorageService;
import dev.politycraft.service.VanillaVillageScanner;
import dev.politycraft.service.VillagerBehaviorService;
import dev.politycraft.service.WantedLedger;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;
import org.bukkit.event.player.PlayerUnleashEntityEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.util.Vector;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class CrimeListener implements Listener {
   private static final Set<Material> PROTECTED_BLOCKS = EnumSet.of(
      Material.BELL,
      Material.FARMLAND,
      Material.COMPOSTER,
      Material.LECTERN,
      Material.ENCHANTING_TABLE,
      Material.CARTOGRAPHY_TABLE,
      Material.FLETCHING_TABLE,
      Material.SMITHING_TABLE,
      Material.GRINDSTONE,
      Material.STONECUTTER,
      Material.LOOM,
      Material.CAULDRON,
      Material.BLAST_FURNACE,
      Material.ANVIL,
      Material.BREWING_STAND,
      Material.SMOKER
   );
   private final JavaPlugin plugin;
   private final PolityRegistry registry;
   private final StandingLedger ledger;
   private final RoleService roles;
   private final ConstructionService construction;
   private final StorageService storage;
   private final WantedLedger wanted;
   private final CrimeResponse response;
   private final LeadershipLedger leadership;
   private final PoliticsService politics;
   private final JailService jail;
   private EconomyService economy;
   private SignBoardService signBoard;
   private VanillaVillageScanner vanillaScanner;
   private CourierService couriers;
   private ChronicleService chronicle;
   private VillagerBehaviorService routines;
   private final Map<UUID, CrimeListener.ChestSession> openContainers = new HashMap<>();
   private final Map<UUID, Long> lastDamageOffenseAt = new HashMap<>();
   private final Map<UUID, Long> lastTrampleAt = new HashMap<>();
   private final Map<UUID, Long> lastBurglaryCheckAt = new HashMap<>();
   private final Map<UUID, Long> lastBurglaryAt = new HashMap<>();
   private final Map<UUID, Long> lastCaravanCrimeAt = new HashMap<>();
   private final Map<UUID, Long> lastLivestockAt = new HashMap<>();
   private final Map<UUID, Long> lastIllegalBuildAt = new HashMap<>();
   private final Map<UUID, CrimeListener.HazardRecord> lastVillagerHazard = new HashMap<>();
   private final Map<UUID, Long> lastPushScanAt = new HashMap<>();

   public CrimeListener(
      JavaPlugin plugin,
      PolityRegistry registry,
      StandingLedger ledger,
      RoleService roles,
      ConstructionService construction,
      StorageService storage,
      WantedLedger wanted,
      CrimeResponse response,
      LeadershipLedger leadership,
      PoliticsService politics,
      JailService jail
   ) {
      this.plugin = plugin;
      this.registry = registry;
      this.ledger = ledger;
      this.roles = roles;
      this.construction = construction;
      this.storage = storage;
      this.wanted = wanted;
      this.response = response;
      this.leadership = leadership;
      this.politics = politics;
      this.jail = jail;
   }

   public void setEconomy(EconomyService economy) {
      this.economy = economy;
   }

   public void setSignBoard(SignBoardService signBoard) {
      this.signBoard = signBoard;
   }

   public void wireV9(VanillaVillageScanner vanillaScanner, CourierService couriers, ChronicleService chronicle) {
      this.vanillaScanner = vanillaScanner;
      this.couriers = couriers;
      this.chronicle = chronicle;
   }

   public void setRoutines(VillagerBehaviorService routines) {
      this.routines = routines;
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onContainerOpen(InventoryOpenEvent event) {
      if (event.getPlayer() instanceof Player player) {
         if (this.couriers != null && event.getInventory().getHolder() instanceof Entity holder && this.couriers.isTradeDonkey(holder)) {
            this.reportCaravanCrime(player, holder, holder.getLocation(), false);
         } else {
            Location location = event.getInventory().getLocation();
            if (location != null && !this.registry.at(location).isEmpty() && location.getBlock().getState(false) instanceof Container) {
               this.openContainers.put(player.getUniqueId(), new CrimeListener.ChestSession(location.clone()));
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onContainerClose(InventoryCloseEvent event) {
      this.openContainers.remove(event.getPlayer().getUniqueId());
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onMarketChestDrag(InventoryDragEvent event) {
      if (event.getWhoClicked() instanceof Player player) {
         CrimeListener.ChestSession session = this.openContainers.get(player.getUniqueId());
         if (session != null) {
            PolityContainer container = this.storage.at(session.location).orElse(null);
            if (container != null && container.role().isMarket()) {
               int topSize = event.getView().getTopInventory().getSize();

               for (int slot : event.getRawSlots()) {
                  if (slot < topSize) {
                     event.setCancelled(true);
                     player.sendActionBar(Component.text("Click: trade at stall", NamedTextColor.GOLD));
                     return;
                  }
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onMarketChestClick(InventoryClickEvent event) {
      if (event.getWhoClicked() instanceof Player player) {
         CrimeListener.ChestSession session = this.openContainers.get(player.getUniqueId());
         if (session != null && this.economy != null) {
            Polity polity = this.registry.at(session.location).orElse(null);
            if (polity != null) {
               PolityContainer container = this.storage.at(session.location).orElse(null);
               if (container != null && container.role().isMarket()) {
                  if (this.jail != null && this.jail.isEscapedConvict(polity.id(), player.getUniqueId())) {
                     event.setCancelled(true);
                     player.sendActionBar(Component.text("[TRADE HALL] Escaped convicts barred: " + polity.name(), NamedTextColor.DARK_RED));
                  } else if (takesFromTop(event)) {
                     event.setCancelled(true);
                     player.sendActionBar(Component.text("Emeralds: buy | goods: sell", NamedTextColor.GOLD));
                  } else {
                     ItemStack placed = extractPlacedCopy(event);
                     if (placed != null && !placed.getType().isAir()) {
                        event.setCancelled(true);
                        EconomyService.MarketResult result = this.economy
                           .handleMarketDeposit(polity, session.location.getWorld(), player, container.role(), placed);
                        if (result == EconomyService.MarketResult.CONSUMED) {
                           consumePlacedOriginal(event);
                           if (this.signBoard != null) {
                              this.signBoard.refreshPolity(polity);
                           }
                        }
                     } else {
                        if (event.getClickedInventory() == event.getView().getTopInventory()) {
                           event.setCancelled(true);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static ItemStack extractPlacedCopy(InventoryClickEvent event) {
      Inventory top = event.getView().getTopInventory();
      boolean clickedTop = event.getClickedInventory() == top;

      return switch (event.getAction()) {
         case PLACE_ALL, PLACE_SOME, SWAP_WITH_CURSOR -> {
            if (!clickedTop) {
               yield null;
            } else {
               ItemStack cursor = event.getCursor();
               yield cursor.getType().isAir() ? null : cursor.clone();
            }
         }
         case PLACE_ONE -> {
            if (!clickedTop) {
               yield null;
            } else {
               ItemStack cursor = event.getCursor();
               if (cursor.getType().isAir()) {
                  yield null;
               } else {
                  ItemStack single = cursor.clone();
                  single.setAmount(1);
                  yield single;
               }
            }
         }
         case MOVE_TO_OTHER_INVENTORY -> {
            if (clickedTop) {
               yield null;
            } else {
               ItemStack current = event.getCurrentItem();
               yield current != null && !current.getType().isAir() ? current.clone() : null;
            }
         }
         default -> null;
      };
   }

   private static void consumePlacedOriginal(InventoryClickEvent event) {
      InventoryAction action = event.getAction();
      if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
         event.setCurrentItem(null);
      } else {
         ItemStack cursor = event.getCursor();
         if (action == InventoryAction.PLACE_ONE && cursor.getAmount() > 1) {
            ItemStack rem = cursor.clone();
            rem.setAmount(cursor.getAmount() - 1);
            event.getView().setCursor(rem);
         } else {
            event.getView().setCursor(null);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onContainerClick(InventoryClickEvent event) {
      if (event.getWhoClicked() instanceof Player player) {
         CrimeListener.ChestSession session = this.openContainers.get(player.getUniqueId());
         if (session != null) {
            Polity polity = this.registry.at(session.location).orElse(null);
            if (polity != null) {
               PolityContainer container = this.storage.at(session.location).orElse(null);
               if (container == null || !container.role().isMarket()) {
                  ItemStack item = event.getCurrentItem();
                  boolean registered = container != null;
                  boolean taking = takesFromTop(event);
                  if (registered && taking) {
                     this.storage.deductLooted(polity, item);
                  } else if (registered && !taking) {
                     ItemStack placed = switch (event.getAction()) {
                        case PLACE_ALL, PLACE_SOME, SWAP_WITH_CURSOR, PLACE_ONE -> event.getClickedInventory() == event.getView().getTopInventory()
                           ? event.getCursor()
                           : null;
                        case MOVE_TO_OTHER_INVENTORY -> event.getClickedInventory() != event.getView().getTopInventory() ? item : null;
                        default -> null;
                     };
                     if (placed != null && !placed.getType().isAir()) {
                        this.depositToContract(polity, session.location, player, event, placed);
                        if (this.politics.isRioting(polity.id())
                           && (placed.getType().isEdible() || placed.getType().name().contains("LOG") || placed.getType().name().contains("PLANKS"))) {
                           this.politics.recordRescueAction(polity, session.location.getWorld(), player, "Supplied relief goods");
                           if (this.economy != null) {
                              this.economy.markPatron(player.getUniqueId());
                           }
                        }
                     }

                     return;
                  }

                  if (taking) {
                     boolean inHomeOrStructure = this.vanillaScanner != null && this.vanillaScanner.homeNear(session.location, 2).isPresent()
                        || this.construction.isStructureBlock(session.location)
                        || session.location.getBlock().getState(false) instanceof Container;
                     if (registered || inHomeOrStructure || this.hasWitness(session.location, player, null) || this.withinHearingRange(session.location, null)) {
                        int amt = item != null ? item.getAmount() : 1;
                        OffenseType kind = amt <= 4 ? OffenseType.PETTY_THEFT : OffenseType.ROBBERY;
                        if (session.reported && this.wanted.isWanted(polity.id(), player.getUniqueId(), System.currentTimeMillis())) {
                           this.response.continuing(polity, player, session.location, kind);
                        } else {
                           session.reported = true;
                           this.recordOffense(polity, player, session.location, kind);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void depositToContract(Polity polity, Location station, Player player, InventoryClickEvent event, ItemStack placed) {
      if (this.economy == null) {
         return;
      }

      EconomyService.SupplyContract contract = this.economy.activeContract(polity.id());
      if (contract == null) {
         return;
      }

      int amount = placedAmount(event, placed);
      int remaining = contract.remaining();
      if (amount <= remaining) {
         ItemStack offered = placed.clone();
         offered.setAmount(amount);
         this.economy.tryFulfillContractDeposit(polity, station.getWorld(), player, offered);
         return;
      }

      ItemStack offered = placed.clone();
      offered.setAmount(remaining);
      if (!this.economy.tryFulfillContractDeposit(polity, station.getWorld(), player, offered)) {
         return;
      }

      event.setCancelled(true);
      ItemStack rest = placed.clone();
      rest.setAmount(amount - remaining);
      if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
         event.setCurrentItem(rest);
      } else {
         event.getView().setCursor(rest);
      }
   }

   private static int placedAmount(InventoryClickEvent event, ItemStack placed) {
      InventoryAction action = event.getAction();
      if (action == InventoryAction.PLACE_ONE) {
         return 1;
      }

      if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
         return placed.getAmount();
      }

      if (action == InventoryAction.PLACE_ALL || action == InventoryAction.PLACE_SOME) {
         ItemStack destination = event.getCurrentItem();
         int room = destination == null || destination.getType().isAir() || destination.getType() != placed.getType()
            ? placed.getMaxStackSize()
            : placed.getMaxStackSize() - destination.getAmount();
         return Math.max(0, Math.min(placed.getAmount(), room));
      }

      return placed.getAmount();
   }

   private static boolean takesFromTop(InventoryClickEvent event) {

      Inventory top = event.getView().getTopInventory();
      ItemStack current = event.getCurrentItem();
      boolean itemInSlot = current != null && !current.getType().isAir();
      boolean clickedTop = event.getClickedInventory() == top;

      return switch (event.getAction()) {
         case SWAP_WITH_CURSOR, MOVE_TO_OTHER_INVENTORY, PICKUP_ALL, PICKUP_SOME, PICKUP_HALF, PICKUP_ONE, HOTBAR_SWAP, HOTBAR_MOVE_AND_READD, DROP_ALL_SLOT, DROP_ONE_SLOT -> clickedTop
            && itemInSlot;
         default -> false;
         case COLLECT_TO_CURSOR -> {
            ItemStack cursor = event.getCursor();
            yield !cursor.getType().isAir() && top.contains(cursor.getType());
         }
      };
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onCropTrample(PlayerInteractEvent event) {
      if (event.getAction() == Action.PHYSICAL) {
         Block block = event.getClickedBlock();
         if (block != null && block.getType() == Material.FARMLAND) {
            this.reportCropTrample(event.getPlayer(), block.getLocation());
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onFarmlandTrampled(EntityChangeBlockEvent event) {
      if (event.getEntity() instanceof Player player) {
         if (event.getBlock().getType() == Material.FARMLAND && event.getTo() == Material.DIRT) {
            this.reportCropTrample(player, event.getBlock().getLocation());
         }
      }
   }

   private void reportCropTrample(Player player, Location location) {
      Polity polity = this.registry.at(location).orElse(null);
      if (polity != null) {
         long now = System.currentTimeMillis();
         if (now - this.lastTrampleAt.getOrDefault(player.getUniqueId(), 0L) >= 2500L) {
            this.lastTrampleAt.put(player.getUniqueId(), now);
            this.recordOffense(polity, player, location, OffenseType.CROP_TRAMPLING);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockIgnite(BlockIgniteEvent event) {
      Player player = event.getPlayer();
      if (player != null) {
         Block block = event.getBlock();
         this.tagNearbyVillagersWithHazard(block.getLocation(), player.getUniqueId(), "fire");
         Polity polity = this.registry.at(block.getLocation()).orElse(null);
         if (polity != null && this.isStructureFireStart(block)) {
            this.recordOffense(polity, player, block.getLocation(), OffenseType.ARSON);
         }
      }
   }

   private boolean isStructureFireStart(Block block) {
      Location loc = block.getLocation();
      if (this.construction.isStructureBlock(loc) || this.construction.isStructureBlock(loc.clone().subtract(0.0, 1.0, 0.0))) {
         return true;
      }

      return this.vanillaScanner != null && this.vanillaScanner.homeNear(loc, 1).isPresent();
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBucketEmpty(PlayerBucketEmptyEvent event) {
      if (event.getBucket() == Material.LAVA_BUCKET) {
         Block placed = event.getBlockClicked().getRelative(event.getBlockFace());
         this.tagNearbyVillagersWithHazard(placed.getLocation(), event.getPlayer().getUniqueId(), "lava");
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHazardBlockPlace(BlockPlaceEvent event) {
      Player player = event.getPlayer();
      Location placedLoc = event.getBlockPlaced().getLocation();
      Material m = event.getBlockPlaced().getType();

      String cause = switch (m) {
         case FIRE, SOUL_FIRE, CAMPFIRE, SOUL_CAMPFIRE -> "fire";
         case MAGMA_BLOCK -> "magma";
         case TNT -> "explosion";
         case CACTUS, SWEET_BERRY_BUSH, WITHER_ROSE, POINTED_DRIPSTONE -> "trap";
         default -> null;
      };
      if (cause != null) {
         this.tagNearbyVillagersWithHazard(placedLoc, player.getUniqueId(), cause);
      }

      if ((player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE)
         && !this.jail.isJailed(player.getUniqueId())
         && !this.jail.isInLabor(player.getUniqueId())
         && m != Material.FIRE
         && m != Material.SOUL_FIRE
         && !Tag.CROPS.isTagged(m)) {
         Polity polity = this.registry.at(placedLoc).orElse(null);
         if (polity != null && !this.politics.isRuined(polity.id())) {
            if (this.construction.resolvePendingRepair(placedLoc, m)
               || this.construction.isStructureBlock(placedLoc)
               || this.vanillaScanner != null && this.vanillaScanner.homeNear(placedLoc, 2).isPresent() && cause == null) {
               player.sendActionBar(Component.text("Repaired: " + polity.name(), NamedTextColor.GREEN));
               return;
            }

            long now = System.currentTimeMillis();
            if (now - this.lastIllegalBuildAt.getOrDefault(player.getUniqueId(), 0L) >= 6000L) {
               this.lastIllegalBuildAt.put(player.getUniqueId(), now);
               this.recordOffense(polity, player, placedLoc, OffenseType.ILLEGAL_BUILDING);
            }
         }
      }
   }

   private void tagNearbyVillagersWithHazard(Location loc, UUID playerId, String cause) {
      if (loc != null && loc.getWorld() != null) {
         long now = System.currentTimeMillis();

         for (Entity e : loc.getWorld().getNearbyEntities(loc, 5.5, 4.0, 5.5)) {
            if (e instanceof Villager v && !v.isDead()) {
               this.lastVillagerHazard.put(v.getUniqueId(), new CrimeListener.HazardRecord(playerId, cause, now));
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockBreak(BlockBreakEvent event) {
      Block block = event.getBlock();
      Player player = event.getPlayer();
      if (this.jail.isJailed(player.getUniqueId())) {
         this.jail.triggerJailbreak(player, block.getLocation());
      } else {
         Material type = block.getType();
         boolean cellMaterial = type == Material.IRON_BARS
            || Tag.DOORS.isTagged(type)
            || Tag.FENCES.isTagged(type)
            || Tag.FENCE_GATES.isTagged(type)
            || type == Material.STONE_BRICKS
            || type == Material.DEEPSLATE_BRICKS
            || type == Material.COBBLESTONE;
         if (!cellMaterial || this.jail.breakOutVillagersNear(block.getLocation(), player) <= 0) {
            Polity polity = this.registry.at(block.getLocation()).orElse(null);
            if (polity != null) {
               if (type == Material.FIRE && this.politics.isRioting(polity.id())) {
                  this.politics.recordRescueAction(polity, block.getWorld(), player, "Extinguished fire");
                  this.ledger.reduceCrime(polity, player.getUniqueId(), 1);
                  if (this.economy != null) {
                     this.economy.markPatron(player.getUniqueId());
                     this.economy.rewardFireExtinguish(polity, player);
                  }
               } else if ((type == Material.ENCHANTING_TABLE || type == Material.LECTERN)
                  && this.chronicle != null
                  && this.chronicle.isChronicleLectern(block.getLocation())) {
                  this.chronicle.onChronicleStolen(polity, player.getName(), block.getLocation());
                  this.recordOffense(polity, player, block.getLocation(), OffenseType.CHRONICLE_THEFT);
               } else if (Tag.BANNERS.isTagged(type)) {
                  this.recordOffense(polity, player, block.getLocation(), OffenseType.BANNER_THEFT);
               } else if (block.getState(false) instanceof Container && this.storage.at(block.getLocation()).isPresent()) {
                  this.recordOffense(polity, player, block.getLocation(), OffenseType.ROBBERY);
               } else if (this.isProtected(block)) {
                  this.recordOffense(polity, player, block.getLocation(), OffenseType.VANDALISM);
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onChronicleTaken(PlayerTakeLecternBookEvent event) {
      if (this.chronicle != null) {
         Location loc = event.getLectern().getLocation();
         OptionalLong pidOpt = this.chronicle.polityIdAtLectern(loc);
         if (!pidOpt.isEmpty()) {
            Polity polity = this.registry.byId(pidOpt.getAsLong()).orElse(null);
            if (polity != null) {
               Player player = event.getPlayer();
               this.chronicle.onChronicleStolen(polity, player.getName(), loc);
               this.recordOffense(polity, player, loc, OffenseType.CHRONICLE_THEFT);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPlayerMoveBurglary(PlayerMoveEvent event) {
      if (this.vanillaScanner != null) {
         Location from = event.getFrom();
         Location to = event.getTo();
         if (to != null) {
            if (from.getBlockX() != to.getBlockX() || from.getBlockY() != to.getBlockY() || from.getBlockZ() != to.getBlockZ()) {
               Player player = event.getPlayer();
               if (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE) {
                  if (!this.jail.isJailed(player.getUniqueId())) {
                     if (!this.registry.near(to, 16).isEmpty()) {
                        long now = System.currentTimeMillis();
                        if (now - this.lastPushScanAt.getOrDefault(player.getUniqueId(), 0L) >= 400L) {
                           this.lastPushScanAt.put(player.getUniqueId(), now);
                           this.pruneThrottleMaps(now);

                           for (Entity e : to.getWorld().getNearbyEntities(to, 1.8, 1.6, 1.8)) {
                              if (e instanceof Villager v && !v.isDead() && this.playerShoved(v, player)) {
                                 CrimeListener.HazardRecord existing = this.lastVillagerHazard.get(v.getUniqueId());
                                 if (existing == null || !existing.playerId.equals(player.getUniqueId()) || now - existing.at > 3000L) {
                                    this.lastVillagerHazard.put(v.getUniqueId(), new CrimeListener.HazardRecord(player.getUniqueId(), "push/fall", now));
                                 }
                              }
                           }
                        }

                        if (now - this.lastBurglaryCheckAt.getOrDefault(player.getUniqueId(), 0L) >= 1200L) {
                           this.lastBurglaryCheckAt.put(player.getUniqueId(), now);
                           this.checkBurglary(player, to, now, false);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onArchiveOpen(PlayerInteractEvent event) {
      if (this.chronicle != null && event.getAction() == Action.RIGHT_CLICK_BLOCK) {
         Block block = event.getClickedBlock();
         if (block != null) {
            Material type = block.getType();
            if (type == Material.ENCHANTING_TABLE || type == Material.LECTERN) {
               OptionalLong pidOpt = this.chronicle.polityIdAtLectern(block.getLocation());
               if (!pidOpt.isEmpty()) {
                  Polity lp = this.registry.byId(pidOpt.getAsLong()).orElse(null);
                  if (lp != null) {
                     event.setCancelled(true);
                     Player player = event.getPlayer();
                     if (player.isSneaking()) {
                        player.sendMessage(Component.text("=== " + lp.name() + " Archive ===", NamedTextColor.GOLD));

                        for (String line : this.chronicle.formatLines(lp, 5)) {
                           player.sendMessage(Component.text("• " + line, NamedTextColor.WHITE));
                        }

                        player.sendMessage(Component.text("Right-click normally or run /polity chronicle to read the full book.", NamedTextColor.GRAY));
                     } else {
                        player.openBook(this.chronicle.buildBook(lp));
                        player.sendActionBar(Component.text("[ARCHIVE] " + lp.name() + " | Taking the book logs a crime", NamedTextColor.GOLD));
                     }
                  }
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHomeInteractBurglary(PlayerInteractEvent event) {
      if (this.vanillaScanner != null) {
         if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            Block block = event.getClickedBlock();
            if (block != null) {
               Material type = block.getType();
               if (Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.BEDS.isTagged(type) || block.getState(false) instanceof Container) {
                  Player player = event.getPlayer();
                  if (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE) {
                     if (!this.jail.isJailed(player.getUniqueId())) {
                        this.checkBurglary(player, block.getLocation(), System.currentTimeMillis(), true);
                     }
                  }
               }
            }
         }
      }
   }

   private void pruneThrottleMaps(long now) {
      if (this.lastPushScanAt.size() > 256) {
         long cutoff = now - 60000L;
         this.lastDamageOffenseAt.values().removeIf(t -> t < cutoff);
         this.lastTrampleAt.values().removeIf(t -> t < cutoff);
         this.lastBurglaryCheckAt.values().removeIf(t -> t < cutoff);
         this.lastBurglaryAt.values().removeIf(t -> t < cutoff);
         this.lastCaravanCrimeAt.values().removeIf(t -> t < cutoff);
         this.lastLivestockAt.values().removeIf(t -> t < cutoff);
         this.lastIllegalBuildAt.values().removeIf(t -> t < cutoff);
         this.lastPushScanAt.values().removeIf(t -> t < cutoff);
         this.lastVillagerHazard.values().removeIf(record -> record.at() < cutoff);
         this.openContainers.keySet().removeIf(id -> this.plugin.getServer().getPlayer(id) == null);
      }
   }

   private boolean playerShoved(Villager villager, Player player) {
      Vector playerVelocity = player.getVelocity();
      Vector villagerVelocity = villager.getVelocity();
      if (playerVelocity.getX() * playerVelocity.getX() + playerVelocity.getZ() * playerVelocity.getZ() < 0.04) {
         return false;
      }

      double awayX = villager.getLocation().getX() - player.getLocation().getX();
      double awayZ = villager.getLocation().getZ() - player.getLocation().getZ();
      if (awayX * awayX + awayZ * awayZ < 1.0E-4) {
         return false;
      }

      return playerVelocity.getX() * awayX + playerVelocity.getZ() * awayZ > 0.0
         && villagerVelocity.getX() * awayX + villagerVelocity.getZ() * awayZ > 0.0;
   }

   private void checkBurglary(Player player, Location loc, long now, boolean forcedInteract) {
      HomeRecord home = this.vanillaScanner.homeAt(loc).orElse(null);
      if (home != null && (home.ownerId() != null || forcedInteract)) {
         if (now - this.lastBurglaryAt.getOrDefault(player.getUniqueId(), 0L) >= 25000L) {
            Polity polity = this.registry.byId(home.polityId()).orElse(null);
            if (polity != null && !this.politics.isRuined(polity.id())) {
               this.lastBurglaryAt.put(player.getUniqueId(), now);
               this.recordOffense(polity, player, loc, OffenseType.BURGLARY);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onDonkeyInteract(PlayerInteractEntityEvent event) {
      if (this.couriers != null) {
         Entity target = event.getRightClicked();
         if (this.couriers.isTradeDonkey(target)) {
            this.reportCaravanCrime(event.getPlayer(), target, target.getLocation(), false);
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onDonkeyMount(VehicleEnterEvent event) {
      if (event.getEntered() instanceof Player player) {
         if (this.roles.isHorseGuardMount(event.getVehicle())) {
            if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
               event.setCancelled(true);
               Long ownerPid = this.roles.horseGuardMountPolity(event.getVehicle());
               Polity polity = ownerPid != null
                  ? this.registry.byId(ownerPid).orElseGet(() -> this.registry.at(event.getVehicle().getLocation()).orElse(null))
                  : this.registry.at(event.getVehicle().getLocation()).orElse(null);
               if (polity != null) {
                  this.response.markSuspectResisted(polity.id(), player.getUniqueId());
                  this.recordOffense(polity, player, event.getVehicle().getLocation(), OffenseType.ASSAULT);
               }

               player.sendActionBar(Component.text("Horse Guard mounts are restricted.", NamedTextColor.RED));
            }
         } else {
            if (this.couriers != null && this.couriers.isTradeDonkey(event.getVehicle())) {
               this.reportCaravanCrime(player, event.getVehicle(), event.getVehicle().getLocation(), false);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onDonkeyUnleash(PlayerUnleashEntityEvent event) {
      if (this.couriers != null) {
         if (this.couriers.isTradeDonkey(event.getEntity())) {
            this.reportCaravanCrime(event.getPlayer(), event.getEntity(), event.getEntity().getLocation(), false);
         }
      }
   }

   private void reportCaravanCrime(Player player, Entity entity, Location where, boolean raided) {
      if (player != null && this.couriers != null) {
         if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            long now = System.currentTimeMillis();
            if (raided || now - this.lastCaravanCrimeAt.getOrDefault(player.getUniqueId(), 0L) >= 10000L) {
               Long sourceId = this.couriers.tradeDonkeySourceId(entity);
               if (sourceId == null) {
                  sourceId = this.couriers.courierSourceId(entity);
               }

               Polity polity = sourceId != null ? this.registry.byId(sourceId).orElse(null) : this.registry.at(where).orElse(null);
               if (polity != null) {
                  this.lastCaravanCrimeAt.put(player.getUniqueId(), now);
                  if (raided) {
                     this.couriers.reportCaravanRaided(entity);
                  }

                  this.recordOffense(polity, player, where, OffenseType.CARAVAN_THEFT);
               }
            }
         }
      }
   }

   private boolean isProtected(Block block) {
      if (this.plugin.getConfig().getBoolean("crime.protect-all-claim-blocks", false)) {
         return true;
      }

      Material type = block.getType();
      return PROTECTED_BLOCKS.contains(type)
         || Tag.DOORS.isTagged(type)
         || Tag.BEDS.isTagged(type)
         || Tag.CROPS.isTagged(type)
         || Tag.BANNERS.isTagged(type)
         || Tag.ALL_SIGNS.isTagged(type)
         || block.getState(false) instanceof Container
         || this.construction.isStructureBlock(block.getLocation())
         || this.vanillaScanner != null && this.vanillaScanner.homeNear(block.getLocation(), 1).isPresent();
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onResidentDamaged(EntityDamageByEntityEvent event) {
      Player attacker = playerBehind(event.getDamager());
      Entity victim = event.getEntity();
      if (attacker != null) {
         if (this.couriers == null || !this.couriers.isTradeDonkey(victim) && !this.couriers.isCaravanCourier(victim)) {
            if (victim instanceof Animals animal && !this.roles.isHorseGuardMount(animal)) {
               if (!(animal instanceof Tameable t && t.isTamed() && attacker.getUniqueId().equals(t.getOwnerUniqueId()))) {
                  Polity lp = this.registry.at(animal.getLocation()).or(() -> this.registry.near(animal.getLocation(), 10)).orElse(null);
                  if (lp != null && !this.politics.isRuined(lp.id())) {
                     long now = System.currentTimeMillis();
                     if (now - this.lastLivestockAt.getOrDefault(attacker.getUniqueId(), 0L) >= 5000L) {
                        this.lastLivestockAt.put(attacker.getUniqueId(), now);
                        this.recordOffense(lp, attacker, animal.getLocation(), OffenseType.LIVESTOCK_HARM);
                     }
                  }
               }
            } else if (victim instanceof Villager || victim instanceof IronGolem || this.roles.isHorseGuardMount(victim)) {
               Polity polity = this.registry.at(victim.getLocation()).orElse(null);
               if (polity != null) {
                  if (!(victim instanceof IronGolem golem && this.roles.polityOf(golem).isPresent() && !this.roles.hasRole(golem, "guard", polity.id()))) {
                     if (victim instanceof Villager vv) {
                        vv.setSilent(false);
                        this.lastVillagerHazard
                           .put(vv.getUniqueId(), new CrimeListener.HazardRecord(attacker.getUniqueId(), "knockback/assault", System.currentTimeMillis()));
                        if (this.routines != null) {
                           this.routines.recordVillagerAttacked(vv.getUniqueId(), attacker.getUniqueId());
                        }
                     }

                     if (victim instanceof Villager vv
                           && (this.roles.hasRole(vv, RoleType.HORSE_GUARD, polity.id()) || this.roles.hasRole(vv, RoleType.MILITIA, polity.id()))
                        || this.roles.isHorseGuardMount(victim)
                        || victim instanceof IronGolem) {
                        this.response.markSuspectResisted(polity.id(), attacker.getUniqueId());
                     }

                     Leadership lead = this.leadership.get(polity);
                     boolean isLeader = victim instanceof Villager && lead.leaderId() != null && lead.leaderId().equals(victim.getUniqueId());
                     OffenseType kind = isLeader ? OffenseType.ASSAULT_LEADER : OffenseType.ASSAULT;
                     long now = System.currentTimeMillis();
                     long previous = this.lastDamageOffenseAt.getOrDefault(attacker.getUniqueId(), 0L);
                     if (now - previous < 10000L && this.wanted.isWanted(polity.id(), attacker.getUniqueId(), now)) {
                        this.response.continuing(polity, attacker, victim.getLocation(), kind);
                     } else {
                        if (isLeader || this.hasWitness(victim.getLocation(), attacker, null) || this.withinHearingRange(victim.getLocation(), victim)) {
                           this.lastDamageOffenseAt.put(attacker.getUniqueId(), now);
                           this.recordOffense(polity, attacker, victim.getLocation(), kind);
                        }
                     }
                  }
               }
            }
         } else {
            this.reportCaravanCrime(attacker, victim, victim.getLocation(), false);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onResidentKilled(EntityDeathEvent event) {
      LivingEntity dead = event.getEntity();
      if (dead.getKiller() instanceof Player player && this.couriers != null && (this.couriers.isTradeDonkey(dead) || this.couriers.isCaravanCourier(dead))) {
         this.reportCaravanCrime(player, dead, dead.getLocation(), true);
      } else if (dead instanceof Animals animal && dead.getKiller() instanceof Player player && !this.roles.isHorseGuardMount(animal)) {
         if (!(animal instanceof Tameable t && t.isTamed() && player.getUniqueId().equals(t.getOwnerUniqueId()))) {
            Polity lp = this.registry.at(animal.getLocation()).or(() -> this.registry.near(animal.getLocation(), 10)).orElse(null);
            if (lp != null && !this.politics.isRuined(lp.id())) {
               long now = System.currentTimeMillis();
               if (now - this.lastLivestockAt.getOrDefault(player.getUniqueId(), 0L) >= 5000L) {
                  this.lastLivestockAt.put(player.getUniqueId(), now);
                  this.recordOffense(lp, player, animal.getLocation(), OffenseType.LIVESTOCK_HARM);
               }
            }
         }
      } else if (dead instanceof Villager || dead instanceof IronGolem) {
         Polity polity = this.registry.at(dead.getLocation()).orElse(null);
         if (dead instanceof Villager v && dead.getKiller() == null) {
            CrimeListener.HazardRecord haz = this.lastVillagerHazard.remove(v.getUniqueId());
            long windowMs = Math.max(5L, this.plugin.getConfig().getLong("crime.involuntary-manslaughter-window-seconds", 20L)) * 1000L;
            if (haz != null && polity != null && System.currentTimeMillis() - haz.at <= windowMs) {
               EntityDamageEvent lastDmg = v.getLastDamageCause();
               DamageCause cause = lastDmg != null ? lastDmg.getCause() : null;
               boolean indirect = cause == DamageCause.FIRE
                  || cause == DamageCause.FIRE_TICK
                  || cause == DamageCause.LAVA
                  || cause == DamageCause.HOT_FLOOR
                  || cause == DamageCause.FALL
                  || cause == DamageCause.DROWNING
                  || cause == DamageCause.SUFFOCATION
                  || cause == DamageCause.CONTACT
                  || cause == DamageCause.VOID
                  || cause == DamageCause.CRAMMING
                  || cause == DamageCause.BLOCK_EXPLOSION
                  || cause == DamageCause.ENTITY_EXPLOSION
                  || cause == DamageCause.FREEZE;
               Player culprit = this.plugin.getServer().getPlayer(haz.playerId);
               if (indirect && culprit != null && !culprit.isDead()) {
                  this.recordOffense(polity, culprit, v.getLocation(), OffenseType.INVOLUNTARY_MANSLAUGHTER);
                  culprit.sendMessage(
                     Component.text(
                        "["
                           + polity.name()
                           + "] You caused a villager's death ("
                           + (cause != null ? cause.name().toLowerCase() : haz.cause)
                           + ") — Involuntary Manslaughter!",
                        NamedTextColor.RED
                     )
                  );
               }
            }
         } else if (dead.getKiller() instanceof Player player) {
            if (dead instanceof Villager vv) {
               this.lastVillagerHazard.remove(vv.getUniqueId());
            }

            if (polity != null) {
               Leadership lead = this.leadership.get(polity);
               boolean isLeader = dead instanceof Villager && lead.leaderId() != null && lead.leaderId().equals(dead.getUniqueId());
               if (isLeader) {
                  this.recordOffense(polity, player, dead.getLocation(), OffenseType.REGICIDE);
                  this.politics.onRegicide(polity, dead.getWorld());
               } else {
                  if (this.hasWitness(dead.getLocation(), player, dead) || this.withinHearingRange(dead.getLocation(), dead)) {
                     this.recordOffense(polity, player, dead.getLocation(), OffenseType.MANSLAUGHTER);
                  }
               }
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onPlayerDeath(PlayerDeathEvent event) {
      this.response.clearOnDeath(event.getEntity());
   }

   private void recordOffense(Polity polity, Player player, Location where, OffenseType offense) {
      this.ledger.recordCrime(polity, player.getUniqueId());
      this.response.offense(polity, player, where, offense);
   }

   private static Player playerBehind(Entity damager) {
      if (damager instanceof Player player) {
         return player;
      } else {
         return damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter ? shooter : null;
      }
   }

   private int watchtowerBonus(Location location) {
      return this.construction == null
         ? 0
         : this.registry.at(location).map(p -> Math.min(18, this.construction.countCompleted(p.id(), "watchtower") * 6)).orElse(0);
   }

   private boolean hasWitness(Location location, Player player, Entity excluded) {
      int range = Math.max(1, this.plugin.getConfig().getInt("crime.witness-range", 18)) + this.watchtowerBonus(location);
      return location.getWorld()
         .getNearbyEntities(
            location, range, Math.max(6, range / 2), range, entity -> entity != excluded && (entity instanceof Villager || entity instanceof IronGolem)
         )
         .stream()
         .anyMatch(entity -> entity instanceof LivingEntity witness && !witness.isDead() && witness.hasLineOfSight(player));
   }

   public boolean hasActivePlayerHazard(UUID entityId) {
      if (entityId == null) {
         return false;
      }

      CrimeListener.HazardRecord haz = this.lastVillagerHazard.get(entityId);
      if (haz == null) {
         return false;
      }

      long age = System.currentTimeMillis() - haz.at;
      long limit = "push/fall".equals(haz.cause) ? 8000L : 20000L;
      return age <= limit;
   }

   private boolean withinHearingRange(Location location, Entity excluded) {
      int range = Math.max(4, this.plugin.getConfig().getInt("crime.theft-hearing-range", 20)) + this.watchtowerBonus(location);
      return location.getWorld()
         .getNearbyEntities(
            location, range, Math.max(8, range / 2), range, entity -> entity != excluded && (entity instanceof Villager || entity instanceof IronGolem)
         )
         .stream()
         .anyMatch(entity -> entity instanceof LivingEntity listener && !listener.isDead());
   }

   private static final class ChestSession {
      private final Location location;
      private boolean reported;

      private ChestSession(Location location) {
         this.location = location;
      }
   }

   private record HazardRecord(UUID playerId, String cause, long at) {
   }
}
