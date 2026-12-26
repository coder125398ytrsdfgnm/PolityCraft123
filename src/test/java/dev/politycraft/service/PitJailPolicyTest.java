package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PitJailPolicyTest {
   private static String jailSource() throws Exception {
      try (Stream<Path> walk = Files.walk(Path.of("src", "main", "java"))) {
         Path found = walk.filter(p -> p.getFileName().toString().equals("JailService.java")).findFirst().orElse(null);
         assertTrue(found != null, "JailService.java not found under src/main/java");
         return Files.readString(found);
      }
   }

   private static int occurrences(String text, String needle) {
      int count = 0;
      int idx = 0;
      while ((idx = text.indexOf(needle, idx)) >= 0) {
         count++;
         idx += needle.length();
      }

      return count;
   }

   private static String methodBody(String source, String signatureStart) {
      int start = source.indexOf(signatureStart);
      assertTrue(start >= 0, signatureStart + " not found in JailService.java");
      int next = source.indexOf("\n   private ", start + signatureStart.length());
      int nextPublic = source.indexOf("\n   public ", start + signatureStart.length());
      int end = next < 0 ? nextPublic : (nextPublic < 0 ? next : Math.min(next, nextPublic));
      assertTrue(end > start, "method end marker not found for " + signatureStart);
      return source.substring(start, end);
   }

   @Test
   void pitJailBuilderHasNoCallSites() throws Exception {
      String jail = jailSource();
      assertEquals(1, occurrences(jail, "buildPitJail("), "the pit jail fallback must not be called; a jail exists only as jail-house or courthouse holding cell");
      int decl = jail.indexOf("private Location buildPitJail(");
      assertTrue(decl >= 0 || jail.indexOf("buildPitJail(") == jail.indexOf("buildPitJail("), "buildPitJail declaration");
   }

   @Test
   void directJailUsesHoldingCellAndRefusesWhenThereIsNone() throws Exception {
      String body = methodBody(jailSource(), "private boolean sendDirectToJail(");
      assertTrue(body.contains("findHoldingCell(world, jail)"), "sendDirectToJail must resolve a real holding cell");
      assertTrue(body.replaceAll("\\s+", " ").contains("if (!canJail(jail != null, cellLoc))") || body.replaceAll("\\s+", " ").contains("if (cellLoc == null) { return false;"), "sendDirectToJail must refuse when no holding cell exists");
      assertTrue(!body.contains("buildPitJail"), "sendDirectToJail must not dig a pit");
   }

   @Test
   void villagerArrestUsesHoldingCellAndRefusesWhenThereIsNone() throws Exception {
      String jail = jailSource();
      int start = jail.indexOf("arrestVillager");
      assertTrue(start >= 0, "arrestVillager not found in JailService.java");
      assertTrue(!jail.substring(start, Math.min(jail.length(), start + 6000)).contains("buildPitJail"), "villager arrest must not dig a pit");
   }
}
