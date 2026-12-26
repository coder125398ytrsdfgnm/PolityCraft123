package dev.politycraft.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class CommandSurfaceParityTest {
   private static final Path COMMAND = Path.of("src", "main", "java", "command", "PolityCommand.java");
   private static final Path PLUGIN_YML = Path.of("src", "main", "resources", "plugin.yml");
   private static final Pattern QUOTED_WORD = Pattern.compile("\"([a-z]+)\"");

   @Test
   void pluginUsageListsEveryRoutedPlayerSubcommand() throws IOException {
      String source = Files.readString(COMMAND, StandardCharsets.UTF_8);
      Set<String> routed = routedPlayerSubcommands(source);
      Set<String> usage = usageTokens(Files.readString(PLUGIN_YML, StandardCharsets.UTF_8));
      assertFalse(routed.isEmpty(), "router cases found");
      assertTrue(usage.containsAll(routed), "plugin.yml usage missing routed subcommands: " + difference(routed, usage));
      assertEquals(Set.of("admin"), difference(usage, routed), "plugin.yml usage lists extra subcommands besides admin");
   }

   @Test
   void rootTabCompletionListsEveryRoutedPlayerSubcommand() throws IOException {
      String source = Files.readString(COMMAND, StandardCharsets.UTF_8);
      Set<String> routed = routedPlayerSubcommands(source);
      Set<String> tabbed = quotedWords(section(source, "List<String> root = new ArrayList<>(", "if (sender.hasPermission"));
      assertEquals(routed, tabbed, "root tab completion must list exactly the routed player subcommands");
   }

   @Test
   void adminSwitchMatchesAdminTabCompletion() throws IOException {
      String source = Files.readString(COMMAND, StandardCharsets.UTF_8);
      Set<String> dispatched = adminCases(source);
      String adminTab = section(source, "args.length == 2 && args[0].equalsIgnoreCase(\"admin\")", "args.length == 3");
      Set<String> tabbed = quotedWords(listOfBlock(adminTab));
      assertEquals(dispatched, tabbed, "admin tab completion must list exactly the dispatched admin subcommands");
   }

   @Test
   void adminHelpMentionsEveryAdminSubcommand() throws IOException {
      String source = Files.readString(COMMAND, StandardCharsets.UTF_8);
      Set<String> dispatched = adminCases(source);
      String help = section(source, "=== PolityCraft Admin ===", "switch (args[1]");
      for (String sub : dispatched) {
         assertTrue(
            Pattern.compile("\\b" + Pattern.quote(sub) + "\\b").matcher(help).find(),
            "admin help block does not mention subcommand '" + sub + "'"
         );
      }
   }

   private static Set<String> routedPlayerSubcommands(String source) {
      Set<String> routed = quotedWords(section(source, "public boolean onCommand", "private void appease"));
      routed.remove("admin");
      return routed;
   }

   private static Set<String> adminCases(String source) {
      return quotedWords(section(source, "switch (args[1]", "private void adminBridge"));
   }

   private static Set<String> usageTokens(String yaml) {
      Matcher line = Pattern.compile("(?m)^\\s*usage:\\s*(.+)$").matcher(yaml);
      assertTrue(line.find(), "plugin.yml has a usage line");
      String usage = line.group(1);
      int start = usage.indexOf('<');
      int end = usage.lastIndexOf('>');
      assertTrue(start >= 0 && end > start, "plugin.yml usage lists subcommands in <...>");
      Set<String> tokens = new TreeSet<>();
      for (String part : usage.substring(start + 1, end).split("\\|")) {
         String token = part.trim();
         if (!token.isEmpty()) {
            tokens.add(token);
         }
      }
      return tokens;
   }

   private static Set<String> quotedWords(String text) {
      Set<String> out = new TreeSet<>();
      Matcher m = QUOTED_WORD.matcher(text);
      while (m.find()) {
         out.add(m.group(1));
      }
      return out;
   }

   private static Set<String> difference(Set<String> left, Set<String> right) {
      Set<String> out = new TreeSet<>(left);
      out.removeAll(right);
      return out;
   }

   private static String listOfBlock(String text) {
      int start = text.indexOf("List.of(");
      if (start < 0) {
         throw new AssertionError("List.of( not found");
      }
      int depth = 0;
      for (int i = start + "List.of".length(); i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '(') {
            depth++;
         } else if (c == ')') {
            depth--;
            if (depth == 0) {
               return text.substring(start, i + 1);
            }
         }
      }
      throw new AssertionError("List.of( block is not closed");
   }

   private static String section(String source, String from, String to) {
      int start = source.indexOf(from);
      if (start < 0) {
         throw new AssertionError("marker not found: " + from);
      }
      int end = source.indexOf(to, start + from.length());
      if (end < 0) {
         throw new AssertionError("marker not found after " + from + ": " + to);
      }
      return source.substring(start, end);
   }
}
