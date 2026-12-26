package dev.politycraft;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ConfigParityTest {
   private static final Path CONFIG = Path.of("src", "main", "resources", "config.yml");
   private static final Path SOURCES = Path.of("src", "main", "java");
   private static final Pattern READ = Pattern.compile("getConfig\\(\\)\\s*\\.\\s*get(Boolean|Int|Long|Double)\\s*\\(\\s*\"([^\"]+)\"");

   @Test
   void everyKeyReadByCodeExistsInConfigAndEveryConfigKeyIsRead() throws IOException {
      YamlConfiguration yaml = new YamlConfiguration();

      try {
         yaml.loadFromString(Files.readString(CONFIG, StandardCharsets.UTF_8));
      } catch (Exception exception) {
         throw new AssertionError("config.yml is not valid YAML: " + exception.getMessage(), exception);
      }

      Set<String> configKeys = new TreeSet<>();
      collectLeaves(yaml, "", configKeys);
      Set<String> codeKeys = new TreeSet<>();

      try (Stream<Path> files = Files.walk(SOURCES)) {
         List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();

         for (Path file : javaFiles) {
            Matcher matcher = READ.matcher(Files.readString(file, StandardCharsets.UTF_8));

            while (matcher.find()) {
               codeKeys.add(matcher.group(2));
            }
         }
      }

      List<String> missing = new ArrayList<>(codeKeys);
      missing.removeAll(configKeys);
      List<String> unused = new ArrayList<>(configKeys);
      unused.removeAll(codeKeys);
      assertTrue(missing.isEmpty(), "code reads keys missing from config.yml: " + missing);
      assertTrue(unused.isEmpty(), "config.yml keys not read by code: " + unused);
      assertFalse(configKeys.isEmpty());
   }

   private static void collectLeaves(ConfigurationSection section, String prefix, Set<String> out) {
      for (String key : section.getKeys(false)) {
         String full = prefix.isEmpty() ? key : prefix + "." + key;
         ConfigurationSection child = section.getConfigurationSection(key);
         if (child != null) {
            collectLeaves(child, full, out);
         } else {
            out.add(full);
         }
      }
   }
}
