package dev.politycraft.service;

import dev.politycraft.model.CitizenTrait;
import dev.politycraft.model.RoleType;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Biome;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Villager.Profession;
import org.bukkit.entity.Villager.Type;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class RoleService {
   private final NamespacedKey roleKey;
   private final NamespacedKey polityKey;
   private final NamespacedKey bodyguardKey;
   private final NamespacedKey speedBoostedKey;
   private final NamespacedKey fugitiveKey;
   private final NamespacedKey grudgeKey;
   private final NamespacedKey citizenNameKey;
   private final NamespacedKey citizenTraitKey;
   private final NamespacedKey horseMountKey;
   private final NamespacedKey spouseKey;
   private final NamespacedKey familySurnameKey;
   private final Map<UUID, Optional<RoleType>> roleCache = new ConcurrentHashMap<>();
   private final Map<UUID, Optional<Long>> polityCache = new ConcurrentHashMap<>();
   private final Map<UUID, String> citizenNameCache = new ConcurrentHashMap<>();

   public RoleService(JavaPlugin plugin) {
      this.roleKey = new NamespacedKey(plugin, "village_role");
      this.polityKey = new NamespacedKey(plugin, "village_polity");
      this.bodyguardKey = new NamespacedKey(plugin, "leader_bodyguard");
      this.speedBoostedKey = new NamespacedKey(plugin, "militia_boosted");
      this.fugitiveKey = new NamespacedKey(plugin, "npc_fugitive");
      this.grudgeKey = new NamespacedKey(plugin, "npc_grudge");
      this.citizenNameKey = new NamespacedKey(plugin, "citizen_name");
      this.citizenTraitKey = new NamespacedKey(plugin, "citizen_trait");
      this.horseMountKey = new NamespacedKey(plugin, "horse_guard_mount");
      this.spouseKey = new NamespacedKey(plugin, "spouse_id");
      this.familySurnameKey = new NamespacedKey(plugin, "family_surname");
   }

   public void assign(Entity entity, RoleType role, long polityId) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      data.set(this.roleKey, PersistentDataType.STRING, role.id());
      data.set(this.polityKey, PersistentDataType.LONG, polityId);
      UUID entityId = entity.getUniqueId();
      this.roleCache.put(entityId, Optional.of(role));
      this.polityCache.put(entityId, Optional.of(polityId));
      String existing = entity.getCustomName();
      boolean keepTitle = role == RoleType.MAGISTRATE && existing != null && !isGenericRoleLabel(existing)
         || role == RoleType.GUARD && "Bodyguard".equals(existing);
      if (!keepTitle) {
         entity.setCustomName(role.label());
      }

      entity.setCustomNameVisible(role == RoleType.MAGISTRATE || role == RoleType.MILITIA || role == RoleType.HORSE_GUARD);
      if (entity instanceof Villager villager) {
         Profession targetProf = preferredProfession(role);
         if (villager.getProfession() != targetProf) {
            villager.setProfession(targetProf);
         }

         if (villager.getVillagerExperience() < 1) {
            villager.setVillagerExperience(1);
         }

         int targetLevel = role != RoleType.HORSE_GUARD && role != RoleType.MAGISTRATE ? (role == RoleType.MILITIA ? 3 : 2) : 4;
         if (villager.getVillagerLevel() < targetLevel) {
            villager.setVillagerLevel(targetLevel);
         }

         applyBiomeOutfit(villager);
      }
   }

   public static void applyBiomeOutfit(Villager villager) {
      Biome biome = villager.getWorld().getBiome(villager.getLocation());
      String name = biome.getKey().getKey();
      Type targetType;
      if (name.contains("desert") || name.contains("badlands")) {
         targetType = Type.DESERT;
      } else if (name.contains("snow") || name.contains("ice") || name.contains("frozen") || name.contains("peaks")) {
         targetType = Type.SNOW;
      } else if (name.contains("taiga") || name.contains("grove") || name.contains("windswept")) {
         targetType = Type.TAIGA;
      } else if (name.contains("savanna")) {
         targetType = Type.SAVANNA;
      } else if (name.contains("swamp") || name.contains("mangrove")) {
         targetType = Type.SWAMP;
      } else if (!name.contains("jungle") && !name.contains("bamboo")) {
         targetType = Type.PLAINS;
      } else {
         targetType = Type.JUNGLE;
      }

      if (villager.getVillagerType() != targetType) {
         villager.setVillagerType(targetType);
      }
   }

   private static boolean isGenericRoleLabel(String name) {
      for (RoleType r : RoleType.values()) {
         if (r.label().equals(name)) {
            return true;
         }
      }

      return false;
   }

   public void assign(Entity entity, String roleId, long polityId) {
      RoleType role = RoleType.fromId(roleId);
      if (role != null) {
         this.assign(entity, role, polityId);
      }
   }

   public void clear(Entity entity) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      data.remove(this.roleKey);
      data.remove(this.polityKey);
      UUID entityId = entity.getUniqueId();
      this.roleCache.put(entityId, Optional.empty());
      this.polityCache.put(entityId, Optional.empty());
      entity.setCustomName(null);
      entity.setCustomNameVisible(false);
   }

   public void clearRoleOnly(Entity entity, long polityId) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      data.remove(this.roleKey);
      data.set(this.polityKey, PersistentDataType.LONG, polityId);
      UUID entityId = entity.getUniqueId();
      this.roleCache.put(entityId, Optional.empty());
      this.polityCache.put(entityId, Optional.of(polityId));
      data.remove(this.bodyguardKey);
      data.remove(this.speedBoostedKey);
      if (entity.getVehicle() != null) {
         entity.leaveVehicle();
      }

      entity.setCustomName(null);
      entity.setCustomNameVisible(false);
   }

   public void forget(UUID entityId) {
      if (entityId != null) {
         this.roleCache.remove(entityId);
         this.polityCache.remove(entityId);
         this.citizenNameCache.remove(entityId);
      }
   }

   public void clearInfected(Entity entity) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      data.remove(this.roleKey);
      data.remove(this.polityKey);
      data.remove(this.bodyguardKey);
      data.remove(this.speedBoostedKey);
      data.remove(this.fugitiveKey);
      data.remove(this.grudgeKey);
      data.remove(this.citizenNameKey);
      data.remove(this.citizenTraitKey);
      data.remove(this.horseMountKey);
      data.remove(this.spouseKey);
      data.remove(this.familySurnameKey);
      UUID entityId = entity.getUniqueId();
      this.roleCache.put(entityId, Optional.empty());
      this.polityCache.put(entityId, Optional.empty());
      this.citizenNameCache.remove(entityId);
      entity.setCustomName(null);
      entity.setCustomNameVisible(false);
   }

   public Optional<RoleType> roleOf(Entity entity) {
      UUID entityId = entity.getUniqueId();
      Optional<RoleType> cached = this.roleCache.get(entityId);
      if (cached != null) {
         return cached;
      }

      Optional<RoleType> loaded = Optional.ofNullable(RoleType.fromId((String)entity.getPersistentDataContainer().get(this.roleKey, PersistentDataType.STRING)));
      this.roleCache.put(entityId, loaded);
      return loaded;
   }

   public OptionalLong polityOf(Entity entity) {
      UUID entityId = entity.getUniqueId();
      Optional<Long> cached = this.polityCache.get(entityId);
      if (cached == null) {
         cached = Optional.ofNullable((Long)entity.getPersistentDataContainer().get(this.polityKey, PersistentDataType.LONG));
         this.polityCache.put(entityId, cached);
      }

      return cached.isPresent() ? OptionalLong.of(cached.get()) : OptionalLong.empty();
   }

   public boolean hasRole(Entity entity, String role, long polityId) {
      return this.roleOf(entity).filter(r -> r.id().equals(role)).isPresent() && this.polityOf(entity).orElse(-1L) == polityId;
   }

   public boolean hasRole(Entity entity, RoleType role, long polityId) {
      return this.hasRole(entity, role.id(), polityId);
   }

   public boolean isLeaderBodyguard(Entity entity) {
      Byte val = (Byte)entity.getPersistentDataContainer().get(this.bodyguardKey, PersistentDataType.BYTE);
      return val != null && val == 1;
   }

   public void setLeaderBodyguard(Entity entity, boolean bodyguard) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      if (bodyguard) {
         data.set(this.bodyguardKey, PersistentDataType.BYTE, (byte)1);
      } else {
         data.remove(this.bodyguardKey);
      }
   }

   public boolean isMilitiaBoosted(Entity entity) {
      Byte val = (Byte)entity.getPersistentDataContainer().get(this.speedBoostedKey, PersistentDataType.BYTE);
      return val != null && val == 1;
   }

   public void setMilitiaBoosted(Entity entity, boolean boosted) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      if (boosted) {
         data.set(this.speedBoostedKey, PersistentDataType.BYTE, (byte)1);
      } else {
         data.remove(this.speedBoostedKey);
      }
   }

   public boolean isFugitive(Entity entity) {
      Byte val = (Byte)entity.getPersistentDataContainer().get(this.fugitiveKey, PersistentDataType.BYTE);
      return val != null && val == 1;
   }

   public void setFugitive(Entity entity, boolean fugitive) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      if (fugitive) {
         data.set(this.fugitiveKey, PersistentDataType.BYTE, (byte)1);
      } else {
         data.remove(this.fugitiveKey);
      }
   }

   public int grudgeLevel(Entity entity) {
      Integer val = (Integer)entity.getPersistentDataContainer().get(this.grudgeKey, PersistentDataType.INTEGER);
      return val == null ? 0 : val;
   }

   public void addGrudge(Entity entity, int delta) {
      this.setGrudge(entity, this.grudgeLevel(entity) + delta);
   }

   public void setGrudge(Entity entity, int value) {
      int next = Math.max(0, Math.min(10, value));
      entity.getPersistentDataContainer().set(this.grudgeKey, PersistentDataType.INTEGER, next);
   }

   public String getOrCreateCitizenName(Entity entity) {
      UUID entityId = entity.getUniqueId();
      String cached = this.citizenNameCache.get(entityId);
      if (cached != null) {
         return cached;
      }

      PersistentDataContainer data = entity.getPersistentDataContainer();
      String existing = (String)data.get(this.citizenNameKey, PersistentDataType.STRING);
      if (existing != null && !existing.isBlank()) {
         this.citizenNameCache.put(entityId, existing);
         return existing;
      }

      String picked = NameCatalog.pickVillagerName(entityId);
      data.set(this.citizenNameKey, PersistentDataType.STRING, picked);
      if (this.getFamilySurname(entity) == null) {
         String last = NameCatalog.extractLastName(picked);
         if (!last.isBlank()) {
            data.set(this.familySurnameKey, PersistentDataType.STRING, last);
         }
      }

      this.citizenNameCache.put(entityId, picked);
      return picked;
   }

   public String getOrCreateCitizenNameWithSurname(Entity entity, String surname) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      String cleanSurname = surname != null && !surname.isBlank() ? surname.trim() : NameCatalog.pickLastName(entity.getUniqueId());
      String existing = (String)data.get(this.citizenNameKey, PersistentDataType.STRING);
      if (existing != null && !existing.isBlank()) {
         String updated = NameCatalog.replaceLastName(existing, cleanSurname);
         data.set(this.citizenNameKey, PersistentDataType.STRING, updated);
         data.set(this.familySurnameKey, PersistentDataType.STRING, cleanSurname);
         this.citizenNameCache.put(entity.getUniqueId(), updated);
         return updated;
      } else {
         String picked = NameCatalog.composeName(NameCatalog.pickFirstName(entity.getUniqueId()), cleanSurname);
         data.set(this.citizenNameKey, PersistentDataType.STRING, picked);
         data.set(this.familySurnameKey, PersistentDataType.STRING, cleanSurname);
         this.citizenNameCache.put(entity.getUniqueId(), picked);
         return picked;
      }
   }

   public void setCitizenName(Entity entity, String fullName) {
      if (entity != null && fullName != null && !fullName.isBlank()) {
         String clean = fullName.trim();
         entity.getPersistentDataContainer().set(this.citizenNameKey, PersistentDataType.STRING, clean);
         this.citizenNameCache.put(entity.getUniqueId(), clean);
      }
   }

   public UUID getSpouseId(Entity entity) {
      if (entity == null) {
         return null;
      }

      String raw = (String)entity.getPersistentDataContainer().get(this.spouseKey, PersistentDataType.STRING);
      if (raw != null && !raw.isBlank()) {
         try {
            return UUID.fromString(raw);
         } catch (IllegalArgumentException ignored) {
            return null;
         }
      } else {
         return null;
      }
   }

   public void setSpouseId(Entity entity, UUID spouseId) {
      if (entity != null) {
         PersistentDataContainer data = entity.getPersistentDataContainer();
         if (spouseId == null) {
            data.remove(this.spouseKey);
         } else {
            data.set(this.spouseKey, PersistentDataType.STRING, spouseId.toString());
         }
      }
   }

   public String getFamilySurname(Entity entity) {
      if (entity == null) {
         return null;
      }

      String val = (String)entity.getPersistentDataContainer().get(this.familySurnameKey, PersistentDataType.STRING);
      return val != null && !val.isBlank() ? val : null;
   }

   public void setFamilySurname(Entity entity, String surname) {
      if (entity != null) {
         PersistentDataContainer data = entity.getPersistentDataContainer();
         if (surname != null && !surname.isBlank()) {
            data.set(this.familySurnameKey, PersistentDataType.STRING, surname.trim());
         } else {
            data.remove(this.familySurnameKey);
         }
      }
   }

   public void assignFamilySurname(Entity entity, String surname) {
      if (entity != null && surname != null && !surname.isBlank()) {
         String cleanSurname = surname.trim();
         String current = this.getOrCreateCitizenName(entity);
         String updated = NameCatalog.replaceLastName(current, cleanSurname);
         this.setCitizenName(entity, updated);
         this.setFamilySurname(entity, cleanSurname);
      }
   }

   public CitizenTrait getOrCreateTrait(Entity entity) {
      PersistentDataContainer data = entity.getPersistentDataContainer();
      CitizenTrait existing = CitizenTrait.fromString((String)data.get(this.citizenTraitKey, PersistentDataType.STRING));
      if (existing != null) {
         return existing;
      }

      CitizenTrait picked = CitizenTrait.pickDeterministic(entity.getUniqueId().getMostSignificantBits() ^ entity.getUniqueId().getLeastSignificantBits());
      data.set(this.citizenTraitKey, PersistentDataType.STRING, picked.name());
      return picked;
   }

   public void setTrait(Entity entity, CitizenTrait trait) {
      if (trait != null) {
         entity.getPersistentDataContainer().set(this.citizenTraitKey, PersistentDataType.STRING, trait.name());
      }
   }

   public boolean isHorseGuardMount(Entity entity) {
      return entity != null && entity.getPersistentDataContainer().has(this.horseMountKey, PersistentDataType.LONG);
   }

   public Long horseGuardMountPolity(Entity entity) {
      return entity == null ? null : (Long)entity.getPersistentDataContainer().get(this.horseMountKey, PersistentDataType.LONG);
   }

   public void markHorseGuardMount(Entity horse, long polityId) {
      if (horse != null) {
         horse.getPersistentDataContainer().set(this.horseMountKey, PersistentDataType.LONG, polityId);
         horse.getPersistentDataContainer().set(this.polityKey, PersistentDataType.LONG, polityId);
      }
   }

   private static Profession preferredProfession(RoleType role) {
      return switch (role) {
         case FARMER -> Profession.FARMER;
         case BUILDER -> Profession.MASON;
         case MINER -> Profession.TOOLSMITH;
         case LUMBERJACK -> Profession.FLETCHER;
         case SMITH -> Profession.WEAPONSMITH;
         case MAGISTRATE -> Profession.LIBRARIAN;
         case COURIER -> Profession.LEATHERWORKER;
         case HAULER -> Profession.CARTOGRAPHER;
         case MILITIA -> Profession.ARMORER;
         case HORSE_GUARD -> Profession.WEAPONSMITH;
         case GUARD -> Profession.NONE;
      };
   }
}
