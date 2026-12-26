package dev.politycraft;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SourceHygieneTest {
   private static final Path SOURCE_ROOT = Path.of("src/main/java");
   private static final List<String> MARKERS = List.of("TODO", "FIXME", "XXX", "HACK");
   private static final List<String> DIAGNOSTICS = List.of("System.out.", "System.err.", "printStackTrace(");
   private static final List<String> BANNED_TEXT = List.of(
      "want your head",
      "Fair Rule Now",
      "Justice for all",
      "you may walk free",
      "literary volume",
      "reparations desk",
      "Town has fallen",
      "Fire Brigade",
      "Lawful peace",
      "New child born to",
      "Pioneer settled",
      "Traveler settled",
      "wed at the chapel",
      "Market +1 Goods",
      "Restore order!",
      "See Archive",
      "barter at this stall"
   );

   private static List<Path> sources() throws IOException {
      try (Stream<Path> stream = Files.walk(SOURCE_ROOT)) {
         return stream.filter(p -> p.toString().endsWith(".java")).toList();
      }
   }

   @Test
   void noStubMarkersInSource() throws IOException {
      List<String> hits = new ArrayList<>();
      for (Path path : sources()) {
         List<String> lines = Files.readAllLines(path);
         for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            for (String marker : MARKERS) {
               if (Pattern.compile("\\b" + marker + "\\b").matcher(line).find()) {
                  hits.add(path + ":" + (i + 1) + " " + line.trim());
               }
            }
         }
      }
      assertTrue(hits.isEmpty(), "stub markers in source: " + hits);
   }

   @Test
   void noConsoleDiagnosticsInSource() throws IOException {
      List<String> hits = new ArrayList<>();
      for (Path path : sources()) {
         List<String> lines = Files.readAllLines(path);
         for (int i = 0; i < lines.size(); i++) {
            for (String token : DIAGNOSTICS) {
               if (lines.get(i).contains(token)) {
                  hits.add(path + ":" + (i + 1));
               }
            }
         }
      }
      assertTrue(hits.isEmpty(), "console diagnostics in source: " + hits);
   }

   @Test
   void noVetoedNarrativeTextInSource() throws IOException {
      List<String> hits = new ArrayList<>();
      for (Path path : sources()) {
         String text = Files.readString(path);
         for (String phrase : BANNED_TEXT) {
            if (text.contains(phrase)) {
               hits.add(path + " -> " + phrase);
            }
         }
      }
      assertTrue(hits.isEmpty(), "vetoed narrative text in source: " + hits);
   }

   @Test
   void pluginUsageCoversEveryPlayerSubcommand() throws IOException {
      String plugin = Files.readString(Path.of("src/main/java/command/PolityCommand.java"));
      int start = plugin.indexOf("public boolean onCommand");
      int end = plugin.indexOf("private void appease(", start);
      assertTrue(start >= 0 && end > start, "onCommand dispatch found");
      String dispatch = plugin.substring(start, end);
      Set<String> tokens = new TreeSet<>();
      Matcher matcher = Pattern.compile("case \"([a-z]+)\":").matcher(dispatch);
      while (matcher.find()) {
         tokens.add(matcher.group(1));
      }
      assertFalse(tokens.isEmpty(), "player subcommands parsed");

      String yml = Files.readString(Path.of("src/main/resources/plugin.yml"));
      Matcher usage = Pattern.compile("(?m)^\\s*usage:\\s*/polity <([^>]+)>").matcher(yml);
      assertTrue(usage.find(), "plugin.yml usage line parsed");
      Set<String> listed = new TreeSet<>();
      for (String token : usage.group(1).split("\\|")) {
         listed.add(token.trim().toLowerCase(Locale.ROOT));
      }
      Set<String> missing = new TreeSet<>(tokens);
      missing.removeAll(listed);
      assertTrue(missing.isEmpty(), "subcommands missing from plugin.yml usage: " + missing);
      assertTrue(listed.contains("admin"), "plugin.yml usage lists admin");
   }
}
