package com.seqwawa.seq.managers;

import com.seqwawa.seq.chat.RankPaint;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

public final class GuildRankNametagDecorator {

    private static final int MAX_REMEMBERED_PLAYERS = 256;
    private static final int MAX_CACHED_NAMETAGS = 256;

    private static final int MIN_NAME_LENGTH = 3;
    private static final int MAX_NAME_LENGTH = 16;

    private static final FontDescription WYNNTILS_NAMETAG_FONT =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("wynntils", "nametag"));

    private static final Map<UUID, Registration> REGISTRATIONS = boundedMap(MAX_REMEMBERED_PLAYERS);

    private static final Map<DecorationKey, Decoration> DECORATED_NAMETAGS = decorationCache();

    private GuildRankNametagDecorator() {}

    public static void rememberRenderedPlayer(UUID uuid, String username, Component nameTag) {
        if (uuid == null || !isEnabled()) {
            return;
        }

        RankPresentation rank = rankFor(uuid, username);
        Member member = rank == null ? null : new Member(username, rank);
        Registration previous = REGISTRATIONS.get(uuid);
        if (previous != null && Objects.equals(previous.member(), member)
                && (member == null || Objects.equals(previous.nameTag(), nameTag))) {
            return;
        }

        REGISTRATIONS.put(uuid, new Registration(
                nameTag, member, member == null ? List.of() : registeredNames(username, nameTag)));
        forgetDecorations(uuid);
    }

    public static Component decorate(UUID uuid, Component nameTag) {
        if (uuid == null || nameTag == null || !isEnabled()) {
            return nameTag;
        }

        Registration registration = REGISTRATIONS.get(uuid);
        if (registration == null || registration.member() == null) {
            return nameTag;
        }

        DecorationKey key = new DecorationKey(uuid, nameTag);
        Decoration cached = DECORATED_NAMETAGS.get(key);
        if (cached != null) {
            return cached.component();
        }

        Decoration decorated;
        try {
            decorated = decorate(nameTag, registration::memberFor);
        } catch (RuntimeException exception) {
            SeqClient.LOGGER.debug("[DiscordRanks] Failed to decorate a nametag.", exception);
            decorated = Decoration.unchanged(nameTag);
        }
        DECORATED_NAMETAGS.put(key, decorated);
        return decorated.component();
    }

    static Decoration decorate(Component nameTag, Function<String, Member> members) {
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flattenFormatted(nameTag);
        String text = ComponentTextEditor.textOf(fragments);
        DisplayedName name = displayedName(text, members);
        if (name == null) {
            return Decoration.unchanged(nameTag);
        }

        Member member = name.member();
        String label = PrincessRankEasterEgg.pillLabel(member.rank().pillLabel(), member.username());
        Badge badge = badgeBefore(fragments, text, name.start());
        if (alreadyDecorated(text, name.start(), label, badge)) {
            return Decoration.unchanged(nameTag);
        }

        RankGradientAnimation.Pinned<Component> pinned = RankGradientAnimation.pin(
                () -> rewrite(fragments, name, badge, label, badgeColor(fragments, badge)));
        return pinned.value() == null
                ? Decoration.unchanged(nameTag)
                : new Decoration(pinned.value(), pinned.colors());
    }

    private static Component rewrite(
            List<ComponentTextEditor.Fragment> fragments,
            DisplayedName name,
            Badge badge,
            String label,
            TextColor badgeColor) {
        RankPresentation rank = name.member().rank();
        List<ComponentTextEditor.Fragment> coloured = RankPaint.paintName(
                fragments, name.start(), name.endExclusive(), rank, UnaryOperator.identity());
        MutableComponent replacement =
                Component.empty()
                .append(RankPaint.buildRankPill(rank, label, badgeColor))
                .append(Component.literal(" "));

        if (badge == null) {
            return ComponentTextEditor.toComponent(
                    ComponentTextEditor.insertAt(coloured, name.start(), replacement));
        }
        return ComponentTextEditor.replaceRange(coloured, badge.start(), badge.endExclusive(), replacement);
    }

    private static boolean alreadyDecorated(String text, int nameStart, String label, Badge badge) {
        if (label.equalsIgnoreCase(badgeLabel(text, badge))) {
            return true;
        }
        String before = text.substring(0, nameStart).stripTrailing();
        return before.length() >= label.length()
                && before.regionMatches(true, before.length() - label.length(), label, 0, label.length());
    }

    private static TextColor badgeColor(List<ComponentTextEditor.Fragment> fragments, Badge badge) {
        if (badge == null) {
            return null;
        }
        int cursor = 0;
        for (ComponentTextEditor.Fragment fragment : fragments) {
            cursor += fragment.text().length();
            if (cursor > badge.start()) {
                return fragment.style().getColor();
            }
        }
        return null;
    }

    static DisplayedName displayedName(String text, Function<String, Member> members) {
        for (Name name : names(text)) {
            Member member = members.apply(normalize(name.value()));
            if (member != null) {
                return new DisplayedName(name.start(), name.start() + name.value().length(), member);
            }
        }
        return null;
    }

    /**
     * The rank badge standing in front of the name, as one span running up to the
     * name itself.
     * <p>
     * Taken as an unbroken block of glyph characters rather than as a single decoded
     * pill, because Wynncraft's newer badges are drawn in layers — a foreground pill,
     * a back-advance, and a shadow that repeats the label — held together by
     * supplementary-plane characters that break a badge into several runs. Replacing
     * one run leaves the other layers behind as a ghost of the old rank.
     * <p>
     * A real space ends the search. Wynntils' logo font also forms a boundary:
     * its private-use glyph is a decoration even when no account badge follows it,
     * or when the logo and badge have no separating space.
     */
    private static Badge badgeBefore(
            List<ComponentTextEditor.Fragment> fragments, String text, int nameStart) {
        int lowerBound = 0;
        int cursor = 0;
        for (ComponentTextEditor.Fragment fragment : fragments) {
            if (cursor >= nameStart) {
                break;
            }
            cursor += fragment.text().length();
            if (WYNNTILS_NAMETAG_FONT.equals(fragment.style().getFont())) {
                lowerBound = Math.min(cursor, nameStart);
            }
        }

        int end = nameStart;
        while (end > lowerBound && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }

        int start = end;
        while (start > lowerBound) {
            int codePoint = text.codePointBefore(start);
            if (!isBadgeCharacter(codePoint)) {
                break;
            }
            start -= Character.charCount(codePoint);
        }
        return start == end ? null : new Badge(start, nameStart);
    }

    private static boolean isBadgeCharacter(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.PRIVATE_USE || type == Character.UNASSIGNED || type == Character.FORMAT;
    }

    private static String badgeLabel(String text, Badge badge) {
        if (badge == null) {
            return null;
        }
        List<WynnPillGlyphs.Pill> pills =
                WynnPillGlyphs.findPills(text.substring(badge.start(), badge.endExclusive()));
        return pills.isEmpty() ? null : pills.getFirst().label();
    }

    static List<String> nameCandidates(String text) {
        return names(text).stream().map(Name::value).toList();
    }

    private static List<Name> names(String text) {
        List<Name> names = new ArrayList<>(2);
        int index = 0;
        while (index < text.length()) {
            if (!isNameCharacter(text.charAt(index))) {
                index++;
                continue;
            }

            int start = index;
            while (index < text.length() && isNameCharacter(text.charAt(index))) {
                index++;
            }
            String candidate = text.substring(start, index);
            if (isNameSized(candidate)) {
                names.add(new Name(candidate, start));
            }
        }
        return names;
    }

    private static boolean isNameCharacter(char character) {
        return (character >= 'a' && character <= 'z')
                || (character >= 'A' && character <= 'Z')
                || (character >= '0' && character <= '9')
                || character == '_';
    }

    private static boolean isNameSized(String candidate) {
        return candidate.length() >= MIN_NAME_LENGTH && candidate.length() <= MAX_NAME_LENGTH;
    }

    private static List<String> registeredNames(String username, Component nameTag) {
        List<String> names = new ArrayList<>(3);
        addRegisteredName(names, username);
        for (String candidate : nameCandidates(
                ComponentTextEditor.textOf(ComponentTextEditor.flattenFormatted(nameTag)))) {
            addRegisteredName(names, candidate);
        }
        return List.copyOf(names);
    }

    private static void addRegisteredName(List<String> names, String name) {
        String key = key(name);
        if (key != null && !names.contains(key)) {
            names.add(key);
        }
    }

    private static String key(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        return isNameSized(trimmed) ? normalize(trimmed) : null;
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private static RankPresentation rankFor(UUID uuid, String username) {
        return rankFor(DiscordRankService.getInstance(), uuid, username);
    }

    static RankPresentation rankFor(DiscordRankService service, UUID uuid, String username) {
        return service.presentationForMinecraftAccount(uuid, username);
    }

    private static boolean isEnabled() {
        Setting.BooleanSetting setting = SeqClient.showNametagRanksSetting;
        return setting != null && setting.getValue();
    }

    private static Map<DecorationKey, Decoration> decorationCache() {
        return Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<DecorationKey, Decoration> eldest) {
                if (size() <= MAX_CACHED_NAMETAGS) {
                    return false;
                }
                RankGradientAnimation.release(eldest.getValue().colors());
                return true;
            }
        });
    }

    private static void forgetDecorations(UUID uuid) {
        synchronized (DECORATED_NAMETAGS) {
            List<List<TextColor>> released = new ArrayList<>();
            DECORATED_NAMETAGS.entrySet().removeIf(entry -> {
                if (!entry.getKey().uuid().equals(uuid)) {
                    return false;
                }
                released.add(entry.getValue().colors());
                return true;
            });
            RankGradientAnimation.releaseAll(released);
        }
    }

    private static <K, V> Map<K, V> boundedMap(int maximumEntries) {
        return Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > maximumEntries;
            }
        });
    }

    record Member(String username, RankPresentation rank) {}

    record Decoration(Component component, List<TextColor> colors) {

        static Decoration unchanged(Component nameTag) {
            return new Decoration(nameTag, List.of());
        }
    }

    record DisplayedName(int start, int endExclusive, Member member) {}

    private record Name(String value, int start) {}

    record Badge(int start, int endExclusive) {}

    private record DecorationKey(UUID uuid, Component nameTag) {}

    private record Registration(Component nameTag, Member member, List<String> names) {
        private Member memberFor(String candidate) {
            return names.contains(normalize(candidate)) ? member : null;
        }
    }
}
