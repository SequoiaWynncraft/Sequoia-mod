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
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jetbrains.annotations.NotNull;

public final class EventsScreen extends SequoiaPanelScreen {

    static final float COLUMN = 440;
    static final float TWO_COLUMNS_FROM = 380;
    static final String SITE_HOST = "seqwawa.com";
    static final long REFRESH_MS = 250;

    private static final float MARGIN = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float CARD_GAP = 8;
    private static final float SCROLL_SPEED = 30;
    private static final float SIDE = 16;
    private static final int HEAD = 90;
    private static final int HEADING = 13;
    private static final int FIGURES = 17;
    private static final int LINE = 13;
    private static final int ROW = 11;
    private static final int GAP = 8;
    private static final int FOOT = 4;
    private static final float SPLIT = 0.58f;
    private static final float BUTTON = 16;

    private final ScrollPane scroll = new ScrollPane();
    private List<View> views = List.of();
    private EventSky empty = EventSky.plain();
    private String emptyLine = "";
    private QuestBoardScreen.Panel panel = QuestBoardScreen.panel(0, 0);
    private UiBounds scrollBar = new UiBounds(0, 0, 0, 0);
    private float columnX;
    private float columnWidth;
    private float total;
    private float builtWidth = -1;
    private float builtHeight = -1;
    private long builtAt = Long.MIN_VALUE;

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
        builtAt = Long.MIN_VALUE;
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

    static int meterLines(int milestones) {
        return HEADING + FIGURES + LINE + milestones * ROW + GAP;
    }

    static int goalLines(Event event) {
        return event.goal() == null ? 0 : meterLines(event.goal().milestones().size());
    }

    static int yourLines(Event event) {
        return event.you() == null ? HEADING + ROW + GAP : meterLines(event.you().milestones().size());
    }

    static int topLines(Event event, String username) {
        if (event.top().isEmpty()) return 0;
        return HEADING + event.top().size() * ROW + (ownRow(event, username) == null ? 0 : ROW + 3) + GAP;
    }

    static boolean columns(Event event, float width) {
        return width >= TWO_COLUMNS_FROM && !event.top().isEmpty();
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
        int progress = goalLines(event) + yourLines(event);
        int top = topLines(event, username);
        return head(event, width) + (columns(event, width) ? Math.max(progress, top) : progress + top) + FOOT;
    }

    private static String username() {
        return SeqClient.mc == null || SeqClient.mc.getUser() == null ? null : SeqClient.mc.getUser().getName();
    }

    private static final class Meter {
        final String heading;
        String aside;
        String missing;
        String count = "";
        float countWidth;
        String rest = "";
        float ratio;
        final String[] at;
        final String[] unlock;
        final String[] leaf;
        final float[] leafWidth;
        final float[] mark;
        final boolean[] reached;
        float atWidth;

        Meter(String heading, int milestones) {
            this.heading = heading;
            at = new String[milestones];
            unlock = new String[milestones];
            leaf = new String[milestones];
            leafWidth = new float[milestones];
            mark = new float[milestones];
            reached = new boolean[milestones];
        }

        void row(int index, long count, long end, boolean done, String reward, long paid) {
            at[index] = count(count);
            atWidth = Math.max(atWidth, PixelArt.measure(at[index], 10));
            mark[index] = end <= 0 ? 0 : Math.min(1f, count / (float) end);
            reached[index] = done;
            leaf[index] = paid > 0 ? "+" + count(paid) : null;
            leafWidth[index] = paid > 0 ? PixelArt.measure(leaf[index], 10) + 16 : 0;
            unlock[index] = reward == null ? "" : reward.strip();
        }

        void fit(float room) {
            for (int i = 0; i < at.length; i++) {
                unlock[i] = PixelArt.fit(unlock[i], room - 16 - atWidth - 6 - leafWidth[i], 10);
            }
            rest = PixelArt.fit(rest, room - countWidth - 6 - (aside == null ? 0 : PixelArt.measure(aside, 10) + 6), 10);
        }
    }

