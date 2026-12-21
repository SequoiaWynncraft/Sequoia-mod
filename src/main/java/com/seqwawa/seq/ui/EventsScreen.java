package com.seqwawa.seq.ui;

import static com.seqwawa.seq.ui.unlock.EventSky.BODY;
import static com.seqwawa.seq.ui.unlock.EventSky.MUTED;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.CENTER;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.RIGHT;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.GuildEventsService.State;
import com.seqwawa.seq.managers.GuildEventsService;
import com.seqwawa.seq.model.GuildEvents.Event;
import com.seqwawa.seq.model.GuildEvents.Goal;
import com.seqwawa.seq.model.GuildEvents.GoalMilestone;
import com.seqwawa.seq.model.GuildEvents.Milestone;
import com.seqwawa.seq.model.GuildEvents.Standing;
import com.seqwawa.seq.model.GuildEvents.You;
import com.seqwawa.seq.ui.unlock.EventCard;
import com.seqwawa.seq.ui.unlock.EventLight;
import com.seqwawa.seq.ui.unlock.EventSky.Mark;
import com.seqwawa.seq.ui.unlock.EventSky;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;

public final class EventsScreen extends SequoiaPanelScreen {

    static final float COLUMN = 560;
    static final float STACK_BELOW = 380;
    static final String SITE_HOST = "seqwawa.com";
    static final long REFRESH_MS = 250;
    static final int ROW = 11;
    static final int TILE_ROWS = 11;
    static final int CALLOUT_LINES = 3;

    private static final float MARGIN = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float SCROLL_SPEED = 30;
    private static final float SIDE = 14;
    private static final float GUTTER = 8;
    private static final float PAD = 8;
    private static final float ROUND = 10;
    private static final float TILE_ROUND = 6;
    private static final int HEAD = 92;
    private static final int FOOT = 12;
    private static final float BUTTON = 16;
    private static final float TAB_GAP = 16;

    private final ScrollPane scroll = new ScrollPane();
    private View view;
    private List<Tab> tabs = List.of();
    private String chosen;
    private EventSky empty = EventSky.plain();
    private String emptyLine = "";
    private QuestBoardScreen.Panel panel = QuestBoardScreen.panel(0, 0);
    private UiBounds scrollBar = new UiBounds(0, 0, 0, 0);
    private float columnX;
    private float columnWidth;
    private float builtWidth = -1;
    private float builtHeight = -1;
    private long builtAt;
    private boolean stale = true;

    public EventsScreen(Screen parent) {
        super(Component.literal("Sequoia Events"), parent, SequoiaSidebarNavigation.Destination.EVENTS);
    }

    private static GuildEventsService service() {
        return GuildEventsService.getInstance();
    }

    @Override
    protected void init() {
        super.init();
        scroll.reset();
        stale = true;
        service().refreshNow();
    }

