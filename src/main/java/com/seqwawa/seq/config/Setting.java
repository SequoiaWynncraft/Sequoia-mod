package com.seqwawa.seq.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.Supplier;

public abstract class Setting<T> {
    private final String name;
    private final String category;
    private T value;
    private final T defaultValue;
    private BooleanSupplier visibilityCondition = () -> true;
    private BooleanSupplier enabledCondition = () -> true;
    private String displayName;
    private String description;
    private String section;
    private String presentationCategory;
    private Setting<?> parentSetting;

    protected Setting(String name, String category, T defaultValue) {
        this.name = name;
        this.category = category;
        this.value = defaultValue;
        this.defaultValue = defaultValue;
    }

    public String getName() {
        return name;
    }

    public String getCategory() {
        return category;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public String getSection() {
        return section;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public T getValue() {
        return value;
    }

    public void setValue(T value) {
        this.value = value;
    }

    public void reset() {
        this.value = defaultValue;
    }

    public void setVisibilityCondition(BooleanSupplier visibilityCondition) {
        this.visibilityCondition = Objects.requireNonNull(visibilityCondition);
    }

    public boolean isVisible() {
        return visibilityCondition.getAsBoolean();
    }

    public void setEnabledCondition(BooleanSupplier enabledCondition) {
        this.enabledCondition = Objects.requireNonNull(enabledCondition);
    }

    public void setParentSetting(Setting<?> parentSetting) {
        Objects.requireNonNull(parentSetting, "parentSetting");
        for (Setting<?> cursor = parentSetting; cursor != null; cursor = cursor.parentSetting) {
            if (cursor == this) {
                throw new IllegalArgumentException("Setting parent relationships cannot contain a cycle");
            }
        }
        this.parentSetting = parentSetting;
    }

    public Setting<?> getParentSetting() {
        return parentSetting;
    }

    public boolean isEnabled() {
        if (!enabledCondition.getAsBoolean()) {
            return false;
        }
        if (parentSetting == null) {
            return true;
        }
        if (!parentSetting.isEnabled()) {
            return false;
        }
        return !(parentSetting instanceof BooleanSetting parent) || Boolean.TRUE.equals(parent.getValue());
    }

    public int getIndentLevel() {
        int depth = 0;
        for (Setting<?> cursor = parentSetting; cursor != null; cursor = cursor.parentSetting) {
            depth++;
        }
        return depth;
    }

    public void setPresentation(String displayName, String description, String section) {
        this.displayName = normalizePresentationText(displayName);
        this.description = normalizePresentationText(description);
        this.section = normalizePresentationText(section);
    }

    public void setPresentationCategory(String presentationCategory) {
        this.presentationCategory = normalizePresentationText(presentationCategory);
    }

    public String getPresentationCategory() {
        return presentationCategory == null ? category : presentationCategory;
    }

    private static String normalizePresentationText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public abstract JsonElement serialize();

    public abstract void deserialize(JsonElement element);

    public static class BooleanSetting extends Setting<Boolean> {
        private final Consumer<Boolean> changeListener;

        public BooleanSetting(String name, String category, boolean defaultValue) {
            this(name, category, defaultValue, value -> {});
        }

        public BooleanSetting(String name, String category, boolean defaultValue, Consumer<Boolean> changeListener) {
            super(name, category, defaultValue);
            this.changeListener = Objects.requireNonNull(changeListener, "changeListener");
        }

        @Override
        public void setValue(Boolean value) {
            super.setValue(value);
            changeListener.accept(value);
        }

        @Override
        public void reset() {
            setValue(getDefaultValue());
        }

        @Override
        public JsonElement serialize() {
            return new JsonPrimitive(getValue());
        }

        @Override
        public void deserialize(JsonElement element) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
                setValue(element.getAsBoolean());
            }
        }
    }

