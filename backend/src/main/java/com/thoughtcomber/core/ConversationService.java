package com.thoughtcomber.core;

import com.thoughtcomber.core.Exceptions.InvalidAnswerException;
import com.thoughtcomber.core.Exceptions.SessionNotFoundException;
import com.thoughtcomber.core.Exceptions.SessionStateException;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Drives the guided reflection: feeling, then naming the emotion, then causes, then the user's own solutions.
 * Pure Java (no Spring) so the whole flow can be unit tested without a web server.
 */
public class ConversationService {

    public static final int MAX_ANSWER_LENGTH = 2000;
    public static final int MAX_ITEMS = 5;
    public static final int MAX_USER_TURNS = 60;
    public static final int MAX_MISSES = 3;
    public static final int MAX_NUDGES = 2;

    public static final String DISCLAIMER =
            "This is a self-reflection tool, not therapy or medical advice. Nothing you write is saved "
                    + "after your session ends.";
    public static final String FIRST_PROMPT = "How have you been feeling recently?";
    public static final String UNNAMED_FEELING = "the way you're feeling";

    private static final Set<String> YES_WORDS =
            Set.of("yes", "yeah", "yep", "yup", "correct", "right", "exactly", "sure", "ok", "okay");
    private static final Set<String> NO_WORDS = Set.of("no", "nope", "nah");
    private static final Set<String> DONE_PHRASES = Set.of(
            "done", "i'm done", "im done", "that's all", "thats all", "that's it", "thats it",
            "that is all", "nothing else", "no more", "nothing", "no", "nope", "nah", "finished",
            "all done", "next", "continue");
    private static final List<String> UNSURE_PHRASES = List.of(
            "idk", "dunno", "don't know", "dont know", "not sure", "no idea", "unsure");
    private static final int UNSURE_MAX_LENGTH = 30;

    private final EmotionDetector emotions;
    private final CrisisDetector crisis;
    private final InMemorySessionStore store;

    public ConversationService(EmotionDetector emotions, CrisisDetector crisis, InMemorySessionStore store) {
        this.emotions = emotions;
        this.crisis = crisis;
        this.store = store;
    }

    public SessionView create() {
        Session s = new Session(UUID.randomUUID().toString(), Clock.systemUTC().instant());
        s.say(FIRST_PROMPT);
        store.put(s);
        return view(s);
    }

    public SessionView get(String id) {
        Session s = store.find(id).orElseThrow(() -> new SessionNotFoundException(id));
        synchronized (s) {
            return view(s);
        }
    }

    public void delete(String id) {
        if (!store.remove(id)) {
            throw new SessionNotFoundException(id);
        }
    }

    public SessionView submit(String id, String rawText) {
        Session s = store.find(id).orElseThrow(() -> new SessionNotFoundException(id));
        synchronized (s) {
            if (s.stage == Stage.COMPLETE) {
                throw new SessionStateException("SESSION_COMPLETE",
                        "This session is finished. Start a new one to reflect again.");
            }
            if (s.userTurns >= MAX_USER_TURNS) {
                throw new SessionStateException("TURN_LIMIT",
                        "This session has reached its length limit. Start a new one to continue.");
            }
            String text = validate(rawText);
            s.userTurns++;
            s.hear(text);
            if (crisis.isCrisis(text) && !s.crisis) {
                s.crisis = true;
                s.say(CrisisDetector.CRISIS_MESSAGE);
            }
            switch (s.stage) {
                case FEELING -> onFeeling(s, text);
                case CLARIFY_EMOTION -> onClarify(s, text);
                case CAUSES -> onList(s, text, true);
                case SOLUTIONS -> onList(s, text, false);
                default -> throw new IllegalStateException("Unexpected stage " + s.stage);
            }
            return view(s);
        }
    }

    // ---- stages -------------------------------------------------------------------------------

    private void onFeeling(Session s, String text) {
        List<Emotion> found = emotions.detect(text);
        if (found.isEmpty()) {
            s.feelingMisses++;
            if (s.feelingMisses >= MAX_MISSES) {
                s.emotion = null;
                startCauses(s);
            } else {
                s.say("I couldn't quite pick out a specific feeling. Try naming it in a word or two, "
                        + "for example sad, anxious, angry, lonely, overwhelmed, guilty or exhausted.");
            }
            return;
        }
        s.feelingMisses = 0;
        s.clarifyMisses = 0;
        s.candidates = found;
        s.stage = Stage.CLARIFY_EMOTION;
        s.say(clarifyPrompt(found));
    }

    private void onClarify(Session s, String text) {
        List<Emotion> named = emotions.detect(text);
        if (!named.isEmpty()) {
            Emotion pick = named.stream().filter(s.candidates::contains).findFirst().orElse(named.get(0));
            s.emotion = pick;
            startCauses(s);
            return;
        }
        String n = norm(text);
        if (startsWithWord(n, YES_WORDS) && s.candidates.size() == 1) {
            s.emotion = s.candidates.get(0);
            startCauses(s);
            return;
        }
        if (startsWithWord(n, NO_WORDS) || n.startsWith("not really") || n.startsWith("not quite")) {
            s.candidates = List.of();
            s.stage = Stage.FEELING;
            s.feelingMisses = 0;
            s.say("No problem. In your own words, how would you describe what you're feeling?");
            return;
        }
        s.clarifyMisses++;
        if (s.clarifyMisses >= MAX_MISSES) {
            s.emotion = s.candidates.get(0);
            startCauses(s);
            return;
        }
        if (startsWithWord(n, YES_WORDS)) {
            s.say("Which one feels strongest right now: " + joinLabels(s.candidates) + "?");
        } else {
            s.say("I didn't catch that. " + clarifyPrompt(s.candidates));
        }
    }

