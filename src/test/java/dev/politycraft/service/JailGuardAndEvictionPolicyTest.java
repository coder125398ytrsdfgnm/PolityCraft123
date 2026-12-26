package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class JailGuardAndEvictionPolicyTest {
   private static String jailSource() throws Exception {
      try (Stream<Path> walk = Files.walk(Path.of("src", "main", "java"))) {
         Path found = walk.filter(p -> p.getFileName().toString().equals("JailService.java")).findFirst().orElse(null);
         assertTrue(found != null, "JailService.java not found under src/main/java");
         return Files.readString(found);
      }
   }

   private static String section(String jail, String signature) {
      int start = jail.indexOf(signature);
      assertTrue(start >= 0, signature + " not found in JailService.java");
      int nextPrivate = jail.indexOf("\n   private ", start + signature.length());
      int nextPublic = jail.indexOf("\n   public ", start + signature.length());
      int end = nextPrivate < 0 ? nextPublic : (nextPublic < 0 ? nextPrivate : Math.min(nextPrivate, nextPublic));
      assertTrue(end > start, "end marker not found for " + signature);
      return jail.substring(start, end);
   }

   @Test
   void pitWatchSpotIsOutsideThePitAndWalkable() throws Exception {
      String body = section(jailSource(), "public Location activePitWatchSpot(");
      assertTrue(body.contains("int[][] outsideOffsets = new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}"), "watch spot candidates must sit outside the pit block");
      assertTrue(body.contains("below.getType().isSolid()"), "watch spot must have solid ground under it");
      assertTrue(body.contains("feet.isPassable()") && body.contains("head.isPassable()"), "watch spot must be walkable (feet and head passable)");
      assertTrue(body.contains("return null;"), "activePitWatchSpot must return null when no walkable outside spot exists");
   }

   @Test
   void noWatchSpotMeansNoPitWarden() throws Exception {
      String body = section(jailSource(), "public boolean isDesignatedPitWarden(");
      int guard = body.indexOf("if (pitWatch == null)");
      assertTrue(guard >= 0, "isDesignatedPitWarden must check the watch spot");
      String after = body.substring(guard, Math.min(body.length(), guard + 120));
      assertTrue(after.contains("this.pitWardens.remove(polityId)"), "no watch spot must clear the pit warden");
      assertTrue(after.contains("return false;"), "no watch spot must not designate a warden");
   }

   @Test
   void nonPrisonerPlayersInsideThePitAreEjected() throws Exception {
      String body = section(jailSource(), "private void ejectNonPrisonerPlayers(");
      assertTrue(body.contains("this.jailed.containsKey(id)"), "jailed players must be kept inside the pit");
      assertTrue(body.contains("isInsidePitInterior("), "ejection must be scoped to the pit interior");
      assertTrue(body.contains("this.pitEscapeStepTarget(loc)") && body.contains("player.teleport(outside)"), "non-prisoner players inside a pit must be moved out");
   }

   @Test
   void nonPrisonerVillagersInsideThePitAreEvictedOutside() throws Exception {
      String body = section(jailSource(), "private void evictNonPrisonersFromPit(");
      assertTrue(body.contains("!this.jailed.containsKey(id) && !this.npcJailed.containsKey(id)"), "only non-prisoners may be evicted");
      assertTrue(body.contains("{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}"), "eviction exit must be at least 3 blocks outside the pit");
      assertTrue(body.contains("le.teleport(exit)"), "evicted villagers must be teleported out");
      assertTrue(body.contains("feet.isPassable()") && body.contains("head.isPassable()"), "eviction exit must be walkable");
   }

   @Test
   void jailTickEjectsNonPrisonerPlayers() throws Exception {
      assertTrue(jailSource().contains("this.ejectNonPrisonerPlayers();"), "JailService tick must run the non-prisoner ejection");
   }
}
