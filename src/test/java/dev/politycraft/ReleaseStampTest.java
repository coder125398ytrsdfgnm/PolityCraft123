package dev.politycraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ReleaseStampTest {
   private static final String RELEASE_VERSION = "1.0.0";

   @Test
   void pomVersionMatchesRelease() throws IOException {
      String pom = Files.readString(Path.of("pom.xml"));
      Matcher m = Pattern.compile("<artifactId>politycraft</artifactId>\\s*<version>([^<]+)</version>").matcher(pom);
      assertTrue(m.find(), "pom.xml has project version");
      assertEquals(RELEASE_VERSION, m.group(1).trim());
   }

   @Test
   void pluginYmlVersionMatchesRelease() throws IOException {
      String yml = Files.readString(Path.of("src/main/resources/plugin.yml"));
      Matcher m = Pattern.compile("(?m)^version:\\s*'?([^'\\s]+)'?").matcher(yml);
      assertTrue(m.find(), "plugin.yml has version");
      assertEquals(RELEASE_VERSION, m.group(1).trim());
   }

   @Test
   void pluginBannerMatchesRelease() throws IOException {
      String plugin = Files.readString(Path.of("src/main/java/PolityCraftPlugin.java"));
      assertTrue(plugin.contains("\"PolityCraft " + RELEASE_VERSION + " enabled:"), "enable banner carries release version");
   }
}