    private static final class View {
        Event event;
        EventSky sky;
        URI link;
        float height;
        boolean columns;
        String name;
        float nameSize;
        float nameWidth;
        String tagline;
        String taglineMore;
        String status;
        int head;
        final float[] text = new float[20];
        int texts;
        UiImage icon;
        Meter goal;
        Meter you;
        String[] place = new String[0];
        String[] player = new String[0];
        String[] score = new String[0];
        int own = -1;
        boolean ownApart;
        float nameLeft;
        float nameTop;
        float buttonX;
        float buttonY;

        boolean overName(UiPointer at) {
            return link != null && at.x() >= nameLeft && at.x() <= nameLeft + nameWidth + 4 && at.y() >= nameTop
                    && at.y() <= nameTop + nameSize + 4;
        }

        boolean overButton(UiPointer at) {
            return link != null && at.x() >= buttonX && at.x() <= buttonX + BUTTON && at.y() >= buttonY
                    && at.y() <= buttonY + BUTTON;
        }
    }

    private static View view(Event event, float width, Instant now, String username) {
        View view = new View();
        view.event = event;
        view.sky = EventSky.of(event.theme());
        view.link = siteLink(event.url());
        view.height = cardHeight(event, width, username);
        view.columns = columns(event, width);
        view.head = head(event, width);
        float room = width - 2 * SIDE;
        view.nameSize = PixelArt.measure(event.name(), 20) <= room - 2 * BUTTON ? 20 : 10;
        view.name = PixelArt.fit(event.name(), room - 2 * BUTTON, view.nameSize);
        view.nameWidth = PixelArt.measure(view.name, view.nameSize);
        String tagline = event.tagline() == null ? "" : event.tagline().strip();
        int wrap = wrapAt(tagline, room);
        view.tagline = wrap > 0 ? tagline.substring(0, wrap) : PixelArt.fit(tagline, room, 10);
        view.taglineMore = wrap > 0 ? PixelArt.fit(tagline.substring(wrap + 1), room, 10) : null;
        view.status = statusLine(event, now);
        view.icon = PixelArt.asset(EventCard.icon(event));
        float split = PixelArt.snap(width * SPLIT, 1);
        float progress = view.columns ? split - SIDE - 8 : room;
        float half = width / 2;
        float words = Math.max(view.nameWidth, Math.max(PixelArt.measure(view.tagline, 10), PixelArt.measure(view.status, 10)))
                / 2 + 8;
        view.texts = EventSky.keepClear(view.text, 0, -words, 38, words, view.head - 4);
        view.texts = EventSky.keepClear(view.text, view.texts, -22, 3, 22, 45);
        view.texts = EventSky.keepClear(view.text, view.texts, half - 11 - BUTTON, 5, half - 5, 11 + BUTTON);
        view.texts = EventSky.keepClear(view.text, view.texts, SIDE - 6 - half, view.head - 5, SIDE + progress + 6 - half,
                view.height);
        if (view.columns) {
            view.texts = EventSky.keepClear(view.text, view.texts, split - 2 - half, view.head - 5, half - SIDE + 6, view.height);
        }

        Goal goal = event.goal();
        if (goal != null) {
            Meter meter = new Meter("Goal", goal.milestones().size());
            meter.count = goal.current() == null ? "-" : count(goal.current());
            meter.countWidth = PixelArt.measure(meter.count, 20);
            meter.rest = "of " + count(goal.target()) + " " + goal.label();
            meter.ratio = goal.current() == null || goal.target() <= 0 ? 0 : Math.min(1f, goal.current() / (float) goal.target());
            for (int i = 0; i < meter.at.length; i++) {
                GoalMilestone mark = goal.milestones().get(i);
                meter.row(i, mark.at(), goal.target(), goal.current() != null && goal.current() >= mark.at(), mark.unlock(), 0);
            }
            meter.fit(progress);
            view.goal = meter;
        }

        You you = event.you();
        Meter mine = new Meter("Your progress", you == null ? 0 : you.milestones().size());
        if (you == null) {
            mine.missing = PixelArt.fit("Your count is not available for this account.", progress, 10);
        } else {
            long end = you.milestones().isEmpty() ? 0 : you.milestones().getLast().at();
            mine.aside = you.rank() == null ? null : "Rank " + you.rank();
            mine.count = count(you.count());
            mine.countWidth = PixelArt.measure(mine.count, 20);
            mine.rest = (end > 0 ? "of " + count(end) + " " : "") + event.unit();
            mine.ratio = end <= 0 ? 0 : Math.min(1f, you.count() / (float) end);
            for (int i = 0; i < mine.at.length; i++) {
                Milestone mark = you.milestones().get(i);
                mine.row(i, mark.at(), end, mark.reached() || you.count() >= mark.at(), mark.unlock(), mark.leafOrZero());
            }
            mine.fit(progress);
        }
        view.you = mine;

        Standing own = ownRow(event, username);
        int rows = event.top().size() + (own == null ? 0 : 1);
        view.place = new String[rows];
        view.player = new String[rows];
        view.score = new String[rows];
        float board = view.columns ? width - split - SIDE - 4 : room;
        for (int i = 0; i < rows; i++) {
            boolean apart = i == event.top().size();
            Standing row = apart ? own : event.top().get(i);
            view.place[i] = Integer.toString(apart ? event.you().rank() : i + 1);
            view.score[i] = count(row.count());
            view.player[i] = PixelArt.fit(row.username() == null ? "" : row.username(),
                    board - 20 - PixelArt.measure(view.score[i], 10) - 6, 10);
            if (apart || username != null && username.equalsIgnoreCase(row.username())) view.own = i;
            view.ownApart |= apart;
        }
        return view;
    }

