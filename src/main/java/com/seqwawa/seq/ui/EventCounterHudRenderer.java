package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.BACKGROUND_POPUP;
import static com.seqwawa.seq.ui.theme.UiColor.TEXT_MUTED;
import static com.seqwawa.seq.ui.theme.UiColor.TEXT_PRIMARY;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.managers.GuildEventsService;
import com.seqwawa.seq.model.GuildEvents;
import com.seqwawa.seq.network.WynncraftServerPolicy;
import com.seqwawa.seq.ui.unlock.EventCard;
import com.seqwawa.seq.ui.unlock.EventCard.Bar;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

public final class EventCounterHudRenderer {
    public static final float START_Y = 0.25f;
    static final int MOST_ROWS = 3;
    private static final float MARGIN = 7;
    private static final float TEXT_SIZE = 10;
    private static final int ICON = 16;
    private static final float ROW = 18;
    private static final float PAD_X = 5;
    private static final float PAD_Y = 3;
    private static final float BESIDE_ICON = 5;
    private static final float BESIDE_COUNT = 3;
    private static final float ROLL = 8;
    private static final int TICK_MILLIS = 450;
    private static final long READ_NANOS = 50_000_000L;
    private static final List<Row> SAMPLE = List.of(Row.of(new EventCard("Sample", EventCard.Look.of(null),
            UnlockPopup.raidIconByName("Nest of the Grootslangs"), null, new Bar(122, 122, 0, 300, List.of(), false), false, null)));

    record Row(String event, String icon, Color accent, Bar bar, String count, String goal) {
        static Row of(EventCard card) {
            Bar bar = card.main();
            return new Row(card.name(), card.icon(), card.look().accent(), bar, UnlockPopup.formatCount(bar.to()), bar.goal());
        }
    }

    private static List<Row> live = List.of();
    private static long readAt = PreviewClient.nanos() - READ_NANOS;
    private static UiBounds drawn;

    private EventCounterHudRenderer() {}

    public static Setting.BooleanSetting createEnabledSetting() {
        Setting.BooleanSetting setting = new Setting.BooleanSetting("counter", "events", false);
        setting.setPresentation(
                "Show an event counter",
                "Keep a small box on screen while a guild event is live, with your count such as 122 / 300."
                        + " Move and size it in the HUD layout.",
                null);
        return setting;
    }

    static List<Row> rows(GuildEvents events, Instant now) {
        return events.events().stream()
                .filter(event -> event.live(now))
                .map(event -> EventCard.of(event, event))
                .filter(Objects::nonNull)
                .limit(MOST_ROWS)
                .map(Row::of)
                .toList();
    }

    private static List<Row> live() {
        long now = PreviewClient.nanos();
        if (now - readAt >= READ_NANOS) {
            readAt = now;
            live = WynncraftServerPolicy.currentScope() == WynncraftServerPolicy.Scope.BLOCKED
                    ? List.of() : rows(GuildEventsService.getInstance().events(), Instant.now());
        }
        return live;
    }

    public static void render(UiCanvas canvas, boolean hudHidden) {
        drawn = null;
        if (hudHidden || !SeqClient.eventCounterSetting.getValue()) return;
        List<Row> rows = live();
        if (rows.isEmpty()) return;
        UiBounds at = bounds(rows, canvas.metrics().width(), canvas.metrics().height());
        drawn = new UiBounds(canvas.metrics().snap(at.x()), canvas.metrics().snap(at.y()), at.width(), at.height());
        draw(canvas, rows, drawn);
    }

    public static UiBounds drawn() {
        return drawn;
    }

    private static List<Row> sample() {
        List<Row> rows = live();
        return rows.isEmpty() ? SAMPLE : rows;
    }

    static UiBounds sampleBounds(float screenWidth, float screenHeight) {
        return bounds(sample(), screenWidth, screenHeight);
    }

    static void drawSample(UiCanvas canvas, UiBounds at) {
        draw(canvas, sample(), at);
    }

    private static UiBounds bounds(List<Row> rows, float screenWidth, float screenHeight) {
        float width = scale() * (2 * PAD_X + ICON + BESIDE_ICON + textWidth(rows));
        float height = scale() * (2 * PAD_Y + rows.size() * ROW);
        return place(width, height, screenWidth, screenHeight);
    }

