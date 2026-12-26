package dev.politycraft.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RulerLabelTest {
   @Test
   void titleIsNotDuplicatedWhenTheLeaderNameAlreadyCarriesIt() {
      assertEquals("Tribe Leader Duncan Blackwell", PolityCommand.rulerLabel("Tribe Leader", "Tribe Leader Duncan Blackwell"));
   }

   @Test
   void plainLeaderNameGetsTheTitle() {
      assertEquals("Elder Walter Shaw", PolityCommand.rulerLabel("Elder", "Walter Shaw"));
   }

   @Test
   void blankInputsAreSafe() {
      assertEquals("", PolityCommand.rulerLabel("", ""));
      assertEquals("Mayor", PolityCommand.rulerLabel("Mayor", null));
   }
}
