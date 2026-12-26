package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.Faction;
import dev.politycraft.model.FactionState;
import dev.politycraft.model.Government;
import dev.politycraft.model.OffenseType;
import dev.politycraft.model.Relation;
import dev.politycraft.model.RoadStandard;
import dev.politycraft.model.SettlementTier;
import dev.politycraft.model.Treaty;
import dev.politycraft.model.WarState;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PoliticsWarCrimeTradeTest {
   @Test
   void approvalDeltaRewardsFoodAndStabilityAndPunishesTaxCrimeAndUnrest() {
      assertEquals(2, PoliticsService.calculateApprovalDelta(16, 55, 30, 0, 100L, 5, false, false, false, false, false));
      assertEquals(1, PoliticsService.calculateApprovalDelta(8, 40, 45, 0, 100L, 5, false, false, false, false, false));
      assertEquals(-2, PoliticsService.calculateApprovalDelta(3, 10, 10, 0, 100L, 5, false, false, false, false, false));
      assertEquals(0, PoliticsService.calculateApprovalDelta(20, 60, 10, 0, 100L, 18, false, false, false, false, false));
      assertEquals(-1, PoliticsService.calculateApprovalDelta(20, 60, 10, 5, 100L, 5, false, false, false, false, false));
      assertEquals(0, PoliticsService.calculateApprovalDelta(20, 60, 45, 0, 100L, 5, true, false, false, false, false));
   }

   @Test
   void rulerTraitsAndEmptyTreasuryModifyApprovalDelta() {
      assertEquals(4, PoliticsService.calculateApprovalDelta(20, 60, 10, 0, 100L, 5, false, false, true, false, false));
      assertEquals(4, PoliticsService.calculateApprovalDelta(20, 60, 10, 0, 100L, 5, false, false, false, false, true));
      assertEquals(3, PoliticsService.calculateApprovalDelta(20, 50, 10, 0, 100L, 5, false, true, false, false, false));
      assertEquals(0, PoliticsService.calculateApprovalDelta(20, 40, 10, 0, 100L, 5, false, false, false, true, false));
      assertEquals(1, PoliticsService.calculateApprovalDelta(20, 60, 10, 0, 0L, 15, false, false, false, false, false));
   }

   @Test
   void protestAndRiotGatesRequirePopulationTierApprovalUnrestAndStability() {
      assertTrue(PoliticsService.canProtest(6, 6, 30, 30, 0));
      assertTrue(PoliticsService.canProtest(6, 6, 90, 30, 78));
      assertFalse(PoliticsService.canProtest(5, 6, 0, 30, 99));
      assertFalse(PoliticsService.canProtest(6, 6, 31, 30, 77));
      assertTrue(PoliticsService.canRiot(8, 8, 2, 20, 68, 32));
      assertTrue(PoliticsService.canRiot(8, 8, 1, 20, 68, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 21, 68, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 20, 67, 32));
      assertFalse(PoliticsService.canRiot(8, 8, 2, 20, 68, 33));
   }

   @Test
   void anarchyRequiresNoLeaderLowStabilityHighUnrestAndLowApproval() {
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
   void comebackFromAnarchyRequiresRuinedPopulationFoodAndCooldown() {
      assertTrue(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, 600_000L, 600_000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(false, 5, 5, 12, 12, 600_000L, 600_000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 4, 5, 12, 12, 600_000L, 600_000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 11, 12, 600_000L, 600_000L));
      assertFalse(PoliticsService.canRestoreFromAnarchy(true, 5, 5, 12, 12, 599_999L, 600_000L));
   }

   @Test
   void protestDemandPriorityFoodThenWarThenTaxThenTradeThenFairRule() {
      assertEquals(PoliticsService.ProtestDemand.FEED_TOWN, PoliticsService.pickProtestDemand(11, 20, true, false, 0));
      assertEquals(PoliticsService.ProtestDemand.END_WAR, PoliticsService.pickProtestDemand(12, 20, true, false, 0));
      assertEquals(PoliticsService.ProtestDemand.CUT_TAXES, PoliticsService.pickProtestDemand(12, 15, false, false, 0));
      assertEquals(PoliticsService.ProtestDemand.OPEN_TRADE, PoliticsService.pickProtestDemand(12, 14, false, false, 0));
      assertEquals(PoliticsService.ProtestDemand.FAIR_RULE, PoliticsService.pickProtestDemand(12, 14, false, true, 0));
   }

   @Test
   void factionDriftWeightsWardensInUnrestAndMerchantsInPeacefulTrade() {
      FactionState start = FactionState.initial(1L);
      FactionState calm = PoliticsService.driftFactions(start, 24, 10, 65, 0, false, 0);
      assertEquals(51, calm.civicCouncil());
      assertEquals(29, calm.merchantCompact());
      assertEquals(20, calm.ironWardens());
      assertEquals(Faction.CIVIC_COUNCIL, calm.dominant());
      FactionState tense = PoliticsService.driftFactions(start, 24, 35, 65, 5, false, 0);
      assertEquals(49, tense.civicCouncil());
      assertEquals(30, tense.merchantCompact());
      assertEquals(21, tense.ironWardens());
      FactionState famine = PoliticsService.driftFactions(start, 9, 10, 65, 0, false, 0);
      assertEquals(48, famine.civicCouncil());
      assertEquals(30, famine.merchantCompact());
      assertEquals(22, famine.ironWardens());
      assertEquals(100, famine.civicCouncil() + famine.merchantCompact() + famine.ironWardens());
   }

   @Test
   void voteTallyWeightsRoleBlocsAndWarMood() {
      FactionState start = FactionState.initial(1L);
      PoliticsService.VoteResult peace = PoliticsService.tallyVotes(start, 2, 1, 2, 0, 1, 20, 10, false);
      assertEquals(Faction.CIVIC_COUNCIL, peace.winner());
      assertEquals(74, peace.civicVotes());
      assertEquals(60, peace.merchantVotes());
      assertEquals(20, peace.wardenVotes());
      PoliticsService.VoteResult war = PoliticsService.tallyVotes(start, 0, 0, 0, 2, 0, 0, 45, true);
      assertEquals(Faction.IRON_WARDENS, war.winner());
      assertEquals(50, war.civicVotes());
      assertEquals(22, war.merchantVotes());
      assertEquals(64, war.wardenVotes());
   }

   @Test
   void factionAndTraitsSelectGovernment() {
      assertEquals(Government.THEOCRACY, Faction.CIVIC_COUNCIL.selectGovernment(2, true, false, false, false, false));
      assertEquals(Government.ANARCHO_COMMUNE, Faction.CIVIC_COUNCIL.selectGovernment(2, false, true, false, false, false));
      assertEquals(Government.REPUBLIC, Faction.CIVIC_COUNCIL.selectGovernment(3, false, true, false, false, false));
      assertEquals(Government.MONARCHY, Faction.CIVIC_COUNCIL.selectGovernment(5, false, false, false, false, false));
      assertEquals(Government.COUNCIL, Faction.CIVIC_COUNCIL.selectGovernment(1, false, false, false, false, false));
      assertEquals(Government.MERCHANT_GUILD, Faction.MERCHANT_COMPACT.selectGovernment(5, false, false, false, false, false));
      assertEquals(Government.REPUBLIC, Faction.MERCHANT_COMPACT.selectGovernment(4, false, true, false, false, false));
      assertEquals(Government.WARLORD, Faction.IRON_WARDENS.selectGovernment(5, false, false, false, false, true));
      assertEquals(Government.FEUDAL_BARONY, Faction.IRON_WARDENS.selectGovernment(3, false, false, false, false, false));
      assertEquals(Government.MONARCHY, Faction.IRON_WARDENS.selectGovernment(4, false, false, false, false, false));
   }

   @Test
   void warScoreIsSignedFromAttackerPerspectiveAndClamped() {
      WarState war = new WarState(1L, 2L, 1L, 2L, 0, 0, 0, 0, 0, 0L, 0L);
      assertEquals(12, war.addScore(1L, 12).warScore());
      assertEquals(-12, war.addScore(2L, 12).warScore());
      assertEquals(-200, war.addScore(2L, 9999).warScore());
      assertEquals(200, war.addScore(1L, 9999).warScore());
      assertEquals(1L, war.addScore(1L, 5).leadingSide());
      assertEquals(2L, war.addScore(2L, 5).leadingSide());
      assertEquals(-1L, war.leadingSide());
      assertEquals(1, war.addBreach().breachedBlocks());
      assertEquals(0, war.addScore(1L, 5).breachedBlocks());
   }

   @Test
   void warCasualtiesFollowPolityNotAttackerOrder() {
      WarState war = new WarState(5L, 9L, 9L, 5L, 0, 0, 0, 0, 0, 0L, 0L);
      WarState afterFirst = war.addCasualty(5L);
      assertEquals(1, afterFirst.firstCasualties());
      assertEquals(0, afterFirst.secondCasualties());
      WarState afterSecond = afterFirst.addCasualty(9L);
      assertEquals(1, afterSecond.firstCasualties());
      assertEquals(1, afterSecond.secondCasualties());
   }

   @Test
   void tradeResourceMatchingPrefersLargestSurplusOverDeficitThenCompromiseRule() {
      assertEquals("wood", TradeRouteService.matchResource(10, 30, 5, 0, 5, 5, 5, 0, 22, 22));
      assertEquals("iron", TradeRouteService.matchResource(10, 12, 5, 24, 10, 5, 5, 10, 22, 22));
      assertEquals("food", TradeRouteService.matchResource(18, 5, 5, 0, 6, 5, 5, 0, 22, 22));
      assertEquals(null, TradeRouteService.matchResource(10, 10, 10, 10, 10, 10, 10, 10, 22, 22));
      assertEquals(null, TradeRouteService.matchResource(0, 0, 0, 0, 30, 30, 30, 30, 22, 22));
   }

   @Test
   void relationNormalizesPairOrderClampsTrustAndLabelsState() {
      Relation relation = new Relation(9L, 4L, 150, 0, false);
      assertEquals(4L, relation.firstPolityId());
      assertEquals(9L, relation.secondPolityId());
      assertEquals(100, relation.trust());
      assertEquals("ALLIED", relation.state());
      assertEquals("TRADING", new Relation(1L, 2L, 30, 0, false).state());
      assertEquals("NEUTRAL", new Relation(1L, 2L, 0, 0, false).state());
      assertEquals("HOSTILE", new Relation(1L, 2L, -40, 0, false).state());
      assertEquals("WAR", new Relation(1L, 2L, 100, 0, true).state());
   }

   @Test
   void treatyNormalizesPairOrderAndExpiresAtTimestamp() {
      Treaty treaty = new Treaty(8L, 3L, Treaty.TRADE_PACT, 100L, 500L);
      assertEquals(3L, treaty.firstPolityId());
      assertEquals(8L, treaty.secondPolityId());
      assertTrue(treaty.active(499L));
      assertFalse(treaty.active(500L));
      assertTrue(new Treaty(1L, 2L, Treaty.ALLIANCE, 0L, 0L).active(Long.MAX_VALUE));
   }

   @Test
   void relationsLedgerTreatiesGateWarAndTradeTrustGainsScaleWithPacts() {
      RelationsLedger ledger = new RelationsLedger(null);
      ledger.load(new Relation(1L, 2L, 30, 0, false, 0L));
      assertEquals(30, ledger.get(1L, 2L).trust());
      assertTrue(ledger.canDeclareWar(1L, 2L, 1000L));
      ledger.loadTreaty(new Treaty(1L, 2L, Treaty.NON_AGGRESSION, 0L, Long.MAX_VALUE / 2));
      assertFalse(ledger.canDeclareWar(1L, 2L, 1000L));
      ledger.load(new Relation(1L, 3L, 0, 0, false, 9000L));
      assertFalse(ledger.canDeclareWar(1L, 3L, 1000L));
      assertTrue(ledger.canDeclareWar(1L, 3L, 9000L));
      ledger.load(new Relation(4L, 5L, 30, 0, false, 0L));
      int plainGain = ledger.tradeOffer(4L, 5L, 16).trust() - 30;
      assertEquals(2, plainGain);
      ledger.loadTreaty(new Treaty(4L, 5L, Treaty.TRADE_PACT, 0L, Long.MAX_VALUE / 2));
      int pactGain = ledger.tradeOffer(4L, 5L, 16).trust() - 30;
      assertEquals(4, pactGain);
      ledger.loadTreaty(new Treaty(4L, 5L, Treaty.ALLIANCE, 0L, Long.MAX_VALUE / 2));
      int alliedGain = ledger.tradeOffer(4L, 5L, 16).trust() - 30;
      assertEquals(5, alliedGain);
      ledger.load(new Relation(4L, 5L, 30, 0, true, 0L));
      boolean blocked = false;

      try {
         ledger.tradeOffer(4L, 5L, 16);
      } catch (IllegalStateException expected) {
         blocked = true;
      }

      assertTrue(blocked);
   }

   @Test
   void peaceTreatyRelationDropsTrustBelowFortyAndStartsCooldown() {
      RelationsLedger ledger = new RelationsLedger(null);
      ledger.load(new Relation(1L, 2L, 80, 0, true, 0L));
      Relation treaty = ledger.treatyRelation(2L, 1L, 9000L);
      assertEquals(-40, treaty.trust());
      assertFalse(treaty.atWar());
      assertEquals(9000L, treaty.peaceCooldownUntil());
   }

   @Test
   void offenseTypesCarryHeatJailAndImmediateJailSet() {
      assertEquals(1, OffenseType.LOITERING.heat());
      assertEquals(8, OffenseType.REGICIDE.heat());
      assertTrue(OffenseType.LOITERING.arrestable());
      assertFalse(OffenseType.ARSON.arrestable());
      assertTrue(OffenseType.INVOLUNTARY_MANSLAUGHTER.requiresImmediateJail());
      assertTrue(OffenseType.MANSLAUGHTER.requiresImmediateJail());
      assertTrue(OffenseType.JAILBREAK.requiresImmediateJail());
      assertTrue(OffenseType.CHRONICLE_THEFT.requiresImmediateJail());
      assertTrue(OffenseType.REGICIDE.requiresImmediateJail());
      assertFalse(OffenseType.ARSON.requiresImmediateJail());
      assertTrue(OffenseType.ARSON.isReparable());
      assertTrue(OffenseType.ROBBERY.isReparable());
      Map<OffenseType, Integer> sample = Map.of(OffenseType.LOITERING, 3, OffenseType.ROBBERY, 1);
      assertEquals(3, sample.get(OffenseType.LOITERING));
      assertTrue(List.of(OffenseType.values()).size() >= 20);
   }

   @Test
   void jailBailRulesAndSentenceFormula() {
      assertTrue(JailService.isBailableCharges("Petty Theft x1"));
      assertFalse(JailService.isBailableCharges("Regicide x1"));
      assertFalse(JailService.isBailableCharges("Manslaughter x1"));
      assertFalse(JailService.isBailableCharges("Arson x1"));
      assertFalse(JailService.isBailableCharges("Jailbreak x1"));
      assertEquals(4, JailService.bailCostForSeconds(0L));
      assertEquals(6, JailService.bailCostForSeconds(30L));
      assertEquals(32, JailService.bailCostForSeconds(10_000L));
      assertEquals(25L, JailService.sentenceSeconds(25L, 0, 0L, false));
      assertEquals(75L, JailService.sentenceSeconds(25L, 5, 0L, false));
      assertEquals(150L, JailService.sentenceSeconds(25L, 0, 150L, false));
      assertEquals(300L, JailService.sentenceSeconds(25L, 0, 150L, true));
      assertEquals(900L, JailService.sentenceSeconds(25L, 50, 0L, true));
      assertEquals(10L, JailService.sentenceSeconds(1L, 0, 0L, false));
   }

   @Test
   void breachHitKeysArePairScopedSoOnePeaceKeepsOtherWarsProgress() {
      java.util.UUID world = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
      String warA = WarfareService.breachHitKey(1L, 2L, world, 10, 64, 20);
      String warB = WarfareService.breachHitKey(1L, 3L, world, 10, 64, 20);
      assertEquals(warA, WarfareService.breachHitKey(2L, 1L, world, 10, 64, 20));
      assertTrue(WarfareService.breachKeyBelongsToPair(warA, WarfareService.pairKey(1L, 2L)));
      assertFalse(WarfareService.breachKeyBelongsToPair(warB, WarfareService.pairKey(1L, 2L)));
      assertTrue(WarfareService.breachKeyBelongsToPair(warB, WarfareService.pairKey(3L, 1L)));
      assertFalse(WarfareService.breachKeyBelongsToPair(warA, "1:20"));
   }

   @Test
   void wearinessStepScalesWithScoreAndIsCappedAtThree() {
      assertEquals(1, WarfareService.wearinessStep(0));
      assertEquals(1, WarfareService.wearinessStep(-49));
      assertEquals(2, WarfareService.wearinessStep(50));
      assertEquals(2, WarfareService.wearinessStep(-99));
      assertEquals(3, WarfareService.wearinessStep(100));
      assertEquals(3, WarfareService.wearinessStep(-200));
   }

   @Test
   void jailPitRescueCoversVillagersAndGuardGolemsOnly() {
      assertTrue(JailService.isPitRescuable("Villager"));
      assertTrue(JailService.isPitRescuable("IronGolem"));
      assertFalse(JailService.isPitRescuable("Player"));
      assertFalse(JailService.isPitRescuable("Sheep"));
      assertFalse(JailService.isPitRescuable(null));
   }

   @Test
   void roadStandardGatesModernizationByTierCoinsAndCleanColumns() {
      assertFalse(RoadStandard.tierAllowsModernization(SettlementTier.SETTLEMENT));
      assertTrue(RoadStandard.tierAllowsModernization(SettlementTier.TOWN));
      assertEquals(20L, RoadStandard.modernizationCost(10));
      assertEquals(5, RoadStandard.affordableTiles(11L));
      assertFalse(RoadStandard.canModernize(SettlementTier.SETTLEMENT, 1000L, 10));
      assertFalse(RoadStandard.canModernize(SettlementTier.TOWN, 19L, 10));
      assertTrue(RoadStandard.canModernize(SettlementTier.TOWN, 20L, 10));
      assertFalse(RoadStandard.stepIsSteep(64, 65));
      assertTrue(RoadStandard.stepIsSteep(64, 66));
      assertTrue(RoadStandard.isCleanColumn(RoadStandard.dirtSurface(), org.bukkit.Material.AIR, true, false, false));
      assertFalse(RoadStandard.isCleanColumn(RoadStandard.dirtSurface(), org.bukkit.Material.AIR, true, false, true));
      assertFalse(RoadStandard.isCleanColumn(org.bukkit.Material.STONE, org.bukkit.Material.AIR, true, false, false));
      assertEquals(org.bukkit.Material.DIRT_PATH, RoadStandard.dirtSurface());
      assertEquals(org.bukkit.Material.STONE_BRICKS, RoadStandard.stoneSurface());
      assertTrue(RoadStandard.canModernizeTile(SettlementTier.TOWN, 10L, 5, true, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.TOWN, 10L, 5, false, true, true));
      assertFalse(RoadStandard.canModernizeTile(SettlementTier.SETTLEMENT, 10L, 5, true, true, true));
      assertFalse(RoadStandard.isContinuous(0));
      assertTrue(RoadStandard.isContinuous(1));
      assertFalse(RoadStandard.isBuildingFootprint("gatehouse"));
      assertTrue(RoadStandard.isBuildingFootprint("jail-house"));
   }
}
