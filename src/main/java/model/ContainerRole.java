package dev.politycraft.model;

public enum ContainerRole {
   GRANARY,
   WAREHOUSE,
   ARMORY,
   MARKET,
   MARKET_FOOD,
   MARKET_WOOD,
   MARKET_STONE,
   MARKET_IRON;

   public boolean isMarket() {
      return this == MARKET || this == MARKET_FOOD || this == MARKET_WOOD || this == MARKET_STONE || this == MARKET_IRON;
   }

   public String marketResource() {
      return switch (this) {
         case MARKET_FOOD -> "food";
         case MARKET_WOOD -> "wood";
         case MARKET_STONE -> "stone";
         case MARKET_IRON -> "iron";
         default -> null;
      };
   }

   public boolean accepts(String resource) {
      return switch (this) {
         case GRANARY, MARKET_FOOD -> resource.equals("food");
         case WAREHOUSE, ARMORY -> resource.equals("wood") || resource.equals("stone") || resource.equals("iron") || resource.equals("food");
         case MARKET_IRON -> resource.equals("iron");
         case MARKET -> true;
         case MARKET_WOOD -> resource.equals("wood");
         case MARKET_STONE -> resource.equals("stone");
      };
   }
}
