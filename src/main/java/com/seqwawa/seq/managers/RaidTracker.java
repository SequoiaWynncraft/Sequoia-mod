package com.seqwawa.seq.managers;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.model.SeqRaid;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.ui.PrincessRaidCelebration;
import com.seqwawa.seq.utils.PacketTextNormalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;

public class RaidTracker {

    private static final String RAID_DISPLAY = "\\w+(?:[ '-]\\w+)*";
    private static final Pattern RAID_NAME_ENTRY = Pattern.compile(
            RAID_DISPLAY + "(?: ?\\(\\w{3,16}\\)| ?/ ?" + RAID_DISPLAY + ")?");
    private static final Pattern RAID_FINISH_PATTERN = Pattern.compile(
            "^(.+?) finished ([\\w ']+?) "
            + "and claimed ((?:(?:\\d{1,8}x|no) (?:Emeralds?|Aspects?), ){0,2})(?:and )?"
            + "\\+(\\d{1,9})m Guild Experience(?:, and \\+(\\d{1,6}) Seasonal Rating)?$");
    private static final Pattern RAID_REWARD_PATTERN =
            Pattern.compile("(?i)(?:(\\d+)x|no) (Emeralds?|Aspects?)");
    private static final Pattern COMMA_SPACING_PATTERN = Pattern.compile("\\s*,\\s*");
    private static final int DEFAULT_MAX_RAID_PARTY_MEMBERS = 4;
    private static final int ANNIHILATION_MAX_RAID_PARTY_MEMBERS = 10;
    private static final String RAID_FAILED_TEXT = "raid failed";

    private static final RaidEvidence EVIDENCE = new RaidEvidence(
            ClientThread.queue(), Clocks::monotonicMillis, RaidTracker::reporter, RaidTracker::send);

    public static boolean onRaidCompletion(ParsedRaidCompletion completion) {
        ResolvedRaidCompletion resolved = resolveForClient(completion, localMinecraftUsername());
        if (!EVIDENCE.announce(completion, resolved)) return false;
        boolean princessAtCompletion = PrincessMode.isEnabled();
        finishLocalCompletion(
                resolved,
                () -> recordPrincessCompletion(completion.raidName(), princessAtCompletion),
                RaidGambitRosterTracker::reset,
                () -> {
                    GuildRaidProgressService.getInstance().onLocalRaidCompleted();
                    GuildEventsService.getInstance().onLocalRaidCompleted(completion.raidName());
                });

        GuildRaidActivityTracker.recordCompletion(resolved.partyMembers());
        return true;
    }

    private static RaidEvidence.Reporter reporter() {
        if (SeqClient.raidAutoAnnounceSetting == null || !SeqClient.raidAutoAnnounceSetting.getValue()
                || !ConnectionManager.getInstance().canRecordReports()) {
            return null;
        }
        var session = SessionManager.getInstance().current();
        var signedIn = session.signedIn();
        var profile = SeqClient.currentMinecraftProfileId();
        boolean sameAccount = profile != null && signedIn != null
                && profile.toString().equalsIgnoreCase(signedIn.minecraftUuid());
        return new RaidEvidence.Reporter(session.id(), sameAccount ? localMinecraftUsername() : null);
    }

    private static void send(RaidEvidence.Report report) {
        ParsedRaidCompletion completion = report.announcement();
        ConnectionManager.getInstance().sendRaidAnnouncement(
                completion.partyMembers(),
                completion.raidName(),
                completion.aspects(),
                completion.emeralds(),
                completion.guildExp(),
                completion.seasonalRating(),
                report.gambits(),
                report.party(),
                report.title(),
                report.observedMs());
    }

    public static void onDisconnect() {
        EVIDENCE.reset();
    }

    static ResolvedRaidCompletion resolveForClient(
            ParsedRaidCompletion completion, String localMinecraftUsername) {
        boolean localCompletion = isLocalCompletion(completion.partyMembers(), localMinecraftUsername);
        List<String> partyMembers = localCompletion
                ? RaidPartySnapshotTracker.resolvePartyMembers(
                        completion.partyMembers(),
                        completion.displayedPartySize(),
                        maximumPartySize(completion.raidName()))
                : completion.partyMembers();
        return new ResolvedRaidCompletion(partyMembers, localCompletion);
    }

    static void finishLocalCompletion(
            ResolvedRaidCompletion completion,
            Runnable completionEffect,
            Runnable gambitResetEffect,
            Runnable progressRefreshEffect) {
        if (completion.localCompletion()) {
            RaidPartySnapshotTracker.onRaidCompleted();
            gambitResetEffect.run();
            completionEffect.run();
            progressRefreshEffect.run();
        }
    }

