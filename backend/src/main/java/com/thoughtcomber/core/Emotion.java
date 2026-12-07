package com.thoughtcomber.core;

import java.util.Locale;
import java.util.Optional;

/** Emotions the thought comber can recognise. */
public enum Emotion {
    SADNESS("sadness"),
    ANXIETY("anxiety"),
    ANGER("anger"),
    FRUSTRATION("frustration"),
    GUILT("guilt"),
    SHAME("shame"),
    LONELINESS("loneliness"),
    OVERWHELM("overwhelm"),
    DISAPPOINTMENT("disappointment"),
    FEAR("fear"),
    EXHAUSTION("exhaustion"),
    JEALOUSY("jealousy"),
    NUMBNESS("numbness");

    private final String label;

    Emotion(String label) {
        this.label = label;
    }

    /** Lower-case word shown to the user. */
    public String label() {
        return label;
    }

    public static Optional<Emotion> fromLabel(String label) {
        if (label == null) {
            return Optional.empty();
        }
        String wanted = label.strip().toLowerCase(Locale.ROOT);
        for (Emotion e : values()) {
            if (e.label.equals(wanted)) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }
}
