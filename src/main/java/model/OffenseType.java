package dev.politycraft.model;

public enum OffenseType {
   LOITERING("Loitering", 1, 90L, true, 15L),
   NOISE_DISTURBANCE("Disturbance", 1, 90L, true, 15L),
   CROP_TRAMPLING("Crop Trampling", 1, 120L, true, 20L),
   CURFEW_BREAK("Curfew Break", 1, 120L, true, 20L),
   TRESPASS("Trespass", 1, 120L, true, 20L),
   PETTY_THEFT("Petty Theft", 1, 150L, true, 25L),
   ROBBERY("Robbery", 2, 180L, true, 35L),
   BURGLARY("Burglary", 2, 210L, true, 40L),
   VANDALISM("Vandalism", 2, 180L, true, 30L),
   LIVESTOCK_HARM("Livestock Cruelty", 2, 180L, true, 30L),
   ILLEGAL_BUILDING("Illegal Building", 2, 150L, true, 25L),
   BANNER_THEFT("Banner Theft", 3, 300L, true, 50L),
   CONSPIRACY("Conspiracy", 2, 240L, true, 45L),
   EXTORTION("Extortion", 3, 300L, true, 60L),
   ORGANIZED_CRIME("Organized Crime", 5, 480L, true, 110L),
   ARSON("Arson", 4, 360L, false, 70L),
   ASSAULT("Assault", 3, 270L, false, 45L),
   ASSAULT_LEADER("Assault Leader", 4, 360L, false, 65L),
   CARAVAN_THEFT("Caravan Theft", 4, 360L, false, 70L),
   JAILBREAK("Jailbreak", 4, 360L, false, 60L),
   MANSLAUGHTER("Manslaughter", 5, 480L, false, 90L),
   INVOLUNTARY_MANSLAUGHTER("Involuntary Manslaughter", 5, 480L, true, 110L),
   CHRONICLE_THEFT("Chronicle Theft", 7, 600L, false, 120L),
   REGICIDE("Regicide", 8, 720L, false, 150L);

   private final String label;
   private final int heat;
   private final long defaultSeconds;
   private final boolean arrestable;
   private final long jailSeconds;

   OffenseType(String label, int heat, long defaultSeconds, boolean arrestable, long jailSeconds) {
      this.label = label;
      this.heat = heat;
      this.defaultSeconds = defaultSeconds;
      this.arrestable = arrestable;
      this.jailSeconds = jailSeconds;
   }

   public String label() {
      return this.label;
   }

   public int heat() {
      return this.heat;
   }

   public long defaultSeconds() {
      return this.defaultSeconds;
   }

   public boolean arrestable() {
      return this.arrestable;
   }

   public long jailSeconds() {
      return this.jailSeconds;
   }

   public boolean requiresImmediateJail() {
      return this == INVOLUNTARY_MANSLAUGHTER || this == MANSLAUGHTER || this == JAILBREAK || this == CHRONICLE_THEFT || this == REGICIDE;
   }

   public boolean isReparable() {
      return !this.requiresImmediateJail();
   }
}
