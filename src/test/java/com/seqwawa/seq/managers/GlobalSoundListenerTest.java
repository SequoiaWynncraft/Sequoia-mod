package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.SampledFloat;
import org.junit.jupiter.api.Test;

class GlobalSoundListenerTest {
    @Test
    void handsEachResolvedSoundOnAsItsEventAndFile() {
        List<List<Identifier>> heard = new ArrayList<>();
        var listener = new GlobalSoundListener((eventId, soundId) -> heard.add(List.of(eventId, soundId)));

        listener.played(sound("item.trident.thunder", "item/trident/thunder1"));
        listener.played(sound("entity.evoker.prepare_summon", null));

        assertEquals(List.of(List.of(id("item.trident.thunder"), id("item/trident/thunder1"))), heard);
    }

    private static AbstractSoundInstance sound(String event, String file) {
        return new AbstractSoundInstance(id(event), SoundSource.HOSTILE, RandomSource.create()) {
            @Override
            public Sound getSound() {
                return sound;
            }

            {
                if (file != null) {
                    SampledFloat one = random -> 1f;
                    sound = new Sound(id(file), one, one, 1, Sound.Type.FILE, false, false, 16);
                }
            }
        };
    }

    private static Identifier id(String path) {
        return Identifier.withDefaultNamespace(path);
    }
}
