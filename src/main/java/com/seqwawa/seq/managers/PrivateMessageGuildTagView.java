package com.seqwawa.seq.managers;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Updates just the retained display lines of changed PMs, without replaying chat history. */
public final class PrivateMessageGuildTagView {
    private static final int MESSAGES_PER_TICK = 4;
    private final Cache<GuiMessage, Entry> entries = CacheBuilder.newBuilder().weakKeys().maximumSize(512).build();
    private final Set<Entry> dirty = new LinkedHashSet<>();
    private final Runnable requestRefresh;

    public PrivateMessageGuildTagView(Runnable requestRefresh) {
        this.requestRefresh = requestRefresh;
    }

    public List<FormattedCharSequence> wrap(
            GuiMessage message,
            BiFunction<Component, Runnable, Component> decorate,
            Function<Component, List<FormattedCharSequence>> split) {
        Entry entry = entries.getIfPresent(message);
        if (entry == null) {
            entry = new Entry(message);
            entries.put(message, entry);
        }
        entry.decorate = decorate;
        entry.split = split;
        entry.component = decorate.apply(message.content(), entry.changed);
        entry.lines = split.apply(entry.component);
        dirty.remove(entry); // A normal resize/rebuild already applied the latest tag.
        return entry.lines;
    }

    /** Returns the adjusted scroll anchor. Unchanged lines keep their identity and metadata. */
    public int refresh(
            List<GuiMessage.Line> displayed, int scroll, int linesPerPage, int historyLimit,
            BiConsumer<GuiMessage, GuiMessage.Line> addedLine) {
        if (dirty.isEmpty()) return scroll;
        List<GuiMessage.Line> updated = new ArrayList<>(displayed);
        boolean changed = false;
        int remaining = MESSAGES_PER_TICK;
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1);
        while (remaining-- > 0 && !dirty.isEmpty()) {
            Entry entry = dirty.iterator().next();
            dirty.remove(entry);
            int start = RetainedChatLines.find(updated, entry.lines);
            if (start < 0) continue; // Cleared, deleted or no longer retained: never resurrect it.
            Component component = entry.decorate.apply(entry.message.content(), entry.changed);
            if (component == entry.component) continue;
            List<FormattedCharSequence> lines = entry.split.apply(component);
            scroll = RetainedChatLines.replace(updated, start, RetainedChatLines.present(updated, start, entry.lines),
                    entry.message, lines, scroll, addedLine);
            entry.component = component;
            entry.lines = lines;
            changed = true;
            if (System.nanoTime() >= deadline) break;
        }
        if (changed) scroll = RetainedChatLines.commit(displayed, updated, scroll, linesPerPage, historyLimit);
        if (!dirty.isEmpty()) requestRefresh.run();
        return scroll;
    }

    private final class Entry {
        final GuiMessage message;
        final Runnable changed = () -> {
            dirty.add(this);
            requestRefresh.run();
        };
        BiFunction<Component, Runnable, Component> decorate;
        Function<Component, List<FormattedCharSequence>> split;
        Component component;
        List<FormattedCharSequence> lines = List.of();

        Entry(GuiMessage message) {
            this.message = message;
        }
    }
}
