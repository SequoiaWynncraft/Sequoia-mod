package com.seqwawa.seq.ui;

final class WorldMapGesture {
    private static final double PAN_THRESHOLD = 3;

    interface Pan {
        void move(double dx, double dy);
    }

    private final Pan pan;
    private Runnable click;
    private double pendingX, pendingY;

    WorldMapGesture(Runnable click, Pan pan) {
        this.click = click;
        this.pan = pan;
    }

    boolean panning() {
        return click == null;
    }

    void drag(double dx, double dy) {
        if (click != null) {
            pendingX += dx;
            pendingY += dy;
            if (Math.hypot(pendingX, pendingY) < PAN_THRESHOLD) return;
            click = null;
            dx = pendingX;
            dy = pendingY;
        }
        pan.move(dx, dy);
    }

    void release() {
        if (click != null) click.run();
    }
}
