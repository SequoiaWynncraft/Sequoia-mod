package com.seqwawa.seq.model;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public enum MemberSort {
    NAME(false),
    WORLD(false),
    ONLINE_SINCE(true);

    private final boolean descendingByDefault;

    MemberSort(boolean descendingByDefault) {
        this.descendingByDefault = descendingByDefault;
    }

    public boolean descendingByDefault() {
        return descendingByDefault;
    }

    public static List<GuildMemberPresence> sort(
            List<GuildMemberPresence> members,
            MemberSort sort,
            boolean descending,
            Function<GuildMemberPresence, Instant> lastLogin) {
        if (members == null || members.isEmpty()) {
            return List.of();
        }
        MemberSort key = sort == null ? NAME : sort;
        Comparator<GuildMemberPresence> comparator = key == NAME
                ? byName(descending)
                : Comparator.comparing((GuildMemberPresence member) -> !isKnown(key, member, lastLogin))
                        .thenComparing(direct(key, lastLogin, descending))
                        .thenComparing(member -> member.username().toLowerCase(Locale.ROOT));
        return members.stream().sorted(comparator).toList();
    }

    private static Comparator<GuildMemberPresence> byName(boolean descending) {
        Comparator<GuildMemberPresence> byName =
                Comparator.comparing(member -> member.username().toLowerCase(Locale.ROOT));
        return descending ? byName.reversed() : byName;
    }

    private static Comparator<GuildMemberPresence> direct(
            MemberSort key, Function<GuildMemberPresence, Instant> lastLogin, boolean descending) {
        Comparator<GuildMemberPresence> ascending = switch (key) {
            case WORLD -> Comparator.comparing(MemberSort::worldPrefix).thenComparingInt(MemberSort::worldNumber);
            case ONLINE_SINCE -> Comparator.comparing(
                            (GuildMemberPresence member) -> loginOrEpoch(member, lastLogin))
                    .reversed();
            case NAME -> Comparator.comparing(member -> member.username().toLowerCase(Locale.ROOT));
        };
        return descending ? ascending.reversed() : ascending;
    }

    private static boolean isKnown(
            MemberSort key, GuildMemberPresence member, Function<GuildMemberPresence, Instant> lastLogin) {
        return switch (key) {
            case WORLD -> member.hasWorld();
            case ONLINE_SINCE -> lastLogin != null && lastLogin.apply(member) != null;
            case NAME -> true;
        };
    }

    private static String worldPrefix(GuildMemberPresence member) {
        String world = member.world();
        if (world == null) {
            return "";
        }
        int index = 0;
        while (index < world.length() && !Character.isDigit(world.charAt(index))) {
            index++;
        }
        return world.substring(0, index);
    }

    private static int worldNumber(GuildMemberPresence member) {
        String world = member.world();
        if (world == null) {
            return Integer.MAX_VALUE;
        }
        StringBuilder digits = new StringBuilder();
        for (int index = 0; index < world.length(); index++) {
            if (Character.isDigit(world.charAt(index))) {
                digits.append(world.charAt(index));
            }
        }
        if (digits.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException ignored) {
            return Integer.MAX_VALUE;
        }
    }

    private static Instant loginOrEpoch(
            GuildMemberPresence member, Function<GuildMemberPresence, Instant> lastLogin) {
        Instant login = lastLogin == null ? null : lastLogin.apply(member);
        return login == null ? Instant.EPOCH : login;
    }
}
