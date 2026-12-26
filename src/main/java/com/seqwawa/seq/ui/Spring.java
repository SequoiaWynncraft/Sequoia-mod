package com.seqwawa.seq.ui;

final class Spring {
    private static final float STEP = 1 / 240f;

    private final float pull;
    private final float drag;
    float value;
    float speed;
    private boolean far;

    Spring(float pull, float drag) {
        this.pull = pull;
        this.drag = drag;
    }

    void settle(float seconds, float target) {
        if (!UiMotion.enabled()) {
            value = target;
            speed = 0;
            return;
        }
        for (float left = Math.min(seconds, 0.1f); left > 0; left -= STEP) {
            float dt = Math.min(STEP, left);
            speed += (pull * (target - value) - (far ? 1.8f * (float) Math.sqrt(pull) : drag) * speed) * dt;
            value += speed * dt;
        }
        if (Math.abs(value - target) < 0.004f && Math.abs(speed) < 0.05f) {
            value = target;
            speed = 0;
            far = false;
        }
    }

    void kick(float push) {
        if (UiMotion.enabled()) speed += push;
    }

    void rest() {
        value = speed = 0;
        far = false;
    }

    void shift(float by) {
        if (!UiMotion.enabled()) return;
        value += by;
        far |= Math.abs(value) > 40;
    }
}
