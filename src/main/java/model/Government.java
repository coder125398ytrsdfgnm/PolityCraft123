package dev.politycraft.model;

public enum Government {
   COUNCIL(
      "Civic Council",
      10,
      0,
      1,
      0,
      0,
      false,
      1.0,
      "Civic Works Charter",
      1.15,
      1.0,
      1.0,
      0.25,
      36,
      "Balanced elders rule; +15% build speed, steady order, no crackdowns."
   ),
   MERCHANT_GUILD(
      "Merchant Guild",
      6,
      1,
      0,
      0,
      2,
      false,
      0.85,
      "Free-Port Tariff",
      1.05,
      0.95,
      1.25,
      0.2,
      38,
      "Low levies, +25% tax/trade yield, stronger caravans & barter."
   ),
   WARLORD(
      "Warlord Junta",
      18,
      -1,
      1,
      2,
      0,
      true,
      1.35,
      "Iron Conscription",
      0.95,
      1.25,
      1.3,
      0.45,
      28,
      "Heavy levies, +25% guard strength, strict law & crackdowns."
   ),
   THEOCRACY(
      "Temple Order",
      9,
      1,
      2,
      0,
      0,
      false,
      0.75,
      "Sanctuary Tithe",
      1.05,
      1.0,
      1.0,
      0.4,
      32,
      "High stability & coup resistance, merciful courts, calm populace."
   ),
   REPUBLIC("Free Republic", 8, 2, 1, 0, 1, false, 0.7, "People's Mandate", 1.1, 1.0, 1.05, 0.3, 40, "High citizen approval, fair justice, bans crackdowns."),
   FEUDAL_BARONY(
      "Feudal Barony",
      14,
      -1,
      1,
      1,
      0,
      true,
      1.25,
      "Lord's Corvee",
      1.05,
      1.15,
      1.15,
      0.35,
      30,
      "Noble levies fund fortified watches, +15% guard force & strict courts."
   ),
   MONARCHY(
      "Royal Monarchy",
      12,
      0,
      2,
      1,
      1,
      true,
      1.15,
      "Royal Charter",
      1.12,
      1.12,
      1.15,
      0.5,
      34,
      "Crown stability & strong coup resistance, +12% build & guard strength."
   ),
   ANARCHO_COMMUNE(
      "Free Commune",
      4,
      2,
      -1,
      -1,
      0,
      false,
      0.5,
      "Mutual Aid Compact",
      0.92,
      0.85,
      0.65,
      0.15,
      44,
      "Minimal taxes, happiest citizens, light garrison, lenient justice."
   );

   private final String displayName;
   private final int baseTaxRate;
   private final int approvalBonus;
   private final int stabilityBonus;
   private final int guardBonus;
   private final int tradeBonus;
   private final boolean allowsCrackdown;
   private final double reparationMultiplier;
   private final String decreeName;
   private final double buildSpeedMultiplier;
   private final double guardDamageMultiplier;
   private final double taxIncomeMultiplier;
   private final double coupResistance;
   private final int strikeThreshold;
   private final String summary;

   Government(
      String displayName,
      int baseTaxRate,
      int approvalBonus,
      int stabilityBonus,
      int guardBonus,
      int tradeBonus,
      boolean allowsCrackdown,
      double reparationMultiplier,
      String decreeName,
      double buildSpeedMultiplier,
      double guardDamageMultiplier,
      double taxIncomeMultiplier,
      double coupResistance,
      int strikeThreshold,
      String summary
   ) {
      this.displayName = displayName;
      this.baseTaxRate = baseTaxRate;
      this.approvalBonus = approvalBonus;
      this.stabilityBonus = stabilityBonus;
      this.guardBonus = guardBonus;
      this.tradeBonus = tradeBonus;
      this.allowsCrackdown = allowsCrackdown;
      this.reparationMultiplier = reparationMultiplier;
      this.decreeName = decreeName;
      this.buildSpeedMultiplier = buildSpeedMultiplier;
      this.guardDamageMultiplier = guardDamageMultiplier;
      this.taxIncomeMultiplier = taxIncomeMultiplier;
      this.coupResistance = coupResistance;
      this.strikeThreshold = strikeThreshold;
      this.summary = summary;
   }

   public String displayName() {
      return this.displayName;
   }

   public int baseTaxRate() {
      return this.baseTaxRate;
   }

   public int approvalBonus() {
      return this.approvalBonus;
   }

   public int stabilityBonus() {
      return this.stabilityBonus;
   }

   public int guardBonus() {
      return this.guardBonus;
   }

   public int tradeBonus() {
      return this.tradeBonus;
   }

   public boolean allowsCrackdown() {
      return this.allowsCrackdown;
   }

   public double reparationMultiplier() {
      return this.reparationMultiplier;
   }

   public String decreeName() {
      return this.decreeName;
   }

   public double buildSpeedMultiplier() {
      return this.buildSpeedMultiplier;
   }

   public double guardDamageMultiplier() {
      return this.guardDamageMultiplier;
   }

   public double taxIncomeMultiplier() {
      return this.taxIncomeMultiplier;
   }

   public double coupResistance() {
      return this.coupResistance;
   }

   public int strikeThreshold() {
      return this.strikeThreshold;
   }

   public String summary() {
      return this.summary;
   }

   public static Government fromString(String raw) {
      if (raw != null && !raw.isBlank()) {
         try {
            return valueOf(raw.trim().toUpperCase());
         } catch (IllegalArgumentException ignored) {
            return COUNCIL;
         }
      } else {
         return COUNCIL;
      }
   }
}
