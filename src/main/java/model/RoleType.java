package dev.politycraft.model;

import java.util.Locale;

public enum RoleType {
   MAGISTRATE("magistrate", "Magistrate"),
   BUILDER("builder", "Builder"),
   FARMER("farmer", "Farmer"),
   LUMBERJACK("lumberjack", "Lumberjack"),
   MINER("miner", "Miner"),
   SMITH("smith", "Smith"),
   COURIER("courier", "Courier"),
   HAULER("hauler", "Hauler"),
   MILITIA("militia", "Militia"),
   GUARD("guard", "Guard"),
   HORSE_GUARD("horse_guard", "Horse Guard");

   private final String id;
   private final String label;

   RoleType(String id, String label) {
      this.id = id;
      this.label = label;
   }

   public String id() {
      return this.id;
   }

   public String label() {
      return this.label;
   }

   public boolean isCombat() {
      return this == MILITIA || this == GUARD || this == HORSE_GUARD;
   }

   public boolean isProducer() {
      return this == FARMER || this == LUMBERJACK || this == MINER || this == SMITH;
   }

   public static RoleType fromId(String value) {
      if (value == null) {
         return null;
      }

      String normalized = value.toLowerCase(Locale.ROOT);

      for (RoleType type : values()) {
         if (type.id.equals(normalized)) {
            return type;
         }
      }

      return null;
   }
}
