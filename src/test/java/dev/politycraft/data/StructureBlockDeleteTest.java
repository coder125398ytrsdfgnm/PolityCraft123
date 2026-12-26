package dev.politycraft.data;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.politycraft.model.Heraldry;
import dev.politycraft.model.StructureBlock;
import dev.politycraft.model.StructureKind;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StructureBlockDeleteTest {
   private static final Logger LOG = Logger.getLogger("StructureBlockDeleteTest");
   private static final UUID WORLD = UUID.fromString("11111111-2222-3333-4444-555555555555");
   private static final UUID FOUNDER = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

   @TempDir
   Path dir;

   private PolityStore open() throws Exception {
      return new PolityStore(this.dir.resolve("polities.db").toFile(), LOG);
   }

   @Test
   void deletedStructureBlockLeavesTheCacheAndStaysDeletedAfterReopen() throws Exception {
      long id;

      try (PolityStore store = this.open()) {
         id = store.create("Pruneton", WORLD, 0, 0, 1, FOUNDER, Heraldry.generate(4L), 1000L).id();
         store.registerStructureBlock(new StructureBlock(id, WORLD, 39999, 40, 39988, Material.OAK_PLANKS, null, StructureKind.HOUSE, 77L, 2, false));
         store.registerStructureBlock(new StructureBlock(id, WORLD, 39999, 41, 39988, Material.OAK_PLANKS, null, StructureKind.HOUSE, 77L, 2, false));
         assertNotNull(store.structureBlock(WORLD, 39999, 40, 39988));

         store.deleteStructureBlock(WORLD, 39999, 40, 39988);

         assertNull(store.structureBlock(WORLD, 39999, 40, 39988));
         assertNotNull(store.structureBlock(WORLD, 39999, 41, 39988));
         assertTrue(store.structuresInChunk(WORLD, 39999 >> 4, 39988 >> 4).stream().noneMatch(b -> b.y() == 40));
      }

      try (PolityStore store = this.open()) {
         assertNull(store.structureBlock(WORLD, 39999, 40, 39988));
         assertNotNull(store.structureBlock(WORLD, 39999, 41, 39988));
         assertTrue(store.loadStructures(id).stream().noneMatch(b -> b.y() == 40));
      }
   }
}
