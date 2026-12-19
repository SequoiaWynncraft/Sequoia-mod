package com.seqwawa.seq;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

public abstract class RegistryTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
}
