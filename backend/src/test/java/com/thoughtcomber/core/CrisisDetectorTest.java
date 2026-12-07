package com.thoughtcomber.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CrisisDetectorTest {

    private final CrisisDetector detector = new CrisisDetector();

    @ParameterizedTest
    @ValueSource(strings = {
            "I want to kill myself",
            "KILL MYSELF",
            "I want to die",
            "I wanna die",
            "I'm thinking about suicide",
            "suicidal thoughts",
            "I don’t want to live anymore",
            "I'm going to end my life",
            "ending it all",
            "self-harm",
            "self harm",
            "I might hurt myself",
            "I cut myself",
            "there's no point in living",
            "better off dead",
            "take my own life"})
    void flagsCrisisLanguage(String text) {
        assertThat(detector.isCrisis(text)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "I feel sad",
            "my feet are killing me",
            "I could kill for a coffee",
            "this deadline will kill me",
            "homicide",
            "I want to dye my hair",
            "I'm anxious about work"})
    void doesNotFlagEverydayLanguage(String text) {
        assertThat(detector.isCrisis(text)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n"})
    void blankInputIsNotCrisis(String text) {
        assertThat(detector.isCrisis(text)).isFalse();
    }

    @Test
    void deliberatelyErrsTowardShowingResources() {
        // A false alarm only shows a banner; a miss could matter much more.
        assertThat(detector.isCrisis("I want to die laughing")).isTrue();
        assertThat(detector.isCrisis("I'm not suicidal")).isTrue();
    }

    @Test
    void messageNamesTheCanadianCrisisLine() {
        assertThat(CrisisDetector.CRISIS_MESSAGE).contains("9-8-8").contains("911");
    }
}
