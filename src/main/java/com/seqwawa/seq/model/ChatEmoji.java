package com.seqwawa.seq.model;

/** The text a reader can copy and the image shared by every occurrence of it. */
public sealed interface ChatEmoji permits DiscordEmoji, ChatEmoji.Unicode {
    String token();
    String assetId();
    boolean animated();

    /** A complete grapheme, including any skin tone, variation selector or joined characters. */
    record Unicode(String token, String assetId) implements ChatEmoji {
        @Override
        public boolean animated() {
            return false;
        }
    }
}