    private void rebuild(float width, float height, long clock) {
        builtWidth = width;
        builtHeight = height;
        builtAt = clock;
        panel = QuestBoardScreen.panel(width, height);
        float room = Math.max(0, panel.width() - 8);
        columnWidth = PixelArt.snap(Math.min(COLUMN, room), 2);
        columnX = PixelArt.snap(panel.x() + (room - columnWidth) / 2, 1);
        scrollBar = new UiBounds(panel.right() - 3, panel.y(), 3, panel.height());

        Instant now = Instant.now();
        State state = service().state();
        List<Event> events = state == State.READY ? ordered(service().events().events(), now) : List.of();
        String username = username();
        List<View> built = new ArrayList<>(events.size());
        total = 0;
        for (Event event : events) {
            View view = view(event, columnWidth, now, username);
            built.add(view);
            total += view.height + CARD_GAP;
        }
        views = built;
        if (built.isEmpty()) {
            empty = EventSky.ofTheMod();
            emptyLine = PixelArt.fit(statusLine(state), columnWidth - 2 * SIDE, 10);
        }
    }

    @Override
    protected void draw(UiCanvas canvas) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        long clock = Clocks.monotonicMillis();
        if (width != builtWidth || height != builtHeight || clock - builtAt >= REFRESH_MS) rebuild(width, height, clock);
        drawMenu(canvas, HEADER_HEIGHT);
        UiKit.title(canvas, "Events", width - MARGIN, HEADER_HEIGHT / 2, 18, RIGHT);

        if (views.isEmpty()) {
            empty.panel(canvas, columnX, panel.y(), columnWidth, 56, clock, 1f, 0);
            EventSky.mark(canvas, Mark.SPARK, columnX + columnWidth / 2, panel.y() + 20, 2, empty.accent.at(1f));
            EventSky.text(canvas, empty.white, BODY, emptyLine, columnX + columnWidth / 2, panel.y() + 38, 10, CENTER);
            return;
        }

