package com.seqwawa.seq.ui.widget;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import org.junit.jupiter.api.Test;

class StringWidgetTest {

    @Test
    void disablingDependentStringDiscardsEditingAndBlocksInput() {
        Setting.BooleanSetting parent = new Setting.BooleanSetting("parent", "test", false);
        Setting.StringSetting setting = new Setting.StringSetting("value", "test", "saved");
        setting.setParentSetting(parent);
        StringWidget widget = new StringWidget(setting);
        widget.setPosition(0, 0, 300, widget.getHeight());

        assertFalse(widget.mouseClicked(30, 25, 0));
        assertEquals("saved", setting.getValue());

        parent.setValue(true);
        assertTrue(widget.mouseClicked(30, 25, 0));
        assertTrue(widget.charTyped(PreviewClient.character('x')));

        parent.setValue(false);
        assertFalse(widget.charTyped(PreviewClient.character('y')));
        assertFalse(widget.keyPressed(PreviewClient.key(InputConstants.KEY_RETURN, 0)));
        assertEquals("saved", setting.getValue());

        parent.setValue(true);
        assertFalse(widget.keyPressed(
                PreviewClient.key(InputConstants.KEY_RETURN, 0)), "editing stays cleared after re-enable");
        assertEquals("saved", setting.getValue());
    }
    @Test
    void hidingAStringControlDiscardsUnfinishedInput() {
        Setting.StringSetting setting = new Setting.StringSetting("value", "test", "saved");
        StringWidget widget = new StringWidget(setting);
        widget.setPosition(0, 0, 300, widget.getHeight());
        assertTrue(widget.mouseClicked(30, 25, 0));
        assertTrue(widget.charTyped(PreviewClient.character('x')));

        widget.onHidden();

        assertFalse(widget.charTyped(PreviewClient.character('y')));
        assertFalse(widget.keyPressed(PreviewClient.key(InputConstants.KEY_RETURN, 0)));
        assertEquals("saved", setting.getValue());
        assertTrue(widget.mouseClicked(30, 25, 0), "the control can be focused again after unfolding");
        assertTrue(widget.keyPressed(PreviewClient.key(InputConstants.KEY_RETURN, 0)));
        assertEquals("saved", setting.getValue());
    }

}
