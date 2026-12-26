package com.seqwawa.seq.ui;

import java.util.List;

record HudSnap(float x, float y, Guide across, Guide down) {
    record Guide(float at, float from, float to) {}

    static HudSnap of(UiBounds box, UiBounds room, List<UiBounds> others, float reach) {
        var across = new Axis(box.x(), box.width(), reach);
        across.offer(room.centerX() - box.width() / 2, new Guide(room.centerX(), 0, room.bottom() + room.y()));
        across.offer(room.x(), new Guide(room.x(), 0, room.bottom() + room.y()));
        across.offer(room.right() - box.width(), new Guide(room.right(), 0, room.bottom() + room.y()));
        var down = new Axis(box.y(), box.height(), reach);
        down.offer(room.centerY() - box.height() / 2, new Guide(room.centerY(), 0, room.right() + room.x()));
        down.offer(room.y(), new Guide(room.y(), 0, room.right() + room.x()));
        down.offer(room.bottom() - box.height(), new Guide(room.bottom(), 0, room.right() + room.x()));
        for (UiBounds other : others) {
            float top = Math.min(box.y(), other.y()), bottom = Math.max(box.bottom(), other.bottom());
            across.beside(other.x(), other.width(), top, bottom);
            float left = Math.min(box.x(), other.x()), right = Math.max(box.right(), other.right());
            down.beside(other.y(), other.height(), left, right);
        }
        return new HudSnap(across.place, down.place, across.guide, down.guide);
    }

    private static final class Axis {
        private final float start;
        private final float size;
        private float place;
        private float best;
        private Guide guide;

        Axis(float start, float size, float reach) {
            this.start = start;
            this.size = size;
            place = start;
            best = reach;
        }

        void offer(float at, Guide line) {
            float away = Math.abs(at - start);
            if (away >= best) return;
            best = away;
            place = at;
            guide = line;
        }

        void beside(float other, float length, float from, float to) {
            offer(other, new Guide(other, from, to));
            offer(other + length - size, new Guide(other + length, from, to));
            offer(other + (length - size) / 2, new Guide(other + length / 2, from, to));
        }
    }
}