    static List<Event> ordered(List<Event> events, Instant now) {
        return events.stream()
                .filter(event -> event.live(now) || event.upcoming(now))
                .sorted(Comparator.comparing((Event event) -> !event.live(now))
                        .thenComparing(event -> event.live(now) ? event.endsAt() : event.startsAt(),
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    static String statusLine(Event event, Instant now) {
        if (event.live(now)) {
            Duration left = event.left(now);
            return left == null ? "Live" : "Live · ends in " + EventCard.span(left);
        }
        if (event.upcoming(now)) {
            return event.startsAt() == null
                    ? "Starts soon"
                    : "Starts in " + EventCard.span(Duration.between(now, event.startsAt()));
        }
        return "Ended";
    }

    static String statusLine(State state) {
        return switch (state) {
            case LOADING -> "Loading events...";
            case UNAVAILABLE -> "Events are unavailable right now. Try again in a minute.";
            case READY -> "No live or upcoming events right now.";
        };
    }

    static Standing ownRow(Event event, String username) {
        if (event.you() == null || event.you().rank() == null || username == null) return null;
        boolean listed = event.top().stream().anyMatch(row -> username.equalsIgnoreCase(row.username()));
        return listed ? null : new Standing(username, null, event.you().count());
    }

    static int tiles(Event event) {
        return (event.goal() == null ? 0 : 1) + 1 + (event.top().isEmpty() ? 0 : 1);
    }

    static int rows(Event event, String username) {
        int standings = event.top().isEmpty() ? 0 : 1 + event.top().size() + (ownRow(event, username) == null ? 0 : 1);
        return Math.max(TILE_ROWS, standings);
    }

    static float tileHeight(Event event, String username) {
        return 2 * PAD + rows(event, username) * ROW;
    }

    static int wrapAt(String text, float room) {
        if (PixelArt.measure(text, 10) <= room) return -1;
        for (int space = text.lastIndexOf(' '); space > 0; space = text.lastIndexOf(' ', space - 1)) {
            if (PixelArt.measure(text.substring(0, space), 10) <= room) return space;
        }
        return -1;
    }

    static int head(Event event, float width) {
        boolean wraps = event.tagline() != null && wrapAt(event.tagline().strip(), width - 2 * SIDE) > 0;
        return HEAD + (wraps ? ROW : 0);
    }

    static float cardHeight(Event event, float width, String username) {
        float tile = tileHeight(event, username);
        int stack = width < STACK_BELOW ? tiles(event) : 1;
        return head(event, width) + stack * tile + (stack - 1) * GUTTER + FOOT;
    }

    private static String username() {
        return SeqClient.mc == null || SeqClient.mc.getUser() == null ? null : SeqClient.mc.getUser().getName();
    }

    private record Tab(String slug, String name, EventSky sky, float x, float width) {

        boolean holds(UiPointer at) {
            return at.x() >= x - 4 && at.x() <= x + width + 4 && at.y() >= HEADER_HEIGHT / 2 - 10
                    && at.y() <= HEADER_HEIGHT / 2 + 10;
        }
    }

    private static final class Rail {
        final String heading;
        String aside;
        String[] missing;
        String count = "";
        float countWidth;
        String goal;
        String rest = "";
        float ratio;
        int next = -1;
        final float[] at;
        final boolean[] reached;
        final String[] label;
        final String[] state;
        final float[] labelWidth;
        final String[][] lines;
        final String[] leaf;

        Rail(String heading, int nodes) {
            this.heading = heading;
            at = new float[nodes];
            reached = new boolean[nodes];
            label = new String[nodes];
            state = new String[nodes];
            labelWidth = new float[nodes];
            lines = new String[nodes][];
            leaf = new String[nodes];
        }

        void node(int index, long count, long end, boolean done, String reward, long paid, float room) {
            at[index] = end <= 0 ? 0 : Math.min(1f, count / (float) end);
            reached[index] = done;
            if (!done && next < 0) next = index;
            label[index] = count(count);
            labelWidth[index] = PixelArt.measure(label[index], 10);
            state[index] = done ? "reached" : next == index ? "next" : "";
            lines[index] = wrap(reward == null ? "" : reward.strip(), room, CALLOUT_LINES);
            leaf[index] = paid > 0 ? "+" + count(paid) : null;
        }
    }

    static String[] wrap(String text, float room, int most) {
        List<String> lines = new ArrayList<>(most);
        String left = text;
        while (!left.isEmpty() && lines.size() < most) {
            int cut = lines.size() == most - 1 ? -1 : wrapAt(left, room);
            if (cut <= 0) {
                lines.add(PixelArt.fit(left, room, 10));
                break;
            }
            lines.add(left.substring(0, cut));
            left = left.substring(cut + 1);
        }
        return lines.toArray(String[]::new);
    }

    private static final class View {
        Event event;
        EventSky sky;
        URI link;
        float width;
        float height;
        boolean stacked;
        int head;
        String name;
        float nameSize;
        float nameWidth;
        String tagline;
        String taglineMore;
        String status;
        EventLight.Art art;
        UiImage sprite;
        Rail goal;
        Rail you;
        String[] place = new String[0];
        String[] player = new String[0];
        String[] score = new String[0];
        int own = -1;
        int tiles;
        final float[] tileX = new float[3];
        final float[] tileY = new float[3];
        final float[] tileWidth = new float[3];
        float tileHeight;
        final float[] text = new float[28];
        int texts;
        float nameLeft;
        float nameTop;
        float buttonX;
        float buttonY;
        boolean drawn;

        boolean overName(UiPointer at) {
            return drawn && link != null && at.x() >= nameLeft && at.x() <= nameLeft + nameWidth + 4 && at.y() >= nameTop
                    && at.y() <= nameTop + nameSize + 4;
        }

        boolean overButton(UiPointer at) {
            return drawn && link != null && at.x() >= buttonX && at.x() <= buttonX + BUTTON && at.y() >= buttonY
                    && at.y() <= buttonY + BUTTON;
        }
    }

    private static View view(Event event, float width, Instant now, String username) {
        View view = new View();
        view.event = event;
        view.sky = EventSky.of(event.theme());
        view.link = siteLink(event.url());
        view.width = width;
        view.stacked = width < STACK_BELOW;
        view.head = head(event, width);
        view.tileHeight = tileHeight(event, username);
        view.height = cardHeight(event, width, username);
        float room = width - 2 * SIDE;
        view.nameSize = PixelArt.measure(event.name(), 20) <= room - 2 * BUTTON ? 20 : 10;
        view.name = PixelArt.fit(event.name(), room - 2 * BUTTON, view.nameSize);
        view.nameWidth = PixelArt.measure(view.name, view.nameSize);
        String tagline = event.tagline() == null ? "" : event.tagline().strip();
        int wrap = wrapAt(tagline, room);
        view.tagline = wrap > 0 ? tagline.substring(0, wrap) : PixelArt.fit(tagline, room, 10);
        view.taglineMore = wrap > 0 ? PixelArt.fit(tagline.substring(wrap + 1), room, 10) : null;
        view.status = statusLine(event, now);
        view.art = EventLight.art(EventCard.icon(event));
        view.sprite = PixelArt.asset(EventCard.icon(event));

        boolean hasGoal = event.goal() != null;
        boolean hasTop = !event.top().isEmpty();
        view.tiles = tiles(event);
        float progress = room;
        if (!view.stacked && hasTop) progress = PixelArt.snap(hasGoal ? room * 0.335f : room * 0.6f, 1);
        if (!view.stacked && !hasTop && hasGoal) progress = (room - GUTTER) / 2;
        float board = view.stacked ? room : room - (hasGoal ? 2 : 1) * (progress + GUTTER);
        for (int tile = 0; tile < view.tiles; tile++) {
            boolean last = hasTop && tile == view.tiles - 1;
            view.tileWidth[tile] = last ? board : progress;
            view.tileX[tile] = view.stacked ? SIDE : SIDE + tile * (progress + GUTTER);
            view.tileY[tile] = view.head + (view.stacked ? tile * (view.tileHeight + GUTTER) : 0);
        }
        float inside = progress - 2 * PAD;

        Goal goal = event.goal();
        if (goal != null) {
            Rail rail = new Rail("Guild", goal.milestones().size());
            rail.count = goal.current() == null ? "-" : count(goal.current());
            rail.countWidth = PixelArt.measure(rail.count, 20);
            rail.goal = "/ " + count(goal.target());
            rail.rest = PixelArt.fit(goal.label(), inside, 10);
            rail.ratio = goal.current() == null || goal.target() <= 0 ? 0 : Math.min(1f, goal.current() / (float) goal.target());
            for (int i = 0; i < rail.at.length; i++) {
                GoalMilestone mark = goal.milestones().get(i);
                rail.node(i, mark.at(), goal.target(), goal.current() != null && goal.current() >= mark.at(), mark.unlock(), 0,
                        inside);
            }
            view.goal = rail;
        }

        You you = event.you();
        Rail mine = new Rail("You", you == null ? 0 : you.milestones().size());
        if (you == null) {
            mine.missing = wrap("Your count is not available for this account.", inside, CALLOUT_LINES);
        } else {
            long end = you.milestones().isEmpty() ? 0 : you.milestones().getLast().at();
            mine.aside = you.rank() == null ? null : "Rank " + you.rank();
            mine.count = count(you.count());
            mine.countWidth = PixelArt.measure(mine.count, 20);
            mine.goal = end > 0 ? "/ " + count(end) : null;
            mine.rest = PixelArt.fit(event.unit(), inside, 10);
            mine.ratio = end <= 0 ? 0 : Math.min(1f, you.count() / (float) end);
            for (int i = 0; i < mine.at.length; i++) {
                Milestone mark = you.milestones().get(i);
                mine.node(i, mark.at(), end, mark.reached() || you.count() >= mark.at(), mark.unlock(), mark.leafOrZero(),
                        inside);
            }
        }
        view.you = mine;

        Standing own = hasTop ? ownRow(event, username) : null;
        int rows = hasTop ? event.top().size() + (own == null ? 0 : 1) : 0;
        view.place = new String[rows];
        view.player = new String[rows];
        view.score = new String[rows];
        for (int i = 0; i < rows; i++) {
            boolean apart = i == event.top().size();
            Standing row = apart ? own : event.top().get(i);
            view.place[i] = Integer.toString(apart ? event.you().rank() : i + 1);
            view.score[i] = count(row.count());
            view.player[i] = PixelArt.fit(row.username() == null ? "" : row.username(),
                    board - 2 * PAD - 18 - PixelArt.measure(view.score[i], 10) - 6, 10);
            if (apart || username != null && username.equalsIgnoreCase(row.username())) view.own = i;
        }

        float half = width / 2;
        float words = Math.max(view.nameWidth, Math.max(PixelArt.measure(view.tagline, 10), PixelArt.measure(view.status, 10)))
                / 2 + 8;
        view.texts = EventSky.keepClear(view.text, 0, -words, 40, words, view.head - 4);
        view.texts = EventSky.keepClear(view.text, view.texts, -24, 4, 24, 48);
        view.texts = EventSky.keepClear(view.text, view.texts, half - 11 - BUTTON, 5, half - 5, 11 + BUTTON);
        for (int tile = 0; tile < view.tiles; tile++) {
            view.texts = EventSky.keepClear(view.text, view.texts, view.tileX[tile] - 3 - half, view.tileY[tile] - 3,
                    view.tileX[tile] + view.tileWidth[tile] + 3 - half, view.tileY[tile] + view.tileHeight + 3);
        }
        return view;
    }

    private void rebuild(float width, float height, long clock) {
        builtWidth = width;
        builtHeight = height;
        builtAt = clock;
        stale = false;
        panel = QuestBoardScreen.panel(width, height);
        float room = Math.max(0, panel.width() - 8);
        columnWidth = PixelArt.snap(Math.min(COLUMN, room), 2);
        columnX = PixelArt.snap(panel.x() + (room - columnWidth) / 2, 1);
        scrollBar = new UiBounds(panel.right() - 3, panel.y(), 3, panel.height());

        Instant now = Instant.now();
        State state = service().state();
        List<Event> events = state == State.READY ? ordered(service().events().events(), now) : List.of();
        Event shown = null;
        for (Event event : events) {
            if (shown == null || event.slug().equals(chosen)) shown = event;
        }
        List<Tab> built = new ArrayList<>(events.size());
        if (events.size() > 1) {
            float most = (Math.max(60, width - panel.x() - 2 * MARGIN - 110) - (events.size() - 1) * TAB_GAP) / events.size() - 9;
            float x = panel.x();
            for (Event event : events) {
                String name = PixelArt.fit(event.name(), most, 10);
                float wide = 9 + PixelArt.measure(name, 10);
                built.add(new Tab(event.slug(), name, EventSky.of(event.theme()), x, wide));
                x += wide + TAB_GAP;
            }
        }
        tabs = built;
        View before = view;
        boolean kept = before != null && shown != null && before.event.slug().equals(shown.slug());
        view = shown == null ? null : view(shown, columnWidth, now, username());
        if (view == null) {
            chosen = null;
            empty = EventSky.ofTheMod();
            emptyLine = PixelArt.fit(statusLine(state), columnWidth - 2 * SIDE, 10);
            return;
        }
        chosen = shown.slug();
        if (!kept) return;
        view.nameLeft = before.nameLeft;
        view.nameTop = before.nameTop;
        view.buttonX = before.buttonX;
        view.buttonY = before.buttonY;
        view.drawn = before.drawn;
    }

    @Override
    protected void draw(UiCanvas canvas) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        long clock = Clocks.monotonicMillis();
        if (stale || width != builtWidth || height != builtHeight || clock - builtAt >= REFRESH_MS) {
            rebuild(width, height, clock);
        }
        drawMenu(canvas, HEADER_HEIGHT);
        UiKit.title(canvas, "Events", width - MARGIN, HEADER_HEIGHT / 2, 18, RIGHT);
        for (int i = 0; i < tabs.size(); i++) tab(canvas, tabs.get(i));

        if (view == null) {
            empty.panel(canvas, columnX, panel.y(), columnWidth, 60, ROUND, clock, 1f, EventSky.NO_TEXT, 0);
            EventSky.mark(canvas, Mark.SPARK, columnX + columnWidth / 2, panel.y() + 22, 2, empty.accent.at(1f));
            EventSky.text(canvas, empty.white, BODY, emptyLine, columnX + columnWidth / 2, panel.y() + 40, 10, CENTER);
            return;
        }

        scroll.setMax(view.height - panel.height());
        boolean inView = pointer.y() >= panel.y() && pointer.y() < panel.bottom();
        if (!scroll.canScroll()) {
            page(canvas, view, columnX, panel.y(), clock, inView);
            return;
        }
        canvas.save();
        canvas.scissor(panel.x(), panel.y(), panel.width(), panel.height());
        page(canvas, view, columnX, panel.y() - scroll.offset(), clock, inView);
        canvas.restore();
        scroll.draw(canvas, scrollBar);
    }

    private void tab(UiCanvas canvas, Tab tab) {
        boolean on = tab.slug().equals(chosen);
        boolean over = tab.holds(pointer);
        float cy = HEADER_HEIGHT / 2;
        EventSky.mark(canvas, Mark.SPARK, tab.x() + 2.5f, cy, 1, tab.sky().accent.at(on || over ? 1f : 0.6f));
        EventSky.text(canvas, on ? tab.sky().accent : tab.sky().white, on ? 1f : over ? BODY : MUTED, tab.name(), tab.x() + 9, cy,
                10, LEFT);
        if (!on) return;
        EventLight.glow(canvas, tab.sky().accent, tab.x() + tab.width() / 2, cy + 8.5f, tab.width() / 2 + 4, 4, 0.45f);
        canvas.fillHorizontalGradient(tab.x(), cy + 8, tab.width(), 1, tab.sky().accent.at(1f), tab.sky().accent2.at(1f));
    }

    private void page(UiCanvas canvas, View view, float x, float y, long clock, boolean inView) {
        EventSky sky = view.sky;
        float w = view.width;
        float mid = x + w / 2;
        sky.panel(canvas, x, y, w, view.height, ROUND, clock, 1f, view.text, view.texts);

        EventLight.glow(canvas, sky.accent, mid, y + 26, 34, 0.55f);
        if (view.art != null || view.sprite != null) {
            EventLight.icon(canvas, view.art, view.sprite, mid, y + 26, 36, 1f);
        } else {
            EventSky.mark(canvas, Mark.STAR, mid, y + 26, 3, sky.accent.at(1f));
        }

        float nameY = y + 56;
        view.nameLeft = mid - view.nameWidth / 2 - 2;
        view.nameTop = nameY - view.nameSize / 2 - 2;
        view.buttonX = x + w - 8 - BUTTON;
        view.buttonY = y + 8;
        view.drawn = true;
        boolean overName = inView && view.overName(pointer);
        boolean overButton = inView && view.overButton(pointer);
        EventLight.glow(canvas, sky.accent, mid, nameY, view.nameWidth / 2 + 24, 16, overName ? 0.3f : 0.16f);
        EventSky.text(canvas, overName ? sky.accent2 : sky.accent, 1f, view.name, mid, nameY, view.nameSize, CENTER);
        if (overName) canvas.fillRect(view.nameLeft + 2, nameY + view.nameSize / 2, view.nameWidth, 1, sky.accent2.at(1f));
        EventSky.text(canvas, sky.white, BODY, view.tagline, mid, y + 72, 10, CENTER);
        EventSky.text(canvas, sky.white, BODY, view.taglineMore, mid, y + 72 + ROW, 10, CENTER);
        EventSky.text(canvas, sky.accent2, 1f, view.status, mid, y + view.head - 9, 10, CENTER);

        if (view.link != null) {
            EventSky.tile(canvas, view.buttonX, view.buttonY, BUTTON, BUTTON, 4, sky.white.at(overButton ? 0.2f : 0.08f));
            EventSky.outline(canvas, view.buttonX, view.buttonY, BUTTON, BUTTON, 4, sky.white.at(overButton ? 0.5f : 0.22f));
            UiKit.icon(canvas, UiKit.Icon.EXTERNAL, view.buttonX + BUTTON / 2, view.buttonY + BUTTON / 2, 10,
                    (overButton ? sky.white : sky.accent2).at(1f));
        }

        int tile = 0;
        if (view.goal != null) rail(canvas, view, view.goal, x, y, tile++, inView);
        rail(canvas, view, view.you, x, y, tile++, inView);
        if (view.place.length > 0) standings(canvas, view, x, y, tile);
    }

    private static float row(float top, float index) {
        return top + PAD + ROW * (index + 0.5f);
    }

    private static void tile(UiCanvas canvas, EventSky sky, float x, float y, float w, float h) {
        EventSky.tile(canvas, x, y, w, h, TILE_ROUND, sky.white.at(0.055f));
        EventSky.outline(canvas, x, y, w, h, TILE_ROUND, sky.white.at(0.13f));
    }

    private static void heading(UiCanvas canvas, EventSky sky, String label, String aside, float left, float right, float cy) {
        EventSky.mark(canvas, Mark.SPARK, left + 2.5f, cy, 1, sky.accent.at(1f));
        EventSky.text(canvas, sky.white, 1f, label, left + 9, cy, 10, LEFT);
        EventSky.text(canvas, sky.accent2, 1f, aside, right, cy, 10, RIGHT);
    }

    private void rail(UiCanvas canvas, View view, Rail rail, float pageX, float pageY, int tile, boolean inView) {
        EventSky sky = view.sky;
        float x = pageX + view.tileX[tile];
        float y = pageY + view.tileY[tile];
        float w = view.tileWidth[tile];
        tile(canvas, sky, x, y, w, view.tileHeight);
        float left = x + PAD;
        float right = x + w - PAD;
        heading(canvas, sky, rail.heading, rail.aside, left, right, row(y, 0));
        if (rail.missing != null) {
            for (int line = 0; line < rail.missing.length; line++) {
                EventSky.text(canvas, sky.white, MUTED, rail.missing[line], left, row(y, 2 + line), 10, LEFT);
            }
            return;
        }
        EventSky.text(canvas, sky.white, 1f, rail.count, left, row(y, 1.5f), 20, LEFT);
        EventSky.text(canvas, sky.white, MUTED, rail.goal, left + rail.countWidth + 6, row(y, 1.5f) + 3, 10, LEFT);
        EventSky.text(canvas, sky.white, MUTED, rail.rest, left, row(y, 3), 10, LEFT);

        float lineY = row(y, 5);
        float from = left + 4;
        float to = right - 4;
        sky.line(canvas, from, lineY, to - from, rail.ratio, 1f);
        int hovered = -1;
        for (int i = 0; i < rail.at.length; i++) {
            float nodeX = from + (to - from) * rail.at[i];
            if (inView && Math.abs(pointer.x() - nodeX) <= 5.5f && Math.abs(pointer.y() - lineY) <= 8) hovered = i;
        }
        int shown = hovered >= 0 ? hovered : rail.next >= 0 ? rail.next : rail.at.length - 1;
        for (int i = 0; i < rail.at.length; i++) {
            float nodeX = from + (to - from) * rail.at[i];
            boolean reached = rail.reached[i];
            if (i == shown) {
                EventLight.glow(canvas, reached ? sky.accent2 : sky.white, nodeX, lineY, 9, 0.5f);
                canvas.strokeCircle(nodeX, lineY, 6.5f, 0.75f, (i == hovered ? sky.white : sky.accent2).at(0.9f));
            }
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, nodeX, lineY, 1,
                    reached ? sky.accent2.at(1f) : sky.white.at(i == shown ? 0.95f : MUTED));
        }
        if (shown < 0) return;

        boolean reached = rail.reached[shown];
        float labelY = row(y, 7);
        EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, left + 3.5f, labelY, 1,
                reached ? sky.accent.at(1f) : sky.white.at(0.7f));
        EventSky.text(canvas, reached ? sky.accent : sky.white, 1f, rail.label[shown], left + 11, labelY, 10, LEFT);
        EventSky.text(canvas, sky.white, MUTED, rail.state[shown], left + 11 + rail.labelWidth[shown] + 5, labelY, 10, LEFT);
        if (rail.leaf[shown] != null) {
            EventSky.text(canvas, sky.accent2, 1f, rail.leaf[shown], right - 12, labelY, 10, RIGHT);
            UiImage leaf = PixelArt.asset("leaf_glyph");
            if (leaf != null) canvas.drawImage(leaf, right - 9, labelY - 4.5f, 9, 9, 1f);
        }
        String[] lines = rail.lines[shown];
        for (int line = 0; line < lines.length; line++) {
            EventSky.text(canvas, sky.white, BODY, lines[line], left, row(y, 8 + line), 10, LEFT);
        }
    }

