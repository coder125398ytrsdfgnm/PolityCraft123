package dev.politycraft.model;

public enum SettlementTier {
   SETTLEMENT(1, 2, 1),
   HAMLET(2, 2, 2),
   VILLAGE(3, 3, 3),
   TOWN(4, 4, 5),
   CITY(5, 5, 7),
   KINGDOM(6, 7, 10);

   private final int level;
   private final int maxRadiusChunks;
   private final int maxGuards;

   SettlementTier(int level, int maxRadiusChunks, int maxGuards) {
      this.level = level;
      this.maxRadiusChunks = maxRadiusChunks;
      this.maxGuards = maxGuards;
   }

   public int level() {
      return this.level;
   }

   public int maxRadiusChunks() {
      return this.maxRadiusChunks;
   }

   public int maxGuards() {
      return this.maxGuards;
   }

   public int maxHorseGuards() {
      return switch (this) {
         case SETTLEMENT, HAMLET -> 1;
         case VILLAGE -> 2;
         case TOWN -> 3;
         case CITY -> 4;
         case KINGDOM -> 5;
      };
   }

   public String displayName() {
      String n = this.name();
      return n.charAt(0) + n.substring(1).toLowerCase();
   }

   public boolean hasGovernmentSeat() {
      return this.level >= CITY.level;
   }

   public static SettlementTier evaluateTier(SettlementTier.TierMetrics m, int hamletPop, int villagePop, int townPop, int cityPop, int kingdomPop) {
      if (allMet(requirementsFor(KINGDOM, m, hamletPop, villagePop, townPop, cityPop, kingdomPop))) {
         return KINGDOM;
      } else if (allMet(requirementsFor(CITY, m, hamletPop, villagePop, townPop, cityPop, kingdomPop))) {
         return CITY;
      } else if (allMet(requirementsFor(TOWN, m, hamletPop, villagePop, townPop, cityPop, kingdomPop))) {
         return TOWN;
      } else if (allMet(requirementsFor(VILLAGE, m, hamletPop, villagePop, townPop, cityPop, kingdomPop))) {
         return VILLAGE;
      } else {
         return allMet(requirementsFor(HAMLET, m, hamletPop, villagePop, townPop, cityPop, kingdomPop)) ? HAMLET : SETTLEMENT;
      }
   }

   public static SettlementTier demotedTarget(
      SettlementTier current, SettlementTier.TierMetrics m, int hamletPop, int villagePop, int townPop, int cityPop, int kingdomPop
   ) {
      int vPop = Math.max(9, villagePop);
      int tPop = Math.max(14, townPop);
      int cPop = Math.max(22, cityPop);
      int kPop = Math.max(32, kingdomPop);

      return switch (current) {
         case SETTLEMENT -> SETTLEMENT;
         case HAMLET -> m.residents() > 2 && m.chunks() >= 4 ? HAMLET : SETTLEMENT;
         case VILLAGE -> m.residents() >= Math.max(6, vPop - 3) && m.chunks() >= 6 && m.completedBuildings() >= 2 ? VILLAGE : HAMLET;
         case TOWN -> m.residents() >= Math.max(10, tPop - 4) && m.chunks() >= 10 && m.completedBuildings() >= 6 && m.hasDefenseOrLaw() ? TOWN : VILLAGE;
         case CITY -> m.residents() >= Math.max(16, cPop - 5)
               && m.chunks() >= 18
               && m.completedBuildings() >= 10
               && m.grandCivicCount() >= 2
               && m.hasDefenseOrLaw()
            ? CITY
            : TOWN;
         case KINGDOM -> m.residents() >= Math.max(24, kPop - 7) && m.chunks() >= 28 && m.completedBuildings() >= 16 && m.grandCivicCount() >= 4
            ? KINGDOM
            : CITY;
      };
   }

   public enum TierDecision {
      PROMOTE,
      WARN_DEMOTION,
      DEMOTE,
      CLEAR_WARNING,
      HOLD
   }

   public record TierTransition(TierDecision decision, SettlementTier target) {
   }

