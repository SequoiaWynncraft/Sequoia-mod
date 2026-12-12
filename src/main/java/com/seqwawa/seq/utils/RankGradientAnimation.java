package com.seqwawa.seq.utils;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.network.chat.TextColor;

/**
 * Scrolls a gradient rank's colours along its chat pill and speaker name, so a role
 * whose colour is a Discord gradient reads as one rather than as a fixed smear.
 * <p>
 * A chat line is drawn from a component that was built once, long before the frame it
 * appears on, so a colour cannot be animated by rebuilding it. What survives into
 * rendering is the {@link TextColor} instance itself: {@code TextColor.fromRgb} mints a
 * new one per call and every step from component to glyph copies the reference rather
 * than the value. Each pill colour is therefore recognisable by identity, and the
 * remembered stops below say where on which ramp it was sampled from.
 * <p>
 * The lookup runs for every glyph the game draws (see {@code
 * FontPreparedTextBuilderMixin}), so it starts with one identity probe that misses on
 * ordinary text and only consults settings for a registered decoration.
 */
public final class RankGradientAnimation {

    public enum Target {
        RANK_BADGE,
        USERNAME
    }

    private static final long CYCLE_MILLIS = 5000L;

    private static final int MAX_REMEMBERED_STOPS = 4096;

    private record Stop(
            ColorRamp displayRamp,
            ColorRamp roleRamp,
            double position,
            Target target,
            TextColor baseColor) {}

    private record Registration(TextColor color, Stop stop) {}

    private static final ArrayDeque<TextColor> REGISTRATION_ORDER = new ArrayDeque<>();

    private static volatile Map<TextColor, Stop> stops = new IdentityHashMap<>();

    private static volatile Map<TextColor, Boolean> fixedDecorationColors = new IdentityHashMap<>();

    private static final ThreadLocal<Batch> PENDING_REGISTRATIONS = new ThreadLocal<>();

    private static long publicationCount;

    private record Batch(List<Registration> registrations, boolean pinned) {}

    public record Pinned<T>(T value, List<TextColor> colors) {}

    private RankGradientAnimation() {}

    public static <T> T batchRegistrations(Supplier<T> build) {
        return batch(build, false).value();
    }

    public static <T> Pinned<T> pin(Supplier<T> build) {
        return batch(build, true);
    }

    private static <T> Pinned<T> batch(Supplier<T> build, boolean pinned) {
        Objects.requireNonNull(build, "build");
        Batch outer = PENDING_REGISTRATIONS.get();
        if (outer != null) {
            if (pinned && !outer.pinned()) {
                throw new IllegalStateException("A pinned decoration cannot be built inside an evictable batch");
            }
            return new Pinned<>(build.get(), List.of());
        }

        Batch pending = new Batch(new ArrayList<>(), pinned);
        PENDING_REGISTRATIONS.set(pending);
        try {
            T result = build.get();
            rememberAll(pending.registrations(), pinned);
            return new Pinned<>(
                    result, pending.registrations().stream().map(Registration::color).toList());
        } finally {
            PENDING_REGISTRATIONS.remove();
        }
    }

    public static void release(List<TextColor> colors) {
        if (colors == null || colors.isEmpty()) {
            return;
        }
        releaseAll(List.of(colors));
    }

    public static synchronized void releaseAll(Iterable<? extends Iterable<TextColor>> colorGroups) {
        if (colorGroups == null) {
            return;
        }
        IdentityHashMap<TextColor, Stop> updated = null;
        boolean removed = false;
        for (Iterable<TextColor> colors : colorGroups) {
            if (colors == null) {
                continue;
            }
            for (TextColor color : colors) {
                if (updated == null) {
                    updated = new IdentityHashMap<>(stops);
                }
                removed |= updated.remove(color) != null;
            }
        }
        if (!removed) {
            return;
        }
        stops = updated;
        publicationCount++;
    }

    public static TextColor colorAt(ColorRamp ramp, double position) {
        return colorAt(ramp, position, Target.RANK_BADGE);
    }

    public static TextColor colorAt(ColorRamp ramp, double position, Target target) {
        return colorAt(ramp, position, target, null);
    }

    public static TextColor colorAt(ColorRamp ramp, double position, Target target, TextColor baseColor) {
        return colorAt(ramp, ramp, position, target, baseColor);
    }

