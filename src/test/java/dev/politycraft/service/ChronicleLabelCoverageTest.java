package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ChronicleLabelCoverageTest {
   private static final Pattern STATIC_LOG_EVENT = Pattern.compile("logEvent\\s*\\(\\s*[^\",]+,\\s*\"([A-Z][A-Z0-9_]*)\"");

   @Test
   void everyStaticallyEmittedEventCodeHasAChronicleLabel() throws IOException {
      Path root = Path.of("src", "main", "java");
      assertTrue(Files.isDirectory(root), "expected source root " + root.toAbsolutePath());
      Set<String> codes = new TreeSet<>();
      try (Stream<Path> files = Files.walk(root)) {
         for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
            Matcher m = STATIC_LOG_EVENT.matcher(Files.readString(file));
            while (m.find()) {
               String code = m.group(1);
               if (!code.endsWith("_")) {
                  codes.add(code);
               }
            }
         }
      }
      assertTrue(codes.size() >= 100, "expected at least 100 static event codes, found " + codes.size());
      for (String code : codes) {
         assertNotEquals(code.replace('_', ' '), ChronicleService.describeCode(code), "missing describeCode label for " + code);
      }
   }

   @Test
   void dynamicElectionAndPeaceCodesHaveChronicleLabels() {
      String[] codes = {
         "ELECTION_INITIAL_TERM",
         "ELECTION_TERM_EXPIRY",
         "ELECTION_COUP",
         "ELECTION_EMERGENCY",
         "ELECTION_SUCCESSION",
         "ELECTION_RESIGNED",
         "ELECTION_RECALL",
         "ELECTION_ADMIN",
         "PEACE_PARLEY",
         "PEACE_EXHAUSTION",
         "PEACE_ADMIN",
         "PEACE_PROTEST_PEACE"
      };
      for (String code : codes) {
         assertNotEquals(code.replace('_', ' '), ChronicleService.describeCode(code), "missing describeCode label for " + code);
      }
   }
}