    private void onList(Session s, String text, boolean causes) {
        List<String> bucket = causes ? s.causes : s.solutions;
        String n = norm(text);
        if (DONE_PHRASES.contains(n)) {
            if (!bucket.isEmpty()) {
                advance(s, causes);
                return;
            }
            s.nudges++;
            if (s.nudges > MAX_NUDGES) {
                advance(s, causes);
            } else {
                s.say("Take your time. Even one small thing counts.");
            }
            return;
        }
        if (isUnsure(n)) {
            if (!bucket.isEmpty()) {
                advance(s, causes);
                return;
            }
            s.nudges++;
            if (s.nudges > MAX_NUDGES) {
                advance(s, causes);
            } else {
                s.say(nudge(causes, s.nudges));
            }
            return;
        }
        bucket.add(text);
        s.nudges = 0;
        if (bucket.size() >= MAX_ITEMS) {
            advance(s, causes);
        } else if (causes) {
            s.say("Thank you. Is there anything else contributing to it? Say 'done' when you've covered it.");
        } else {
            s.say("That's a good idea. Anything else that might help? Say 'done' when you're finished.");
        }
    }

    private void startCauses(Session s) {
        s.stage = Stage.CAUSES;
        s.nudges = 0;
        s.say("Thank you. Let's look at " + feelingName(s) + ". What do you think is behind it? "
                + "What has been going on around the time it showed up?");
    }

    private void advance(Session s, boolean fromCauses) {
        s.nudges = 0;
        if (fromCauses) {
            s.stage = Stage.SOLUTIONS;
            s.say("Thanks for laying that out. Now the part that's up to you: what do you think could "
                    + "ease or resolve " + feelingName(s) + "? Think of anything within your control, big or small. "
                    + "There are no wrong answers.");
        } else {
            s.stage = Stage.COMPLETE;
            s.summary = summary(s);
            s.say(s.summary);
        }
    }

    // ---- text helpers -------------------------------------------------------------------------

    private static String validate(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new InvalidAnswerException("Please write something before sending.");
        }
        String text = raw.strip();
        if (text.length() > MAX_ANSWER_LENGTH) {
            throw new InvalidAnswerException(
                    "That answer is too long. Please keep it under " + MAX_ANSWER_LENGTH + " characters.");
        }
        return text;
    }

    static String norm(String text) {
        return text.toLowerCase(Locale.ROOT)
                .replace('’', '\'')
                .replace('‘', '\'')
                .replaceAll("\\s+", " ")
                .replaceAll("[.!?,;:]+$", "")
                .strip();
    }

    private static boolean startsWithWord(String normalized, Set<String> words) {
        String first = normalized.split("[^a-z']+", 2)[0];
        return words.contains(first);
    }

    private static boolean isUnsure(String normalized) {
        if (normalized.length() > UNSURE_MAX_LENGTH) {
            return false;
        }
        for (String phrase : UNSURE_PHRASES) {
            if (normalized.contains(phrase)) {
                return true;
            }
        }
        return false;
    }

    private static String nudge(boolean causes, int count) {
        if (causes) {
            return count == 1
                    ? "That's okay. When did you first notice this feeling, and what was happening then?"
                    : "Try thinking about the last time it got strong. Where were you, and who or what was involved?";
        }
        return count == 1
                ? "That's okay. What would you say to a friend who felt this way?"
                : "Think of something that helped even a little in the past. What was it?";
    }

    private static String clarifyPrompt(List<Emotion> found) {
        if (found.size() == 1) {
            return "It sounds like you may be feeling " + found.get(0).label()
                    + ". Does that fit? Say yes, or name a different feeling.";
        }
        return "I'm picking up a few feelings: " + joinLabels(found)
                + ". Which one feels strongest right now? You can also name a different one.";
    }

    private static String joinLabels(List<Emotion> list) {
        List<String> labels = list.stream().map(Emotion::label).collect(Collectors.toList());
        if (labels.size() == 1) {
            return labels.get(0);
        }
        return String.join(", ", labels.subList(0, labels.size() - 1)) + " and " + labels.get(labels.size() - 1);
    }

    private static String feelingName(Session s) {
        return s.emotion == null ? UNNAMED_FEELING : "the " + s.emotion.label();
    }

    private static String summary(Session s) {
        StringBuilder sb = new StringBuilder("Here is what you worked through.\n");
        sb.append("Feeling: ").append(s.emotion == null ? UNNAMED_FEELING : s.emotion.label()).append('\n');
        sb.append("What's behind it: ")
                .append(s.causes.isEmpty() ? "you weren't sure yet, and that's okay" : String.join("; ", s.causes))
                .append('\n');
        sb.append("Your ideas to ease it: ")
                .append(s.solutions.isEmpty() ? "none yet, and that's okay" : String.join("; ", s.solutions))
                .append('\n');
        sb.append(s.solutions.isEmpty()
                ? "Consider coming back to this when you're ready, or talking it through with someone you trust."
                : "Pick one small step to try this week.");
        sb.append(" If these feelings stay heavy or get worse, a counsellor or doctor can help.");
        return sb.toString();
    }

    private SessionView view(Session s) {
        return new SessionView(
                s.id(),
                s.stage,
                s.lastAssistantText(),
                List.copyOf(s.messages),
                s.candidates.stream().map(Emotion::label).toList(),
                s.emotion == null ? null : s.emotion.label(),
                List.copyOf(s.causes),
                List.copyOf(s.solutions),
                s.crisis,
                s.crisis ? CrisisDetector.CRISIS_MESSAGE : null,
                s.stage == Stage.COMPLETE,
                s.summary,
                DISCLAIMER);
    }
}
