package com.seqwawa.seq.ui;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.raids.tna.TnaBeamIndicatorHudRenderer;
import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

abstract class HudPiece {
    record Knob(String label, String unit, Setting.IntSetting setting, int step, int least, int most) {
        void turn(int by) {
            put(next(setting.getValue(), step, by));
        }

        static int next(int from, int step, int by) {
            return (Math.floorDiv(by > 0 ? from : from + step - 1, step) + by) * step;
        }

        void put(int value) {
            setting.setValue(Math.clamp(value, least, most));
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

    final char code;
    final String name;
    final Setting.FloatSetting x;
    final Setting.FloatSetting y;
    final Setting.BooleanSetting shown;
    final List<Knob> knobs;

    private HudPiece(char code, String name, Setting.FloatSetting x, Setting.FloatSetting y, Setting.BooleanSetting shown, Knob... knobs) {
        this.code = code;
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

    final HudLayout.Spot spot() {
        List<Integer> values = new ArrayList<>(List.of(Math.round(x.getValue() * HudLayout.WHOLE), Math.round(y.getValue() * HudLayout.WHOLE)));
        knobs.forEach(knob -> values.add(knob.setting().getValue()));
        return new HudLayout.Spot(List.copyOf(values), !visible());
    }

    final void move(HudLayout.Spot spot) {
        settings().forEach(Setting::reset);
        List<Integer> values = spot.values();
        x.setValue(values.get(0) / (float) HudLayout.WHOLE);
        y.setValue(values.get(1) / (float) HudLayout.WHOLE);
        for (int i = 0; i < knobs.size() && i + 2 < values.size(); i++) knobs.get(i).put(values.get(i + 2));
        if (shown != null) shown.setValue(!spot.hidden());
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

    final boolean shared() {
        return visible() || shown.getDefaultValue();
    }

    final List<Setting<?>> settings() {
        List<Setting<?>> all = new ArrayList<>(List.of(x, y));
        if (shown != null) all.add(shown);
        knobs.forEach(knob -> all.add(knob.setting()));
        return all;
    }

    final boolean changed() {
        return usual().anyMatch(setting -> !setting.getValue().equals(setting.getDefaultValue()));
    }

    final void reset() {
        usual().forEach(Setting::reset);
    }

    private Stream<Setting<?>> usual() {
        return settings().stream().filter(setting -> setting != shown || shown.getDefaultValue());
    }

    static List<HudPiece> all() {
        return List.of(new Queues(), new Beams(), new Popups(), new Counter());
    }

    private static final class Queues extends HudPiece {
        Queues() {
            super('q', "Queue timers", SeqClient.warQueueHudXSetting, SeqClient.warQueueHudYSetting, SeqClient.warQueueHudEnabledSetting,
                    new Knob("Size", "%", SeqClient.warQueueHudSizeSetting, 10, 50, 200),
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
            super('b', "TNA beams", SeqClient.tnaBeamIndicatorXSetting, SeqClient.tnaBeamIndicatorYSetting, SeqClient.tnaBeamIndicatorSetting,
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
            super('l', "Leaf pop-ups", SeqClient.leafPopupXSetting, SeqClient.leafPopupYSetting, null,
                    new Knob("Size", "%", SeqClient.leafPopupSizeSetting, 10, 50, 200));
        }

        @Override
        UiBounds room(float width, float height) {
            return UnlockOverlay.toastRoom(width, height);
        }

        @Override
        UiBounds bounds(float width, float height) {
            return UnlockOverlay.sampleBounds(width, height, others(width, height, null));
        }

        @Override
        boolean yields(HudPiece to, float width, float height) {
            return !bounds(width, height).equals(UnlockOverlay.sampleBounds(width, height, others(width, height, to)));
        }

        private static UiBounds[] others(float width, float height, HudPiece without) {
            boolean queues = SeqClient.warQueueHudEnabledSetting.getValue() && !(without instanceof Queues);
            boolean counter = SeqClient.eventCounterSetting.getValue() && !(without instanceof Counter);
            return new UiBounds[] {
                queues ? WarTerritoryQueueHudRenderer.sampleBounds(width, height) : null,
                counter ? EventCounterHudRenderer.sampleBounds(width, height) : null,
            };
        }

        @Override
        void draw(UiCanvas canvas, UiBounds at, long sinceOpened, long sinceDropped, float lift) {
            UnlockOverlay.drawSamples(canvas, sinceDropped, lift,
                    others(canvas.metrics().width(), canvas.metrics().height(), null));
        }
    }

    private static final class Counter extends HudPiece {
        Counter() {
            super('e', "Event counter", SeqClient.eventCounterXSetting, SeqClient.eventCounterYSetting, SeqClient.eventCounterSetting,
                    new Knob("Size", "%", SeqClient.eventCounterSizeSetting, 10, 50, 200));
        }

        @Override
        UiBounds bounds(float width, float height) {
            return EventCounterHudRenderer.sampleBounds(width, height);
        }

        @Override
        void draw(UiCanvas canvas, UiBounds at, long sinceOpened, long sinceDropped, float lift) {
            EventCounterHudRenderer.drawSample(canvas, at);
        }
    }
}
