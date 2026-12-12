package com.seqwawa.seq.chat;

sealed interface ChatBlock permits BridgeLines.LineKind, NoticeTopic {}
