package dev.politycraft.model;

public record FactionState(
   long polityId, int civicCouncil, int merchantCompact, int ironWardens, String taxLevel, boolean tradeOpen, String warPosture, String buildFocus
) {
   public static FactionState initial(long polityId) {
      return new FactionState(polityId, 50, 30, 20, "STANDARD", true, "DEFENSIVE", "BALANCED");
   }

   public int weight(Faction faction) {
      return switch (faction) {
         case CIVIC_COUNCIL -> this.civicCouncil;
         case MERCHANT_COMPACT -> this.merchantCompact;
         case IRON_WARDENS -> this.ironWardens;
      };
   }

   public Faction dominant() {
      if (this.civicCouncil >= this.merchantCompact && this.civicCouncil >= this.ironWardens) {
         return Faction.CIVIC_COUNCIL;
      } else {
         return this.merchantCompact >= this.civicCouncil && this.merchantCompact >= this.ironWardens ? Faction.MERCHANT_COMPACT : Faction.IRON_WARDENS;
      }
   }

   public FactionState normalized(int civic, int merchant, int wardens) {
      int c = Math.max(5, civic);
      int m = Math.max(5, merchant);
      int w = Math.max(5, wardens);
      int total = c + m + w;
      int nc = Math.max(5, (int)Math.round(c * 100.0 / total));
      int nm = Math.max(5, (int)Math.round(m * 100.0 / total));
      int nw = 100 - nc - nm;
      if (nw < 5) {
         int deficit = 5 - nw;
         int takeC = Math.min(deficit, Math.max(0, nc - 5));
         nc -= takeC;
         deficit -= takeC;
         int takeM = Math.min(deficit, Math.max(0, nm - 5));
         nm -= takeM;
         nw = 100 - nc - nm;
      }

      if (nw > 90) {
         nc += nw - 90;
         nw = 90;
      }

      return new FactionState(this.polityId, nc, nm, nw, this.taxLevel, this.tradeOpen, this.warPosture, this.buildFocus);
   }

   public FactionState withDecrees(String newTaxLevel, boolean newTradeOpen, String newWarPosture, String newBuildFocus) {
      return new FactionState(this.polityId, this.civicCouncil, this.merchantCompact, this.ironWardens, newTaxLevel, newTradeOpen, newWarPosture, newBuildFocus);
   }

   public static String taxLevelFor(int taxRate) {
      return taxRate >= 15 ? "HIGH" : (taxRate <= 7 ? "LOW" : "STANDARD");
   }
}
