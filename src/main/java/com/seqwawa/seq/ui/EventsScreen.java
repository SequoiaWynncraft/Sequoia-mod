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
import com.seqwawa.seq.map.MapPlayerHeadRenderer;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;

public final class EventsScreen extends SequoiaPanelScreen {

    static final float COLUMN = 640;
    static final float STACK_BELOW = 380;
    static final String SITE_HOST = "seqwawa.com";
    static final long REFRESH_MS = 250;
    static final int ROW = 11;
    static final float BETWEEN = 0.5f;

    private static final float MARGIN = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float SCROLL_SPEED = 30;
    private static final float SIDE = 14;
    private static final float GUTTER = 8;
    private static final float PAD = 8;
    private static final float ROUND = 10;
    private static final float TILE_ROUND = 6;
    private static final int HEAD = 90;
    private static final int FOOT = 8;
    private static final float BUTTON = 16;
    private static final float TAB_GAP = 16;
    private static final float FACE = 8;

    private final ScrollPane scroll = new ScrollPane();
    private final MapPlayerHeadRenderer heads = new MapPlayerHeadRenderer();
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

    @Override
    public void removed() {
        heads.close();
        super.removed();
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
            return left == null ? "Live" : "Ends in " + EventCard.span(left);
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

    static float progressRows(Event event) {
        float rows = event.you() == null ? 2 : 3 + event.you().milestones().size();
        return event.goal() == null ? rows : rows + BETWEEN + 3 + event.goal().milestones().size();
    }

    static int standingRows(Event event, String username) {
        return event.top().isEmpty() ? 0 : 1 + event.top().size() + (ownRow(event, username) == null ? 0 : 1);
    }

    static float tile(float rows) {
        return 2 * PAD + rows * ROW;
    }

    static boolean stacked(float width) {
        return width < STACK_BELOW;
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
        float progress = progressRows(event);
        int standings = standingRows(event, username);
        float tiles = standings == 0 ? tile(progress)
                : stacked(width) ? tile(progress) + GUTTER + tile(standings) : tile(Math.max(progress, standings));
        return head(event, width) + tiles + FOOT;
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

    private static final class Section {
        final String heading;
        String aside;
        String missing;
        String count = "";
        float countWidth;
        String goal;
        float ratio;
        int next = -1;
        final float[] at;
        final boolean[] reached;
        final String[] amount;
        final String[] reward;
        final String[] leaf;

        Section(String heading, int milestones) {
            this.heading = heading;
            at = new float[milestones];
            reached = new boolean[milestones];
            amount = new String[milestones];
            reward = new String[milestones];
            leaf = new String[milestones];
        }

        void row(int index, long count, long end, boolean done, String unlock, long paid) {
            at[index] = end <= 0 ? 0 : Math.min(1f, count / (float) end);
            reached[index] = done;
            if (!done && next < 0) next = index;
            amount[index] = count(count);
            reward[index] = unlock == null ? "" : unlock.strip();
            leaf[index] = paid > 0 ? "+" + count(paid) : null;
        }

        float rows() {
            return missing != null ? 2 : 3 + at.length;
        }
    }

    private static final class View {
        Event event;
        EventSky sky;
        URI link;
        float width;
        float height;
        int head;
        String name;
        float nameSize;
        float nameWidth;
        String tagline;
        String taglineMore;
        String status;
        UiImage sprite;
        final List<Section> sections = new ArrayList<>(2);
        float heroWidth;
        float amountWidth;
        String[] place = new String[0];
        String[] names = new String[0];
        String[] player = new String[0];
        String[] score = new String[0];
        int own = -1;
        float progressX;
        float progressY;
        float progressWidth;
        float progressHeight;
        float standingsX;
        float standingsY;
        float standingsWidth;
        float standingsHeight;
        final float[] text = new float[24];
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
        view.head = head(event, width);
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
        view.sprite = PixelArt.asset(EventCard.icon(event));

        int standings = standingRows(event, username);
        boolean stacked = stacked(width);
        float progress = progressRows(event);
        view.progressX = SIDE;
        view.progressY = view.head;
        if (standings == 0) {
            view.progressWidth = room;
            view.progressHeight = tile(progress);
        } else if (stacked) {
            view.progressWidth = room;
            view.progressHeight = tile(progress);
            view.standingsX = SIDE;
            view.standingsY = view.head + view.progressHeight + GUTTER;
            view.standingsWidth = room;
            view.standingsHeight = tile(standings);
        } else {
            view.standingsWidth = PixelArt.snap(Math.max(128, Math.min(170, room * 0.3f)), 1);
            view.progressWidth = room - GUTTER - view.standingsWidth;
            view.progressHeight = tile(Math.max(progress, standings));
            view.standingsX = SIDE + view.progressWidth + GUTTER;
            view.standingsY = view.head;
            view.standingsHeight = view.progressHeight;
        }

        Goal goal = event.goal();
        if (goal != null) {
            Section section = new Section("Guild", goal.milestones().size());
            section.aside = goal.label();
            section.count = goal.current() == null ? "-" : count(goal.current());
            section.goal = "/ " + count(goal.target());
            section.ratio = goal.current() == null || goal.target() <= 0 ? 0 : Math.min(1f, goal.current() / (float) goal.target());
            for (int i = 0; i < section.at.length; i++) {
                GoalMilestone mark = goal.milestones().get(i);
                section.row(i, mark.at(), goal.target(), goal.current() != null && goal.current() >= mark.at(), mark.unlock(), 0);
            }
            view.sections.add(section);
        }
        You you = event.you();
        Section mine = new Section("You", you == null ? 0 : you.milestones().size());
        if (you == null) {
            mine.missing = "Your count is not available for this account.";
        } else {
            long end = you.milestones().isEmpty() ? 0 : you.milestones().getLast().at();
            mine.aside = you.rank() == null ? null : "Rank " + you.rank();
            mine.count = count(you.count());
            mine.goal = end > 0 ? "/ " + count(end) + " " + event.unit() : event.unit();
            mine.ratio = end <= 0 ? 0 : Math.min(1f, you.count() / (float) end);
            for (int i = 0; i < mine.at.length; i++) {
                Milestone mark = you.milestones().get(i);
                mine.row(i, mark.at(), end, mark.reached() || you.count() >= mark.at(), mark.unlock(), mark.leafOrZero());
            }
        }
        view.sections.add(mine);

        float inside = view.progressWidth - 2 * PAD;
        for (Section section : view.sections) {
            section.countWidth = PixelArt.measure(section.count, 20);
            float beside = section.goal == null ? 0 : 6 + PixelArt.measure(section.goal, 10);
            view.heroWidth = Math.max(view.heroWidth, section.countWidth + beside);
            for (String amount : section.amount) view.amountWidth = Math.max(view.amountWidth, PixelArt.measure(amount, 10));
        }
        for (Section section : view.sections) {
            if (section.missing != null) section.missing = PixelArt.fit(section.missing, inside, 10);
            for (int i = 0; i < section.reward.length; i++) {
                float paid = section.leaf[i] == null ? 0 : PixelArt.measure(section.leaf[i], 10) + 18;
                section.reward[i] = PixelArt.fit(section.reward[i], inside - 17 - view.amountWidth - paid, 10);
            }
        }

        Standing own = standings == 0 ? null : ownRow(event, username);
        int rows = standings == 0 ? 0 : event.top().size() + (own == null ? 0 : 1);
        view.place = new String[rows];
        view.names = new String[rows];
        view.player = new String[rows];
        view.score = new String[rows];
        for (int i = 0; i < rows; i++) {
            boolean apart = i == event.top().size();
            Standing row = apart ? own : event.top().get(i);
            view.place[i] = Integer.toString(apart ? event.you().rank() : i + 1);
            view.names[i] = row.username();
            view.score[i] = count(row.count());
            view.player[i] = PixelArt.fit(row.username() == null ? "" : row.username(),
                    view.standingsWidth - 2 * PAD - 28 - PixelArt.measure(view.score[i], 10) - 6, 10);
            if (apart || username != null && username.equalsIgnoreCase(row.username())) view.own = i;
        }

        float half = width / 2;
        float words = Math.max(view.nameWidth, Math.max(PixelArt.measure(view.tagline, 10), PixelArt.measure(view.status, 10)))
                / 2 + 8;
        view.texts = EventSky.keepClear(view.text, 0, -words, 38, words, view.head - 3);
        view.texts = EventSky.keepClear(view.text, view.texts, -24, 4, 24, 46);
        view.texts = EventSky.keepClear(view.text, view.texts, half - 11 - BUTTON, 5, half - 5, 11 + BUTTON);
        view.texts = EventSky.keepClear(view.text, view.texts, view.progressX - 3 - half, view.progressY - 3,
                view.progressX + view.progressWidth + 3 - half, view.progressY + view.progressHeight + 3);
        if (rows > 0) {
            view.texts = EventSky.keepClear(view.text, view.texts, view.standingsX - 3 - half, view.standingsY - 3,
                    view.standingsX + view.standingsWidth + 3 - half, view.standingsY + view.standingsHeight + 3);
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
        Set<String> faces = new HashSet<>();
        if (view != null) {
            for (String name : view.names) {
                if (name != null) faces.add(name);
            }
        }
        heads.retain(faces);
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

        EventLight.glow(canvas, sky.accent, mid, y + 24, 34, 0.55f);
        if (view.sprite != null && view.sprite.width() <= 32) {
            EventLight.sprite(canvas, view.sprite, mid, y + 24, 2, 1f);
        } else {
            EventSky.mark(canvas, Mark.STAR, mid, y + 24, 3, sky.accent.at(1f));
        }

        float nameY = y + 54;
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
        EventSky.text(canvas, sky.white, BODY, view.tagline, mid, y + 70, 10, CENTER);
        EventSky.text(canvas, sky.white, BODY, view.taglineMore, mid, y + 70 + ROW, 10, CENTER);
        EventSky.text(canvas, sky.accent2, 1f, view.status, mid, y + view.head - 9, 10, CENTER);

        if (view.link != null) {
            EventSky.tile(canvas, view.buttonX, view.buttonY, BUTTON, BUTTON, 4, sky.white.at(overButton ? 0.2f : 0.08f));
            EventSky.outline(canvas, view.buttonX, view.buttonY, BUTTON, BUTTON, 4, sky.white.at(overButton ? 0.5f : 0.22f));
            UiKit.icon(canvas, UiKit.Icon.EXTERNAL, view.buttonX + BUTTON / 2, view.buttonY + BUTTON / 2, 10,
                    (overButton ? sky.white : sky.accent2).at(1f));
        }

        progress(canvas, view, x + view.progressX, y + view.progressY);
        if (view.place.length > 0) standings(canvas, view, x + view.standingsX, y + view.standingsY);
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

    private static void progress(UiCanvas canvas, View view, float x, float y) {
        EventSky sky = view.sky;
        tile(canvas, sky, x, y, view.progressWidth, view.progressHeight);
        float left = x + PAD;
        float right = x + view.progressWidth - PAD;
        float top = y + PAD;
        for (int i = 0; i < view.sections.size(); i++) {
            Section section = view.sections.get(i);
            if (i > 0) {
                canvas.fillRect(left, canvas.metrics().snap(top + ROW * BETWEEN / 2), right - left, canvas.metrics().uiPixel(),
                        sky.white.at(0.1f));
                top += ROW * BETWEEN;
            }
            section(canvas, view, section, left, right, top);
            top += section.rows() * ROW;
        }
    }

    private static void section(UiCanvas canvas, View view, Section section, float left, float right, float top) {
        EventSky sky = view.sky;
        heading(canvas, sky, section.heading, section.aside, left, right, top + ROW * 0.5f);
        if (section.missing != null) {
            EventSky.text(canvas, sky.white, MUTED, section.missing, left, top + ROW * 1.5f, 10, LEFT);
            return;
        }
        float band = top + ROW * 2;
        EventSky.text(canvas, sky.white, 1f, section.count, left, band, 20, LEFT);
        EventSky.text(canvas, sky.white, MUTED, section.goal, left + section.countWidth + 6, band + 3, 10, LEFT);

        float from = left + view.heroWidth + 16;
        float to = right - 6;
        if (to - from >= 40) {
            sky.line(canvas, from, band, to - from, section.ratio, 1f);
            for (int i = 0; i < section.at.length; i++) {
                float nodeX = from + (to - from) * section.at[i];
                boolean reached = section.reached[i];
                if (i == section.next) canvas.strokeCircle(nodeX, band, 6.5f, 0.75f, sky.accent2.at(0.9f));
                EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, nodeX, band, 1,
                        reached ? sky.accent2.at(1f) : sky.white.at(i == section.next ? 0.95f : MUTED));
            }
        }

        UiImage leaf = PixelArt.asset("leaf_glyph");
        for (int i = 0; i < section.at.length; i++) {
            float cy = top + ROW * (3.5f + i);
            boolean reached = section.reached[i];
            boolean next = i == section.next;
            if (next) EventSky.tile(canvas, left - 4, cy - ROW / 2f, right - left + 8, ROW, 3, sky.accent.at(0.18f));
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, left + 3.5f, cy, 1,
                    reached ? sky.accent.at(1f) : sky.white.at(next ? 0.95f : 0.45f));
            EventSky.text(canvas, reached ? sky.accent : next ? sky.accent2 : sky.white, reached || next ? 1f : MUTED,
                    section.amount[i], left + 11 + view.amountWidth, cy, 10, RIGHT);
            EventSky.text(canvas, sky.white, reached || next ? 1f : MUTED, section.reward[i], left + 17 + view.amountWidth, cy, 10,
                    LEFT);
            if (section.leaf[i] == null) continue;
            EventSky.text(canvas, sky.accent2, reached || next ? 1f : 0.7f, section.leaf[i], right - 12, cy, 10, RIGHT);
            if (leaf != null) canvas.drawImage(leaf, right - 9, cy - 4.5f, 9, 9, reached || next ? 1f : 0.7f);
        }
    }

    private void standings(UiCanvas canvas, View view, float x, float y) {
        EventSky sky = view.sky;
        tile(canvas, sky, x, y, view.standingsWidth, view.standingsHeight);
        float left = x + PAD;
        float right = x + view.standingsWidth - PAD;
        heading(canvas, sky, "Standings", null, left, right, y + PAD + ROW * 0.5f);
        for (int i = 0; i < view.place.length; i++) {
            boolean own = i == view.own;
            float cy = y + PAD + ROW * (1.5f + i);
            if (own) EventSky.tile(canvas, left - 4, cy - ROW / 2f, right - left + 8, ROW, 3, sky.accent.at(0.2f));
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : MUTED, view.place[i], left + 12, cy, 10, RIGHT);
            float faceX = canvas.metrics().snap(left + 16);
            float faceY = canvas.metrics().snap(cy - FACE / 2);
            if (view.names[i] == null || !heads.render(canvas, view.names[i], faceX + FACE / 2, faceY + FACE / 2, FACE)) {
                canvas.fillRect(faceX, faceY, FACE, FACE, sky.white.at(0.16f));
                canvas.fillRect(faceX + 2, faceY + 3, 1, 1, sky.white.at(0.5f));
                canvas.fillRect(faceX + 5, faceY + 3, 1, 1, sky.white.at(0.5f));
                canvas.fillRect(faceX + 2, faceY + 5, 4, 1, sky.white.at(0.28f));
            }
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : BODY, view.player[i], left + 28, cy, 10, LEFT);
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
