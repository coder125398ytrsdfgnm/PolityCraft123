package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.Polity;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class EconomyService {
   private static final long CONTRACT_DURATION_MILLIS = 600000L;
   private static final String STATE_NAMESPACE = "economy";
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final PolityRegistry registry;
   private final SettlementLedger settlements;
   private LeadershipLedger leadership;
   private RelationsLedger relations;
   private PoliticsService politics;
   private ConstructionService construction;
   private StandingLedger standing;
   private final Map<Long, EconomyService.SupplyContract> contracts = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastTaxIncome = new ConcurrentHashMap<>();
   private final Map<Long, Long> lastUpkeep = new ConcurrentHashMap<>();
   private final Map<String, Integer> pendingBarterUnits = new ConcurrentHashMap<>();
   private long lastStaleBarterPruneAt;
   private final Set<UUID> patrons = ConcurrentHashMap.newKeySet();
   private MarketService market;
   private IndustryService industry;

   public EconomyService(JavaPlugin plugin, PolityStore store, PolityRegistry registry, SettlementLedger settlements) {
      this.plugin = plugin;
      this.store = store;
      this.registry = registry;
      this.settlements = settlements;
      this.loadPersisted();
   }

   private void loadPersisted() {
      long now = System.currentTimeMillis();

      try {
         for (Map.Entry<String, String> entry : this.store.loadRuntimeState(STATE_NAMESPACE).entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("c:")) {
               EconomyService.SupplyContract contract = decodeContract(entry.getValue(), now);
               if (contract == null) {
                  continue;
               }

               try {
                  this.contracts.put(Long.parseLong(key.substring(2)), contract);
               } catch (NumberFormatException ignored) {
               }
            } else if (key.startsWith("b:")) {
               try {
                  int units = Integer.parseInt(entry.getValue().trim());
                  if (units > 0) {
                     this.pendingBarterUnits.put(key.substring(2), units);
                  }
               } catch (NumberFormatException ignored) {
               }
            } else if (key.startsWith("p:")) {
               try {
                  this.patrons.add(UUID.fromString(key.substring(2)));
               } catch (IllegalArgumentException ignored) {
               }
            }
         }
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not load economy contracts and barter credits: " + exception.getMessage());
      }
   }

   static String encodeContract(EconomyService.SupplyContract contract) {
      return contract.resource() + "," + contract.target() + "," + contract.remaining() + "," + contract.payoutEmeralds() + "," + contract.expiresAt();
   }

   static EconomyService.SupplyContract decodeContract(String raw, long now) {
      if (raw == null) {
         return null;
      }

      String[] parts = raw.split(",");
      if (parts.length != 5) {
         return null;
      }

      try {
         String resource = parts[0].trim();
         int target = Integer.parseInt(parts[1].trim());
         int remaining = Integer.parseInt(parts[2].trim());
         int payout = Integer.parseInt(parts[3].trim());
         long expiresAt = Long.parseLong(parts[4].trim());
         if (resource.isEmpty() || target <= 0 || remaining <= 0 || remaining > target || expiresAt <= now) {
            return null;
         }
         return new EconomyService.SupplyContract(resource, target, remaining, payout, expiresAt);
      } catch (NumberFormatException ignored) {
         return null;
      }
   }

   private void setContract(long polityId, EconomyService.SupplyContract contract) {
      EconomyService.SupplyContract previous = contract == null ? this.contracts.remove(polityId) : this.contracts.put(polityId, contract);
      if (contract == null) {
         if (previous != null) {
            this.store.deleteRuntimeState(STATE_NAMESPACE, List.of("c:" + polityId));
         }
      } else if (!contract.equals(previous)) {
         this.store.saveRuntimeState(STATE_NAMESPACE, Map.of("c:" + polityId, encodeContract(contract)));
      }
   }

   private void saveBarterUnits(String key, int units) {
      if (units > 0) {
         this.store.saveRuntimeState(STATE_NAMESPACE, Map.of("b:" + key, Integer.toString(units)));
      } else {
         this.store.deleteRuntimeState(STATE_NAMESPACE, List.of("b:" + key));
      }
   }

   public void setLeadership(LeadershipLedger leadership) {
      this.leadership = leadership;
   }

   public void setMarket(MarketService market) {
      this.market = market;
   }

   public void setIndustry(IndustryService industry) {
      this.industry = industry;
   }

   public IndustryService industry() {
      return this.industry;
   }

   public MillService mill() {
      return this.market == null ? null : this.market.mill();
   }

   public String industryLine(Polity polity) {
      return this.industry == null ? "industry inactive" : this.industry.summary(polity);
   }

   public String marketLine(Polity polity) {
      if (this.market == null) {
         return "market inactive";
      }

      String line = this.market.priceLine(polity) + " | " + this.market.marketMood(polity);
      return this.market.mill() == null ? line : line + " | " + this.market.mill().summary(polity);
   }

   public void setDiplomacyAndTown(RelationsLedger relations, PoliticsService politics, ConstructionService construction, StandingLedger standing) {
      this.relations = relations;
      this.politics = politics;
      this.construction = construction;
      this.standing = standing;
   }

   public void markPatron(UUID playerId) {
      if (playerId != null && this.patrons.add(playerId)) {
         this.store.saveRuntimeState(STATE_NAMESPACE, Map.of("p:" + playerId, "1"));
      }
   }

   public boolean isPatron(UUID playerId) {
      return playerId != null && this.patrons.contains(playerId);
   }

   public static long clampTreasury(long value) {
      return Math.max(0L, Math.min(100000L, value));
   }

   public static long calculateTaxRevenue(int workers, int taxRate, int marketTier, int tavernTier, int tradeVolume) {
      long base = workers + marketTier * 2L + tavernTier + Math.min(8L, tradeVolume / 14L);
      return Math.max(0L, Math.round(base * Math.max(2, taxRate) / 12.0));
   }

   public static long calculateGuardUpkeep(int guardCount, int militiaCount) {
      return Math.max(0L, militiaCount + guardCount * 2L);
   }

   public static int dynamicBuyBatch(String resource, int stock, boolean tradeMegalomaniac) {
      int base = switch (resource == null ? "" : resource) {
         case "food", "wood" -> 8;
         case "stone" -> 10;
         case "iron" -> 2;
         default -> 6;
      };
      int mod = 0;
      if (stock >= 70) {
         mod = "iron".equals(resource) ? 1 : 3;
      } else if (stock >= 40) {
         mod = "iron".equals(resource) ? 1 : 1;
      } else if (stock <= 14) {
         mod = "iron".equals(resource) ? -1 : -3;
      }

      if (tradeMegalomaniac) {
         mod++;
      }

      return Math.max(1, base + mod);
   }

   public static int dynamicSellBatch(String resource, int stock) {
      int base = switch (resource == null ? "" : resource) {
         case "food", "wood" -> 10;
         case "stone" -> 12;
         case "iron" -> 3;
         default -> 8;
      };
      if (stock <= 18) {
         return Math.max(1, base - ("iron".equals(resource) ? 1 : 3));
      } else {
         return stock >= 70 ? base + ("iron".equals(resource) ? 1 : 4) : base;
      }
   }

   public EconomyService.SupplyContract activeContract(long polityId) {
      EconomyService.SupplyContract c = this.contracts.get(polityId);
      return c != null && System.currentTimeMillis() <= c.expiresAt() ? c : null;
   }

   public long lastTaxOf(long polityId) {
      return this.lastTaxIncome.getOrDefault(polityId, 0L);
   }

   public long lastUpkeepOf(long polityId) {
      return this.lastUpkeep.getOrDefault(polityId, 0L);
   }

   public void onWorkerDelivery(Polity polity, String resource, int amount) {
      if (amount > 0) {
         SettlementState st = this.settlements.get(polity);

         long value = switch (resource == null ? "" : resource) {
            case "iron" -> Math.max(1L, amount / 2L);
            case "food", "wood", "stone" -> amount >= 4 ? 1L : 0L;
            default -> 0L;
         };
         if (st.taxRate() >= 14 && amount >= 4) {
            value++;
         }

         if (this.leadership != null && this.leadership.get(polity).hasTrait(RulerTrait.TRADE_MEGALOMANIAC) && value > 0L) {
            value++;
         }

         if (value > 0L) {
            this.addTreasury(polity, value);
         }
      }
   }

   public void onCaravanCompleted(Polity source, Polity target, String resource, int amount) {
      long bonus = Math.max(1L, amount / 8L) + this.settlements.get(source).government().tradeBonus();
      if (this.leadership != null && this.leadership.get(source).hasTrait(RulerTrait.TRADE_MEGALOMANIAC)) {
         bonus = Math.max(2L, bonus + 2L);
      }

      if (this.relations != null) {
         int trust = this.relations.get(source.id(), target.id()).trust();
         if (trust >= 60) {
            bonus += 3L;
         } else if (trust >= 25) {
            bonus += 2L;
         }
      }

      if (this.construction != null && this.construction.countCompleted(source.id(), "guild-hall") > 0) {
         bonus += 2L;
      }

      if (this.politics != null && this.politics.isCelebrating(source.id())) {
         bonus++;
      }

      this.addTreasury(source, bonus);
      this.addTreasury(target, Math.max(1L, bonus / 2L));
      if (this.market != null && resource != null) {
         long payment = Math.round(
            amount * this.market.unitPrice(target, resource) * this.plugin.getConfig().getDouble("economy.caravan-payment-multiplier", 1.0)
         );
         long affordable = Math.min(payment, Math.max(0L, target.treasury() - 1L));
         if (affordable > 0L) {
            this.addTreasury(target, -affordable);
            this.addTreasury(source, affordable);
            this.store.logEvent(target.id(), "IMPORT_PAYMENT", "Paid " + affordable + " coins to " + source.name() + " for " + amount + " " + resource);
         }
      }

      try {
         SettlementState dst = this.settlements.get(target);
         this.settlements.replace(dst.withStability(Math.min(100, dst.stability() + 1), dst.unrest()).withApproval(Math.min(100, dst.approval() + 2)));
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not apply caravan goodwill for " + target.name() + ": " + exception.getMessage());
      }
   }

   public int effectiveBuyBatch(Polity polity, String resource, int stock, UUID playerId) {
      boolean megalomaniac = this.leadership != null && this.leadership.get(polity).hasTrait(RulerTrait.TRADE_MEGALOMANIAC);
      int batch = dynamicBuyBatch(resource, stock, megalomaniac);
      if (this.politics != null && this.politics.isCelebrating(polity.id())) {
         batch++;
      }

      if (this.construction != null && this.construction.countCompleted(polity.id(), "guild-hall") > 0) {
         batch++;
      }

      if (playerId != null && this.patrons.contains(playerId) && (this.standing == null || this.standing.crime(polity, playerId) == 0)) {
         batch++;
      }

      if (this.market != null) {
         batch = Math.max(1, (int)Math.round(batch / this.market.priceIndex(polity, resource)));
      }

      return batch;
   }

   public int effectiveSellBatch(Polity polity, String resource, int stock) {
      int batch = dynamicSellBatch(resource, stock);
      if (this.market != null) {
         batch = Math.max(1, (int)Math.round(batch / this.market.priceIndex(polity, resource)));
      }

      return batch;
   }

   public EconomyService.MarketResult handleMarketDeposit(Polity polity, World world, Player player, ContainerRole marketRole, ItemStack placed) {
      if (placed != null && !placed.getType().isAir() && marketRole != null && marketRole.isMarket()) {
         String res = marketRole.marketResource();
         if (res == null) {
            return EconomyService.MarketResult.NOT_APPLICABLE;
         }

         SettlementState st = this.settlements.get(polity);
         if (placed.getType() != Material.EMERALD) {
            String itemRes = resourceOf(placed.getType());
            if (res.equals(itemRes)) {
               int amount = placed.getAmount();

               try {
                  if (!this.settlements.deposit(polity, res, amount)) {
                     player.sendActionBar(Component.text(polity.name() + " Trade Hall cannot take more " + res + " right now.", NamedTextColor.RED));
                     return EconomyService.MarketResult.REJECTED;
                  }
               } catch (SQLException ignored) {
                  return EconomyService.MarketResult.REJECTED;
               }

               int unitsPerEm = this.effectiveSellBatch(polity, res, st.resource(res) + amount);
               Polity latest = this.registry.byId(polity.id()).orElse(polity);
               String key = polity.id() + ":" + player.getUniqueId() + ":" + res;
               int pooled = this.pendingBarterUnits.getOrDefault(key, 0) + amount;
               int emeraldsEarned = pooled / unitsPerEm;
               int payable = (int)Math.min(emeraldsEarned, Math.max(0L, latest.treasury()));
               int carried = pooled - payable * unitsPerEm;
               if (carried > 0) {
                  this.pendingBarterUnits.put(key, carried);
               } else {
                  this.pendingBarterUnits.remove(key);
               }
               this.saveBarterUnits(key, carried);

               if (payable > 0) {
                  this.addTreasury(polity, -payable);
                  giveEmeralds(player, payable);
                  playTradeFx(world, player);
                  player.sendActionBar(Component.text("Sold " + amount + " " + res + " -> +" + payable + " Emerald(s)", NamedTextColor.GOLD));
                  this.store.logEvent(polity.id(), "MARKET_SELL", player.getName() + ":" + amount + " " + res);
               } else if (emeraldsEarned > 0) {
                  player.sendActionBar(Component.text(polity.name() + " has no Emeralds to pay; " + carried + " " + res + " held as credit", NamedTextColor.RED));
               } else {
                  player.sendActionBar(Component.text("Credit: " + carried + "/" + unitsPerEm + " " + res + " toward next Emerald", NamedTextColor.YELLOW));
               }

               return EconomyService.MarketResult.CONSUMED;
            } else {
               player.sendActionBar(Component.text("This stall trades " + res.toUpperCase() + " <-> Emeralds", NamedTextColor.RED));
               return EconomyService.MarketResult.REJECTED;
            }
         } else {
            int offered = placed.getAmount();
            int emeraldsToSpend = 0;
            int goodsBought = 0;

            while (emeraldsToSpend < offered) {
               int currentStock = this.settlements.get(polity).resource(res);
               int batch = this.effectiveBuyBatch(polity, res, currentStock, player.getUniqueId());
               if (currentStock < batch) {
                  break;
               }

               try {
                  if (!this.settlements.withdraw(polity, res, batch)) {
                     break;
                  }
               } catch (SQLException exception) {
                  this.plugin.getLogger().warning("Market buy interrupted for " + polity.name() + ": " + exception.getMessage());
                  break;
               }

               goodsBought += batch;
               emeraldsToSpend++;
            }

            if (emeraldsToSpend <= 0) {
               int needed = this.effectiveBuyBatch(polity, res, this.settlements.get(polity).resource(res), player.getUniqueId());
               player.sendActionBar(Component.text(polity.name() + " Trade Hall stock low: needs " + needed + " " + res, NamedTextColor.RED));
               return EconomyService.MarketResult.REJECTED;
            }

            this.addTreasury(polity, emeraldsToSpend);
            Material mat = StorageService.representativeMaterial(res);
            giveItems(player, mat, goodsBought);
            if (placed.getAmount() > emeraldsToSpend) {
               giveItems(player, Material.EMERALD, placed.getAmount() - emeraldsToSpend);
            }

            playTradeFx(world, player);
            player.sendActionBar(Component.text("Bought " + goodsBought + " " + res + " for " + emeraldsToSpend + " Emerald(s)", NamedTextColor.GREEN));
            this.store.logEvent(polity.id(), "MARKET_BUY", player.getName() + ":" + goodsBought + " " + res);
            return EconomyService.MarketResult.CONSUMED;
         }
      } else {
         return EconomyService.MarketResult.NOT_APPLICABLE;
      }
   }

   public int[] tickCivicEconomy(
      Polity polity, int workerCount, int militiaCount, int golemCount, int marketTier, int tavernTier, int tradeVolume, boolean rioting
   ) {
      SettlementState st = this.settlements.get(polity);
      long revenue = calculateTaxRevenue(workerCount, st.taxRate(), marketTier, tavernTier, tradeVolume);
      revenue = Math.round(revenue * st.government().taxIncomeMultiplier());
      if (this.politics != null) {
         PoliticsService.RulerDecree decree = this.politics.activeDecree(polity.id());
         if (decree == PoliticsService.RulerDecree.WAR_TAX) {
            revenue = Math.round(revenue * 1.25);
         } else if (decree == PoliticsService.RulerDecree.FREE_TRADE_CHARTER && tradeVolume > 0) {
            revenue += 2L;
         }
      }

      if (this.construction != null) {
         revenue += this.construction.buildingTier(polity.id(), "guild-hall") * 2L;
         revenue += this.construction.buildingTier(polity.id(), "treasury-hall") * 3L;
         if (this.construction.hasBlueprint(polity.id(), "leader-estate")) {
            revenue += 2L;
         } else if (this.construction.hasBlueprint(polity.id(), "leader-villa")) {
            revenue++;
         }
      }

      if (this.politics != null && this.politics.isCelebrating(polity.id())) {
         revenue++;
      }

      if (this.leadership != null) {
         if (this.leadership.get(polity).hasTrait(RulerTrait.TRADE_MEGALOMANIAC)) {
            revenue += 2L;
         }

         if (this.leadership.get(polity).hasTrait(RulerTrait.FRUGAL)) {
            revenue++;
         }
      }

      long upkeep = calculateGuardUpkeep(golemCount, militiaCount);
      if (this.leadership != null && this.leadership.get(polity).hasTrait(RulerTrait.FRUGAL)) {
         upkeep = Math.max(0L, upkeep - 1L);
      }

      this.lastTaxIncome.put(polity.id(), revenue);
      this.lastUpkeep.put(polity.id(), upkeep);
      long next = clampTreasury(polity.treasury() + revenue - upkeep);
      this.saveTreasury(polity, next);
      int stabDelta = 0;
      int unrestDelta = 0;
      if (next == 0L && upkeep > revenue + 1L && workerCount >= 8) {
         stabDelta--;
         unrestDelta++;
         this.store.logEvent(polity.id(), "TAX_CRISIS", "Treasury depleted; upkeep " + upkeep + " > tax " + revenue);
      } else if (next >= 15L && st.taxRate() <= 14) {
         stabDelta++;
      }

      this.refreshContract(polity, st, rioting);
      this.pruneStaleBarterCredits();
      return new int[]{stabDelta, unrestDelta};
   }

   private void pruneStaleBarterCredits() {
      long now = System.currentTimeMillis();
      if (now - this.lastStaleBarterPruneAt < 120000L) {
         return;
      }

      this.lastStaleBarterPruneAt = now;
      List<String> stale = new ArrayList<>();
      this.pendingBarterUnits.keySet().removeIf(key -> {
         int split = key.indexOf(':');
         boolean drop = split <= 0 || this.registry.byId(parsePolityId(key.substring(0, split))).isEmpty();
         if (drop) {
            stale.add(key);
         }
         return drop;
      });

      for (String key : stale) {
         this.saveBarterUnits(key, 0);
      }
   }

   private static long parsePolityId(String raw) {
      try {
         return Long.parseLong(raw);
      } catch (NumberFormatException ignored) {
         return -1L;
      }
   }

   private void refreshContract(Polity polity, SettlementState st, boolean rioting) {
      EconomyService.SupplyContract cur = this.activeContract(polity.id());
      if (cur == null || cur.remaining() <= 0 || rioting && !cur.resource().equals("food")) {
         long exp = System.currentTimeMillis() + CONTRACT_DURATION_MILLIS;
         if (rioting) {
            this.setContract(polity.id(), new EconomyService.SupplyContract("food", 8, 8, 6, exp));
         } else {
            if (st.food() < 20) {
               this.setContract(polity.id(), new EconomyService.SupplyContract("food", 12, 12, 4, exp));
            } else if (st.wood() < 24) {
               this.setContract(polity.id(), new EconomyService.SupplyContract("wood", 16, 16, 4, exp));
            } else if (st.stone() < 24) {
               this.setContract(polity.id(), new EconomyService.SupplyContract("stone", 16, 16, 4, exp));
            } else if (st.iron() < 10) {
               this.setContract(polity.id(), new EconomyService.SupplyContract("iron", 6, 6, 6, exp));
            } else {
               this.setContract(polity.id(), null);
            }
         }
      }
   }

   public boolean tryFulfillContractDeposit(Polity polity, World world, Player player, ItemStack placed) {
      if (placed != null && !placed.getType().isAir()) {
         EconomyService.SupplyContract c = this.activeContract(polity.id());
         if (c == null) {
            return false;
         }

         String res = resourceOf(placed.getType());
         if (res != null && res.equals(c.resource())) {
            int qty = Math.min(c.remaining(), placed.getAmount());
            if (qty <= 0) {
               return false;
            }

            try {
               if (!this.settlements.deposit(polity, res, qty)) {
                  return false;
               }
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("Contract deposit failed for " + polity.name() + ": " + exception.getMessage());
               return false;
            }

            int newRem = c.remaining() - qty;
            if (newRem <= 0) {
               this.setContract(polity.id(), null);
               Polity latest = this.registry.byId(polity.id()).orElse(polity);
               long pay = Math.min(c.payoutEmeralds(), Math.max(0L, latest.treasury()));
               if (pay > 0L) {
                  this.addTreasury(polity, -pay);
                  giveEmeralds(player, (int)pay);
               }
               this.markPatron(player.getUniqueId());
               if (this.standing != null) {
                  this.standing.reduceCrime(polity, player.getUniqueId(), 1);
               }

               if ("food".equals(res) && this.politics != null) {
                  this.politics.onDemandSatisfied(polity, world, player, "FEED_TOWN");
               }

               this.store.logEvent(polity.id(), "CONTRACT_DONE", player.getName() + " delivered " + c.target() + " " + res);
               player.sendActionBar(Component.text(polity.name() + " contract complete: +" + pay + " Emeralds", NamedTextColor.GREEN));
               if (world != null) {
                  world.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_YES, 1.0F, 1.1F);
               }
            } else {
               this.setContract(polity.id(), new EconomyService.SupplyContract(c.resource(), c.target(), newRem, c.payoutEmeralds(), c.expiresAt()));
               player.sendActionBar(Component.text(polity.name() + " contract: " + newRem + " " + res + " remaining", NamedTextColor.GOLD));
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public void rewardFireExtinguish(Polity polity, Player player) {
      if (polity.treasury() > 0L) {
         this.addTreasury(polity, -1L);
         giveEmeralds(player, 1);
      }
   }

   public void addTreasury(Polity polity, long delta) {
      Polity latest = this.registry.byId(polity.id()).orElse(polity);
      this.saveTreasury(latest, clampTreasury(latest.treasury() + delta));
   }

   public void setTreasury(Polity polity, long amount) {
      Polity latest = this.registry.byId(polity.id()).orElse(polity);
      this.saveTreasury(latest, clampTreasury(amount));
   }

   private void saveTreasury(Polity polity, long amount) {
      Polity updated = polity.withTreasury(amount);
      this.registry.replace(updated);

      try {
         this.store.saveTreasury(updated.id(), amount);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Could not save treasury for " + polity.name() + ": " + exception.getMessage());
      }
   }

   private static void playTradeFx(World world, Player player) {
      if (world != null) {
         world.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_TRADE, 1.0F, 1.1F);
         world.spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0.0, 1.3, 0.0), 6, 0.3, 0.3, 0.3, 0.02);
      }
   }

   private static void giveEmeralds(Player player, int amount) {
      giveItems(player, Material.EMERALD, amount);
   }

   private static void giveItems(Player player, Material mat, int amount) {
      if (amount > 0) {
         int remaining = amount;
         int stackMax = Math.max(1, mat.getMaxStackSize());

         while (remaining > 0) {
            int chunk = Math.min(remaining, stackMax);
            Map<Integer, ItemStack> left = player.getInventory().addItem(new ItemStack[]{new ItemStack(mat, chunk)});

            for (ItemStack drop : left.values()) {
               player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }

            remaining -= chunk;
         }
      }
   }

   public String formatContractLine(long polityId) {
      EconomyService.SupplyContract c = this.activeContract(polityId);
      return c == null ? "No open contract" : c.remaining() + " " + c.resource() + " -> " + c.payoutEmeralds() + "em";
   }

   public static String resourceOf(Material mat) {
      if (mat == null || mat.isAir()) {
         return null;
      }

      switch (mat) {
         case BREAD, WHEAT, POTATO, BAKED_POTATO, CARROT, BEETROOT, BEETROOT_SOUP, APPLE, SWEET_BERRIES, GLOW_BERRIES,
              MELON_SLICE, PUMPKIN_PIE, MUSHROOM_STEW, RABBIT_STEW, COOKED_BEEF, COOKED_PORKCHOP, COOKED_CHICKEN,
              COOKED_MUTTON, COOKED_COD, COOKED_SALMON, COOKED_RABBIT, EGG, COOKIE, DRIED_KELP -> {
            return "food";
         }
         case IRON_INGOT, RAW_IRON -> {
            return "iron";
         }
         case COBBLESTONE, STONE, COBBLED_DEEPSLATE, DEEPSLATE, STONE_BRICKS -> {
            return "stone";
         }
         default -> {
            String n = mat.name();
            return !n.endsWith("_LOG") && !n.endsWith("_WOOD") && !n.endsWith("_PLANKS") ? null : "wood";
         }
      }
   }

   public enum MarketResult {
      NOT_APPLICABLE,
      CONSUMED,
      REJECTED;
   }

   public record SupplyContract(String resource, int target, int remaining, int payoutEmeralds, long expiresAt) {
   }
}