    private static void standings(UiCanvas canvas, View view, float pageX, float pageY, int tile) {
        EventSky sky = view.sky;
        float x = pageX + view.tileX[tile];
        float y = pageY + view.tileY[tile];
        float w = view.tileWidth[tile];
        tile(canvas, sky, x, y, w, view.tileHeight);
        float left = x + PAD;
        float right = x + w - PAD;
        heading(canvas, sky, "Standings", null, left, right, row(y, 0));
        for (int i = 0; i < view.place.length; i++) {
            boolean own = i == view.own;
            float cy = row(y, 1 + i);
            if (own) EventSky.tile(canvas, left - 4, cy - ROW / 2f, right - left + 8, ROW, 3, sky.accent.at(0.2f));
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : MUTED, view.place[i], left + 12, cy, 10, RIGHT);
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : BODY, view.player[i], left + 18, cy, 10, LEFT);
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : BODY, view.score[i], right, cy, 10, RIGHT);
        }
    }

    static String count(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    static URI siteLink(String url) {
        if (url == null) return null;
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            boolean ours = host != null && (host.equals(SITE_HOST) || host.endsWith("." + SITE_HOST));
            return "https".equals(uri.getScheme()) && ours ? uri : null;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private QuestBoardScreen.Panel panel() {
        return QuestBoardScreen.panel(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
    }

    private static boolean within(QuestBoardScreen.Panel panel, UiPointer at) {
        return at.x() >= panel.x() && at.x() < panel.right() && at.y() >= panel.y() && at.y() < panel.bottom();
    }

    private void choose(String slug) {
        if (slug.equals(chosen)) return;
        chosen = slug;
        view = null;
        scroll.reset();
        stale = true;
    }

    private void step(int by) {
        for (int i = 0; i < tabs.size(); i++) {
            if (!tabs.get(i).slug().equals(chosen)) continue;
            choose(tabs.get(Math.floorMod(i + by, tabs.size())).slug());
            return;
        }
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        UiPointer at = UiPointer.at(click);
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (clickSidebar(at)) return true;
            for (Tab tab : tabs) {
                if (!tab.holds(at)) continue;
                choose(tab.slug());
                return true;
            }
            if (view != null && within(panel(), at) && (view.overName(at) || view.overButton(at))) {
                Util.getPlatform().openUri(view.link);
                return true;
            }
        }
        return super.mouseClicked(click, outsideScreen);
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> step(-1);
            case InputConstants.KEY_RIGHT -> step(1);
            case InputConstants.KEY_UP -> scroll.scrollBy(-SCROLL_SPEED);
            case InputConstants.KEY_DOWN -> scroll.scrollBy(SCROLL_SPEED);
            default -> {
                return super.keyPressed(event);
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!within(panel(), UiPointer.at(mouseX, mouseY))) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        scroll.scrollBy(-(float) scrollY * SCROLL_SPEED);
        return true;
    }

    @Override
    public Component getNarrationMessage() {
        StringBuilder narration = new StringBuilder("Sequoia Events. ");
        Instant now = Instant.now();
        List<Event> events = ordered(service().events().events(), now);
        if (events.isEmpty()) return Component.literal(narration.append(statusLine(service().state())).toString());
        for (Event event : events) {
            narration.append(event.name()).append(", ").append(statusLine(event, now)).append(". ");
            Goal goal = event.goal();
            if (goal != null && goal.current() != null) {
                narration.append("Guild ").append(count(goal.current())).append(" of ").append(count(goal.target()))
                        .append(" ").append(goal.label()).append(". ");
            }
            You you = event.you();
            if (you != null) {
                narration.append("You ").append(count(you.count())).append(" ").append(event.unit());
                Milestone next = you.next();
                if (next != null) narration.append(", next at ").append(count(next.at())).append(": ").append(EventCard.reward(next));
                narration.append(". ");
            }
        }
        return Component.literal(narration.toString());
    }
}
