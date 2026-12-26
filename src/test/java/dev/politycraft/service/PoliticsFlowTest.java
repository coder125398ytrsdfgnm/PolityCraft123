package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.Faction;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RulerTrait;
import dev.politycraft.model.TradeRoute;
import dev.politycraft.model.Treaty;
import dev.politycraft.model.WarState;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PoliticsFlowTest {
   private static PoliticsService.VoteResult tally(FactionState state, int producers, int builders, int couriers, int combat, int magistrates, int food, int unrest, boolean atWar) {
      return PoliticsService.tallyVotes(state, producers, builders, couriers, combat, magistrates, food, unrest, atWar);
   }

   @Test
   void approvalDeltaRewardsFoodStabilityAndCalm() {
      assertEquals(2, PoliticsService.calculateApprovalDelta(16, 55, 30, 0, 10L, 10, false, false, false, false, false));
      assertEquals(1, PoliticsService.calculateApprovalDelta(8, 40, 45, 0, 10L, 10, false, false, false, false, false));
      assertEquals(0, PoliticsService.calculateApprovalDelta(6, 30, 60, 0, 10L, 10, false, false, false, false, false));
   }

   @Test
   void approvalDeltaPunishesFamineHighTaxCrimeAndUnrest() {
      assertEquals(-2, PoliticsService.calculateApprovalDelta(3, 30, 20, 0, 10L, 10, false, false, false, false, false));
      assertEquals(-2, PoliticsService.calculateApprovalDelta(6, 30, 60, 0, 10L, 18, false, false, false, false, false));
      assertEquals(-3, PoliticsService.calculateApprovalDelta(6, 30, 60, 3, 10L, 10, false, false, false, false, false));
      assertEquals(-2, PoliticsService.calculateApprovalDelta(16, 55, 65, 0, 10L, 10, false, false, false, false, false));
      assertEquals(-1, PoliticsService.calculateApprovalDelta(6, 30, 20, 0, 0L, 15, false, false, false, false, false));
   }

   @Test
   void approvalDeltaAppliesRulerTraits() {
      assertEquals(2, PoliticsService.calculateApprovalDelta(6, 30, 60, 0, 10L, 10, false, false, false, false, true));
      assertEquals(2, PoliticsService.calculateApprovalDelta(6, 30, 60, 0, 10L, 10, false, false, true, false, false));
      assertEquals(2, PoliticsService.calculateApprovalDelta(6, 30, 60, 0, 10L, 10, false, true, false, false, false));
      assertEquals(-1, PoliticsService.calculateApprovalDelta(6, 30, 60, 0, 10L, 10, false, false, false, true, false));
   }

   @Test
   void protestNeedsMinimumPopulationAndEitherLowApprovalOrHighUnrest() {
      assertTrue(PoliticsService.canProtest(6, 6, 30, 30, 0));
      assertFalse(PoliticsService.canProtest(5, 6, 30, 30, 0));
      assertFalse(PoliticsService.canProtest(6, 6, 31, 30, 77));
      assertTrue(PoliticsService.canProtest(6, 6, 60, 30, 78));
   }

   @Test
   void riotNeedsCollapsedApprovalUnrestAndStabilityAtAnyTier() {
      assertTrue(PoliticsService.canRiot(8, 8, 2, 20, 68, 32));
      assertTrue(PoliticsService.canRiot(8, 8, 1, 20, 68, 32));
      assertFalse(PoliticsService.canRiot(7, 8, 2, 20, 68, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 21, 68, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 20, 67, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 20, 68, 33));
   }

   @Test
   void collapseToAnarchyRequiresVacantLeaderAndCollapsedOrder() {
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(false, 10, 10, 2, 5, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 9, 10, 2, 5, 5, 75, 25, false));
      assertTrue(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 1, 5, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 75, 25, true));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 6, 5, 75, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 74, 25, false));
      assertFalse(PoliticsService.shouldCollapseToAnarchy(true, 10, 10, 2, 5, 5, 75, 26, false));
   }

   @Test
   void protestDemandFollowsFoodThenWarThenTaxThenTrade() {
      assertEquals(PoliticsService.ProtestDemand.FEED_TOWN, PoliticsService.pickProtestDemand(11, 18, true, false, 0));
      assertEquals(PoliticsService.ProtestDemand.END_WAR, PoliticsService.pickProtestDemand(12, 18, true, false, 0));
      assertEquals(PoliticsService.ProtestDemand.CUT_TAXES, PoliticsService.pickProtestDemand(12, 15, false, false, 0));
      assertEquals(PoliticsService.ProtestDemand.OPEN_TRADE, PoliticsService.pickProtestDemand(12, 14, false, false, 0));
      assertEquals(PoliticsService.ProtestDemand.FAIR_RULE, PoliticsService.pickProtestDemand(12, 14, false, true, 0));
   }

   @Test
   void factionDriftMovesTowardWardensUnderThreatAndMerchantsUnderTrade() {
      FactionState initial = FactionState.initial(1L);
      assertEquals(50, initial.civicCouncil());
      assertEquals(30, initial.merchantCompact());
      assertEquals(20, initial.ironWardens());
      assertEquals(Faction.CIVIC_COUNCIL, initial.dominant());

      FactionState calm = PoliticsService.driftFactions(initial, 24, 0, 65, 0, false, 0);
      assertTrue(calm.civicCouncil() > initial.civicCouncil());

      FactionState war = PoliticsService.driftFactions(initial, 30, 0, 80, 0, true, 0);
      assertTrue(war.ironWardens() > initial.ironWardens());

      FactionState trade = PoliticsService.driftFactions(initial, 30, 0, 80, 4, false, 0);
      assertTrue(trade.merchantCompact() > initial.merchantCompact());

      FactionState famine = PoliticsService.driftFactions(initial, 9, 0, 80, 0, false, 0);
      assertTrue(famine.ironWardens() > initial.ironWardens());
      assertTrue(famine.civicCouncil() < initial.civicCouncil());
   }

   @Test
   void factionStateNormalizationKeepsSharesOnAHundredWithFloorAndWardenCap() {
      FactionState tiny = new FactionState(1L, 0, 0, 0, "STANDARD", true, "DEFENSIVE", "BALANCED").normalized(0, 0, 0);
      assertEquals(33, tiny.civicCouncil());
      assertEquals(33, tiny.merchantCompact());
      assertEquals(34, tiny.ironWardens());
      assertEquals(100, tiny.civicCouncil() + tiny.merchantCompact() + tiny.ironWardens());
      assertTrue(tiny.civicCouncil() >= 5 && tiny.merchantCompact() >= 5 && tiny.ironWardens() >= 5);

      FactionState skewed = new FactionState(1L, 0, 0, 0, "STANDARD", true, "DEFENSIVE", "BALANCED").normalized(10, 10, 500);
      assertEquals(5, skewed.civicCouncil());
      assertEquals(5, skewed.merchantCompact());
      assertEquals(90, skewed.ironWardens());
      assertEquals(100, skewed.civicCouncil() + skewed.merchantCompact() + skewed.ironWardens());
      assertTrue(skewed.ironWardens() <= 90);
   }

   @Test
   void dominantTieBreaksToCivicBeforeMerchantBeforeWardens() {
      assertEquals(Faction.CIVIC_COUNCIL, new FactionState(1L, 30, 30, 30, "STANDARD", true, "DEFENSIVE", "BALANCED").dominant());
      assertEquals(Faction.MERCHANT_COMPACT, new FactionState(1L, 20, 30, 30, "STANDARD", true, "DEFENSIVE", "BALANCED").dominant());
      assertEquals(Faction.IRON_WARDENS, new FactionState(1L, 20, 29, 30, "STANDARD", true, "DEFENSIVE", "BALANCED").dominant());
   }

   @Test
   void taxLevelDerivesFromTaxRate() {
      assertEquals("HIGH", FactionState.taxLevelFor(15));
      assertEquals("STANDARD", FactionState.taxLevelFor(14));
      assertEquals("STANDARD", FactionState.taxLevelFor(8));
      assertEquals("LOW", FactionState.taxLevelFor(7));
   }

   @Test
   void voteTallyWeightsRolesAndSituation() {
      FactionState state = FactionState.initial(1L);
      PoliticsService.VoteResult neutral = tally(state, 0, 0, 0, 0, 0, 0, 0, false);
      assertEquals(Faction.CIVIC_COUNCIL, neutral.winner());
      assertEquals(50, neutral.civicVotes());
      assertEquals(40, neutral.merchantVotes());
      assertEquals(20, neutral.wardenVotes());

      PoliticsService.VoteResult couriers = tally(state, 0, 0, 3, 0, 0, 0, 0, false);
      assertEquals(Faction.MERCHANT_COMPACT, couriers.winner());
      assertEquals(64, couriers.merchantVotes());
      assertEquals(46, tally(state, 0, 0, 3, 0, 0, 0, 0, true).merchantVotes());

      PoliticsService.VoteResult wartime = tally(state, 0, 0, 0, 3, 0, 0, 40, true);
      assertEquals(Faction.IRON_WARDENS, wartime.winner());

      PoliticsService.VoteResult builders = tally(state, 0, 4, 0, 0, 0, 0, 0, false);
      assertEquals(Faction.CIVIC_COUNCIL, builders.winner());
      assertEquals(66, builders.civicVotes());

      PoliticsService.VoteResult breadbasket = tally(state, 0, 0, 0, 0, 0, 20, 0, false);
      assertEquals(60, breadbasket.civicVotes());
      assertEquals(40, breadbasket.merchantVotes());
   }

   @Test
   void everyGovernmentIsReachableFromSomeFactionAndSituation() {
      Set<Government> reached = EnumSet.noneOf(Government.class);
      boolean[] flags = new boolean[]{false, true};

      for (Faction faction : Faction.values()) {
         for (int tier = 1; tier <= 6; tier++) {
            for (boolean pious : flags) {
               for (boolean reformer : flags) {
                  for (boolean authoritarian : flags) {
                     for (boolean conqueror : flags) {
                        for (boolean atWar : flags) {
                           reached.add(faction.selectGovernment(tier, pious, reformer, authoritarian, conqueror, atWar));
                        }
                     }
                  }
               }
            }
         }
      }

      assertEquals(EnumSet.allOf(Government.class), reached);
   }

   @Test
   void governmentSelectionRowsMatchTheFactionPrograms() {
      assertEquals(Government.COUNCIL, Faction.CIVIC_COUNCIL.selectGovernment(1, false, false, false, false, false));
      assertEquals(Government.THEOCRACY, Faction.CIVIC_COUNCIL.selectGovernment(2, true, false, false, false, false));
      assertEquals(Government.ANARCHO_COMMUNE, Faction.CIVIC_COUNCIL.selectGovernment(2, false, true, false, false, false));
      assertEquals(Government.REPUBLIC, Faction.CIVIC_COUNCIL.selectGovernment(3, false, true, false, false, false));
      assertEquals(Government.COUNCIL, Faction.CIVIC_COUNCIL.selectGovernment(4, false, true, true, false, false));
      assertEquals(Government.MONARCHY, Faction.CIVIC_COUNCIL.selectGovernment(5, false, false, false, false, false));
      assertEquals(Government.MERCHANT_GUILD, Faction.MERCHANT_COMPACT.selectGovernment(4, false, true, true, false, false));
      assertEquals(Government.REPUBLIC, Faction.MERCHANT_COMPACT.selectGovernment(4, false, true, false, false, false));
      assertEquals(Government.WARLORD, Faction.IRON_WARDENS.selectGovernment(3, false, false, false, false, true));
      assertEquals(Government.FEUDAL_BARONY, Faction.IRON_WARDENS.selectGovernment(3, false, false, false, false, false));
      assertEquals(Government.MONARCHY, Faction.IRON_WARDENS.selectGovernment(4, false, false, false, false, false));
   }

   @Test
   void governmentProfilesDriveTaxAndCrackdowns() {
      for (Government g : Government.values()) {
         assertEquals(g.allowsCrackdown(), g == Government.WARLORD || g == Government.FEUDAL_BARONY || g == Government.MONARCHY, g.name());
         assertTrue(g.strikeThreshold() >= 28 && g.strikeThreshold() <= 44, g.name());
         assertTrue(g.coupResistance() > 0.0 && g.coupResistance() < 1.0, g.name());
         assertTrue(!g.decreeName().isBlank() && !g.summary().isBlank(), g.name());
      }

      assertEquals(10, Government.COUNCIL.baseTaxRate());
      assertEquals(4, Government.ANARCHO_COMMUNE.baseTaxRate());
      assertEquals(18, Government.WARLORD.baseTaxRate());
      assertEquals(Government.COUNCIL, Government.fromString("not-a-government"));
      assertEquals(Government.COUNCIL, Government.fromString(null));
      assertEquals(Government.REPUBLIC, Government.fromString(" republic "));
   }

   @Test
   void warStateNormalizesThePairAndSwapsCasualties() {
      WarState war = new WarState(9L, 4L, 9L, 4L, 0, 5, 1, 0, 0, 1L, 0L);
      assertEquals(4L, war.firstPolityId());
      assertEquals(9L, war.secondPolityId());
      assertEquals(1, war.firstCasualties());
      assertEquals(5, war.secondCasualties());
   }

   @Test
   void warScoreIsSignedByAttackerAndClamped() {
      WarState war = new WarState(1L, 2L, 1L, 2L, 0, 0, 0, 0, 0, 1L, 0L);
      assertEquals(12, war.addScore(1L, 12).warScore());
      assertEquals(-12, war.addScore(2L, 12).warScore());
      assertEquals(200, war.addScore(1L, 500).warScore());
      assertEquals(-200, war.addScore(2L, 500).warScore());
      assertEquals(1L, war.addScore(1L, 12).leadingSide());
      assertEquals(2L, war.addScore(2L, 12).leadingSide());
      assertEquals(-1L, war.leadingSide());
      assertEquals(1, war.addCasualty(2L).secondCasualties());
      assertEquals(1, war.addBreach().breachedBlocks());
   }

   @Test
   void treatyExpiresOnlyWithANonZeroDeadline() {
      assertTrue(new Treaty(1L, 2L, Treaty.TRADE_PACT, 0L, 0L).active(5L));
      assertTrue(new Treaty(1L, 2L, Treaty.TRADE_PACT, 0L, 10L).active(5L));
      assertFalse(new Treaty(1L, 2L, Treaty.TRADE_PACT, 0L, 10L).active(10L));
      Treaty swapped = new Treaty(7L, 3L, Treaty.ALLIANCE, 0L, 0L);
      assertEquals(3L, swapped.firstPolityId());
      assertEquals(7L, swapped.secondPolityId());
   }

   @Test
   void tradeRouteMarksTransitAndAccumulatesDeliveredVolume() {
      TradeRoute route = new TradeRoute(1L, 1L, 2L, "food", 12, true, null, "IDLE", 0, 0L);
      UUID courier = UUID.randomUUID();
      TradeRoute transit = route.withDispatch(courier, 100L);
      assertEquals("IN_TRANSIT", transit.state());
      assertEquals(courier, transit.courierId());
      assertEquals(100L, transit.lastDispatchAt());
      TradeRoute done = transit.withCompleted(12, 200L);
      assertEquals("IDLE", done.state());
      assertNull(done.courierId());
      assertEquals(12, done.completedVolume());
      assertEquals(1000000, done.withCompleted(999999, 300L).completedVolume());
      assertEquals("RAIDED", route.withState("RAIDED", null).state());
   }

   @Test
   void matchResourcePrefersTheBiggestSurplusAndFallsBackToCompensation() {
      assertEquals("food", TradeRouteService.matchResource(40, 10, 10, 0, 10, 10, 10, 0, 22, 22));
      assertEquals("wood", TradeRouteService.matchResource(10, 60, 10, 0, 10, 10, 10, 0, 22, 22));
      assertEquals("iron", TradeRouteService.matchResource(10, 10, 10, 30, 10, 10, 10, 0, 22, 22));
      assertEquals("stone", TradeRouteService.matchResource(10, 10, 20, 0, 10, 10, 2, 0, 22, 22));
      assertNull(TradeRouteService.matchResource(10, 10, 10, 0, 10, 10, 10, 0, 22, 22));
   }

   @Test
   void treatyLedgerBlocksWarAndAmplifiesTradeTrust() {
      RelationsLedger ledger = new RelationsLedger(null);
      long now = System.currentTimeMillis();
      assertTrue(ledger.canDeclareWar(1L, 2L, now));

      ledger.loadTreaty(new Treaty(1L, 2L, Treaty.NON_AGGRESSION, now, now + 60000L));
      assertTrue(ledger.hasTreaty(2L, 1L, Treaty.NON_AGGRESSION));
      assertFalse(ledger.canDeclareWar(1L, 2L, now));
      assertEquals(1, ledger.treatiesOf(1L).size());

      assertEquals(2, ledger.tradeOffer(1L, 2L, 16).trust());
      assertEquals(16, ledger.tradeOffer(1L, 2L, 16).tradeVolume());

      ledger.loadTreaty(new Treaty(1L, 2L, Treaty.TRADE_PACT, now, 0L));
      assertEquals(4, ledger.tradeOffer(1L, 2L, 16).trust());

      ledger.loadTreaty(new Treaty(1L, 2L, Treaty.ALLIANCE, now, 0L));
      assertEquals(5, ledger.tradeOffer(1L, 2L, 16).trust());

      ledger.load(new Relation(3L, 4L, 10, 0, false, now + 60000L));
      assertFalse(ledger.canDeclareWar(3L, 4L, now));
      assertTrue(ledger.canDeclareWar(3L, 4L, now + 60000L));
   }

   @Test
   void rulerTraitRollsAreAlwaysValidCombinations() {
      for (int seed = 0; seed < 200; seed++) {
         for (Faction faction : Faction.values()) {
            List<RulerTrait> rolled = RulerTrait.rollTraits(seed, faction);
            assertTrue(RulerTrait.isValidCombination(rolled), seed + "/" + faction);
            assertTrue(rolled.size() >= 1 && rolled.size() <= 3);
         }
      }
   }

   @Test
   void restoreFromAnarchyNeedsPopulationFoodAndCooldown() {
      assertTrue(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, 600000L, 600000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(false, 5, 5, 12, 12, 600000L, 600000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 4, 5, 12, 12, 600000L, 600000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 11, 12, 600000L, 600000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, 599999L, 600000L));
   }

   @Test
   void treatyRelationClampsTrustToHostileAndStartsPeaceCooldown() {
      RelationsLedger ledger = new RelationsLedger(null);
      long now = System.currentTimeMillis();
      ledger.load(new Relation(1L, 2L, 80, 12, false));
      Relation treaty = ledger.treatyRelation(1L, 2L, now + 60000L);
      assertEquals(-40, treaty.trust());
      assertEquals(12, treaty.tradeVolume());
      assertFalse(treaty.atWar());
      assertEquals(now + 60000L, treaty.peaceCooldownUntil());
      assertEquals("HOSTILE", treaty.state());
      Relation hostile = new RelationsLedger(null).treatyRelation(3L, 4L, 0L);
      assertEquals(-40, hostile.trust());
   }
}
