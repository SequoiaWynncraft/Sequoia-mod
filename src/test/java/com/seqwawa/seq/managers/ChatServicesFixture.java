package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.TickQueue;
import com.seqwawa.seq.model.RankProfilesResponse;
import com.seqwawa.seq.network.WynncraftGuildClient.GuildRoster;
import com.seqwawa.seq.model.KnownGuildMember;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Stands in a fixed rank index and a fixed Sequoia roster for the shared services,
 * so a test can drive chat through the same entry points the game does.
 */
public final class ChatServicesFixture implements AutoCloseable {
    private final Object previousRanks;
    private final Object previousMembership;

    private ChatServicesFixture(RankProfilesResponse ranks, List<String> members) {
        previousRanks = swap(DiscordRankService.class,
                DiscordRankService.withIndex(DiscordRankService.parseProfiles(ranks)));
        Map<String, KnownGuildMember> everyone = new LinkedHashMap<>();
        for (String member : members) {
            KnownGuildMember known = new KnownGuildMember(member, null, null);
            everyone.put(known.key(), known);
        }
        GuildRoster roster = new GuildRoster("Sequoia", "SEQ", members.size(), List.of(), everyone);
        TickQueue ticks = new TickQueue(() -> 0);
        SequoiaGuildMembership membership = new SequoiaGuildMembership(
                () -> CompletableFuture.completedFuture(roster), () -> 1_000L, ticks);
        membership.tick();
        ticks.runDue();
        previousMembership = swap(SequoiaGuildMembership.class, membership);
    }

    /** Installs the index and roster until {@link #close()}. */
    public static ChatServicesFixture install(RankProfilesResponse ranks, String... members) {
        return new ChatServicesFixture(ranks, Arrays.asList(members));
    }

    @Override
    public void close() {
        swap(DiscordRankService.class, previousRanks);
        swap(SequoiaGuildMembership.class, previousMembership);
    }

    private static Object swap(Class<?> type, Object instance) {
        try {
            Field field = type.getDeclaredField("instance");
            field.setAccessible(true);
            Object previous = field.get(null);
            field.set(null, instance);
            return previous;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
