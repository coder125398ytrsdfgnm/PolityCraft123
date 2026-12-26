package dev.politycraft.listener;

import dev.politycraft.data.PolityStore;
import dev.politycraft.model.Polity;
import dev.politycraft.service.ChunkTicketManager;
import dev.politycraft.service.LeadershipLedger;
import dev.politycraft.service.PoliticsService;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.SettlementLedger;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.Title.Times;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

public final class TerritoryListener implements Listener {
   private final PolityRegistry registry;
   private final ChunkTicketManager tickets;
   private final int bufferBlocks;
   private final Map<UUID, Long> lastWarningAt = new HashMap<>();
   private final Map<UUID, Set<Long>> discoveredByPlayer = new ConcurrentHashMap<>();
   private PolityStore store;
   private SettlementLedger settlements;
   private LeadershipLedger leadership;
   private PoliticsService politics;

   public TerritoryListener(PolityRegistry registry, ChunkTicketManager tickets, int bufferBlocks) {
      this.registry = registry;
      this.tickets = tickets;
      this.bufferBlocks = bufferBlocks;
   }

   public void wireDiscovery(PolityStore store, SettlementLedger settlements, LeadershipLedger leadership, PoliticsService politics) {
      this.store = store;
      this.settlements = settlements;
      this.leadership = leadership;
      this.politics = politics;
      if (store != null) {
         try {
            for (String entry : store.loadDiscoveries()) {
               int sep = entry.indexOf(58);
               if (sep > 0 && sep < entry.length() - 1) {
                  try {
                     UUID pid = UUID.fromString(entry.substring(0, sep));
                     long polityId = Long.parseLong(entry.substring(sep + 1));
                     this.discoveredByPlayer.computeIfAbsent(pid, k -> ConcurrentHashMap.newKeySet()).add(polityId);
                  } catch (IllegalArgumentException entryError) {
                     Bukkit.getLogger().warning("PolityCraft: skipping malformed discovery row: " + entry);
                  }
               }
            }
         } catch (SQLException loadError) {
            Bukkit.getLogger().warning("PolityCraft: could not load territory discoveries: " + loadError.getMessage());
         }
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onMove(PlayerMoveEvent event) {
      Location from = event.getFrom();
      Location to = event.getTo();
      if (to != null && this.chunkChanged(from, to)) {
         this.onEnter(event.getPlayer(), from, to);
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onTeleport(PlayerTeleportEvent event) {
      Location from = event.getFrom();
      Location to = event.getTo();
      if (to != null && (from == null || this.chunkChanged(from, to))) {
         this.onEnter(event.getPlayer(), from, to);
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      this.onEnter(event.getPlayer(), null, event.getPlayer().getLocation());
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent event) {
      Location to = event.getRespawnLocation();
      if (to != null) {
         this.onEnter(event.getPlayer(), null, to);
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      this.lastWarningAt.remove(event.getPlayer().getUniqueId());
      if (this.discoveredByPlayer.size() > 1024) {
         this.discoveredByPlayer.entrySet().removeIf(entry -> Bukkit.getPlayer(entry.getKey()) == null);
      }
   }

   private boolean chunkChanged(Location from, Location to) {
      return from.getWorld() != null
         && from.getWorld().equals(to.getWorld())
         && (from.getBlockX() >> 4 != to.getBlockX() >> 4 || from.getBlockZ() >> 4 != to.getBlockZ() >> 4);
   }

   private void onEnter(Player player, Location from, Location to) {
      Polity inside = this.registry.at(to).orElse(null);
      if (inside != null) {
         this.tickets.recordVisit(inside.id());
         Polity previous = from == null ? null : this.registry.at(from).orElse(null);
         if (previous == null || previous.id() != inside.id()) {
            Set<Long> seen = this.discoveredByPlayer.computeIfAbsent(player.getUniqueId(), k -> ConcurrentHashMap.newKeySet());
            boolean isRuined = this.politics != null && this.politics.isRuined(inside.id());
            if (seen.add(inside.id())) {
               if (this.store != null) {
                  try {
                     this.store.markDiscovered(player.getUniqueId(), inside.id(), System.currentTimeMillis());
                  } catch (SQLException persistError) {
                     Bukkit.getLogger().warning("PolityCraft: could not persist territory discovery: " + persistError.getMessage());
                  }
               }

               String gov = this.settlements != null ? this.settlements.get(inside).government().displayName() : "";
               String leader = this.leadership != null ? this.leadership.get(inside).leaderName() : "";
               String heading = isRuined ? "Ruins Discovered · " + inside.name() : "Discovered · " + inside.name();
               String subtitle = isRuined ? "Fallen into anarchy" : inside.tier().displayName() + (gov.isEmpty() ? "" : " · " + gov);
               NamedTextColor color = isRuined ? NamedTextColor.RED : NamedTextColor.GOLD;
               player.showTitle(
                  Title.title(
                     Component.text(heading, color),
                     Component.text(subtitle, NamedTextColor.GRAY),
                     Times.times(Duration.ofMillis(200L), Duration.ofSeconds(3L), Duration.ofMillis(600L))
                  )
               );
               player.playSound(player.getLocation(), isRuined ? Sound.AMBIENT_CAVE : Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7F, isRuined ? 0.6F : 1.15F);
               String detail = isRuined
                  ? "[PolityCraft] You discovered the ruins of " + inside.name() + "."
                  : "[PolityCraft] You discovered "
                     + inside.name()
                     + " ("
                     + inside.tier().displayName()
                     + (gov.isEmpty() ? "" : ", " + gov)
                     + (leader.isEmpty() ? "" : ", led by " + leader)
                     + ").";
               player.sendMessage(Component.text(detail, color));
            } else {
               String tag = isRuined ? " [Ruins]" : " [" + inside.tier().displayName() + "]";
               player.sendActionBar(Component.text(inside.name() + tag, isRuined ? NamedTextColor.RED : NamedTextColor.YELLOW));
            }
         }
      } else {
         Polity near = this.registry.near(to, this.bufferBlocks).orElse(null);
         if (near != null) {
            long now = System.currentTimeMillis();
            if (now - this.lastWarningAt.getOrDefault(player.getUniqueId(), 0L) >= 15000L) {
               this.lastWarningAt.put(player.getUniqueId(), now);
               boolean ruined = this.politics != null && this.politics.isRuined(near.id());
               player.sendActionBar(
                  Component.text((ruined ? "Ruins Ahead: " : "Border: ") + near.name(), ruined ? NamedTextColor.DARK_RED : NamedTextColor.GRAY)
               );
            }
         }
      }
   }
}