   public static TierTransition decideTierTransition(
      SettlementTier current,
      SettlementTier.TierMetrics m,
      int hamletPop,
      int villagePop,
      int townPop,
      int cityPop,
      int kingdomPop,
      long demoteWarningAt,
      long now,
      long graceMillis
   ) {
      SettlementTier target = evaluateTier(m, hamletPop, villagePop, townPop, cityPop, kingdomPop);
      if (target.level() > current.level()) {
         return new TierTransition(TierDecision.PROMOTE, target);
      } else if (target.level() < current.level()) {
         if (demoteWarningAt == 0L) {
            return new TierTransition(TierDecision.WARN_DEMOTION, target);
         }
         return now - demoteWarningAt >= graceMillis ? new TierTransition(TierDecision.DEMOTE, target) : new TierTransition(TierDecision.HOLD, target);
      } else {
         return demoteWarningAt > 0L ? new TierTransition(TierDecision.CLEAR_WARNING, current) : new TierTransition(TierDecision.HOLD, current);
      }
   }

   public static String describeNextTierProgress(
      SettlementTier current, SettlementTier.TierMetrics m, int hamletPop, int villagePop, int townPop, int cityPop, int kingdomPop
   ) {
      SettlementTier target = switch (current) {
         case SETTLEMENT -> HAMLET;
         case HAMLET -> VILLAGE;
         case VILLAGE -> TOWN;
         case TOWN -> CITY;
         case CITY -> KINGDOM;
         case KINGDOM -> null;
      };
      if (target == null) {
         return "Max Tier Reached (Kingdom)";
      }

      StringBuilder sb = new StringBuilder("Next ").append(target.name()).append(": ");
      int unmet = 0;

      for (TierRequirement requirement : requirementsFor(target, m, hamletPop, villagePop, townPop, cityPop, kingdomPop)) {
         sb.append(requirement.text()).append(", ");
         if (!requirement.met()) {
            unmet++;
         }
      }

      sb.append(unmet == 0 ? "ready" : unmet + " unmet");
      return sb.toString();
   }

   private static boolean allMet(java.util.List<TierRequirement> requirements) {
      for (TierRequirement requirement : requirements) {
         if (!requirement.met()) {
            return false;
         }
      }

      return true;
   }

