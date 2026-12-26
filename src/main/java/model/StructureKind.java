package dev.politycraft.model;

public enum StructureKind {
   WALL(3, 8),
   GATE(4, 10),
   TOWER(4, 7),
   STORAGE(3, 9),
   HOUSE(2, 5),
   WORKSHOP(2, 6),
   HALL(4, 7),
   ROAD(1, 2),
   BANNER(1, 4),
   FARM(1, 3),
   BUILDING(2, 5);

   private final int defaultIntegrity;
   private final int repairPriority;

   StructureKind(int defaultIntegrity, int repairPriority) {
      this.defaultIntegrity = defaultIntegrity;
      this.repairPriority = repairPriority;
   }

   public int defaultIntegrity() {
      return this.defaultIntegrity;
   }

   public int repairPriority() {
      return this.repairPriority;
   }

   public boolean isDefensive() {
      return this == WALL || this == GATE || this == TOWER;
   }

   public boolean isBreachable() {
      return this == WALL || this == GATE;
   }
}
