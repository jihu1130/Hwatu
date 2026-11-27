package com.hwatubang.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatCleanTest {
    @Test
    void stripsControlCharsAndCollapsesSpaces() {
        assertEquals("안녕 하세요", Room.cleanChat("  안녕\n\t  하세요\u0000 "));
        assertEquals("", Room.cleanChat(null));
        assertEquals("", Room.cleanChat(" \r\n "));
    }

    @Test
    void keepsEmojiAndCutsByCodePoints() {
        assertEquals("👍👨‍👩‍👧", Room.cleanChat("👍👨‍👩‍👧"));
        String longText = "가".repeat(50);
        assertEquals(Room.CHAT_MAX, Room.cleanChat(longText).length());
        String emojis = "😀".repeat(50);
        String cut = Room.cleanChat(emojis);
        assertEquals(Room.CHAT_MAX, cut.codePointCount(0, cut.length()));
    }
}
