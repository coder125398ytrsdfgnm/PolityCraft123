package dev.politycraft.model;

public enum Faction {
   CIVIC_COUNCIL,
   MERCHANT_COMPACT,
   IRON_WARDENS;

   public Government selectGovernment(int tierLevel, boolean pious, boolean reformer, boolean authoritarian, boolean conqueror, boolean atWar) {
      return switch (this) {
         case CIVIC_COUNCIL -> pious && tierLevel >= 2
            ? Government.THEOCRACY
            : (
               reformer && !authoritarian && !atWar && tierLevel == 2
                  ? Government.ANARCHO_COMMUNE
                  : (
                     reformer && !authoritarian && tierLevel >= 3
                        ? Government.REPUBLIC
                        : (!reformer && tierLevel >= 5 ? Government.MONARCHY : Government.COUNCIL)
                  )
            );
         case MERCHANT_COMPACT -> reformer && !authoritarian && tierLevel >= 4 ? Government.REPUBLIC : Government.MERCHANT_GUILD;
         case IRON_WARDENS -> !atWar && !authoritarian && tierLevel >= 4
            ? Government.MONARCHY
            : (
               !atWar && !authoritarian && tierLevel >= 3
                  ? Government.FEUDAL_BARONY
                  : (!conqueror && !authoritarian && !atWar ? Government.FEUDAL_BARONY : Government.WARLORD)
            );
      };
   }
}
