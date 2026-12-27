package com.seqwawa.seq.ui;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.raids.tna.TnaBeamIndicatorHudRenderer;
import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.util.ArrayList;
import java.util.List;

abstract class HudPiece {
    record Knob(String label, String unit, Setting.IntSetting setting, int step, int least, int most) {
        void turn(int by) {
            setting.setValue(Math.clamp(setting.getValue() + (long) by * step, least, most));
        }

        boolean turns(int by) {
            return by < 0 ? setting.getValue() > least : setting.getValue() < most;
        }

        String shown() {
            return setting.getValue() + unit;
        }

        float set(float wanted) {
            setting.setValue(Math.clamp(Math.round(wanted / fine()) * (long) fine(), least, most));
            return Math.clamp(wanted, least, most) / setting.getValue();
        }

        private int fine() {
            return step == 1 ? 1 : 5;
        }
    }

    final String name;
    final Setting.FloatSetting x;
    final Setting.FloatSetting y;
    final Setting.BooleanSetting shown;
    final List<Knob> knobs;

    private HudPiece(String name, Setting.FloatSetting x, Setting.FloatSetting y, Setting.BooleanSetting shown, Knob... knobs) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.shown = shown;
        this.knobs = List.of(knobs);
    }

    abstract UiBounds bounds(float width, float height);

    abstract void draw(UiCanvas canvas, UiBounds at, long sinceOpened, long sinceDropped, float lift);

    boolean yields(HudPiece to, float width, float height) {
        return false;
    }

    UiBounds room(float width, float height) {
        return new UiBounds(0, 0, width, height).inset(7, 7);
    }

    final void place(float left, float top, float width, float height) {
        UiBounds box = bounds(width, height), room = room(width, height);
        x.setValue(share(left - room.x(), room.width() - box.width()));
        y.setValue(share(top - room.y(), room.height() - box.height()));
    }

    private static float share(float distance, float travel) {
        return travel <= 0 ? 0 : Math.clamp(distance / travel, 0, 1);
    }

    final Knob size() {
        return knobs.isEmpty() ? null : knobs.getFirst();
    }

    final boolean visible() {
        return shown == null || shown.getValue();
    }

    final List<Setting<?>> settings() {
        List<Setting<?>> all = new ArrayList<>(List.of(x, y));
        if (shown != null) all.add(shown);
        knobs.forEach(knob -> all.add(knob.setting()));
        return all;
    }

    final boolean changed() {
        return settings().stream().anyMatch(setting -> !setting.getValue().equals(setting.getDefaultValue()));
    }

    static List<HudPiece> all() {
        return List.of(new Queues(), new Beams(), new Popups());
    }

    private static final class Queues extends HudPiece {
        Queues() {
            super("Queue timers", SeqClient.warQueueHudXSetting, SeqClient.warQueueHudYSetting, SeqClient.warQueueHudEnabledSetting,
                    new Knob("Size", "", SeqClient.warQueueHudTextSizeSetting, 1, 6, 18),
                    new Knob("Rows", "", SeqClient.warQueueHudMaxRowsSetting, 1, 1, 20));
        }

        @Override
        UiBounds bounds(float width, float height) {
            return WarTerritoryQueueHudRenderer.sampleBounds(width, height);
        }

        @Override
        void draw(UiCanvas canvas, UiBounds at, long sinceOpened, long sinceDropped, float lift) {
            WarTerritoryQueueHudRenderer.drawSample(canvas, at, sinceOpened);
        }
    }

    private static final class Beams extends HudPiece {
        Beams() {
            super("TNA beams", SeqClient.tnaBeamIndicatorXSetting, SeqClient.tnaBeamIndicatorYSetting, SeqClient.tnaBeamIndicatorSetting,
                    new Knob("Size", "%", SeqClient.tnaBeamIndicatorSizeSetting, 10, 25, 400));
        }

        @Override
        UiBounds bounds(float width, float height) {
            var at = TnaBeamIndicatorHudRenderer.previewBounds(width, height);
            return new UiBounds(at.x(), at.y(), at.width(), at.height());
        }

        @Override
        void draw(UiCanvas canvas, UiBounds at, long sinceOpened, long sinceDropped, float lift) {
            TnaBeamIndicatorHudRenderer.renderPreview(canvas, sinceOpened);
        }
    }

    private static final class Popups extends HudPiece {
        Popups() {
            super("Leaf pop-ups", SeqClient.leafPopupXSetting, SeqClient.leafPopupYSetting, null);
        }

        @Override
        UiBounds room(float width, float height) {
            return UnlockOverlay.toastRoom(width, height);
        }

        @Override
        UiBounds bounds(float width, float height) {
            return UnlockOverlay.sampleBounds(width, height, queues(width, height));
        }

        @Override
        boolean yields(HudPiece to, float width, float height) {
            return to instanceof Queues && !bounds(width, height).equals(UnlockOverlay.sampleBounds(width, height, null));
        }

        private static UiBounds queues(float width, float height) {
            return SeqClient.warQueueHudEnabledSetting.getValue()
                    ? WarTerritoryQueueHudRenderer.sampleBounds(width, height) : null;
        }

        @Override
        void draw(UiCanvas canvas, UiBounds at, long sinceOpened, long sinceDropped, float lift) {
            UnlockOverlay.drawSamples(canvas, queues(canvas.metrics().width(), canvas.metrics().height()), sinceDropped, lift);
        }
    }
}
