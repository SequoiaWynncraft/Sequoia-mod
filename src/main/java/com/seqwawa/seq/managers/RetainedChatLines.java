package com.seqwawa.seq.managers;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.GuiMessage;
import net.minecraft.util.FormattedCharSequence;

/**
 * One message's display lines inside a chat's retained lines, found by identity and laid out again in place,
 * so the reader keeps their place and every other line keeps its identity and metadata.
 *
 * <p>Retained lines are newest first: a message's last display line sits at the lowest index.
 */
public final class RetainedChatLines {
    private RetainedChatLines() {}

    /**
     * Where {@code lines}, a message's display lines top to bottom as its last layout made them, start in
     * {@code displayed}; -1 when they are no longer there as laid out, such as after a clear or a deletion.
     * Older lines the history limit cut off may be missing.
     */
    public static int find(List<GuiMessage.Line> displayed, List<FormattedCharSequence> lines) {
        if (lines.isEmpty()) return -1;
        FormattedCharSequence bottom = lines.getLast();
        int start = -1;
        for (int i = 0; i < displayed.size(); i++) {
            if (displayed.get(i).content() == bottom) {
                start = i;
                break;
            }
        }
        if (start < 0) return -1;
        int present = present(displayed, start, lines);
        for (int i = 0; i < present; i++) {
            if (displayed.get(start + i).content() != lines.get(lines.size() - 1 - i)) return -1;
        }
        return start;
    }

    /** How many of {@code lines} are still retained from {@code start}. */
    public static int present(List<GuiMessage.Line> displayed, int start, List<FormattedCharSequence> lines) {
        return Math.min(lines.size(), displayed.size() - start);
    }

    /**
     * Replaces the {@code oldCount} lines from {@code start} with {@code lines}, the message's new layout top to
     * bottom, telling {@code addedLine} of each new line. Returns the scroll position that keeps the reader's
     * place: lines below the view move it by the change in length, and a view inside the message stays inside it.
     */
    public static int replace(
            List<GuiMessage.Line> displayed, int start, int oldCount, GuiMessage message,
            List<FormattedCharSequence> lines, int scroll, BiConsumer<GuiMessage, GuiMessage.Line> addedLine) {
        List<GuiMessage.Line> replacement = new ArrayList<>(lines.size());
        for (int i = lines.size() - 1; i >= 0; i--) {
            GuiMessage.Line line = new GuiMessage.Line(
                    message.addedTime(), lines.get(i), message.tag(), i == lines.size() - 1);
            addedLine.accept(message, line);
            replacement.add(line);
        }
        displayed.subList(start, start + oldCount).clear();
        displayed.addAll(start, replacement);
        if (scroll > 0) {
            if (scroll >= start + oldCount) scroll += replacement.size() - oldCount;
            else if (scroll >= start) scroll = start + Math.min(scroll - start, Math.max(0, replacement.size() - 1));
        }
        return scroll;
    }

    /**
     * Commits {@code updated} into {@code displayed} at once, within {@code historyLimit}, and returns the scroll
     * position clamped to it. Wynntils keeps chat lines in a CopyOnWriteArrayList: one commit per batch.
     */
    public static int commit(
            List<GuiMessage.Line> displayed, List<GuiMessage.Line> updated, int scroll, int linesPerPage,
            int historyLimit) {
        if (updated.size() > historyLimit) updated.subList(historyLimit, updated.size()).clear();
        displayed.clear();
        displayed.addAll(updated);
        return Math.max(0, Math.min(scroll, displayed.size() - linesPerPage));
    }
}
