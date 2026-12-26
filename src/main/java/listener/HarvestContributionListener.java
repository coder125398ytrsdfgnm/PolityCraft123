package dev.politycraft.listener;

import dev.politycraft.model.Polity;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.StorageService;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;

public final class HarvestContributionListener implements Listener {
   private static final Set<Material> CROPS = Set.of(Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS);
   private final PolityRegistry registry;
   private final StorageService storage;
   private final Set<String> playerPlaced = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>(256, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Entry<String, Boolean> eldest) {
         return this.size() > 4096;
      }
   });

   public HarvestContributionListener(PolityRegistry registry, StorageService storage) {
      this.registry = registry;
      this.storage = storage;
   }

   @EventHandler(ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent event) {
      Block b = event.getBlock();
      Material type = b.getType();
      if (CROPS.contains(type) || StorageService.resourceFor(type) != null) {
         this.playerPlaced.add(b.getWorld().getUID() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ());
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onBlockDrop(BlockDropItemEvent event) {
      Block block = event.getBlockState().getBlock();
      Material harvested = block.getType();
      if (!isHarvestBlock(harvested)) {
         return;
      }

      if (CROPS.contains(harvested) && event.getBlockState().getBlockData() instanceof Ageable crop && crop.getAge() < crop.getMaximumAge()) {
         return;
      }

      String key = block.getWorld().getUID() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
      if (this.playerPlaced.remove(key)) {
         return;
      }

      Polity polity = this.registry.at(block.getLocation()).orElse(null);
      if (polity != null) {
         String resource = StorageService.resourceFor(harvested);
         if (resource != null) {
            Item contribution = event.getItems()
               .stream()
               .filter(item -> resource.equals(StorageService.resourceFor(item.getItemStack().getType())))
               .findFirst()
               .orElse(null);
            if (contribution != null && this.storage.deposit(polity, resource, 1)) {
               this.storage.logHarvest(polity, resource, block.getX(), block.getY(), block.getZ());
               ItemStack stack = contribution.getItemStack();
               if (stack.getAmount() <= 1) {
                  event.getItems().remove(contribution);
                  contribution.remove();
               } else {
                  stack.setAmount(stack.getAmount() - 1);
                  contribution.setItemStack(stack);
               }

               event.getPlayer().sendActionBar(Component.text("+1 " + resource + " -> " + polity.name(), NamedTextColor.GRAY));
            }
         }
      }
   }

   private static boolean isHarvestBlock(Material type) {
      return CROPS.contains(type)
         || Tag.LOGS.isTagged(type)
         || type == Material.STONE
         || type == Material.DEEPSLATE
         || type == Material.IRON_ORE
         || type == Material.DEEPSLATE_IRON_ORE;
   }
}
