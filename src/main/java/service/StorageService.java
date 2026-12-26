package dev.politycraft.service;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.ContainerRole;
import dev.politycraft.model.Polity;
import dev.politycraft.model.PolityContainer;
import dev.politycraft.model.SettlementState;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class StorageService {
   private final JavaPlugin plugin;
   private final PolityStore store;
   private final SettlementLedger settlements;
   private final Map<String, PolityContainer> containers = new ConcurrentHashMap<>();

   public StorageService(JavaPlugin plugin, PolityStore store, SettlementLedger settlements) throws SQLException {
      this.plugin = plugin;
      this.store = store;
      this.settlements = settlements;

      for (PolityContainer container : store.loadContainers()) {
         this.containers.put(container.key(), container);
      }
   }

   public void register(PolityContainer container) throws SQLException {
      this.store.saveContainer(container);
      this.containers.put(container.key(), container);
   }

   public void unregister(Location location) throws SQLException {
      if (location != null && location.getWorld() != null) {
         String key = key(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
         if (this.containers.remove(key) != null) {
            this.store.deleteContainer(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
         }
      }
   }

   public Optional<PolityContainer> at(Location location) {
      return location != null && location.getWorld() != null
         ? Optional.ofNullable(this.containers.get(key(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ())))
         : Optional.empty();
   }

   public Optional<Location> findNearestContainer(World world, long polityId, Location near, ContainerRole role) {
      Location best = null;
      double bestDist = Double.MAX_VALUE;

      for (PolityContainer c : this.containers.values()) {
         if (c.polityId() == polityId
            && c.worldId().equals(world.getUID())
            && (role == null || c.role() == role)
            && world.isChunkLoaded(c.x() >> 4, c.z() >> 4)) {
            Location loc = new Location(world, c.x() + 0.5, c.y(), c.z() + 0.5);
            double d = loc.distanceSquared(near);
            if (d < bestDist) {
               bestDist = d;
               best = loc;
            }
         }
      }

      return Optional.ofNullable(best);
   }

   public void transferChunkOwnership(UUID worldId, int chunkX, int chunkZ, long fromId, long toId) {
      int minX = chunkX << 4;
      int minZ = chunkZ << 4;

      for (Entry<String, PolityContainer> entry : new HashMap<>(this.containers).entrySet()) {
         PolityContainer c = entry.getValue();
         if (c.worldId().equals(worldId) && c.polityId() == fromId && c.x() >= minX && c.x() <= minX + 15 && c.z() >= minZ && c.z() <= minZ + 15) {
            PolityContainer moved = new PolityContainer(c.worldId(), c.x(), c.y(), c.z(), toId, c.role());
            this.containers.put(entry.getKey(), moved);
            try {
               this.store.saveContainer(moved);
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("Could not persist container ownership transfer: " + exception.getMessage());
            }
         }
      }
   }

   public List<PolityContainer> containersOf(long polityId) {
      List<PolityContainer> list = new ArrayList<>();

      for (PolityContainer c : this.containers.values()) {
         if (c.polityId() == polityId) {
            list.add(c);
         }
      }

      return list;
   }

   public int countContainers(long polityId) {
      int count = 0;

      for (PolityContainer c : this.containers.values()) {
         if (c.polityId() == polityId) {
            count++;
         }
      }

      return count;
   }

   public int storageCapacity(long polityId) {
      return Math.max(128, this.countContainers(polityId) * 256);
   }

   public boolean depositFromWorker(Polity polity, String resource, int amount, Location targetContainer) {
      if (amount <= 0) {
         return false;
      }

      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world == null) {
         return false;
      }

      Material mat = representativeMaterial(resource);
      int inserted = 0;
      if (targetContainer != null && world.isChunkLoaded(targetContainer.getBlockX() >> 4, targetContainer.getBlockZ() >> 4)) {
         Block b = targetContainer.getBlock();
         if (b.getState(false) instanceof Container c) {
            int remaining = amount;
            while (remaining > 0) {
               int chunk = Math.min(remaining, mat.getMaxStackSize());
               Map<Integer, ItemStack> left = c.getInventory().addItem(new ItemStack[]{new ItemStack(mat, chunk)});
               int leftoverSum = left.values().stream().mapToInt(ItemStack::getAmount).sum();
               int moved = chunk - leftoverSum;
               inserted += moved;
               remaining -= moved;
               if (moved <= 0) {
                  break;
               }
            }
         }
      }

      if (inserted == 0) {
         inserted = this.depositPhysical(polity, resource, amount);
      }

      int credit = this.containersOf(polity.id()).isEmpty() ? amount : inserted;
      if (credit <= 0) {
         return false;
      }

      try {
         return this.settlements.deposit(polity, resource, credit);
      } catch (SQLException exception) {
         this.plugin.getLogger().warning("Worker deposit ledger save failed: " + exception.getMessage());
         return false;
      }
   }

   public void logHarvest(Polity polity, String resource, int x, int y, int z) {
      this.store.logEvent(polity.id(), "HARVEST", resource + "@" + x + "," + y + "," + z);
   }

   public boolean deposit(Polity polity, String resource, int amount) {
      if (amount <= 0) {
         return false;
      }

      try {
         if (!this.settlements.deposit(polity, resource, amount)) {
            return false;
         }

         this.depositPhysical(polity, resource, amount);
         return true;
      } catch (SQLException exception) {
         this.plugin.getLogger().severe("Storage deposit failed for " + polity.name() + ": " + exception.getMessage());
         return false;
      }
   }

   public boolean withdraw(Polity polity, String resource, int amount) {
      if (amount <= 0) {
         return false;
      }

      try {
         if (!this.settlements.withdraw(polity, resource, amount)) {
            return false;
         }

         this.withdrawPhysical(polity, resource, amount);
         return true;
      } catch (SQLException exception) {
         this.plugin.getLogger().severe("Storage withdraw failed for " + polity.name() + ": " + exception.getMessage());
         return false;
      }
   }

   public void deductLooted(Polity polity, ItemStack stack) {
      if (stack != null && !stack.getType().isAir()) {
         String resource = resourceFor(stack.getType());
         if (resource != null) {
            try {
               this.settlements.withdrawUpTo(polity, resource, stack.getAmount());
            } catch (SQLException exception) {
               this.plugin.getLogger().warning("Could not deduct looted " + resource + ": " + exception.getMessage());
            }
         }
      }
   }

   public void syncPolity(Polity polity) {
      List<PolityContainer> list = this.containersOf(polity.id());
      if (!list.isEmpty()) {
         World world = this.plugin.getServer().getWorld(polity.worldId());
         if (world != null) {
            SettlementState state = this.settlements.get(polity);

            for (String resource : List.of("food", "wood", "stone", "iron")) {
               int physical = this.countPhysical(world, list, resource);
               int ledgerVal = state.resource(resource);
               if (physical > ledgerVal + 64) {
                  this.withdrawPhysical(polity, resource, Math.min(physical - ledgerVal, 32));
               }
            }
         }
      }
   }

   private int countPhysical(World world, List<PolityContainer> list, String resource) {
      int total = 0;

      for (PolityContainer entry : list) {
         if (entry.role().accepts(resource) && world.isChunkLoaded(entry.x() >> 4, entry.z() >> 4)) {
            Block block = world.getBlockAt(entry.x(), entry.y(), entry.z());
            if (block.getState(false) instanceof Container container) {
               for (ItemStack item : container.getInventory().getContents()) {
                  if (item != null && resource.equals(resourceFor(item.getType()))) {
                     total += item.getAmount();
                  }
               }
            }
         }
      }

      return total;
   }

   private int depositPhysical(Polity polity, String resource, int amount) {
      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world == null) {
         return 0;
      }

      Material mat = representativeMaterial(resource);
      int remaining = amount;

      for (PolityContainer entry : this.containersOf(polity.id())) {
         if (remaining <= 0) {
            break;
         }

         if (entry.role().accepts(resource) && world.isChunkLoaded(entry.x() >> 4, entry.z() >> 4)) {
            Block block = world.getBlockAt(entry.x(), entry.y(), entry.z());
            if (block.getState(false) instanceof Container container) {
               Inventory inv = container.getInventory();
               int chunk = Math.min(remaining, mat.getMaxStackSize());
               Map<Integer, ItemStack> leftover = inv.addItem(new ItemStack[]{new ItemStack(mat, chunk)});
               int inserted = chunk - leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
               remaining -= inserted;
            }
         }
      }

      return amount - remaining;
   }

   private void withdrawPhysical(Polity polity, String resource, int amount) {
      World world = this.plugin.getServer().getWorld(polity.worldId());
      if (world != null) {
         int remaining = amount;

         for (PolityContainer entry : this.containersOf(polity.id())) {
            if (remaining <= 0) {
               break;
            }

            if (entry.role().accepts(resource) && world.isChunkLoaded(entry.x() >> 4, entry.z() >> 4)) {
               Block block = world.getBlockAt(entry.x(), entry.y(), entry.z());
               if (block.getState(false) instanceof Container container) {
                  Inventory inv = container.getInventory();

                  for (int slot = 0; slot < inv.getSize() && remaining > 0; slot++) {
                     ItemStack stack = inv.getItem(slot);
                     if (stack != null && resource.equals(resourceFor(stack.getType()))) {
                        int take = Math.min(remaining, stack.getAmount());
                        if (take >= stack.getAmount()) {
                           inv.setItem(slot, null);
                        } else {
                           stack.setAmount(stack.getAmount() - take);
                           inv.setItem(slot, stack);
                        }

                        remaining -= take;
                     }
                  }
               }
            }
         }
      }
   }

   public static Material representativeMaterial(String resource) {
      return switch (resource) {
         case "food" -> Material.BREAD;
         case "wood" -> Material.OAK_LOG;
         case "stone" -> Material.COBBLESTONE;
         case "iron" -> Material.IRON_INGOT;
         default -> Material.STICK;
      };
   }

   public static String resourceFor(Material material) {
      if (material != null && !material.isAir()) {
         String name = material.name();
         if (name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_PLANKS")) {
            return "wood";
         } else if (name.contains("IRON_ORE") || material == Material.RAW_IRON || material == Material.IRON_INGOT) {
            return "iron";
         } else if (material == Material.COBBLESTONE
            || material == Material.COBBLED_DEEPSLATE
            || material == Material.STONE
            || material == Material.DEEPSLATE
            || material == Material.STONE_BRICKS) {
            return "stone";
         } else {
            return material != Material.WHEAT
                  && material != Material.BREAD
                  && material != Material.CARROT
                  && material != Material.POTATO
                  && material != Material.BEETROOT
               ? null
               : "food";
         }
      } else {
         return null;
      }
   }

   public static int clampDelta(int current, int delta, int cap) {
      long next = (long)current + delta;
      if (next < 0L) {
         return 0;
      } else {
         return next > cap ? cap : (int)next;
      }
   }

   private static String key(UUID worldId, int x, int y, int z) {
      return worldId + ":" + x + ":" + y + ":" + z;
   }
}
