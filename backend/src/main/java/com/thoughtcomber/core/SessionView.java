package com.thoughtcomber.core;

import java.util.List;

/** Read-only snapshot of a session, safe to serialise to the client. */
public record SessionView(
        String id,
        Stage stage,
        String prompt,
        List<Message> messages,
        List<String> candidateEmotions,
        String emotion,
        List<String> causes,
        List<String> solutions,
        boolean crisis,
        String crisisMessage,
        boolean complete,
        String summary,
        String disclaimer) {}
