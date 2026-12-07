package com.thoughtcomber.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Mutable state of one reflection session. All access goes through {@link ConversationService}. */
final class Session {
    private final String id;
    volatile Instant lastAccess;

    Stage stage = Stage.FEELING;
    final List<Message> messages = new ArrayList<>();
    List<Emotion> candidates = List.of();
    Emotion emotion;
    final List<String> causes = new ArrayList<>();
    final List<String> solutions = new ArrayList<>();
    String summary;
    boolean crisis;

    int userTurns;
    int feelingMisses;
    int clarifyMisses;
    int nudges;

    Session(String id, Instant now) {
        this.id = id;
        this.lastAccess = now;
    }

    String id() {
        return id;
    }

    void touch(Instant now) {
        this.lastAccess = now;
    }

    void say(String text) {
        messages.add(new Message(Message.ASSISTANT, text));
    }

    void hear(String text) {
        messages.add(new Message(Message.USER, text));
    }

    String lastAssistantText() {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (Message.ASSISTANT.equals(messages.get(i).role())) {
                return messages.get(i).text();
            }
        }
        return "";
    }
}
