package com.seqwawa.seq.managers;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public interface GuildWarTrackerHandle {
    void tick();

    void onSystemChat(Component message);

    void reset();

    void onSlotClick(String screenName, ItemStack item);
}
