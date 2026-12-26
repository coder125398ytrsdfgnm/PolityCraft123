package dev.politycraft.model;

public record SettlementState(
   long polityId,
   int wood,
   int food,
   int stone,
   int iron,
   int stability,
   int unrest,
   int taxRate,
   Government government,
   Faction rulingFaction,
   long lastPoliticalEvent,
   long lastElectionAt,
   long nextElectionAt,
   int approval,
   long demoteWarningAt
) {
   public SettlementState(
      long polityId,
      int wood,
      int food,
      int stone,
      int iron,
      int stability,
      int unrest,
      int taxRate,
      Government government,
      Faction rulingFaction,
      long lastPoliticalEvent,
      long lastElectionAt,
      long nextElectionAt
   ) {
      this(polityId, wood, food, stone, iron, stability, unrest, taxRate, government, rulingFaction, lastPoliticalEvent, lastElectionAt, nextElectionAt, 72, 0L);
   }

   public static SettlementState initial(long polityId, long now, long termMillis) {
      return new SettlementState(polityId, 0, 0, 0, 0, 78, 0, 10, Government.COUNCIL, Faction.CIVIC_COUNCIL, 0L, now, now + termMillis, 76, 0L);
   }

   public static SettlementState initial(long polityId) {
      return initial(polityId, System.currentTimeMillis(), 3600000L);
   }

   public int resource(String name) {
      return switch (name) {
         case "wood" -> this.wood;
         case "food" -> this.food;
         case "stone" -> this.stone;
         case "iron" -> this.iron;
         default -> throw new IllegalArgumentException("Unknown resource: " + name);
      };
   }

   public SettlementState changeResource(String name, int delta) {
      return switch (name) {
         case "wood" -> new SettlementState(
            this.polityId,
            Math.max(0, this.wood + delta),
            this.food,
            this.stone,
            this.iron,
            this.stability,
            this.unrest,
            this.taxRate,
            this.government,
            this.rulingFaction,
            this.lastPoliticalEvent,
            this.lastElectionAt,
            this.nextElectionAt,
            this.approval,
            this.demoteWarningAt
         );
         case "food" -> new SettlementState(
            this.polityId,
            this.wood,
            Math.max(0, this.food + delta),
            this.stone,
            this.iron,
            this.stability,
            this.unrest,
            this.taxRate,
            this.government,
            this.rulingFaction,
            this.lastPoliticalEvent,
            this.lastElectionAt,
            this.nextElectionAt,
            this.approval,
            this.demoteWarningAt
         );
         case "stone" -> new SettlementState(
            this.polityId,
            this.wood,
            this.food,
            Math.max(0, this.stone + delta),
            this.iron,
            this.stability,
            this.unrest,
            this.taxRate,
            this.government,
            this.rulingFaction,
            this.lastPoliticalEvent,
            this.lastElectionAt,
            this.nextElectionAt,
            this.approval,
            this.demoteWarningAt
         );
         case "iron" -> new SettlementState(
            this.polityId,
            this.wood,
            this.food,
            this.stone,
            Math.max(0, this.iron + delta),
            this.stability,
            this.unrest,
            this.taxRate,
            this.government,
            this.rulingFaction,
            this.lastPoliticalEvent,
            this.lastElectionAt,
            this.nextElectionAt,
            this.approval,
            this.demoteWarningAt
         );
         default -> throw new IllegalArgumentException("Unknown resource: " + name);
      };
   }

   public SettlementState withPolitics(
      int newStability, int newUnrest, Government newGovernment, Faction newFaction, int newTaxRate, long eventAt, long electedAt, long nextElection
   ) {
      return new SettlementState(
         this.polityId,
         this.wood,
         this.food,
         this.stone,
         this.iron,
         clamp(newStability),
         clamp(newUnrest),
         Math.max(0, Math.min(40, newTaxRate)),
         newGovernment,
         newFaction,
         eventAt,
         electedAt,
         nextElection,
         this.approval,
         this.demoteWarningAt
      );
   }

   public SettlementState withStability(int newStability, int newUnrest) {
      return new SettlementState(
         this.polityId,
         this.wood,
         this.food,
         this.stone,
         this.iron,
         clamp(newStability),
         clamp(newUnrest),
         this.taxRate,
         this.government,
         this.rulingFaction,
         this.lastPoliticalEvent,
         this.lastElectionAt,
         this.nextElectionAt,
         this.approval,
         this.demoteWarningAt
      );
   }

   public SettlementState withApproval(int newApproval) {
      return new SettlementState(
         this.polityId,
         this.wood,
         this.food,
         this.stone,
         this.iron,
         this.stability,
         this.unrest,
         this.taxRate,
         this.government,
         this.rulingFaction,
         this.lastPoliticalEvent,
         this.lastElectionAt,
         this.nextElectionAt,
         clamp(newApproval),
         this.demoteWarningAt
      );
   }

   public SettlementState withDemoteWarningAt(long warningAt) {
      return new SettlementState(
         this.polityId,
         this.wood,
         this.food,
         this.stone,
         this.iron,
         this.stability,
         this.unrest,
         this.taxRate,
         this.government,
         this.rulingFaction,
         this.lastPoliticalEvent,
         this.lastElectionAt,
         this.nextElectionAt,
         this.approval,
         warningAt
      );
   }

   private static int clamp(int value) {
      return Math.max(0, Math.min(100, value));
   }
}
