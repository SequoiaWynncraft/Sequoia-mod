package com.seqwawa.seq.images;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.seqwawa.seq.managers.RetainedChatLines;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.client.GuiMessage;
import net.minecraft.util.FormattedCharSequence;

/**
 * One chat's messages that hold Discord emotes, with the lines each was last laid out as. When an emote's
 * image arrives the message was laid out around its text, so its lines are laid out again in place, keeping
 * the reader's place, and no other line changes. Each chat, Wynntils' tabs included, has its own. Game thread
 * only.
 */
public final class EmoteLineView {
    private final Cache<GuiMessage, Entry> entries = CacheBuilder.newBuilder().weakKeys().maximumSize(512).build();
    private final Set<Entry> dirty = new LinkedHashSet<>();
    private final Runnable requestRefresh;

    /** @param requestRefresh lays the chat's marked messages out again, by calling {@link #refresh} */
    public EmoteLineView(Runnable requestRefresh) {
        this.requestRefresh = requestRefresh;
        DiscordEmotes.listen(this);
    }

    /**
     * Notes {@code message}'s {@code lines}, just laid out, when it holds emotes; {@code layout} lays it out the
     * same way again. Returns {@code lines}. With emotes off nothing is noted.
     */
    public List<FormattedCharSequence> track(
            GuiMessage message, List<FormattedCharSequence> lines, Supplier<List<FormattedCharSequence>> layout) {
        Set<EmoteCache.Key> keys = DiscordEmotes.keysIn(message.content());
        Entry entry = entries.getIfPresent(message);
        if (keys.isEmpty()) {
            if (entry != null) {
                entries.invalidate(message);
                dirty.remove(entry);
            }
            return lines;
        }
        if (entry == null) {
            entry = new Entry(message);
            entries.put(message, entry);
        }
        entry.keys = keys;
        entry.layout = layout;
        entry.lines = lines;
        dirty.remove(entry); // Just laid out with the emotes as they are now.
        return lines;
    }

    /** Marks the messages holding any of {@code keys} and asks for a refresh when there are some. */
    void changed(Set<EmoteCache.Key> keys) {
        boolean marked = false;
        for (Entry entry : entries.asMap().values()) {
            if (!Collections.disjoint(entry.keys, keys)) marked |= dirty.add(entry);
        }
        if (marked) requestRefresh.run();
    }

    /** Marks every message holding emotes, after the emotes were cleared or turned off and are text again. */
    void changedAll() {
        boolean marked = false;
        for (Entry entry : entries.asMap().values()) marked |= dirty.add(entry);
        if (marked) requestRefresh.run();
    }

    /**
     * Lays the marked messages still shown out again, in {@code displayed}, newest first. Returns the scroll
     * position that keeps the reader's place.
     */
    public int refresh(
            List<GuiMessage.Line> displayed, int scroll, int linesPerPage, int historyLimit,
            BiConsumer<GuiMessage, GuiMessage.Line> addedLine) {
        // Messages are marked only while emotes are on, or once when they are cleared or turned off.
        if (dirty.isEmpty()) return scroll;
        List<GuiMessage.Line> updated = new ArrayList<>(displayed);
        boolean changed = false;
        for (Entry entry : dirty) {
            int start = RetainedChatLines.find(updated, entry.lines);
            if (start < 0) continue; // Cleared, deleted or no longer retained: never bring it back.
            List<FormattedCharSequence> lines = entry.layout.get();
            scroll = RetainedChatLines.replace(updated, start, RetainedChatLines.present(updated, start, entry.lines),
                    entry.message, lines, scroll, addedLine);
            entry.lines = lines;
            changed = true;
        }
        dirty.clear();
        if (changed) scroll = RetainedChatLines.commit(displayed, updated, scroll, linesPerPage, historyLimit);
        return scroll;
    }

    int tracked() {
        return (int) entries.size();
    }

    private static final class Entry {
        final GuiMessage message;
        Set<EmoteCache.Key> keys = Set.of();
        Supplier<List<FormattedCharSequence>> layout;
        List<FormattedCharSequence> lines = List.of();

        Entry(GuiMessage message) {
            this.message = message;
        }
    }
}
