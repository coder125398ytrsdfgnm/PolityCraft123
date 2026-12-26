package dev.politycraft.service;

import dev.politycraft.model.Polity;
import dev.politycraft.model.RoleType;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.entity.ItemDisplay.ItemDisplayTransform;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

public final class AvatarService {
   private static final Transformation SLEEVE_REST = new Transformation(
      new Vector3f(0.0F, 0.0F, 0.0F),
      new AxisAngle4f((float)Math.toRadians(-18.0), 1.0F, 0.0F, 0.0F),
      new Vector3f(0.46F, 0.46F, 0.46F),
      new AxisAngle4f((float)Math.toRadians(-12.0), 0.0F, 0.0F, 1.0F)
   );
   private static final Transformation SLEEVE_SWING = new Transformation(
      new Vector3f(0.0F, 0.04F, 0.08F),
      new AxisAngle4f((float)Math.toRadians(-52.0), 1.0F, 0.0F, 0.0F),
      new Vector3f(0.48F, 0.48F, 0.48F),
      new AxisAngle4f((float)Math.toRadians(-20.0), 0.0F, 0.0F, 1.0F)
   );
   private final JavaPlugin plugin;
   private final Map<UUID, ItemDisplay> sleeveProps = new HashMap<>();
   private final Map<UUID, Villager> villagerRefs = new HashMap<>();
   private final Map<UUID, Material> propMaterial = new HashMap<>();
   private final Map<UUID, Long> swingUntil = new HashMap<>();
   private final Map<UUID, AvatarService.SyncPose> lastPose = new HashMap<>();
   private final Map<UUID, String> villagerNames = new HashMap<>();
   private RoleService roles;
   private long sweepTick;

   public AvatarService(JavaPlugin plugin) {
      this.plugin = plugin;
   }

   public void setRoles(RoleService roles) {
      this.roles = roles;
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("visuals.single-chest-prop", true);
   }

