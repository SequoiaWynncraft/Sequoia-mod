package com.seqwawa.seq.config;

import java.nio.file.Path;

public final class TestConfigs {

    private TestConfigs() {}

    public static ConfigManager in(Path directory) {
        return new ConfigManager(directory.resolve("config.json"), directory.resolve("token"), false);
    }
}