   private static java.util.List<TierRequirement> requirementsFor(
      SettlementTier target, SettlementTier.TierMetrics m, int hamletPop, int villagePop, int townPop, int cityPop, int kingdomPop
   ) {
      int hPop = Math.max(5, hamletPop);
      int vPop = Math.max(9, villagePop);
      int tPop = Math.max(14, townPop);
      int cPop = Math.max(22, cityPop);
      int kPop = Math.max(32, kingdomPop);
      java.util.List<TierRequirement> list = new java.util.ArrayList<>();
      switch (target) {
         case HAMLET:
            list.add(new TierRequirement("Pop " + m.residents() + "/" + hPop, m.residents() >= hPop));
            list.add(
               new TierRequirement(
                  "Bldgs " + m.completedBuildings() + "/2 (or 1 + Homes 2)",
                  m.completedBuildings() >= 2 || m.completedBuildings() >= 1 && m.completedHomes() >= 2
               )
            );
            list.add(new TierRequirement("Wood " + m.wood() + "/12", m.wood() >= 12));
            break;
         case VILLAGE:
            list.add(new TierRequirement("Pop " + m.residents() + "/" + vPop, m.residents() >= vPop));
            list.add(new TierRequirement("Chunks " + m.chunks() + "/9", m.chunks() >= 9));
            list.add(new TierRequirement("Wood " + m.wood() + "/28", m.wood() >= 28));
            list.add(new TierRequirement("Bldgs " + m.completedBuildings() + "/5", m.completedBuildings() >= 5));
            list.add(new TierRequirement("Homes " + m.completedHomes() + "/2", m.completedHomes() >= 2));
            list.add(new TierRequirement(m.hasFarm() ? "Farm" : "need Farm", m.hasFarm()));
            list.add(new TierRequirement(m.hasEconomyHub() ? "Economy" : "need Economy", m.hasEconomyHub()));
            break;
         case TOWN:
            list.add(new TierRequirement("Pop " + m.residents() + "/" + tPop, m.residents() >= tPop));
            list.add(new TierRequirement("Chunks " + m.chunks() + "/14", m.chunks() >= 14));
            list.add(new TierRequirement("Stone " + m.stone() + "/30", m.stone() >= 30));
            list.add(new TierRequirement("Wood " + m.wood() + "/50", m.wood() >= 50));
            list.add(new TierRequirement("Coins " + m.treasury() + "/8", m.treasury() >= 8L));
            list.add(new TierRequirement("Bldgs " + m.completedBuildings() + "/9", m.completedBuildings() >= 9));
            list.add(new TierRequirement("Homes " + m.completedHomes() + "/3", m.completedHomes() >= 3));
            list.add(new TierRequirement("Civic " + m.grandCivicCount() + "/2", m.grandCivicCount() >= 2));
            list.add(new TierRequirement(m.hasFarm() ? "Farm" : "need Farm", m.hasFarm()));
            list.add(new TierRequirement(m.hasEconomyHub() ? "Economy" : "need Economy", m.hasEconomyHub()));
            list.add(new TierRequirement(m.hasCivicPlazaOrSeat() ? "Civic seat" : "need Civic seat", m.hasCivicPlazaOrSeat()));
            list.add(new TierRequirement(m.hasDefenseOrLaw() ? "Guard/Law" : "need Guard/Law", m.hasDefenseOrLaw()));
            break;
         case CITY:
            list.add(new TierRequirement("Pop " + m.residents() + "/" + cPop, m.residents() >= cPop));
            list.add(new TierRequirement("Chunks " + m.chunks() + "/24", m.chunks() >= 24));
            list.add(new TierRequirement("Stone " + m.stone() + "/50", m.stone() >= 50));
            list.add(new TierRequirement("Wood " + m.wood() + "/80", m.wood() >= 80));
            list.add(new TierRequirement("Coins " + m.treasury() + "/25", m.treasury() >= 25L));
            list.add(new TierRequirement("Bldgs " + m.completedBuildings() + "/15", m.completedBuildings() >= 15));
            list.add(new TierRequirement("Homes " + m.completedHomes() + "/5", m.completedHomes() >= 5));
            list.add(new TierRequirement("Civic " + m.grandCivicCount() + "/4", m.grandCivicCount() >= 4));
            list.add(new TierRequirement(m.hasFarm() ? "Farm" : "need Farm", m.hasFarm()));
            list.add(new TierRequirement(m.hasEconomyHub() ? "Economy" : "need Economy", m.hasEconomyHub()));
            list.add(new TierRequirement(m.hasCivicPlazaOrSeat() ? "Civic seat" : "need Civic seat", m.hasCivicPlazaOrSeat()));
            list.add(new TierRequirement(m.hasDefenseOrLaw() ? "Guard/Law" : "need Guard/Law", m.hasDefenseOrLaw()));
            break;
         case KINGDOM:
            list.add(new TierRequirement("Pop " + m.residents() + "/" + kPop, m.residents() >= kPop));
            list.add(new TierRequirement("Chunks " + m.chunks() + "/36", m.chunks() >= 36));
            list.add(new TierRequirement("Stone " + m.stone() + "/90", m.stone() >= 90));
            list.add(new TierRequirement("Wood " + m.wood() + "/120", m.wood() >= 120));
            list.add(new TierRequirement("Coins " + m.treasury() + "/60", m.treasury() >= 60L));
            list.add(new TierRequirement("Bldgs " + m.completedBuildings() + "/22", m.completedBuildings() >= 22));
            list.add(new TierRequirement("Homes " + m.completedHomes() + "/7", m.completedHomes() >= 7));
            list.add(new TierRequirement("Civic " + m.grandCivicCount() + "/6", m.grandCivicCount() >= 6));
            list.add(new TierRequirement(m.hasFarm() ? "Farm" : "need Farm", m.hasFarm()));
            list.add(new TierRequirement(m.hasEconomyHub() ? "Economy" : "need Economy", m.hasEconomyHub()));
            list.add(new TierRequirement(m.hasCivicPlazaOrSeat() ? "Civic seat" : "need Civic seat", m.hasCivicPlazaOrSeat()));
            list.add(new TierRequirement(m.hasDefenseOrLaw() ? "Guard/Law" : "need Guard/Law", m.hasDefenseOrLaw()));
            break;
         default:
            break;
      }

      return list;
   }