   public void sync(
      Villager villager,
      RoleType role,
      Polity polity,
      String carrying,
      boolean isLeader,
      String leaderName,
      boolean night,
      int smithyTier,
      boolean protesting,
      boolean jailed
   ) {
      World world = villager.getWorld();
      Location loc = villager.getLocation();
      this.villagerRefs.put(villager.getUniqueId(), villager);
      if (world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
         if (villager.isInvisible()) {
            villager.setInvisible(false);
         }

         if ((this.sweepTick++ & 7L) == 0L) {
            clearEntityHandSlots(villager);
         }

         String citizenName = this.roles != null
            ? this.roles.getOrCreateCitizenName(villager)
            : this.villagerNames.computeIfAbsent(villager.getUniqueId(), NameCatalog::pickVillagerName);
         boolean isChild = !villager.isAdult();
         boolean fugitive = this.roles != null && this.roles.isFugitive(villager);
         String displayName;
         if (isChild) {
            displayName = "Child " + citizenName;
         } else if (jailed) {
            displayName = "Prisoner " + citizenName;
         } else if (isLeader && leaderName != null && !leaderName.isBlank()) {
            displayName = leaderName;
         } else if (fugitive) {
            displayName = "Outlaw " + citizenName;
         } else {
            displayName = (role != null ? roleLabel(role) : "Settler") + " " + citizenName;
         }

         Component nameComponent = Component.text(displayName, !isChild && !jailed && fugitive ? NamedTextColor.RED : NamedTextColor.WHITE);
         Component currentName = villager.customName();
         if (currentName == null || !currentName.equals(nameComponent)) {
            villager.customName(nameComponent);
            villager.setCustomNameVisible(!isChild && (isLeader || role == RoleType.MILITIA || role == RoleType.HORSE_GUARD || protesting || jailed || fugitive));
         }

         if (this.enabled() && !isChild && !villager.isSleeping() && !jailed && role != null) {
            Material prop = chooseSingleProp(role, carrying, isLeader, night, smithyTier, protesting);
            if (prop != null && !prop.isAir()) {
               boolean spawnedNow = false;
               ItemDisplay display = this.sleeveProps.get(villager.getUniqueId());
               if (display == null || !display.isValid() || !display.getWorld().equals(world)) {
                  if (display != null && display.isValid()) {
                     display.remove();
                  }

                  Location anchor = chestSleeveAnchor(loc);
                  display = (ItemDisplay)world.spawn(anchor, ItemDisplay.class, d -> {
                     d.setPersistent(false);
                     d.setInvulnerable(true);
                     d.setBillboard(Billboard.FIXED);
                     d.setItemDisplayTransform(ItemDisplayTransform.THIRDPERSON_RIGHTHAND);
                     d.setTeleportDuration(2);
                     d.setTransformation(SLEEVE_REST);
                     d.setViewRange(0.75F);
                  });
                  this.sleeveProps.put(villager.getUniqueId(), display);
                  this.propMaterial.remove(villager.getUniqueId());
                  this.lastPose.remove(villager.getUniqueId());
                  spawnedNow = true;
               }

               if (this.propMaterial.get(villager.getUniqueId()) != prop) {
                  display.setItemStack(new ItemStack(prop));
                  this.propMaterial.put(villager.getUniqueId(), prop);
               }

               boolean swinging = System.currentTimeMillis() < this.swingUntil.getOrDefault(villager.getUniqueId(), 0L);
               AvatarService.SyncPose prev = this.lastPose.get(villager.getUniqueId());
               if (prev == null || prev.swinging() != swinging) {
                  display.setTransformation(swinging ? SLEEVE_SWING : SLEEVE_REST);
               }

               if (!spawnedNow && prev != null && !movedEnough(prev, loc)) {
                  if (prev.swinging() != swinging) {
                     this.lastPose.put(villager.getUniqueId(), new AvatarService.SyncPose(prev.x(), prev.y(), prev.z(), prev.yaw(), swinging));
                  }
               } else {
                  if (!spawnedNow) {
                     display.teleport(chestSleeveAnchor(loc));
                  }

                  this.lastPose.put(villager.getUniqueId(), new AvatarService.SyncPose(loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), swinging));
               }
            } else {
               this.removeAvatar(villager.getUniqueId());
            }
         } else {
            this.removeAvatar(villager.getUniqueId());
         }
      }
   }

   public void swing(Villager villager) {
      villager.swingMainHand();
      this.swingUntil.put(villager.getUniqueId(), System.currentTimeMillis() + 220L);
   }

   public void syncPositionsOnly() {
      if (this.enabled() && !this.sleeveProps.isEmpty()) {
         long now = System.currentTimeMillis();
         Iterator<Entry<UUID, ItemDisplay>> it = this.sleeveProps.entrySet().iterator();

         while (it.hasNext()) {
            Entry<UUID, ItemDisplay> e = it.next();
            UUID id = e.getKey();
            ItemDisplay display = e.getValue();
            if (display != null && display.isValid()) {
               Villager villager = this.villagerRefs.get(id);
               if (villager == null || villager.isDead() || !villager.isValid()) {
                  villager = this.plugin.getServer().getEntity(id) instanceof Villager refreshed ? refreshed : null;
                  if (villager != null) {
                     this.villagerRefs.put(id, villager);
                  }
               }

               if (villager == null) {
                  display.remove();
                  this.propMaterial.remove(id);
                  this.swingUntil.remove(id);
                  this.lastPose.remove(id);
                  this.villagerRefs.remove(id);
                  it.remove();
               } else if (villager.isSleeping()) {
                  display.remove();
                  this.propMaterial.remove(id);
                  this.swingUntil.remove(id);
                  this.lastPose.remove(id);
                  it.remove();
               } else {
                  Location vLoc = villager.getLocation();
                  if (villager.getWorld().equals(display.getWorld())) {
                     boolean swinging = now < this.swingUntil.getOrDefault(id, 0L);
                     AvatarService.SyncPose prev = this.lastPose.get(id);
                     boolean swingChanged = prev == null || prev.swinging() != swinging;
                     if (swingChanged) {
                        display.setTransformation(swinging ? SLEEVE_SWING : SLEEVE_REST);
                     }

                     if (prev == null || movedEnough(prev, vLoc)) {
                        display.teleport(chestSleeveAnchor(vLoc));
                        this.lastPose.put(id, new AvatarService.SyncPose(vLoc.getX(), vLoc.getY(), vLoc.getZ(), vLoc.getYaw(), swinging));
                     } else if (swingChanged) {
                        this.lastPose.put(id, new AvatarService.SyncPose(prev.x(), prev.y(), prev.z(), prev.yaw(), swinging));
                     }
                  }
               }
            } else {
               this.propMaterial.remove(id);
               this.swingUntil.remove(id);
               this.lastPose.remove(id);
               this.villagerRefs.remove(id);
               it.remove();
            }
         }
      }
   }

   private static boolean movedEnough(AvatarService.SyncPose prev, Location loc) {
      double dx = prev.x() - loc.getX();
      double dy = prev.y() - loc.getY();
      double dz = prev.z() - loc.getZ();
      if (dx * dx + dy * dy + dz * dz > 0.012) {
         return true;
      }

      float dyaw = Math.abs(prev.yaw() - loc.getYaw()) % 360.0F;
      if (dyaw > 180.0F) {
         dyaw = 360.0F - dyaw;
      }

      return dyaw > 6.0F;
   }

   public void removeAvatar(UUID villagerId) {
      ItemDisplay display = this.sleeveProps.remove(villagerId);
      this.villagerRefs.remove(villagerId);
      this.propMaterial.remove(villagerId);
      this.swingUntil.remove(villagerId);
      this.lastPose.remove(villagerId);
      if (display != null && display.isValid()) {
         display.remove();
      }

      if (this.plugin.getServer().getEntity(villagerId) instanceof Villager v) {
         if (v.isInvisible()) {
            v.setInvisible(false);
         }

         if (v.isSilent()) {
            v.setSilent(false);
         }
      }
   }

   public void pruneOrphans() {
      Iterator<Entry<UUID, ItemDisplay>> it = this.sleeveProps.entrySet().iterator();

      while (it.hasNext()) {
         Entry<UUID, ItemDisplay> e = it.next();
         Entity owner = this.plugin.getServer().getEntity(e.getKey());
         if (owner == null || owner.isDead() || !owner.isValid()) {
            if (e.getValue() != null && e.getValue().isValid()) {
               e.getValue().remove();
            }

            this.propMaterial.remove(e.getKey());
            this.swingUntil.remove(e.getKey());
            this.lastPose.remove(e.getKey());
            this.villagerNames.remove(e.getKey());
            it.remove();
         }
      }
   }

   public void cleanupAll() {
      for (Entry<UUID, ItemDisplay> e : this.sleeveProps.entrySet()) {
         if (e.getValue() != null && e.getValue().isValid()) {
            e.getValue().remove();
         }

         if (this.plugin.getServer().getEntity(e.getKey()) instanceof Villager v) {
            v.setInvisible(false);
            v.setSilent(false);
         }
      }

      this.sleeveProps.clear();
      this.propMaterial.clear();
      this.swingUntil.clear();
      this.lastPose.clear();
      this.villagerNames.clear();
   }

   private static Material chooseSingleProp(RoleType role, String carrying, boolean isLeader, boolean night, int smithyTier, boolean protesting) {
      if (protesting) {
         return Material.OAK_SIGN;
      }

      if (carrying != null) {
         return StorageService.representativeMaterial(carrying);
      }

      return switch (role) {
         case MILITIA -> night ? Material.LANTERN : (smithyTier >= 3 ? Material.DIAMOND_SWORD : Material.IRON_SWORD);
         case HORSE_GUARD -> smithyTier >= 2 ? Material.DIAMOND_SWORD : Material.IRON_SWORD;
         case BUILDER -> Material.IRON_PICKAXE;
         case LUMBERJACK -> Material.IRON_AXE;
         case MINER -> Material.STONE_PICKAXE;
         case FARMER -> Material.IRON_HOE;
         case SMITH -> Material.IRON_INGOT;
         case HAULER -> Material.BARREL;
         case COURIER -> Material.EMERALD;
         case MAGISTRATE -> isLeader ? Material.WRITTEN_BOOK : Material.BOOK;
         default -> Material.AIR;
      };
   }

   private static Location chestSleeveAnchor(Location villagerLoc) {
      double yawRad = Math.toRadians(villagerLoc.getYaw());
      double fx = -Math.sin(yawRad);
      double fz = Math.cos(yawRad);
      double rx = -Math.cos(yawRad);
      double rz = -Math.sin(yawRad);
      Location anchor = villagerLoc.clone().add(fx * 0.34 + rx * 0.14, 0.96, fz * 0.34 + rz * 0.14);
      anchor.setYaw(villagerLoc.getYaw());
      anchor.setPitch(0.0F);
      return anchor;
   }

   private static void clearEntityHandSlots(Villager villager) {
      EntityEquipment eq = villager.getEquipment();
      if (eq != null) {
         if (!eq.getItemInMainHand().getType().isAir()) {
            eq.setItemInMainHand(null);
         }

         if (!eq.getItemInOffHand().getType().isAir()) {
            eq.setItemInOffHand(null);
         }

         if (eq.getHelmet() != null && !eq.getHelmet().getType().isAir()) {
            eq.setHelmet(null);
         }

         if (eq.getChestplate() != null && !eq.getChestplate().getType().isAir()) {
            eq.setChestplate(null);
         }

         if (eq.getLeggings() != null && !eq.getLeggings().getType().isAir()) {
            eq.setLeggings(null);
         }

         if (eq.getBoots() != null && !eq.getBoots().getType().isAir()) {
            eq.setBoots(null);
         }
      }
   }

   private static String roleLabel(RoleType role) {
      return switch (role) {
         case MILITIA -> "Guard";
         case HORSE_GUARD -> "Horse Guard";
         case BUILDER -> "Builder";
         case LUMBERJACK -> "Woodcutter";
         case MINER -> "Miner";
         case FARMER -> "Farmer";
         case SMITH -> "Smith";
         case HAULER -> "Hauler";
         case COURIER -> "Courier";
         case MAGISTRATE -> "Clerk";
         default -> "Settler";
      };
   }

   private record SyncPose(double x, double y, double z, float yaw, boolean swinging) {
   }
}
