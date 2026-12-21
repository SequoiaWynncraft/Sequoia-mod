package com.seqwawa.seq.ui.unlock;

final class Motion {

    private Motion() {}

    static float span(float at, float from, float to) {
        if (at <= from) return 0f;
        if (at >= to) return 1f;
        return (at - from) / (to - from);
    }

    static float mix(float from, float to, float t) {
        return from + (to - from) * t;
    }

    static float gather(float x) {
        return x * x;
    }

    static float rush(float x) {
        return x * x * x;
    }

    static float settle(float x) {
        float left = 1 - x;
        return 1 - left * left * left;
    }

    static float snap(float x) {
        float left = 1 - x;
        return 1 - left * left * left * left * left;
    }

    static float smooth(float x) {
        return x * x * (3 - 2 * x);
    }

    static float overshoot(float x, float by) {
        float left = x - 1;
        return 1 + (by + 1) * left * left * left + by * left * left;
    }

    static float spring(float x, float swings, float damping) {
        if (x <= 0) return 0f;
        if (x >= 1) return 1f;
        return 1 - (float) (Math.exp(-damping * x) * Math.cos(Math.TAU * swings * x)) * (1 - x);
    }

    static float arc(float x) {
        return x <= 0 || x >= 1 ? 0f : (float) Math.sin(Math.PI * x);
    }

    static float strike(float since, float rise, float fall) {
        if (since <= 0) return 0f;
        if (since < rise) return since / rise;
        float faded = (since - rise) / fall;
        return faded >= 6 ? 0f : (float) Math.exp(-faded);
    }
}
