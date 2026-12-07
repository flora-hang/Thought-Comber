package com.thoughtcomber.core;

/** Namespace for the domain exceptions; each carries a stable machine-readable code. */
public final class Exceptions {
    private Exceptions() {}

    /** No session with that id (never existed, deleted, or expired). */
    public static class SessionNotFoundException extends RuntimeException {
        public SessionNotFoundException(String id) {
            super("Session not found");
        }

        public String code() {
            return "SESSION_NOT_FOUND";
        }
    }

    /** The answer text is missing, blank or too long. */
    public static class InvalidAnswerException extends RuntimeException {
        public InvalidAnswerException(String message) {
            super(message);
        }

        public String code() {
            return "INVALID_ANSWER";
        }
    }

    /** The session cannot accept another answer (already complete, or turn limit reached). */
    public static class SessionStateException extends RuntimeException {
        private final String code;

        public SessionStateException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
