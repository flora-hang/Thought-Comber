package com.thoughtcomber.core;

/** One line of the conversation. {@code role} is "assistant" or "user". */
public record Message(String role, String text) {
    public static final String ASSISTANT = "assistant";
    public static final String USER = "user";
}
