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
 * A chat line is drawn from a component that was built once, long before the frame it
 * appears on, so a colour cannot be animated by rebuilding it. What survives into
 * rendering is the {@link TextColor} instance itself: {@code TextColor.fromRgb} mints a
 * new one per call and every step from component to glyph copies the reference rather
 * than the value. Each pill colour is therefore recognisable by identity, and the
 * remembered stops below say where on which ramp it was sampled from.
 * <p>
 * A name or a pill's fill is not drawn one colour per letter. Its pieces share one
 * {@link Sweep}, and the glyphs drawn with it take the ramp across their own pixels,
 * corner by corner. A pill's pieces still remember where each was sampled from, which is
 * the colour they show wherever a sweep cannot be painted.
 */
public final class RankGradientAnimation {

    public enum Target {
        RANK_BADGE,
        USERNAME
    }

    private static final long CYCLE_MILLIS = 5000L;

    private static final int MAX_REMEMBERED_STOPS = 4096;

    public static final class Sweep {
        private Sweep() {}
    }

    public record Stop(
            ColorRamp displayRamp,
            ColorRamp roleRamp,
            double position,
            Target target,
            TextColor baseColor,
            Sweep sweep) {}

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
        return register(new Stop(
                Objects.requireNonNull(displayRamp, "displayRamp"),
                Objects.requireNonNull(roleRamp, "roleRamp"),
                position,
                Objects.requireNonNull(target, "target"),
                baseColor,
                null));
    }

    public static Sweep newSweep() {
        return new Sweep();
    }

    public static TextColor sweepColor(
            ColorRamp displayRamp,
            ColorRamp roleRamp,
            double position,
            Target target,
            Sweep sweep,
            TextColor baseColor) {
        return register(new Stop(
                Objects.requireNonNull(displayRamp, "displayRamp"),
                Objects.requireNonNull(roleRamp, "roleRamp"),
                position,
                Objects.requireNonNull(target, "target"),
                baseColor,
                Objects.requireNonNull(sweep, "sweep")));
    }

    private static TextColor register(Stop stop) {
        TextColor color = WynncraftTextShaderColor.safeTextColor(stop.displayRamp().sample(stop.position()));
        remember(new Registration(color, stop));
        return color;
    }

    public static Stop stopOf(TextColor color) {
        return color == null ? null : stops.get(color);
    }

    public static ColorRamp sweptRamp(Stop stop) {
        if (stop == null || stop.sweep() == null || !coloringEnabled(stop.target())) {
            return null;
        }
        ColorRamp ramp = perUserColorsEnabled() ? stop.displayRamp() : stop.roleRamp();
        return ramp.isGradient() && gradientsEnabled(stop.target()) ? ramp : null;
    }

    public static float sweepPhase(Stop stop) {
        return animationEnabled(stop.target()) ? (float) phase() : Float.NaN;
    }

    public static TextColor animate(TextColor color) {
        return animate(color, phase());
    }

    static TextColor animate(TextColor color, double phase) {
        Stop stop = stopOf(color);
        return stop == null ? color : shown(color, stop, phase);
    }

    public static TextColor shown(TextColor color, Stop stop) {
        return shown(color, stop, Double.NaN);
    }

    private static TextColor shown(TextColor color, Stop stop, double phase) {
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
            return WynncraftTextShaderColor.safeTextColor(
                    ramp.scroll(stop.position(), Double.isNaN(phase) ? phase() : phase));
        }
        return storedRampActive ? color : WynncraftTextShaderColor.safeTextColor(ramp.sample(stop.position()));
    }

    private static double phase() {
        return Math.floorMod(System.nanoTime() / 1_000_000L, CYCLE_MILLIS) / (double) CYCLE_MILLIS;
    }

    private static boolean gradientsEnabled(Target target) {
        Setting.BooleanSetting setting = switch (target) {
            case RANK_BADGE -> SeqClient.showRankPillGradientsSetting;
            case USERNAME -> SeqClient.showUsernameGradientsSetting;
        };
        return setting == null || setting.getValue();
    }

    private static boolean coloringEnabled(Target target) {
        Setting.BooleanSetting setting = switch (target) {
            case RANK_BADGE -> SeqClient.colorRankPillsSetting;
            case USERNAME -> SeqClient.colorUsernamesSetting;
        };
        return setting == null || setting.getValue();
    }

    private static boolean perUserColorsEnabled() {
        Setting.BooleanSetting setting = SeqClient.usePerUserColorsSetting;
        return setting == null || setting.getValue();
    }

    private static boolean animationEnabled(Target target) {
        Setting.BooleanSetting setting = switch (target) {
            case RANK_BADGE -> SeqClient.animateRankGradientsSetting;
            case USERNAME -> SeqClient.animateUsernameGradientsSetting;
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
