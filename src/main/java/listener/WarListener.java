package dev.politycraft.listener;

import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import dev.politycraft.model.WarState;
import dev.politycraft.service.PolityRegistry;
import dev.politycraft.service.RelationsLedger;
import dev.politycraft.service.RoleService;
import dev.politycraft.service.WarfareService;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;

public final class WarListener implements Listener {
   private final PolityRegistry registry;
   private final RelationsLedger relations;
   private final RoleService roles;
   private final WarfareService warfare;

   public WarListener(PolityRegistry registry, RelationsLedger relations, RoleService roles, WarfareService warfare) {
      this.registry = registry;
      this.relations = relations;
      this.roles = roles;
      this.warfare = warfare;
   }

   @EventHandler(ignoreCancelled = true)
   public void onBellDestroyedDuringWar(BlockBreakEvent event) {
      if (event.getBlock().getType() == Material.BELL) {
         Polity defender = this.registry.at(event.getBlock().getLocation()).orElse(null);
         if (defender != null) {
            Polity attacker = null;
            for (WarState war : this.warfare.activeWars()) {
               if (war.firstPolityId() != defender.id() && war.secondPolityId() != defender.id()) {
                  continue;
               }
               long enemyId = war.firstPolityId() == defender.id() ? war.secondPolityId() : war.firstPolityId();
               Polity enemy = this.registry.byId(enemyId).orElse(null);
               if (enemy != null
                  && this.relations.isAtWar(enemy.id(), defender.id())
                  && this.warfare.hasCombatantNear(event.getBlock().getWorld(), event.getBlock().getLocation(), enemy.id(), 16.0)) {
                  attacker = enemy;
                  break;
               }
            }
            if (attacker != null) {
               this.warfare.recordBellCapture(attacker, defender);
               event.getBlock().getWorld().playSound(event.getBlock().getLocation(), Sound.BLOCK_BELL_USE, 2.0F, 0.55F);
               Player player = event.getPlayer();
               player.sendMessage(defender.name() + " bell struck. War score credited to " + attacker.name() + ".");
            }
         }
      }
   }

   @EventHandler
   public void onGuardOrMilitiaKilled(EntityDeathEvent event) {
      LivingEntity entity = event.getEntity();
      Long victimPolityId = this.roles.polityOf(entity).isPresent() ? this.roles.polityOf(entity).getAsLong() : null;
      if (victimPolityId != null) {
         boolean combatant = entity instanceof IronGolem && this.roles.hasRole(entity, RoleType.GUARD, victimPolityId)
            || this.roles.hasRole(entity, RoleType.MILITIA, victimPolityId)
            || this.roles.hasRole(entity, RoleType.HORSE_GUARD, victimPolityId);
         if (combatant) {
            Entity damager = null;
            if (entity.getLastDamageCause() instanceof EntityDamageByEntityEvent hit) {
               damager = hit.getDamager();
               if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
                  damager = shooter;
               }
            }

            if (damager == null) {
               damager = entity.getKiller();
            }

            if (damager != null && this.roles.polityOf(damager).isPresent()) {
               long killerPolityId = this.roles.polityOf(damager).getAsLong();
               if (this.relations.isAtWar(victimPolityId, killerPolityId)) {
                  this.warfare.recordCasualty(victimPolityId, killerPolityId);
               }
            }
         }
      }
   }
}