    public abstract static class NumericSetting<N extends Number> extends Setting<N> {
        private final double min;
        private final double max;
        private final double increment;
        private final Function<JsonElement, N> read;
        private final DoubleFunction<N> convert;
        protected boolean allowOutOfRangeManualInput;

        private NumericSetting(String name, String category, N defaultValue, double min, double max, double increment,
                Function<JsonElement, N> read, DoubleFunction<N> convert) {
            super(name, category, defaultValue);
            this.min = min;
            this.max = max;
            this.increment = increment;
            this.read = read;
            this.convert = convert;
        }

        public float sliderPosition() {
            if (max <= min) return 0;
            float fraction = (float) ((getValue().doubleValue() - min) / (max - min));
            return Math.max(0, Math.min(1, fraction));
        }

        private double clamp(double value) {
            return Math.max(min, Math.min(max, value));
        }

        @Override
        public void setValue(N value) {
            super.setValue(convert.apply(clamp(value.doubleValue())));
        }

        public void setValueFromManualInput(N value) {
            if (allowOutOfRangeManualInput) {
                super.setValue(value);
            } else {
                setValue(value);
            }
        }

        public void setFromText(double value) {
            if (!Double.isFinite(value)) return;
            N parsed = convert.apply(value);
            if (parsed != null && Double.isFinite(parsed.doubleValue())) {
                setValueFromManualInput(parsed);
            }
        }

        public void setFromSlider(float fraction) {
            double value = clamp(min + Math.max(0, Math.min(1, fraction)) * (max - min));
            if (increment > 0) value = clamp(Math.round(value / increment) * increment);
            super.setValue(convert.apply(value));
        }

        @Override
        public JsonElement serialize() {
            return new JsonPrimitive(getValue());
        }