        scroll.setMax(total - CARD_GAP - panel.height());
        boolean inView = pointer.y() >= panel.y() && pointer.y() < panel.bottom();
        canvas.save();
        canvas.scissor(panel.x(), panel.y(), panel.width(), panel.height());
        float top = panel.y() - scroll.offset();
        for (int i = 0; i < views.size(); i++) {
            View view = views.get(i);
            if (top < panel.bottom() && top + view.height > panel.y()) card(canvas, view, columnX, top, columnWidth, clock, inView);
            top += view.height + CARD_GAP;
        }
        canvas.restore();
        scroll.draw(canvas, scrollBar);
    }

    private void card(UiCanvas canvas, View view, float x, float y, float w, long clock, boolean inView) {
        EventSky sky = view.sky;
        float mid = x + w / 2;
        sky.panel(canvas, x, y, w, view.height, clock, 1f, 0, view.text, view.texts);

        EventSky.glow(canvas, sky.accent, mid, y + 24, 26, 0.6f);
        if (view.icon != null && view.icon.width() <= 32) {
            float side = view.icon.width() * 2;
            canvas.drawImage(view.icon, mid - side / 2, y + 24 - side / 2, side, side, 1f);
        } else {
            EventSky.mark(canvas, Mark.STAR, mid, y + 24, 3, sky.accent.at(1f));
        }

        float nameY = y + 51;
        view.nameLeft = mid - view.nameWidth / 2 - 2;
        view.nameTop = nameY - view.nameSize / 2 - 2;
        view.buttonX = x + w - 8 - BUTTON;
        view.buttonY = y + 8;
        boolean overName = inView && view.overName(pointer);
        boolean overButton = inView && view.overButton(pointer);
        EventSky.text(canvas, overName ? sky.accent2 : sky.accent, 1f, view.name, mid, nameY, view.nameSize, CENTER);
        if (overName) canvas.fillRect(view.nameLeft + 2, nameY + view.nameSize / 2, view.nameWidth, 1, sky.accent2.at(1f));
        EventSky.text(canvas, sky.white, BODY, view.tagline, mid, y + 66, 10, CENTER);
        EventSky.text(canvas, sky.white, BODY, view.taglineMore, mid, y + 66 + ROW, 10, CENTER);
        EventSky.text(canvas, sky.accent2, 1f, view.status, mid, y + view.head - 11, 10, CENTER);

        if (view.link != null) {
            float edge = canvas.metrics().uiPixel();
            canvas.fillRect(view.buttonX, view.buttonY, BUTTON, BUTTON, sky.white.at(overButton ? 0.18f : 0.07f));
            canvas.fillRect(view.buttonX, view.buttonY, BUTTON, edge, sky.white.at(0.22f));
            canvas.fillRect(view.buttonX, view.buttonY + BUTTON - edge, BUTTON, edge, sky.white.at(0.12f));
            canvas.fillRect(view.buttonX, view.buttonY, edge, BUTTON, sky.white.at(0.16f));
            canvas.fillRect(view.buttonX + BUTTON - edge, view.buttonY, edge, BUTTON, sky.white.at(0.16f));
            UiKit.icon(canvas, UiKit.Icon.EXTERNAL, view.buttonX + BUTTON / 2, view.buttonY + BUTTON / 2, 10,
                    (overButton ? sky.white : sky.accent2).at(1f));
        }

        float left = x + SIDE;
        float right = x + w - SIDE;
        float split = view.columns ? x + PixelArt.snap(w * SPLIT, 1) : right;
        float progressRight = view.columns ? split - 8 : right;
        float cursor = y + view.head;
        if (view.goal != null) cursor = meter(canvas, sky, view.goal, left, progressRight, cursor);
        cursor = meter(canvas, sky, view.you, left, progressRight, cursor);
        if (view.place.length > 0) {
            standings(canvas, view, view.columns ? split + 4 : left, right, view.columns ? y + view.head : cursor);
        }
    }

    private static void heading(UiCanvas canvas, EventSky sky, String label, String aside, float left, float right, float cy) {
        EventSky.mark(canvas, Mark.SPARK, left + 2.5f, cy, 1, sky.accent.at(1f));
        EventSky.text(canvas, sky.white, 1f, label, left + 9, cy, 10, LEFT);
        EventSky.text(canvas, sky.accent2, 1f, aside, right, cy, 10, RIGHT);
    }

    private static float meter(UiCanvas canvas, EventSky sky, Meter meter, float left, float right, float top) {
        heading(canvas, sky, meter.heading, meter.aside, left, right, top + 5);
        if (meter.missing != null) {
            EventSky.text(canvas, sky.white, MUTED, meter.missing, left, top + HEADING + 5, 10, LEFT);
            return top + HEADING + ROW + GAP;
        }
        float figures = top + HEADING + 8;
        EventSky.text(canvas, sky.white, 1f, meter.count, left, figures, 20, LEFT);
        EventSky.text(canvas, sky.white, MUTED, meter.rest, left + meter.countWidth + 6, figures + 3, 10, LEFT);

        float lineY = top + HEADING + FIGURES + 6;
        float from = left + 2;
        float to = right - 4;
        sky.line(canvas, from, lineY, to - from, meter.ratio, 1f);
        for (int i = 0; i < meter.at.length; i++) {
            if (meter.mark[i] <= 0) continue;
            EventSky.mark(canvas, meter.reached[i] ? Mark.STAR : Mark.HOLLOW, from + (to - from) * meter.mark[i], lineY, 1,
                    meter.reached[i] ? sky.accent2.at(1f) : sky.white.at(MUTED));
        }

        float cy = top + HEADING + FIGURES + LINE + 5;
        for (int i = 0; i < meter.at.length; i++) {
            boolean reached = meter.reached[i];
            EventSky.mark(canvas, reached ? Mark.STAR : Mark.HOLLOW, left + 3.5f, cy, 1,
                    reached ? sky.accent.at(1f) : sky.white.at(0.4f));
            EventSky.text(canvas, reached ? sky.accent : sky.white, reached ? 1f : MUTED, meter.at[i], left + 12 + meter.atWidth,
                    cy, 10, RIGHT);
            EventSky.text(canvas, sky.white, reached ? 1f : MUTED, meter.unlock[i], left + 18 + meter.atWidth, cy, 10, LEFT);
            if (meter.leaf[i] != null) {
                EventSky.text(canvas, sky.accent2, reached ? 1f : 0.7f, meter.leaf[i], right - 12, cy, 10, RIGHT);
                UiImage leaf = PixelArt.asset("leaf_glyph");
                if (leaf != null) canvas.drawImage(leaf, right - 9, cy - 4.5f, 9, 9, reached ? 1f : 0.7f);
            }
            cy += ROW;
        }
        return top + meterLines(meter.at.length);
    }

    private static void standings(UiCanvas canvas, View view, float left, float right, float top) {
        EventSky sky = view.sky;
        heading(canvas, sky, "Standings", null, left, right, top + 5);
        float cy = top + HEADING + 5;
        for (int i = 0; i < view.place.length; i++) {
            boolean own = i == view.own;
            if (view.ownApart && i == view.place.length - 1) cy += 3;
            if (own) canvas.fillRect(left - 3, cy - 5.5f, right - left + 6, ROW, sky.accent.at(0.16f));
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : MUTED, view.place[i], left + 12, cy, 10, RIGHT);
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : BODY, view.player[i], left + 18, cy, 10, LEFT);
            EventSky.text(canvas, own ? sky.accent2 : sky.white, own ? 1f : BODY, view.score[i], right, cy, 10, RIGHT);
            cy += ROW;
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

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        UiPointer at = UiPointer.at(click);
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (clickSidebar(at)) return true;
            if (within(panel(), at)) {
                for (View view : views) {
                    if (!view.overName(at) && !view.overButton(at)) continue;
                    Util.getPlatform().openUri(view.link);
                    return true;
                }
            }
        }
        return super.mouseClicked(click, outsideScreen);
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
