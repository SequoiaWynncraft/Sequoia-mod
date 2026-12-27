package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HudLayoutTest {
    private static final String CODE = "[seqhud:q0-10000-150-4;b5000-5800-150;l10000-2500-150]";

    @BeforeEach
    void settings() {
        SeqClient.warQueueHudXSetting = new Setting.FloatSetting("x", "q", 1, 0, 1, 0.001f);
        SeqClient.warQueueHudYSetting = new Setting.FloatSetting("y", "q", 0, 0, 1, 0.001f);
        SeqClient.warQueueHudSizeSetting = new Setting.IntSetting("size", "q", 100, 50, 200, 5);
        SeqClient.warQueueHudMaxRowsSetting = new Setting.IntSetting("rows", "q", 6, 1, 20);
        SeqClient.warQueueHudEnabledSetting = new Setting.BooleanSetting("shown", "q", true);
        SeqClient.tnaBeamIndicatorXSetting = new Setting.FloatSetting("x", "b", 0.5f, 0, 1, 0.001f);
        SeqClient.tnaBeamIndicatorYSetting = new Setting.FloatSetting("y", "b", 0.58f, 0, 1, 0.001f);
        SeqClient.tnaBeamIndicatorSizeSetting = new Setting.IntSetting("size", "b", 100, 25, 400, 5);
        SeqClient.tnaBeamIndicatorSetting = new Setting.BooleanSetting("shown", "b", true);
        SeqClient.leafPopupXSetting = new Setting.FloatSetting("x", "l", 1, 0, 1, 0.001f);
        SeqClient.leafPopupYSetting = new Setting.FloatSetting("y", "l", 0, 0, 1, 0.001f);
        SeqClient.leafPopupSizeSetting = new Setting.IntSetting("size", "l", 100, 50, 200, 5);
        SeqClient.eventCounterXSetting = new Setting.FloatSetting("x", "e", 1, 0, 1, 0.001f);
        SeqClient.eventCounterYSetting = new Setting.FloatSetting("y", "e", EventCounterHudRenderer.START_Y, 0, 1, 0.001f);
        SeqClient.eventCounterSizeSetting = new Setting.IntSetting("size", "e", 100, 50, 200, 5);
        SeqClient.eventCounterSetting = EventCounterHudRenderer.createEnabledSetting();
    }

    @AfterEach
    void forget() {
        SeqClient.warQueueHudXSetting = SeqClient.warQueueHudYSetting = null;
        SeqClient.tnaBeamIndicatorXSetting = SeqClient.tnaBeamIndicatorYSetting = null;
        SeqClient.leafPopupXSetting = SeqClient.leafPopupYSetting = null;
        SeqClient.warQueueHudSizeSetting = SeqClient.warQueueHudMaxRowsSetting = null;
        SeqClient.tnaBeamIndicatorSizeSetting = SeqClient.leafPopupSizeSetting = null;
        SeqClient.warQueueHudEnabledSetting = SeqClient.tnaBeamIndicatorSetting = null;
        SeqClient.eventCounterXSetting = SeqClient.eventCounterYSetting = null;
        SeqClient.eventCounterSizeSetting = null;
        SeqClient.eventCounterSetting = null;
    }

    private static HudLayout use(String text) {
        HudLayout layout = HudLayout.read(text);
        layout.apply(HudPiece.all());
        return layout;
    }

    @Test
    void aLayoutArrivesExactlyAsItWasShared() {
        SeqClient.warQueueHudXSetting.setValue(0.3337f);
        SeqClient.warQueueHudMaxRowsSetting.setValue(12);
        SeqClient.tnaBeamIndicatorSetting.setValue(false);
        SeqClient.leafPopupSizeSetting.setValue(145);
        String code = HudLayout.now().code();
        assertTrue(code.length() < 80, code);
        settings();
        use(code);
        assertEquals(0.3337f, SeqClient.warQueueHudXSetting.getValue(), 0.00001f);
        assertEquals(12, SeqClient.warQueueHudMaxRowsSetting.getValue());
        assertFalse(SeqClient.tnaBeamIndicatorSetting.getValue());
        assertEquals(145, SeqClient.leafPopupSizeSetting.getValue());
        assertEquals(code, HudLayout.now().code());
    }

    @Test
    void sharingTheUsualLayoutPutsEverythingBackToUsual() {
        String usual = HudLayout.now().code();
        use(CODE);
        assertTrue(HudPiece.all().stream().filter(piece -> piece.code != 'e').allMatch(HudPiece::changed));
        use(usual);
        assertTrue(HudPiece.all().stream().noneMatch(HudPiece::changed));
    }

    @Test
    void chatAndDiscordMayBreakACodeAnywhere() {
        assertEquals(CODE, HudLayout.read("look " + CODE + " nice").code());
        assertEquals(CODE, HudLayout.read(CODE.replace("-", " -\n").replace(";", "; ")).code());
        assertEquals(CODE, HudLayout.read(CODE.replace("5800", "58\n\uDAFF\uDFFC\uE006 00")).code());
        assertNull(HudLayout.read(CODE.substring(0, 30)));
        assertNull(HudLayout.read("[seqhud:z1-2-3]"));
        assertNull(HudLayout.read(null));
    }

    @Test
    void aGarbledCodeInChatIsLeftAlone() {
        for (String garbled : List.of("[seqhud:q1-2b3-4]", "[seqhud:q1-2xb3-4]", "[seqhud:q1]", "[seqhud:;q1-2]", "[seqhud:q1-2;;b1-2]", "[seqhud:]")) {
            Component line = Component.literal(garbled);
            assertSame(line, HudLayout.decorate(line), garbled);
        }
        var random = new java.util.Random(7);
        String letters = "qblz0123456789-;x[] \n";
        for (int i = 0; i < 20_000; i++) {
            StringBuilder code = new StringBuilder(CODE);
            for (int change = 0; change < 1 + random.nextInt(4); change++) {
                int at = 8 + random.nextInt(code.length() - 9);
                char letter = letters.charAt(random.nextInt(letters.length()));
                if (random.nextBoolean()) code.setCharAt(at, letter);
                else code.insert(at, letter);
            }
            HudLayout.decorate(Component.literal(code.toString()));
            HudLayout layout = HudLayout.read(code.toString());
            if (layout != null) layout.apply(HudPiece.all());
        }
    }

    @Test
    void newerAndStrangeCodesStillFit() {
        use("[seqhud:q99999-5000-900-99-7;z1-2;b5000-5000]");
        assertEquals(1f, SeqClient.warQueueHudXSetting.getValue());
        assertEquals(200, SeqClient.warQueueHudSizeSetting.getValue());
        assertEquals(20, SeqClient.warQueueHudMaxRowsSetting.getValue());
        assertEquals(100, SeqClient.tnaBeamIndicatorSizeSetting.getValue());
        assertEquals(1f, SeqClient.leafPopupXSetting.getValue(), "a piece the code does not mention stays put");
    }

    @Test
    void aCodeFromBeforeTheEventCounterLeavesItAsItIs() {
        SeqClient.eventCounterSetting.setValue(true);
        SeqClient.eventCounterXSetting.setValue(0.2f);
        SeqClient.eventCounterSizeSetting.setValue(130);
        use(CODE);
        assertTrue(SeqClient.eventCounterSetting.getValue());
        assertEquals(0.2f, SeqClient.eventCounterXSetting.getValue());
        assertEquals(130, SeqClient.eventCounterSizeSetting.getValue());
    }

    @Test
    void theEventCounterTravelsWithTheLayoutWhileItIsOn() {
        SeqClient.eventCounterSetting.setValue(true);
        SeqClient.eventCounterXSetting.setValue(0.1f);
        SeqClient.eventCounterYSetting.setValue(0.9f);
        SeqClient.eventCounterSizeSetting.setValue(150);
        String code = HudLayout.now().code();
        assertTrue(code.endsWith(";e1000-9000-150]"), code);
        settings();
        use(code);
        assertTrue(SeqClient.eventCounterSetting.getValue());
        assertEquals(0.1f, SeqClient.eventCounterXSetting.getValue());
        assertEquals(0.9f, SeqClient.eventCounterYSetting.getValue());
        assertEquals(150, SeqClient.eventCounterSizeSetting.getValue());
    }

    @Test
    void sharingWithoutTheEventCounterDoesNotTurnItOffForOthers() {
        String code = HudLayout.now().code();
        assertFalse(code.contains(";e"), code);
        SeqClient.eventCounterSetting.setValue(true);
        use(code);
        assertTrue(SeqClient.eventCounterSetting.getValue());
    }

    @Test
    void resettingTheEventCounterMovesItBackAndLeavesItOn() {
        HudPiece counter = HudPiece.all().stream().filter(piece -> piece.code == 'e').findFirst().orElseThrow();
        SeqClient.eventCounterSetting.setValue(true);
        assertFalse(counter.changed());
        SeqClient.eventCounterYSetting.setValue(0.9f);
        assertTrue(counter.changed());
        counter.reset();
        assertEquals(EventCounterHudRenderer.START_Y, SeqClient.eventCounterYSetting.getValue());
        assertTrue(SeqClient.eventCounterSetting.getValue());
    }

    @Test
    void version1290StillReadsACodeWithTheEventCounter() {
        SeqClient.eventCounterSetting.setValue(true);
        SeqClient.warQueueHudEnabledSetting.setValue(false);
        String piece = "[a-z]\\d{1,5}(?:-\\d{1,5}){1,8}x?";
        assertTrue(HudLayout.now().code().matches("\\[seqhud:" + piece + "(?:;" + piece + "){0,11}]"));
    }

    @Test
    void aCodeInChatBecomesALinkThatTriesIt() {
        Component line = Component.literal("Fika: try " + CODE.substring(0, 20) + "\n\uDAFF\uDFFC\uE006 ")
                .append(Component.literal(CODE.substring(20) + " 5 stars"));
        Component shown = HudLayout.decorate(line);
        assertEquals("Fika: try [HUD layout] 5 stars", shown.getString());
        var link = shown.getSiblings().stream().filter(part -> part.getString().equals("[HUD layout]")).findFirst().orElseThrow();
        assertEquals("/seq hud " + CODE, assertInstanceOf(ClickEvent.RunCommand.class, link.getStyle().getClickEvent()).command());
        Component other = Component.literal("nothing here [seq]");
        assertSame(other, HudLayout.decorate(other));
        assertEquals("[HUD layout] or [HUD layout]", HudLayout.decorate(Component.literal(CODE + " or " + CODE)).getString());
    }

    @Test
    void everyPieceSharesTheSameSizes() {
        assertEquals(List.of(100, 100, 100, 100), HudPiece.all().stream().map(piece -> piece.size().setting().getValue()).toList());
        assertTrue(HudPiece.all().stream().allMatch(piece -> piece.size().unit().equals("%")));
    }
}
