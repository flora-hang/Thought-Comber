package com.thoughtcomber.core;

/** The steps of a reflection session, in order. */
public enum Stage {
    /** "How have you been feeling recently?" */
    FEELING,
    /** The app proposes the emotion(s) it heard and the user confirms or corrects. */
    CLARIFY_EMOTION,
    /** The user explores what is behind the emotion. */
    CAUSES,
    /** The user proposes their own ways to ease it. */
    SOLUTIONS,
    /** Summary shown; no more answers accepted. */
    COMPLETE
}
