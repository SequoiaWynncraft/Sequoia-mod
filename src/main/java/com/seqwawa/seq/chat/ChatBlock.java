package com.seqwawa.seq.chat;

/**
 * A block of lines this mod shows itself: Discord bridge lines, relayed guild lines, or
 * Sequoia's notices on one topic. While a block is open its next line continues with
 * the bar; any other line closes it.
 */
sealed interface ChatBlock permits BridgeLines.LineKind, NoticeTopic {}
