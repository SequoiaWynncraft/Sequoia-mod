package com.seqwawa.seq.model;

public sealed interface ChatEmoji permits DiscordEmoji, ChatEmoji.Unicode {
    String token();
    String assetId();
    boolean animated();

    record Unicode(String token, String assetId) implements ChatEmoji {
        @Override
        public boolean animated() {
            return false;
        }
    }
}