    public static TextColor colorAt(
            ColorRamp displayRamp,
            ColorRamp roleRamp,
            double position,
            Target target,
            TextColor baseColor) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(displayRamp, "displayRamp");
        Objects.requireNonNull(roleRamp, "roleRamp");
        TextColor color = WynncraftTextShaderColor.safeTextColor(displayRamp.sample(position));
        remember(new Registration(color, new Stop(displayRamp, roleRamp, position, target, baseColor)));
        return color;
    }

    public static TextColor animate(TextColor color) {
        return animate(color, phase());
    }

    static TextColor animate(TextColor color, double phase) {
        if (color == null) {
            return color;
        }
        Stop stop = stops.get(color);
        if (stop == null) {
            return color;
        }
        if (!coloringEnabled(stop.target())) {
            return stop.baseColor();
        }
        ColorRamp ramp = perUserColorsEnabled() ? stop.displayRamp() : stop.roleRamp();
        boolean storedRampActive = ramp == stop.displayRamp();
        if (!ramp.isGradient()) {
            return storedRampActive ? color : WynncraftTextShaderColor.safeTextColor(ramp.first());
        }
        if (!gradientsEnabled(stop.target())) {
            return WynncraftTextShaderColor.safeTextColor(ramp.first());
        }
        if (animationEnabled(stop.target())) {
            return WynncraftTextShaderColor.safeTextColor(ramp.scroll(stop.position(), phase));
        }
        return storedRampActive ? color : WynncraftTextShaderColor.safeTextColor(ramp.sample(stop.position()));
    }

    private static double phase() {
        return Math.floorMod(System.nanoTime() / 1_000_000L, CYCLE_MILLIS) / (double) CYCLE_MILLIS;
    }

    private static boolean gradientsEnabled(Target target) {
        Setting.BooleanSetting setting = switch (target) {
            case RANK_BADGE -> SeqClient.getShowRankPillGradientsSetting();
            case USERNAME -> SeqClient.getShowUsernameGradientsSetting();
        };
        return setting == null || setting.getValue();
    }

    private static boolean coloringEnabled(Target target) {
        Setting.BooleanSetting setting = switch (target) {
            case RANK_BADGE -> SeqClient.getColorRankPillsSetting();
            case USERNAME -> SeqClient.getColorUsernamesSetting();
        };
        return setting == null || setting.getValue();
    }

    private static boolean perUserColorsEnabled() {
        Setting.BooleanSetting setting = SeqClient.getUsePerUserColorsSetting();
        return setting == null || setting.getValue();
    }

    private static boolean animationEnabled(Target target) {
        Setting.BooleanSetting setting = switch (target) {
            case RANK_BADGE -> SeqClient.getAnimateRankGradientsSetting();
            case USERNAME -> SeqClient.getAnimateUsernameGradientsSetting();
        };
        return setting != null && setting.getValue();
    }

    private static void remember(Registration registration) {
        Batch pending = PENDING_REGISTRATIONS.get();
        if (pending != null) {
            pending.registrations().add(registration);
            return;
        }
        rememberAll(List.of(registration), false);
    }

    private static synchronized void rememberAll(List<Registration> registrations, boolean pinned) {
        if (registrations.isEmpty()) {
            return;
        }
        IdentityHashMap<TextColor, Stop> updated = new IdentityHashMap<>(stops);
        for (Registration registration : registrations) {
            updated.put(registration.color(), registration.stop());
            if (pinned) {
                continue;
            }
            REGISTRATION_ORDER.addLast(registration.color());
            while (REGISTRATION_ORDER.size() > MAX_REMEMBERED_STOPS) {
                updated.remove(REGISTRATION_ORDER.removeFirst());
            }
        }
        stops = updated;
        publicationCount++;
    }

    static synchronized int rememberedStopCount() {
        return REGISTRATION_ORDER.size();
    }

    public static boolean isDecorationColor(TextColor color) {
        return color != null && (stops.containsKey(color) || fixedDecorationColors.containsKey(color));
    }

    public static boolean isBadgeLabelColor(TextColor color) {
        return color != null && fixedDecorationColors.containsKey(color);
    }

    public static boolean isBadgeColor(TextColor color) {
        if (color == null) {
            return false;
        }
        if (fixedDecorationColors.containsKey(color)) {
            return true;
        }
        Stop stop = stops.get(color);
        return stop != null && stop.target() == Target.RANK_BADGE;
    }

    public static synchronized TextColor markDecorationColor(TextColor color) {
        Objects.requireNonNull(color, "color");
        IdentityHashMap<TextColor, Boolean> updated = new IdentityHashMap<>(fixedDecorationColors);
        updated.put(color, Boolean.TRUE);
        fixedDecorationColors = updated;
        return color;
    }

    static synchronized long publicationCount() {
        return publicationCount;
    }
}
