package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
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
import com.seqwawa.seq.ui.unlock.EventCard.Bar;
import com.seqwawa.seq.ui.unlock.EventCard.Look;
import com.seqwawa.seq.ui.unlock.EventCard;
import com.seqwawa.seq.ui.unlock.EventCardArt;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;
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

    static final float P = 2;
    static final float TWO_COLUMNS_FROM = 380;
    static final String SITE_HOST = "seqwawa.com";

    private static final float MARGIN = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float CARD_GAP = 6;
    private static final float SCROLL_SPEED = 30;
    private static final int HEAD = 30;
    private static final int NARROW_HEAD = 37;
    private static final int COUNT_ROW = 10;
    private static final int LINE = 6;
    private static final int SECTION_GAP = 4;
    private static final int FOOT = 5;
    private static final int TOP_HEADING = 8;
    private static final float BUTTON_WIDTH = 92;

    private final ScrollPane scroll = new ScrollPane();
    private List<UiBounds> siteButtons = List.of();
    private List<Event> drawn = List.of();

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
        service().refreshNow();
    }

    static List<Event> ordered(List<Event> events, Instant now) {
        return events.stream()
                .filter(event -> event.live(now) || event.upcoming())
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
        if (event.upcoming()) {
            return event.startsAt() == null || !now.isBefore(event.startsAt())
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

    static int goalLines(Event event) {
        Goal goal = event.goal();
        return goal == null ? 0 : COUNT_ROW + EventCardArt.BAR + 3 + goal.milestones().size() * LINE + SECTION_GAP;
    }

    static int yourLines(Event event) {
        You you = event.you();
        if (you == null) return LINE + SECTION_GAP;
        return COUNT_ROW + EventCardArt.BAR + 3 + you.milestones().size() * LINE + SECTION_GAP;
    }

    static int topLines(Event event, String username) {
        if (event.top().isEmpty()) return 0;
        return TOP_HEADING + event.top().size() * LINE + (ownRow(event, username) == null ? 0 : LINE + 2) + SECTION_GAP;
    }

    static float cardHeight(Event event, float width, String username) {
        int progress = goalLines(event) + yourLines(event);
        int button = 13;
        boolean columns = width >= TWO_COLUMNS_FROM;
        int body = columns
                ? Math.max(progress, topLines(event, username) + button)
                : progress + topLines(event, username) + button;
        return ((columns ? HEAD : NARROW_HEAD) + body + FOOT) * P;
    }

    private static String username() {
        return SeqClient.mc == null || SeqClient.mc.getUser() == null ? null : SeqClient.mc.getUser().getName();
    }

    @Override
    protected void draw(UiCanvas canvas) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        QuestBoardScreen.Panel panel = QuestBoardScreen.panel(width, height);
        drawMenu(canvas, HEADER_HEIGHT);
        UiKit.title(canvas, "Events", width - MARGIN, HEADER_HEIGHT / 2, 18, RIGHT);

        Instant now = Instant.now();
        State state = service().state();
        List<Event> events = state == State.READY ? ordered(service().events().events(), now) : List.of();
        float contentWidth = PixelArt.snap(Math.max(0, panel.width() - 6) - P / 2, P);
        if (events.isEmpty()) {
            drawn = List.of();
            siteButtons = List.of();
            float h = 24 * P;
            Color accent = color(ACCENT_SECONDARY);
            PixelArt.pixelPanel(canvas, panel.x(), panel.y(), contentWidth, h, P,
                    PixelArt.mix(accent, color(BACKGROUND_POPUP), 0.35f), 1f, PixelArt.SEE_THROUGH);
            PixelArt.outlinedText(canvas, "EVENTS", panel.x() + 5 * P, panel.y() + 8 * P, 10, accent, 1f, LEFT);
            PixelArt.fitted(canvas, statusLine(state), panel.x() + 5 * P, panel.y() + 16 * P, contentWidth - 10 * P, 10,
                    color(TEXT_SECONDARY), 1f);
            return;
        }

        String username = username();
        float total = 0;
        for (Event event : events) total += cardHeight(event, contentWidth, username) + CARD_GAP;
        scroll.setMax(total - CARD_GAP - panel.height());

        List<UiBounds> buttons = new ArrayList<>(events.size());
        long clock = Clocks.monotonicMillis();
        canvas.save();
        canvas.scissor(panel.x(), panel.y(), panel.width(), panel.height());
        float top = panel.y() - scroll.offset();
        for (Event event : events) {
            float cardHeight = cardHeight(event, contentWidth, username);
            buttons.add(card(canvas, event, panel.x(), top, contentWidth, cardHeight, now, clock, username, panel));
            top += cardHeight + CARD_GAP;
        }
        canvas.restore();
        drawn = events;
        siteButtons = List.copyOf(buttons);
        scroll.draw(canvas, new UiBounds(panel.right() - 3, panel.y(), 3, panel.height()));
    }

    private UiBounds card(UiCanvas canvas, Event event, float x, float y, float w, float h, Instant now, long clock,
            String username, QuestBoardScreen.Panel panel) {
        float p = P;
        Look look = Look.of(event.theme());
        Color muted = look.muted();
        EventCardArt.panel(canvas, x, y, w, h, p, look, 1f);
        PixelArt.iconTile(canvas, EventCard.icon(event), x + 5 * p, y + 5 * p, 22 * p, p, look.accent(), 1f);

        float left = x + 32 * p;
        float right = x + w - 6 * p;
        boolean columns = w >= TWO_COLUMNS_FROM;
        String status = statusLine(event, now);
        float statusWidth = columns ? PixelArt.outlinedInkWidth(status, 10) + 4 * p : 0;
        float nameSize = columns || PixelArt.outlinedInkWidth(event.name(), 20) <= right - left ? 20 : 10;
        String name = PixelArt.fit(event.name(), right - left - statusWidth, nameSize);
        float nameEnd = left + PixelArt.outlinedInkWidth(name, nameSize) + 4 * p;
        EventCardArt.stars(canvas, look, nameEnd, y + 4 * p, right - statusWidth - nameEnd, 11 * p, p, clock, 1f);
        PixelArt.outlinedText(canvas, name, left, y + 10 * p, nameSize, look.accent(), 1f, LEFT);
        if (columns) {
            PixelArt.outlinedText(canvas, status, right, y + 9 * p, 10, look.accentSecondary(), 1f, RIGHT);
        } else {
            PixelArt.outlinedText(canvas, PixelArt.fit(status, right - left, 10), left, y + 20 * p, 10,
                    look.accentSecondary(), 1f, LEFT);
        }
        if (event.tagline() != null) {
            float taglineLeft = columns ? left : x + 6 * p;
            PixelArt.fitted(canvas, event.tagline(), taglineLeft, y + (columns ? 20 : 32) * p, right - taglineLeft, 10, muted,
                    1f);
        }

        float bodyLeft = x + 6 * p;
        float bodyTop = y + (columns ? HEAD : NARROW_HEAD) * p;
        float split = columns ? PixelArt.snap(x + w * 0.6f, p) : right;
        float progressRight = columns ? split - 5 * p : right;

        float cursor = bodyTop;
        Goal goal = event.goal();
        if (goal != null) {
            Bar bar = EventCard.guildBar(goal, goal);
            if (bar == null) {
                PixelArt.outlinedText(canvas, "Guild", bodyLeft, cursor + 7 * p, 10, look.accentSecondary(), 1f, LEFT);
                PixelArt.fitted(canvas, "The guild count is not available right now.", bodyLeft + 30 * p, cursor + 7 * p,
                        progressRight - bodyLeft - 30 * p, 10, muted, 1f);
            } else {
                countRow(canvas, look, "Guild", bar, null, bodyLeft, progressRight, cursor);
            }
            cursor += (COUNT_ROW + EventCardArt.BAR + 3) * p;
            for (GoalMilestone mark : goal.milestones()) {
                boolean reached = goal.current() != null && goal.current() >= mark.at();
                milestoneRow(canvas, look, reached, mark.at(), mark.unlock(), 0, bodyLeft, progressRight, cursor + 3 * p);
                cursor += LINE * p;
            }
            cursor += SECTION_GAP * p;
        }

        You you = event.you();
        if (you == null) {
            PixelArt.outlinedText(canvas, "You", bodyLeft, cursor + 3 * p, 10, look.accentSecondary(), 1f, LEFT);
            PixelArt.fitted(canvas, "Your count is not available for this account.", bodyLeft + 22 * p, cursor + 3 * p,
                    progressRight - bodyLeft - 22 * p, 10, muted, 1f);
        } else {
            String rank = you.rank() == null ? null : "Rank " + you.rank();
            countRow(canvas, look, "You", EventCard.yourBar(you, you, event.unit()), rank, bodyLeft, progressRight, cursor);
            cursor += (COUNT_ROW + EventCardArt.BAR + 3) * p;
            for (Milestone mark : you.milestones()) {
                boolean reached = mark.reached() || you.count() >= mark.at();
                milestoneRow(canvas, look, reached, mark.at(), mark.unlock(), mark.leafOrZero(), bodyLeft, progressRight,
                        cursor + 3 * p);
                cursor += LINE * p;
            }
        }

        float topLeft = columns ? split + 3 * p : bodyLeft;
        float topTop = columns ? bodyTop : bodyTop + (goalLines(event) + yourLines(event)) * p;
        if (!event.top().isEmpty()) standings(canvas, event, look, username, topLeft, right, topTop);

        UiBounds button = new UiBounds(right - BUTTON_WIDTH, y + h - FOOT * p - UiKit.CONTROL_HEIGHT, BUTTON_WIDTH,
                UiKit.CONTROL_HEIGHT);
        boolean inView = pointer.y() >= panel.y() && pointer.y() < panel.bottom();
        UiKit.action(canvas, button, "Open on site", inView && button.contains(pointer), UiKit.Tone.SECONDARY);
        return button;
    }

    private static void countRow(UiCanvas canvas, Look look, String label, Bar bar, String aside, float left, float right,
            float top) {
        float p = P;
        float cy = top + 5 * p;
        float small = cy + 2 * p;
        PixelArt.outlinedText(canvas, label, left, small, 10, look.accentSecondary(), 1f, LEFT);
        float cursor = left + PixelArt.outlinedInkWidth(label, 10) + 3 * p;
        String count = count(bar.to());
        PixelArt.outlinedText(canvas, count, cursor, cy, 20, color(TEXT_PRIMARY), 1f, LEFT);
        cursor += PixelArt.outlinedInkWidth(count, 20) + 2 * p;
        String rest = (bar.end() > bar.start() ? "/ " + count(bar.end()) + " " : "") + (bar.unit() == null ? "" : bar.unit());
        float asideWidth = aside == null ? 0 : PixelArt.outlinedInkWidth(aside, 10) + 4 * p;
        PixelArt.fitted(canvas, rest, cursor, small, right - cursor - asideWidth, 10, look.muted(), 1f);
        if (aside != null) PixelArt.outlinedText(canvas, aside, right, small, 10, look.accentSecondary(), 1f, RIGHT);
        EventCardArt.bar(canvas, bar, look, left, top + COUNT_ROW * p, right - left, EventCardArt.BAR * p,
                bar.ratio(bar.to()), 1f);
    }

    private static void milestoneRow(UiCanvas canvas, Look look, boolean reached, long at, String unlock, long leaf,
            float left, float right, float cy) {
        float p = P;
        Color ink = reached ? color(TEXT_PRIMARY) : look.muted();
        if (reached) {
            UiKit.icon(canvas, UiKit.Icon.CHECK, left + 2 * p, cy, 20, look.accent());
        } else {
            PixelArt.pixelBorder(canvas, left, cy - 2 * p, 4 * p, 4 * p, p, PixelArt.withAlpha(look.muted(), 0.7f));
        }
        float cursor = left + 7 * p;
        String mark = count(at);
        PixelArt.text(canvas, mark, cursor, cy, 10, reached ? look.accent() : ink, LEFT);
        cursor += PixelArt.measure(mark, 10) + 3 * p;
        float leafWidth = 0;
        if (leaf > 0) {
            String amount = "+" + count(leaf);
            leafWidth = PixelArt.leafAmountWidth(amount, 10, p) + 3 * p;
            PixelArt.leafAmount(canvas, amount, right - leafWidth + 3 * p, cy, 10, reached ? 1f : 0.75f, p);
        }
        PixelArt.fitted(canvas, unlock == null ? "" : unlock.strip(), cursor, cy, right - cursor - leafWidth, 10, ink, 1f);
    }

    private static void standings(UiCanvas canvas, Event event, Look look, String username, float left, float right,
            float top) {
        float p = P;
        PixelArt.outlinedText(canvas, "Top " + event.top().size(), left, top + 4 * p, 10, look.accentSecondary(), 1f, LEFT);
        float cy = top + TOP_HEADING * p + 3 * p;
        int place = 1;
        for (Standing row : event.top()) {
            standing(canvas, look, place++, row, username != null && username.equalsIgnoreCase(row.username()), left, right,
                    cy);
            cy += LINE * p;
        }
        Standing own = ownRow(event, username);
        if (own != null) standing(canvas, look, event.you().rank(), own, true, left, right, cy + 2 * p);
    }

    private static void standing(UiCanvas canvas, Look look, int place, Standing row, boolean own, float left, float right,
            float cy) {
        float p = P;
        if (own) {
            canvas.fillRect(left - p, cy - 3 * p, right - left + 2 * p, LINE * p, PixelArt.withAlpha(look.accent(), 0.18f));
        }
        Color ink = own ? look.accent() : color(TEXT_PRIMARY);
        PixelArt.text(canvas, Integer.toString(place), left + 9 * p, cy, 10, own ? ink : look.muted(), RIGHT);
        String total = count(row.count());
        float totalWidth = PixelArt.measure(total, 10) + 3 * p;
        PixelArt.fitted(canvas, row.username() == null ? "" : row.username(), left + 12 * p, cy,
                right - left - 12 * p - totalWidth, 10, ink, 1f);
        PixelArt.text(canvas, total, right - p, cy, 10, ink, RIGHT);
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
                for (int i = 0; i < siteButtons.size() && i < drawn.size(); i++) {
                    if (!siteButtons.get(i).contains(at)) continue;
                    URI link = siteLink(drawn.get(i).url());
                    if (link != null) Util.getPlatform().openUri(link);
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
