package com.thoughtcomber.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thoughtcomber.core.Exceptions.InvalidAnswerException;
import com.thoughtcomber.core.Exceptions.SessionNotFoundException;
import com.thoughtcomber.core.Exceptions.SessionStateException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ConversationServiceTest {

    private InMemorySessionStoreTest.MutableClock clock;
    private InMemorySessionStore store;
    private ConversationService service;

    @BeforeEach
    void setUp() {
        clock = new InMemorySessionStoreTest.MutableClock();
        store = new InMemorySessionStore(clock, Duration.ofMinutes(60), 100);
        service = new ConversationService(new EmotionDetector(), new CrisisDetector(), store);
    }

    /** Creates a session and gets it to the CAUSES stage with the given emotion. */
    private SessionView atCauses(String feeling) {
        SessionView v = service.create();
        v = service.submit(v.id(), feeling);
        return service.submit(v.id(), "yes");
    }

    private SessionView atSolutions() {
        SessionView v = atCauses("sad");
        v = service.submit(v.id(), "work is hard");
        return service.submit(v.id(), "done");
    }

    // -------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("starting a session")
    class Starting {
        @Test
        void opensWithTheFeelingQuestion() {
            SessionView v = service.create();
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
            assertThat(v.prompt()).isEqualTo(ConversationService.FIRST_PROMPT);
            assertThat(v.messages()).containsExactly(new Message(Message.ASSISTANT, ConversationService.FIRST_PROMPT));
            assertThat(v.disclaimer()).isEqualTo(ConversationService.DISCLAIMER);
            assertThat(v.complete()).isFalse();
            assertThat(v.crisis()).isFalse();
            assertThat(v.crisisMessage()).isNull();
            assertThat(v.emotion()).isNull();
            assertThat(v.causes()).isEmpty();
            assertThat(v.solutions()).isEmpty();
            assertThat(v.summary()).isNull();
        }

        @Test
        void everySessionGetsAUniqueId() {
            assertThat(service.create().id()).isNotEqualTo(service.create().id());
        }

        @Test
        void sessionsDoNotShareState() {
            SessionView a = service.create();
            SessionView b = service.create();
            service.submit(a.id(), "I feel sad");
            assertThat(service.get(a.id()).stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            assertThat(service.get(b.id()).stage()).isEqualTo(Stage.FEELING);
        }
    }

    @Nested
    @DisplayName("full flow")
    class HappyPath {
        @Test
        void walksFeelingToSummary() {
            SessionView v = service.create();
            v = service.submit(v.id(), "I've been feeling anxious and guilty");
            assertThat(v.stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            assertThat(v.candidateEmotions()).containsExactly("anxiety", "guilt");

            v = service.submit(v.id(), "anxiety");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isEqualTo("anxiety");

            v = service.submit(v.id(), "work deadlines");
            v = service.submit(v.id(), "my sleep is bad");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.causes()).containsExactly("work deadlines", "my sleep is bad");

            v = service.submit(v.id(), "done");
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);

            v = service.submit(v.id(), "go for walks");
            v = service.submit(v.id(), "talk to my manager");
            v = service.submit(v.id(), "done");

            assertThat(v.stage()).isEqualTo(Stage.COMPLETE);
            assertThat(v.complete()).isTrue();
            assertThat(v.solutions()).containsExactly("go for walks", "talk to my manager");
            assertThat(v.summary())
                    .contains("Feeling: anxiety")
                    .contains("work deadlines; my sleep is bad")
                    .contains("go for walks; talk to my manager")
                    .contains("Pick one small step");
            assertThat(v.prompt()).isEqualTo(v.summary());
        }

        @Test
        void transcriptAlternatesAndKeepsOrder() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "yes");
            List<Message> m = v.messages();
            assertThat(m).extracting(Message::role)
                    .containsExactly("assistant", "user", "assistant", "user", "assistant");
            assertThat(m.get(1).text()).isEqualTo("sad");
            assertThat(m.get(3).text()).isEqualTo("yes");
        }

        @Test
        void getReturnsTheCurrentState() {
            SessionView v = atCauses("sad");
            assertThat(service.get(v.id())).isEqualTo(v);
        }

        @Test
        void completeSessionStillReadable() {
            SessionView v = atSolutions();
            v = service.submit(v.id(), "rest more");
            v = service.submit(v.id(), "done");
            assertThat(service.get(v.id()).summary()).isNotBlank();
        }

        @Test
        void rejectsAnswersAfterCompletionWithoutChangingState() {
            SessionView v = atSolutions();
            v = service.submit(v.id(), "rest more");
            v = service.submit(v.id(), "done");
            int before = v.messages().size();
            String id = v.id();
            assertThatThrownBy(() -> service.submit(id, "one more thing"))
                    .isInstanceOf(SessionStateException.class)
                    .extracting(e -> ((SessionStateException) e).code())
                    .isEqualTo("SESSION_COMPLETE");
            assertThat(service.get(id).messages()).hasSize(before);
        }
    }

    @Nested
    @DisplayName("input validation")
    class Validation {
        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n\t  "})
        void blankAnswersAreRejectedAndChangeNothing(String text) {
            SessionView v = service.create();
            String id = v.id();
            assertThatThrownBy(() -> service.submit(id, text))
                    .isInstanceOf(InvalidAnswerException.class)
                    .extracting(e -> ((InvalidAnswerException) e).code())
                    .isEqualTo("INVALID_ANSWER");
            assertThat(service.get(id)).isEqualTo(v);
        }

        @Test
        void exactlyTheMaximumLengthIsAccepted() {
            SessionView v = service.create();
            assertThat(service.submit(v.id(), "a".repeat(ConversationService.MAX_ANSWER_LENGTH)).messages())
                    .hasSize(3);
        }

        @Test
        void oneCharacterOverTheMaximumIsRejected() {
            SessionView v = service.create();
            String id = v.id();
            assertThatThrownBy(() -> service.submit(id, "a".repeat(ConversationService.MAX_ANSWER_LENGTH + 1)))
                    .isInstanceOf(InvalidAnswerException.class);
            assertThat(service.get(id)).isEqualTo(v);
        }

        @Test
        void paddingWhitespaceDoesNotCountTowardTheLimit() {
            SessionView v = service.create();
            String padded = "  " + "a".repeat(ConversationService.MAX_ANSWER_LENGTH) + "  ";
            assertThat(service.submit(v.id(), padded).messages()).hasSize(3);
        }

        @Test
        void answersAreTrimmedBeforeStoring() {
            SessionView v = service.create();
            v = service.submit(v.id(), "   sad   ");
            assertThat(v.messages().get(1).text()).isEqualTo("sad");
        }

        @Test
        void unicodeNewlinesAndMarkupAreStoredVerbatim() {
            SessionView v = atCauses("sad");
            String text = "工作压力很大 😔\n<script>alert(1)</script> & \"quotes\"";
            v = service.submit(v.id(), text);
            // The server never rewrites user text; the client must escape it when rendering.
            assertThat(v.causes()).containsExactly(text);
        }

        @Test
        void returnedListsCannotBeUsedToChangeTheSession() {
            SessionView v = atCauses("sad");
            assertThatThrownBy(() -> v.causes().add("sneaky")).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> v.messages().clear()).isInstanceOf(UnsupportedOperationException.class);
            assertThat(service.get(v.id()).causes()).isEmpty();
        }
    }

    @Nested
    @DisplayName("feeling stage")
    class FeelingStage {
        @Test
        void unrecognisedFeelingGetsHelpfulHintAndStaysPut() {
            SessionView v = service.create();
            v = service.submit(v.id(), "blah");
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
            assertThat(v.prompt()).contains("sad").contains("anxious").contains("overwhelmed");
        }

        @Test
        void thirdMissMovesOnWithoutANamedEmotion() {
            SessionView v = service.create();
            v = service.submit(v.id(), "blah");
            v = service.submit(v.id(), "whatever");
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
            v = service.submit(v.id(), "hmm");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isNull();
            assertThat(v.prompt()).contains(ConversationService.UNNAMED_FEELING);
        }

        @Test
        void summaryHandlesAnUnnamedFeeling() {
            SessionView v = service.create();
            for (String t : List.of("blah", "whatever", "hmm")) {
                v = service.submit(v.id(), t);
            }
            v = service.submit(v.id(), "money");
            v = service.submit(v.id(), "done");
            v = service.submit(v.id(), "budget");
            v = service.submit(v.id(), "done");
            assertThat(v.summary()).contains("Feeling: " + ConversationService.UNNAMED_FEELING);
        }

        @Test
        void aSuccessfulDetectionResetsTheMissCounter() {
            SessionView v = service.create();
            v = service.submit(v.id(), "blah");
            v = service.submit(v.id(), "blah");
            v = service.submit(v.id(), "sad");
            assertThat(v.stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            v = service.submit(v.id(), "no");
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
            v = service.submit(v.id(), "blah");
            v = service.submit(v.id(), "blah");
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
        }

        @Test
        void negatedFeelingCountsAsAMiss() {
            SessionView v = service.create();
            v = service.submit(v.id(), "I'm not sad");
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
        }
    }

    @Nested
    @DisplayName("clarify stage")
    class ClarifyStage {
        @Test
        void singleEmotionIsConfirmedWithYes() {
            SessionView v = service.create();
            v = service.submit(v.id(), "I feel sad");
            assertThat(v.prompt()).contains("sadness");
            v = service.submit(v.id(), "yes");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isEqualTo("sadness");
        }

        @ParameterizedTest
        @ValueSource(strings = {"yes", "Yeah", "yep!", "  YUP ", "correct", "exactly", "sure", "ok", "okay"})
        void variousYesAnswersConfirm(String yes) {
            SessionView v = service.create();
            v = service.submit(v.id(), "I feel sad");
            v = service.submit(v.id(), yes);
            assertThat(v.emotion()).isEqualTo("sadness");
        }

        @Test
        void yesIsAmbiguousWhenSeveralFeelingsWereOffered() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad and lonely");
            v = service.submit(v.id(), "yes");
            assertThat(v.stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            assertThat(v.prompt()).contains("Which one").contains("sadness and loneliness");
        }

        @Test
        void namingOneOfTheCandidatesPicksIt() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad and lonely");
            v = service.submit(v.id(), "lonely");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isEqualTo("loneliness");
        }

        @Test
        void namingADifferentEmotionOverridesTheGuess() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "actually I'm furious");
            assertThat(v.emotion()).isEqualTo("anger");
        }

        @Test
        void yesPlusANamedEmotionUsesTheNamedOne() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "yes, but mostly anxious");
            assertThat(v.emotion()).isEqualTo("anxiety");
        }

        @Test
        void noGoesBackToTheFeelingQuestion() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "no");
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
            assertThat(v.candidateEmotions()).isEmpty();
            assertThat(v.prompt()).contains("In your own words");
        }

        @Test
        void noPlusANewEmotionJustUsesTheNewEmotion() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "no, I'm angry");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isEqualTo("anger");
        }

        @Test
        void gibberishIsRepromptedThenFirstCandidateIsUsed() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "purple");
            assertThat(v.stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            assertThat(v.prompt()).startsWith("I didn't catch that.");
            v = service.submit(v.id(), "banana");
            assertThat(v.stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            v = service.submit(v.id(), "fish");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isEqualTo("sadness");
        }

        @Test
        void repeatedAmbiguousYesEventuallyPicksTheFirstCandidate() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad and lonely");
            v = service.submit(v.id(), "yes");
            v = service.submit(v.id(), "yes");
            assertThat(v.stage()).isEqualTo(Stage.CLARIFY_EMOTION);
            v = service.submit(v.id(), "yes");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.emotion()).isEqualTo("sadness");
        }
    }

    @Nested
    @DisplayName("causes and solutions")
    class Lists {
        @Test
        void firstAnswerIsRecordedAndMoreAreInvited() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "work is hard");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.causes()).containsExactly("work is hard");
            assertThat(v.prompt()).contains("anything else").contains("done");
        }

        @ParameterizedTest
        @ValueSource(strings = {"done", "Done.", "I'm done!", "that's all", "Nothing else", "no", "  NOPE  ", "nah", "finished"})
        void variousDoneAnswersAdvanceOnceSomethingIsRecorded(String done) {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "work is hard");
            v = service.submit(v.id(), done);
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);
            assertThat(v.causes()).containsExactly("work is hard");
        }

        @Test
        void doneWithNothingRecordedDoesNotAdvanceAtFirst() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "done");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.causes()).isEmpty();
            assertThat(v.prompt()).contains("Take your time");
        }

        @Test
        void thirdEmptyDoneMovesOnWithNoCauses() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "done");
            v = service.submit(v.id(), "done");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            v = service.submit(v.id(), "done");
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);
            assertThat(v.causes()).isEmpty();
        }

        @Test
        void notSureGetsGentleNudgesThenMovesOn() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "idk");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.prompt()).contains("When did you first notice");
            v = service.submit(v.id(), "I don't know");
            assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            assertThat(v.prompt()).contains("last time it got strong");
            v = service.submit(v.id(), "no idea");
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);
            assertThat(v.causes()).isEmpty();
        }

        @Test
        void notSureAfterGivingAnAnswerJustMovesOn() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "work");
            v = service.submit(v.id(), "not sure");
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);
            assertThat(v.causes()).containsExactly("work");
        }

        @Test
        void aLongRealAnswerContainingDontKnowIsKeptAsContent() {
            SessionView v = atCauses("sad");
            String text = "I don't know why but work is awful lately";
            v = service.submit(v.id(), text);
            assertThat(v.causes()).containsExactly(text);
        }

        @Test
        void aRealAnswerResetsTheNudgeCounter() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "idk");
            v = service.submit(v.id(), "idk");
            v = service.submit(v.id(), "my landlord");
            v = service.submit(v.id(), "done");
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);
            assertThat(v.causes()).containsExactly("my landlord");
        }

        @Test
        void causesAutoAdvanceAtTheItemLimit() {
            SessionView v = atCauses("sad");
            for (int i = 1; i < ConversationService.MAX_ITEMS; i++) {
                v = service.submit(v.id(), "cause " + i);
                assertThat(v.stage()).isEqualTo(Stage.CAUSES);
            }
            v = service.submit(v.id(), "cause " + ConversationService.MAX_ITEMS);
            assertThat(v.stage()).isEqualTo(Stage.SOLUTIONS);
            assertThat(v.causes()).hasSize(ConversationService.MAX_ITEMS);
        }

        @Test
        void solutionsAutoCompleteAtTheItemLimit() {
            SessionView v = atSolutions();
            for (int i = 1; i <= ConversationService.MAX_ITEMS; i++) {
                v = service.submit(v.id(), "idea " + i);
            }
            assertThat(v.stage()).isEqualTo(Stage.COMPLETE);
            assertThat(v.solutions()).hasSize(ConversationService.MAX_ITEMS);
        }

        @Test
        void solutionNudgesAskTheUserForTheirOwnIdeas() {
            SessionView v = atSolutions();
            v = service.submit(v.id(), "idk");
            assertThat(v.prompt()).contains("friend");
        }

        @Test
        void finishingWithoutAnySolutionsStillProducesAKindSummary() {
            SessionView v = atSolutions();
            v = service.submit(v.id(), "idk");
            v = service.submit(v.id(), "idk");
            v = service.submit(v.id(), "idk");
            assertThat(v.stage()).isEqualTo(Stage.COMPLETE);
            assertThat(v.summary())
                    .contains("none yet, and that's okay")
                    .contains("counsellor or doctor");
        }

        @Test
        void theAppNeverSuggestsSolutionsItself() {
            SessionView v = atSolutions();
            assertThat(v.prompt()).contains("what do you think could ease");
            assertThat(v.solutions()).isEmpty();
        }
    }

    @Nested
    @DisplayName("crisis safety net")
    class Crisis {
        @Test
        void flagsAtTheFeelingStageAndStillContinuesTheFlow() {
            SessionView v = service.create();
            v = service.submit(v.id(), "I want to die");
            assertThat(v.crisis()).isTrue();
            assertThat(v.crisisMessage()).contains("9-8-8");
            assertThat(v.messages()).extracting(Message::text).contains(CrisisDetector.CRISIS_MESSAGE);
            assertThat(v.stage()).isEqualTo(Stage.FEELING);
        }

        @Test
        void flagsDuringClarify() {
            SessionView v = service.create();
            v = service.submit(v.id(), "sad");
            v = service.submit(v.id(), "I want to hurt myself");
            assertThat(v.crisis()).isTrue();
        }

        @Test
        void flagsDuringCausesAndStillRecordsTheAnswer() {
            SessionView v = atCauses("sad");
            v = service.submit(v.id(), "I think about suicide sometimes");
            assertThat(v.crisis()).isTrue();
            assertThat(v.causes()).containsExactly("I think about suicide sometimes");
        }

        @Test
        void flagsDuringSolutions() {
            SessionView v = atSolutions();
            v = service.submit(v.id(), "ending it all");
            assertThat(v.crisis()).isTrue();
        }

        @Test
        void flagStaysOnForTheRestOfTheSession() {
            SessionView v = service.create();
            v = service.submit(v.id(), "I want to die");
            v = service.submit(v.id(), "sad");
            assertThat(v.crisis()).isTrue();
            assertThat(v.crisisMessage()).isNotNull();
        }

        @Test
        void theCrisisMessageIsAddedToTheTranscriptOnlyOnce() {
            SessionView v = service.create();
            v = service.submit(v.id(), "I want to die");
            v = service.submit(v.id(), "I want to kill myself");
            long count = v.messages().stream()
                    .filter(m -> m.text().equals(CrisisDetector.CRISIS_MESSAGE))
                    .count();
            assertThat(count).isEqualTo(1);
        }

        @Test
        void ordinarySessionsAreNeverFlagged() {
            SessionView v = atSolutions();
            assertThat(v.crisis()).isFalse();
            assertThat(v.crisisMessage()).isNull();
        }
    }

    @Nested
    @DisplayName("lifecycle and limits")
    class Lifecycle {
        @Test
        void deleteRemovesTheSession() {
            SessionView v = service.create();
            service.delete(v.id());
            assertThatThrownBy(() -> service.get(v.id())).isInstanceOf(SessionNotFoundException.class);
            assertThatThrownBy(() -> service.submit(v.id(), "sad")).isInstanceOf(SessionNotFoundException.class);
            assertThatThrownBy(() -> service.delete(v.id())).isInstanceOf(SessionNotFoundException.class);
        }

        @Test
        void unknownAndNullIdsAreNotFound() {
            assertThatThrownBy(() -> service.get("nope")).isInstanceOf(SessionNotFoundException.class);
            assertThatThrownBy(() -> service.get(null)).isInstanceOf(SessionNotFoundException.class);
            assertThatThrownBy(() -> service.submit("nope", "sad")).isInstanceOf(SessionNotFoundException.class);
            assertThatThrownBy(() -> service.submit(null, "sad")).isInstanceOf(SessionNotFoundException.class);
            assertThatThrownBy(() -> service.delete("nope")).isInstanceOf(SessionNotFoundException.class);
        }

        @Test
        void notFoundMessageNeverEchoesTheId() {
            assertThatThrownBy(() -> service.get("secret-id-123"))
                    .hasMessageNotContaining("secret-id-123");
        }

        @Test
        void idleSessionsExpire() {
            SessionView v = service.create();
            clock.advance(Duration.ofMinutes(61));
            assertThatThrownBy(() -> service.get(v.id())).isInstanceOf(SessionNotFoundException.class);
        }

        @Test
        void activeSessionsStayAlive() {
            SessionView v = service.create();
            clock.advance(Duration.ofMinutes(40));
            service.submit(v.id(), "sad");
            clock.advance(Duration.ofMinutes(40));
            assertThat(service.get(v.id()).stage()).isEqualTo(Stage.CLARIFY_EMOTION);
        }

        @Test
        void oldestSessionIsEvictedWhenTheStoreIsFull() {
            InMemorySessionStore small = new InMemorySessionStore(clock, Duration.ofMinutes(60), 2);
            ConversationService s = new ConversationService(new EmotionDetector(), new CrisisDetector(), small);
            SessionView a = s.create();
            clock.advance(Duration.ofSeconds(1));
            SessionView b = s.create();
            clock.advance(Duration.ofSeconds(1));
            SessionView c = s.create();
            assertThatThrownBy(() -> s.get(a.id())).isInstanceOf(SessionNotFoundException.class);
            assertThat(s.get(b.id())).isNotNull();
            assertThat(s.get(c.id())).isNotNull();
        }

        @Test
        void turnLimitStopsEndlessLoopsAndLeavesStateUntouched() {
            SessionView v = service.create();
            String id = v.id();
            int turns = 0;
            // "sad" then "no" bounces between two stages forever, so only the turn limit can end it.
            while (turns < ConversationService.MAX_USER_TURNS) {
                service.submit(id, turns % 2 == 0 ? "sad" : "no");
                turns++;
            }
            int before = service.get(id).messages().size();
            assertThatThrownBy(() -> service.submit(id, "sad"))
                    .isInstanceOf(SessionStateException.class)
                    .extracting(e -> ((SessionStateException) e).code())
                    .isEqualTo("TURN_LIMIT");
            assertThat(service.get(id).messages()).hasSize(before);
        }

        @Test
        void concurrentAnswersToOneSessionStayConsistent() throws Exception {
            SessionView v = service.create();
            String id = v.id();
            int threads = 20;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger accepted = new AtomicInteger();
            List<Throwable> unexpected = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        service.submit(id, "sad");
                        accepted.incrementAndGet();
                    } catch (SessionStateException expected) {
                        // The session can legitimately finish while other threads are still submitting.
                    } catch (Throwable t) {
                        synchronized (unexpected) {
                            unexpected.add(t);
                        }
                    }
                });
            }
            start.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            assertThat(unexpected).isEmpty();
            long userMessages = service.get(id).messages().stream()
                    .filter(m -> Message.USER.equals(m.role()))
                    .count();
            assertThat(userMessages).isEqualTo(accepted.get());
        }
    }
}