    private static void recordPrincessCompletion(String raidName, boolean princessAtCompletion) {
        if (!princessAtCompletion) {
            return;
        }
        PrincessRaidStatsManager manager = SeqClient.getPrincessRaidStatsManager();
        if (manager == null) {
            PrincessRaidCelebration.triggerIfEnabled();
            return;
        }
        PrincessRaidStatsManager.Completion completion = manager.recordCompletion(raidName);
        if (completion != null) {
            PrincessRaidCelebration.triggerIfEnabled(completion.eventId(), completion.displayedRaidCount());
            completion.confirmedRaidCount()
                    .thenAccept(count -> PrincessRaidCelebration.updateRaidCount(completion.eventId(), count));
        }
    }

    static boolean isLocalCompletion(List<String> partyMembers, String localMinecraftUsername) {
        if (localMinecraftUsername == null || localMinecraftUsername.isBlank()) {
            return false;
        }
        return partyMembers.stream().anyMatch(localMinecraftUsername::equalsIgnoreCase);
    }

    private static String localMinecraftUsername() {
        if (SeqClient.mc == null) {
            return null;
        }
        if (SeqClient.mc.getUser() != null) {
            return SeqClient.mc.getUser().getName();
        }
        return SeqClient.mc.player != null ? SeqClient.mc.player.getName().getString() : null;
    }

    public static void onTitle(Component title) {
        if (isRaidFailedTitle(title)) {
            SeqClient.LOGGER.debug("[RaidTracker] Raid failure title detected");
            EVIDENCE.reset();
            RaidPartySnapshotTracker.onRaidFailed();
            RaidGambitRosterTracker.reset();
        } else if (isRaidCompletedTitle(title)) {
            EVIDENCE.completed();
        }
    }

    static boolean isRaidCompletedTitle(Component title) {
        return title != null && PacketTextNormalizer.normalizeForParsing(title.getString()).equals("Raid Completed!");
    }

    static boolean isRaidFailedTitle(Component title) {
        if (title == null) {
            return false;
        }
        String normalized = PacketTextNormalizer.normalizeForParsing(title.getString());
        return normalized.toLowerCase(java.util.Locale.ROOT).contains(RAID_FAILED_TEXT);
    }

    public static ParsedRaidCompletion parseRaidCompletion(Component message) {
        if (message == null) {
            return null;
        }

        String plain = message.getString();

        // Check the channel before normalization strips the glyphs. Player chat shares them,
        // so also require a complete roster without a sender prefix below.
        if (!isRaidCandidateText(plain)
                || !(plain.startsWith("󏿼󐀆") || plain.startsWith("󏿼󏿿󏿾"))) {
            return null;
        }

        String cleaned = normalizeForRaidParsing(plain);
        SeqClient.LOGGER.info("[RaidTracker] Normalized raid candidate cleaned='{}'", abbreviateForLog(cleaned));

        Matcher matcher = RAID_FINISH_PATTERN.matcher(cleaned);
        if (!matcher.matches()) {
            SeqClient.LOGGER.warn(
                    "[RaidTracker] Regex did not match normalized raid candidate cleaned='{}'",
                    abbreviateForLog(cleaned));
            return null;
        }

        String namesPart = matcher.group(1);
        if (namesPart.contains(":")) {
            return null;
        }
        String raidName = matcher.group(2);
        if (!isKnownRaid(raidName)) return null;
        int maximumPartySize = maximumPartySize(raidName);
        List<String> parsedDisplayedNames = parseDisplayedNames(namesPart);
        if (parsedDisplayedNames.size() > maximumPartySize) {
            SeqClient.LOGGER.warn(
                    "[RaidTracker] Dropping raid candidate with too many displayed names raid='{}' count={} max={} namesPart='{}'",
                    raidName,
                    parsedDisplayedNames.size(),
                    maximumPartySize,
                    namesPart);
            return null;
        }
        List<String> partyMembers = resolvePartyMembers(parsedDisplayedNames, message);
        SeqClient.LOGGER.info(
                "[RaidTracker] Parsed raid candidate namesPart='{}' displayedNames={} resolvedMembers={}",
                namesPart,
                parsedDisplayedNames,
                partyMembers);

        if (partyMembers.isEmpty()) {
            SeqClient.LOGGER
                    .warn("[RaidTracker] Dropping raid announcement: ambiguous raid roster");
            return null;
        }

        RaidRewardCounts rewardCounts = parseRaidRewardCounts(matcher.group(3));

        double guildExp = Double.parseDouble(matcher.group(4)) / 1000.0;
        int seasonalRating = matcher.group(5) != null ? Integer.parseInt(matcher.group(5)) : 0;

        SeqClient.LOGGER.info(
                "[RaidTracker] Parsed raid completion raid='{}' aspects={} emeralds={} guildExp={} seasonalRating={}",
                raidName,
                rewardCounts.aspects(),
                rewardCounts.emeralds(),
                guildExp,
                seasonalRating);
        return new ParsedRaidCompletion(
                partyMembers,
                parsedDisplayedNames.size(),
                raidName,
                rewardCounts.aspects(),
                rewardCounts.emeralds(),
                guildExp,
                seasonalRating);
    }

