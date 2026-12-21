package com.ferrous.music
import org.junit.Assert.*
import org.junit.Test
class AssistantPlanTest {
    @Test fun actionsAreBounded() {
        assertTrue(AssistantAction.parse("@fe set api_key untrusted\n@fe do wipe\n@fe find https://bad\n@fe open shell\n@fe set timer 999").isEmpty())
        assertEquals(4,AssistantAction.parse("@fe find KK | Arijit Singh\n@fe filter KK | Arijit Singh\n@fe sort title\n@fe save Drive").size)
        assertEquals("Lyrics timing · Earlier by 500 ms",AssistantAction.parse("@fe set shift 500").single().label)
        assertEquals(2,AssistantAction.parse("Let's listen\n@fe set shuffle on\n@fe set shuffle on\n@fe do play liked").size)
    }
}
