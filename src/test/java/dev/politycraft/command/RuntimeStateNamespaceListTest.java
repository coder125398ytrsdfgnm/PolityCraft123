package dev.politycraft.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuntimeStateNamespaceListTest {
   @Test
   void adminStateListsEveryRuntimeStateNamespace() {
      List<String> expected = List.of(
         "alarm_gates",
         "aqueduct",
         "economy",
         "industry",
         "jail_labor",
         "jail_pits",
         "land_clearing",
         "mill",
         "politics",
         "purse",
         "road_dirt_tiles",
         "sign_removals",
         "trade_road_pairs",
         "trade_road_projects",
         "wall_bounds"
      );

      assertEquals(expected, PolityCommand.STATE_NAMESPACES);
      List<String> sorted = new ArrayList<>(PolityCommand.STATE_NAMESPACES);
      sorted.sort(String::compareTo);
      assertEquals(sorted, PolityCommand.STATE_NAMESPACES);
      assertTrue(PolityCommand.STATE_NAMESPACES.contains("alarm_gates"));
   }
}