    private static RaidRewardCounts parseRaidRewardCounts(String rewardClause) {
        int aspects = 0;
        int emeralds = 0;
        if (rewardClause == null || rewardClause.isBlank()) {
            return new RaidRewardCounts(aspects, emeralds);
        }

        Matcher rewardMatcher = RAID_REWARD_PATTERN.matcher(rewardClause);
        while (rewardMatcher.find()) {
            int amount = rewardMatcher.group(1) != null ? Integer.parseInt(rewardMatcher.group(1)) : 0;
            String rewardType = rewardMatcher.group(2).toLowerCase();
            if (rewardType.startsWith("aspect")) {
                aspects += amount;
            } else {
                emeralds += amount;
            }
        }
        return new RaidRewardCounts(aspects, emeralds);
    }

    static String normalizeForRaidParsing(String rawText) {
        return PacketTextNormalizer.normalizeForParsing(rawText)
                .replace(",and ", ", and ");
    }

    private static boolean isRaidCandidateText(String plain) {
        return plain != null
                && plain.contains("finished")
                && plain.contains("claimed")
                && plain.contains("Guild")
                && plain.contains("Experience");
    }

    private static List<String> parseDisplayedNames(String namesPart) {
        String canonicalNames = namesPart.replace(", and ", ", ").trim();
        if (!canonicalNames.contains(",")) {
            int finalAnd = canonicalNames.lastIndexOf(" and ");
            if (finalAnd >= 0) {
                canonicalNames = canonicalNames.substring(0, finalAnd)
                        + ", "
                        + canonicalNames.substring(finalAnd + " and ".length());
            }
        }

        return List.of(COMMA_SPACING_PATTERN.split(canonicalNames, -1));
    }

    private static List<String> resolvePartyMembers(List<String> parsedDisplayedNames, Component message) {
        PacketNameResolver resolver = PacketNameResolver.from(message);
        List<String> resolved = new ArrayList<>();
        int searchFrom = 0;
        for (String display : parsedDisplayedNames) {
            int start = resolver.text().indexOf(display, searchFrom);
            if (start < 0 || !RAID_NAME_ENTRY.matcher(display).matches()) return List.of();
            searchFrom = start + display.length();
            var identity = resolver.resolve(start, searchFrom, PacketNameResolver.Policy.CHAT, "raid.member");
            if (display.contains("/") && identity.source() != PacketNameResolver.Source.HOVER) return List.of();
            String username = identity.username();
            if (username == null || resolved.stream().anyMatch(username::equalsIgnoreCase)) return List.of();
            if ((display.contains("-") || display.contains("'"))
                    && identity.source() != PacketNameResolver.Source.INLINE
                    && !resolver.metadataCovers(username, start, searchFrom)) return List.of();
            resolved.add(username);
        }
        return List.copyOf(resolved);
    }

    private static boolean isKnownRaid(String name) {
        if (name.equals("Prelude to Annihilation") || name.equals("Orphion's Nexus of Light")
                || name.equals("The Orphion's Nexus of Light")) return true;
        for (SeqRaid raid : SeqRaid.values()) {
            if (raid.displayName().equals(name)) return true;
        }
        return false;
    }

    static int maximumPartySize(String raidName) {
        return raidName != null && raidName.toLowerCase(java.util.Locale.ROOT).contains("annihilation")
                ? ANNIHILATION_MAX_RAID_PARTY_MEMBERS
                : DEFAULT_MAX_RAID_PARTY_MEMBERS;
    }

    private static String abbreviateForLog(String value) {
        if (value == null) {
            return "null";
        }
        return value.length() <= 512 ? value : value.substring(0, 512) + "...";
    }

    public record ParsedRaidCompletion(
            List<String> partyMembers,
            int displayedPartySize,
            String raidName,
            int aspects,
            int emeralds,
            double guildExp,
            int seasonalRating) {
    }

    record ResolvedRaidCompletion(List<String> partyMembers, boolean localCompletion) {
        ResolvedRaidCompletion {
            partyMembers = List.copyOf(partyMembers);
        }
    }

    private record RaidRewardCounts(int aspects, int emeralds) {
    }
}
