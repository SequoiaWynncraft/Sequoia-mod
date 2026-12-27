package com.seqwawa.seq.ui.unlock;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

public final class UiSound {
    public static SimpleSoundInstance create(SoundEvent event, float pitch, float volume) {
        return SimpleSoundInstance.forUI(Holder.direct(event), pitch, volume);
    }
}
