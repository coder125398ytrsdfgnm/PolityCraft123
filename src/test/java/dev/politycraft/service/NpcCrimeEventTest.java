package dev.politycraft.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NpcCrimeEventTest {
   @Test
   void payloadJoinsKeyValuePairs() {
      assertEquals("name=Ana amount=8 resource=food", NpcCrimeDirector.eventPayload("name", "Ana", "amount", "8", "resource", "food"));
   }

   @Test
   void payloadHandlesNullsAndDanglingKeys() {
      assertEquals("name=", NpcCrimeDirector.eventPayload("name", null));
      assertEquals("a=1", NpcCrimeDirector.eventPayload("a", "1", "dangling"));
      assertEquals("", NpcCrimeDirector.eventPayload());
   }

   @Test
   void lethalAssaultEmitsMurderCode() {
      assertEquals("NPC_MURDER", NpcCrimeDirector.assaultCrimeCode(true));
      assertEquals("NPC_ASSAULT", NpcCrimeDirector.assaultCrimeCode(false));
   }
}