    static UiBounds place(float width, float height, float screenWidth, float screenHeight) {
        return new UiBounds(
                MARGIN + SeqClient.eventCounterXSetting.getValue() * Math.max(0, screenWidth - 2 * MARGIN - width),
                MARGIN + SeqClient.eventCounterYSetting.getValue() * Math.max(0, screenHeight - 2 * MARGIN - height),
                width, height);
    }

    private static float scale() {
        return SeqClient.eventCounterSizeSetting.getValue() / 100f;
    }

    private static float textWidth(List<Row> rows) {
        float goals = widest(rows, Row::goal);
        return widest(rows, Row::count) + (goals > 0 ? BESIDE_COUNT + goals : 0);
    }

    private static float widest(List<Row> rows, Function<Row, String> text) {
        float widest = 0;
        for (Row row : rows) {
            String shown = text.apply(row);
            if (shown != null) widest = Math.max(widest, PixelArt.measure(shown, TEXT_SIZE));
        }
        return widest;
    }

    private static void draw(UiCanvas canvas, List<Row> rows, UiBounds at) {
        float scale = scale(), left = PAD_X + ICON + BESIDE_ICON, wide = textWidth(rows);
        float slash = left + widest(rows, Row::count) + BESIDE_COUNT;
        canvas.save();
        canvas.translate(at.x(), at.y());
        canvas.scale(scale, scale);
        UiKit.surface(canvas, new UiBounds(0, 0, at.width() / scale, at.height() / scale),
                PixelArt.withAlpha(color(BACKGROUND_POPUP), 0.8f));
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            float top = PAD_Y + i * ROW, middle = top + (row.goal() == null ? 9 : 7.5f);
            PixelArt.sprite(canvas, row.icon(), PAD_X, top + 1, ICON, 1, 1);
            drawCount(canvas, row, slash - BESIDE_COUNT, middle);
            if (row.goal() == null) continue;
            text(canvas, row.goal(), slash, middle, color(TEXT_MUTED), HorizontalAlign.LEFT);
            float reached = UiMotion.toward(List.of("event line", row.event()), row.bar().ratio(row.bar().to()), TICK_MILLIS);
            canvas.fillRect(left, top + 14, wide, 1, PixelArt.withAlpha(color(TEXT_PRIMARY), 0.18f));
            canvas.fillRect(left, top + 14, wide * reached, 1, row.accent());
        }
        canvas.restore();
    }

    private static void drawCount(UiCanvas canvas, Row row, float right, float middle) {
        float shown = UiMotion.toward(List.of("event count", row.event()), row.bar().to(), TICK_MILLIS);
        float left = Math.abs(row.bar().to() - shown);
        if (left == 0) {
            text(canvas, row.count(), right, middle, color(TEXT_PRIMARY), HorizontalAlign.RIGHT);
            return;
        }
        Color ink = PixelArt.mix(color(TEXT_PRIMARY), row.accent(), Math.min(1, left));
        long under = (long) Math.floor(shown);
        float risen = shown - under;
        String old = UnlockPopup.formatCount(under), next = UnlockPopup.formatCount(under + 1);
        int same = 0;
        while (old.length() == next.length() && old.charAt(same) == next.charAt(same)) same++;
        String rolling = next.substring(same);
        text(canvas, next.substring(0, same), right - PixelArt.measure(rolling, TEXT_SIZE), middle, ink, HorizontalAlign.RIGHT);
        text(canvas, old.substring(same), right, middle - ROLL * risen, PixelArt.withAlpha(ink, 1 - risen), HorizontalAlign.RIGHT);
        text(canvas, rolling, right, middle + ROLL * (1 - risen), PixelArt.withAlpha(ink, risen), HorizontalAlign.RIGHT);
    }

    private static void text(UiCanvas canvas, String text, float x, float y, Color ink, HorizontalAlign align) {
        if (text.isEmpty()) return;
        UiKit.shadowed(canvas, text, x, y, new UiCanvas.TextStyle(UiRenderer.PIXEL, TEXT_SIZE, ink, align, VerticalAlign.MIDDLE));
    }
}