   private record TierRequirement(String text, boolean met) {
   }


   public String leaderTitle(Government government) {
      return switch (government) {
         case COUNCIL -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Tribe Leader";
               case HAMLET:
                  yield "Elder";
               case VILLAGE:
                  yield "Reeve";
               case TOWN:
                  yield "Mayor";
               case CITY:
                  yield "Lord Governor";
               case KINGDOM:
                  yield "King";
               default:
                  throw new MatchException(null, null);
            }
         }
         case MERCHANT_GUILD -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Camp Factor";
               case HAMLET:
                  yield "Foreman";
               case VILLAGE:
                  yield "Syndic";
               case TOWN:
                  yield "Burgomaster";
               case CITY:
                  yield "Lord Steward";
               case KINGDOM:
                  yield "Merchant King";
               default:
                  throw new MatchException(null, null);
            }
         }
         case WARLORD -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Chieftain";
               case HAMLET:
                  yield "Warden";
               case VILLAGE:
                  yield "Captain";
               case TOWN:
                  yield "Commander";
               case CITY:
                  yield "High Marshal";
               case KINGDOM:
                  yield "War King";
               default:
                  throw new MatchException(null, null);
            }
         }
         case THEOCRACY -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Seer";
               case HAMLET:
                  yield "Acolyte";
               case VILLAGE:
                  yield "Abbot";
               case TOWN:
                  yield "Prelate";
               case CITY:
                  yield "Archon";
               case KINGDOM:
                  yield "High Pontiff";
               default:
                  throw new MatchException(null, null);
            }
         }
         case REPUBLIC -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Speaker";
               case HAMLET:
                  yield "Bailiff";
               case VILLAGE:
                  yield "Consul";
               case TOWN:
                  yield "Tribune";
               case CITY:
                  yield "Chancellor";
               case KINGDOM:
                  yield "First Citizen";
               default:
                  throw new MatchException(null, null);
            }
         }
         case FEUDAL_BARONY -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Squire";
               case HAMLET:
                  yield "Thane";
               case VILLAGE:
                  yield "Baron";
               case TOWN:
                  yield "Viscount";
               case CITY:
                  yield "Duke";
               case KINGDOM:
                  yield "High Sovereign";
               default:
                  throw new MatchException(null, null);
            }
         }
         case MONARCHY -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Heir";
               case HAMLET:
                  yield "Laird";
               case VILLAGE:
                  yield "Lord";
               case TOWN:
                  yield "Earl";
               case CITY:
                  yield "Prince";
               case KINGDOM:
                  yield "High Monarch";
               default:
                  throw new MatchException(null, null);
            }
         }
         case ANARCHO_COMMUNE -> {
            switch (this) {
               case SETTLEMENT:
                  yield "Steward";
               case HAMLET:
                  yield "Convener";
               case VILLAGE:
                  yield "Delegate";
               case TOWN:
                  yield "Voice";
               case CITY:
                  yield "Syndic";
               case KINGDOM:
                  yield "First Delegate";
               default:
                  throw new MatchException(null, null);
            }
         }
      };
   }

   public static SettlementTier fromLevel(int level) {
      for (SettlementTier tier : values()) {
         if (tier.level == level) {
            return tier;
         }
      }

      return SETTLEMENT;
   }

   public record TierMetrics(
      int residents,
      int chunks,
      int stone,
      int wood,
      long treasury,
      int completedBuildings,
      int completedHomes,
      boolean hasFarm,
      boolean hasEconomyHub,
      boolean hasCivicPlazaOrSeat,
      boolean hasDefenseOrLaw,
      int grandCivicCount
   ) {
   }
}
