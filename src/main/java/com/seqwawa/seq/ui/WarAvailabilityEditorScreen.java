package com.seqwawa.seq.ui;

import com.seqwawa.seq.managers.WarPlannerManager;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WarAvailabilityEditorScreen extends WarPlannerTextEditor {
    private static final Pattern DURATION_PATTERN = Pattern.compile(
            "^(?:([1-9]\\d*)\\s*h(?:r|rs)?(?:\\s*([0-9]\\d*)\\s*m(?:in|ins)?)?|"
                    + "([1-9]\\d*)\\s*m(?:in|ins)?)$",
            Pattern.CASE_INSENSITIVE);

    WarAvailabilityEditorScreen(WarPlannerScreen parent) {
        super(parent, Field.AVAILABILITY, "Custom war availability", "1h");
    }

    @Override
    CompletableFuture<WarPlannerManager.ActionResult> submit(WarPlannerManager manager, String value) {
        return manager.setAvailability(parseDurationMinutes(value));
    }

    static int parseDurationMinutes(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        Matcher matcher = DURATION_PATTERN.matcher(normalized);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Use a duration such as 45m, 90min, 2h, or 2hrs.");
        }
        final long hours;
        final long minutesPart;
        try {
            hours = matcher.group(1) == null ? 0 : Long.parseLong(matcher.group(1));
            minutesPart = Long.parseLong(matcher.group(1) == null ? matcher.group(3) : valueOrZero(matcher.group(2)));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Availability must be between 1 minute and 24 hours.");
        }
        if (minutesPart >= 60 && hours > 0) {
            throw new IllegalArgumentException("Use fewer than 60 minutes after the hour value.");
        }
        if (hours > 24 || minutesPart > 1440) {
            throw new IllegalArgumentException("Availability must be between 1 minute and 24 hours.");
        }
        long totalMinutes = hours * 60 + minutesPart;
        if (totalMinutes < 1 || totalMinutes > 1440) {
            throw new IllegalArgumentException("Availability must be between 1 minute and 24 hours.");
        }
        return (int) totalMinutes;
    }

    private static String valueOrZero(String value) {
        return value == null ? "0" : value;
    }
}