        @Override
        public void deserialize(JsonElement element) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                setValueFromManualInput(read.apply(element));
            }
        }
    }

    public static class IntSetting extends NumericSetting<Integer> {
        public IntSetting(String name, String category, int defaultValue, int min, int max) {
            this(name, category, defaultValue, min, max, 1);
        }

        public IntSetting(String name, String category, int defaultValue, int min, int max, int increment) {
            super(name, category, defaultValue, min, max, increment, JsonElement::getAsInt, IntSetting::round);
        }

        private static Integer round(double value) {
            long rounded = Math.round(value);
            return rounded >= Integer.MIN_VALUE && rounded <= Integer.MAX_VALUE ? (int) rounded : null;
        }

        public IntSetting allowOutOfRangeManualInput() {
            allowOutOfRangeManualInput = true;
            return this;
        }
    }

    public static class DoubleSetting extends NumericSetting<Double> {
        public DoubleSetting(String name, String category, double defaultValue, double min, double max) {
            this(name, category, defaultValue, min, max, 0.1);
        }

        public DoubleSetting(String name, String category, double defaultValue, double min, double max, double increment) {
            super(name, category, defaultValue, min, max, increment, JsonElement::getAsDouble, Double::valueOf);
        }

        public DoubleSetting allowOutOfRangeManualInput() {
            allowOutOfRangeManualInput = true;
            return this;
        }
    }

    public static class FloatSetting extends NumericSetting<Float> {
        public FloatSetting(String name, String category, float defaultValue, float min, float max) {
            this(name, category, defaultValue, min, max, 0.1f);
        }

        public FloatSetting(String name, String category, float defaultValue, float min, float max, float increment) {
            super(name, category, defaultValue, min, max, increment, JsonElement::getAsFloat, value -> (float) value);
        }

        public FloatSetting allowOutOfRangeManualInput() {
            allowOutOfRangeManualInput = true;
            return this;
        }
    }

    public static class StringSetting extends Setting<String> {
        public StringSetting(String name, String category, String defaultValue) {
            super(name, category, defaultValue);
        }

        @Override
        public JsonElement serialize() {
            return new JsonPrimitive(getValue());
        }

        @Override
        public void deserialize(JsonElement element) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                setValue(element.getAsString());
            }
        }
    }

    public static class ColorSetting extends Setting<Integer> {
        private static final int RGB_MASK = 0xFFFFFF;
        private Supplier<Integer> valueOverride;

        public ColorSetting(String name, String category, int defaultRgb) {
            super(name, category, defaultRgb & RGB_MASK);
        }

        public ColorSetting withValueOverride(Supplier<Integer> valueOverride) {
            this.valueOverride = Objects.requireNonNull(valueOverride);
            return this;
        }

        @Override
        public Integer getValue() {
            Integer override = valueOverride == null ? null : valueOverride.get();
            return override == null ? super.getValue() : override & RGB_MASK;
        }

        @Override
        public void setValue(Integer value) {
            if (value != null) {
                super.setValue(value & RGB_MASK);
            }
        }

        public boolean setHexValue(String hexValue) {
            Integer parsed = parseHex(hexValue);
            if (parsed == null) {
                return false;
            }
            setValue(parsed);
            return true;
        }

        public String getHexValue() {
            return formatHex(getValue());
        }

        public static boolean isValidHex(String hexValue) {
            return parseHex(hexValue) != null;
        }

        public static String normalizeHex(String hexValue) {
            Integer parsed = parseHex(hexValue);
            return parsed == null ? null : formatHex(parsed);
        }

        @Override
        public JsonElement serialize() {
            return new JsonPrimitive(formatHex(super.getValue()));
        }

        @Override
        public void deserialize(JsonElement element) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                setHexValue(element.getAsString());
            }
        }

        private static Integer parseHex(String hexValue) {
            if (hexValue == null) {
                return null;
            }

            String normalized = hexValue.trim();
            if (normalized.startsWith("#")) {
                normalized = normalized.substring(1);
            }
            if (normalized.length() != 6) {
                return null;
            }

            for (int i = 0; i < normalized.length(); i++) {
                if (Character.digit(normalized.charAt(i), 16) < 0) {
                    return null;
                }
            }

            return Integer.parseInt(normalized, 16);
        }

        private static String formatHex(int rgb) {
            return String.format(Locale.ROOT, "#%06X", rgb & RGB_MASK);
        }
    }

    public static class ChoiceSetting extends StringSetting {
        private List<String> options;
        private final Consumer<String> changeListener;

        public ChoiceSetting(
                String name,
                String category,
                String defaultValue,
                List<String> options,
                Consumer<String> changeListener) {
            super(name, category, defaultValue);
            this.options = List.copyOf(options);
            if (this.options.isEmpty() || !this.options.contains(defaultValue)) {
                throw new IllegalArgumentException("Choice setting options must contain the default value");
            }
            this.changeListener = Objects.requireNonNull(changeListener, "changeListener");
        }

        @Override
        public void setValue(String value) {
            if (!options.contains(value)) {
                return;
            }
            super.setValue(value);
            changeListener.accept(value);
        }

        public List<String> getOptions() {
            return options;
        }

        public void addOption(String value) {
            if (value == null || options.contains(value)) {
                return;
            }
            java.util.ArrayList<String> updated = new java.util.ArrayList<>(options);
            updated.add(value);
            options = List.copyOf(updated);
        }

        @Override
        public void reset() {
            setValue(getDefaultValue());
        }
    }

    public static class EnumSetting<E extends Enum<E>> extends Setting<E> {
        private final Class<E> enumClass;

        public EnumSetting(String name, String category, E defaultValue, Class<E> enumClass) {
            super(name, category, defaultValue);
            this.enumClass = enumClass;
        }

        public Class<E> getEnumClass() {
            return enumClass;
        }

        @Override
        public JsonElement serialize() {
            return new JsonPrimitive(getValue().name());
        }

        @Override
        public void deserialize(JsonElement element) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                try {
                    setValue(Enum.valueOf(enumClass, element.getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }
}
