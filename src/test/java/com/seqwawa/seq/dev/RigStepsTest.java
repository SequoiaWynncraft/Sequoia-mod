package com.seqwawa.seq.dev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

class RigStepsTest {

    @Test
    void splitsAStepIntoItsWordAndTheRest() {
        assertEquals(new RigSteps.Step("discord", "kablob hello  there"),
                RigSteps.Step.parse("  discord   kablob hello  there "));
        assertEquals(new RigSteps.Step("clear-chat", ""), RigSteps.Step.parse("clear-chat"));
        assertEquals(new RigSteps.Step("chat.show_discord_ranks", "false"),
                RigSteps.Step.parse("set chat.show_discord_ranks false").rest());
    }

    @Test
    void unescapesNewlinesAndBackslashesOnly() {
        assertEquals("a\nb", RigSteps.unescape("a\\nb"));
        assertEquals("a\\nb", RigSteps.unescape("a\\\\nb"));
        assertEquals("C:\\temp \\t", RigSteps.unescape("C:\\temp \\t"));
        assertEquals("ends\\", RigSteps.unescape("ends\\"));
    }

    @Test
    void readsSettingValuesAsTheConfigFileWould() {
        assertEquals(new JsonPrimitive(false), RigSteps.settingValue("false"));
        assertEquals(3, RigSteps.settingValue("3").getAsInt());
        assertEquals(0.5, RigSteps.settingValue("0.5").getAsDouble());
        assertEquals(new JsonPrimitive("#FF00FF"), RigSteps.settingValue("#FF00FF"));
        assertEquals(new JsonPrimitive("two words"), RigSteps.settingValue("\"two words\""));
        assertEquals(new JsonPrimitive("dark"), RigSteps.settingValue("dark"));
    }

    @Test
    void aSettingTookTheValueOnlyWhenItSavesTheSame() {
        assertTrue(RigSteps.accepted(new JsonPrimitive(false), new JsonPrimitive(false)));
        assertTrue(RigSteps.accepted(RigSteps.settingValue("3"), new JsonPrimitive(3)));
        assertTrue(RigSteps.accepted(new JsonPrimitive("#ff00ff"), new JsonPrimitive("#FF00FF")));
        assertFalse(RigSteps.accepted(new JsonPrimitive("flase"), new JsonPrimitive(true)));
        assertFalse(RigSteps.accepted(RigSteps.settingValue("500"), new JsonPrimitive(100)));
    }
}
