package com.thoughtcomber.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmotionDetectorTest {

    private final EmotionDetector detector = new EmotionDetector();

    @Nested
    @DisplayName("empty and odd input")
    class EmptyInput {
        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n\t", "...", "12345", "?!?!"})
        void returnsNothing(String text) {
            assertThat(detector.detect(text)).isEmpty();
        }

        @Test
        void emojiAreIgnoredButWordsAroundThemStillCount() {
            assertThat(detector.detect("I feel 😢 sad")).containsExactly(Emotion.SADNESS);
        }

        @Test
        void textWithNoEmotionWordsReturnsNothing() {
            assertThat(detector.detect("Work was fine and I had lunch")).isEmpty();
            assertThat(detector.detect("happy and fine")).isEmpty();
        }

        @Test
        void resultIsImmutable() {
            List<Emotion> result = detector.detect("sad");
            org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
                    () -> result.add(Emotion.FEAR));
        }
    }

    @Nested
    @DisplayName("each emotion is recognised")
    class Recognition {
        static Stream<Arguments> cases() {
            return Stream.of(
                    Arguments.of("I feel sad", Emotion.SADNESS),
                    Arguments.of("I feel so down lately", Emotion.SADNESS),
                    Arguments.of("I'm anxious about tomorrow", Emotion.ANXIETY),
                    Arguments.of("I can't stop worrying", Emotion.ANXIETY),
                    Arguments.of("I'm mad at him", Emotion.ANGER),
                    Arguments.of("I'm fed up and stuck", Emotion.FRUSTRATION),
                    Arguments.of("I feel guilty about it", Emotion.GUILT),
                    Arguments.of("I feel ashamed and embarrassed", Emotion.SHAME),
                    Arguments.of("I feel like a failure", Emotion.SHAME),
                    Arguments.of("left out and alone", Emotion.LONELINESS),
                    Arguments.of("no one understands me", Emotion.LONELINESS),
                    Arguments.of("I feel disconnected", Emotion.LONELINESS),
                    Arguments.of("I’m so stressed", Emotion.OVERWHELM),
                    Arguments.of("it's disappointing", Emotion.DISAPPOINTMENT),
                    Arguments.of("I'm scared and I'm terrified", Emotion.FEAR),
                    Arguments.of("I'm tired", Emotion.EXHAUSTION),
                    Arguments.of("burnt out", Emotion.EXHAUSTION),
                    Arguments.of("I'm jealous", Emotion.JEALOUSY),
                    Arguments.of("I feel numb", Emotion.NUMBNESS),
                    Arguments.of("I feel nothing", Emotion.NUMBNESS));
        }

        @ParameterizedTest(name = "\"{0}\" -> {1}")
        @MethodSource("cases")
        void detectsEmotion(String text, Emotion expected) {
            assertThat(detector.detect(text)).containsExactly(expected);
        }
    }

    @Nested
    @DisplayName("matching rules")
    class MatchingRules {
        @Test
        void caseAndPunctuationDoNotMatter() {
            assertThat(detector.detect("I FEEL SAD!!!")).containsExactly(Emotion.SADNESS);
            assertThat(detector.detect("sad.")).containsExactly(Emotion.SADNESS);
            assertThat(detector.detect("(sad)")).containsExactly(Emotion.SADNESS);
        }

        @Test
        void quotedWordsStillMatch() {
            assertThat(detector.detect("I feel 'lonely'")).containsExactly(Emotion.LONELINESS);
        }

        @Test
        void wholeWordsOnly() {
            assertThat(detector.detect("sadistic people")).isEmpty();
            assertThat(detector.detect("I made it")).isEmpty();
            assertThat(detector.detect("I put it down")).isEmpty();
        }

        @Test
        void multiWordPhrasesAllowExtraWhitespace() {
            assertThat(detector.detect("I feel burnt   out")).containsExactly(Emotion.EXHAUSTION);
            assertThat(detector.detect("I feel burnt\nout")).containsExactly(Emotion.EXHAUSTION);
        }

        @Test
        void repeatedEmotionIsReportedOnce() {
            assertThat(detector.detect("I am sad, sad, SAD")).containsExactly(Emotion.SADNESS);
            assertThat(detector.detect("I'm scared and I'm terrified")).containsExactly(Emotion.FEAR);
        }

        @Test
        void emotionsComeBackInOrderOfFirstAppearance() {
            assertThat(detector.detect("I'm anxious and a bit guilty"))
                    .containsExactly(Emotion.ANXIETY, Emotion.GUILT);
            assertThat(detector.detect("guilty and anxious"))
                    .containsExactly(Emotion.GUILT, Emotion.ANXIETY);
        }

        @Test
        void inputBeyondTheCapIsIgnored() {
            String filler = "lorem ipsum ".repeat(3000);
            assertThat(detector.detect(filler + " sad")).isEmpty();
            assertThat(detector.detect("sad " + filler)).containsExactly(Emotion.SADNESS);
        }
    }

    @Nested
    @DisplayName("negation")
    class Negation {
        @ParameterizedTest
        @ValueSource(strings = {
                "I'm not sad", "I don't feel sad", "not very sad", "I wasn't scared", "without fear"})
        void negatedEmotionIsIgnored(String text) {
            assertThat(detector.detect(text)).isEmpty();
        }

        @Test
        void negatingOneEmotionDoesNotHideAnother() {
            assertThat(detector.detect("I'm not happy but anxious")).containsExactly(Emotion.ANXIETY);
        }

        @Test
        void cantIsNotTreatedAsANegator() {
            assertThat(detector.detect("I can't stop worrying")).containsExactly(Emotion.ANXIETY);
        }

        @Test
        void negationDoesNotCrossPunctuation() {
            assertThat(detector.detect("No, I'm angry")).containsExactly(Emotion.ANGER);
            assertThat(detector.detect("I'm not sad, I'm angry")).containsExactly(Emotion.ANGER);
            assertThat(detector.detect("Never. I'm anxious")).containsExactly(Emotion.ANXIETY);
        }

        @Test
        void negatorFarAwayDoesNotCancel() {
            assertThat(detector.detect("I don't know why I'm so anxious")).containsExactly(Emotion.ANXIETY);
            assertThat(detector.detect("I'm not sure but I feel sad")).containsExactly(Emotion.SADNESS);
        }
    }
}
