package com.thoughtcomber.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule-based emotion spotter. Looks for emotion words and phrases from a fixed lexicon.
 *
 * <ul>
 *   <li>Matches whole words only ("mad" does not match "made", "sad" does not match "sadistic").</li>
 *   <li>Ignores a term when a negator appears in the two words before it ("not sad").</li>
 *   <li>Returns each emotion once, in order of first appearance.</li>
 * </ul>
 * Known limitation: negation is a simple look-back window, so "not sad or angry" still reports anger.
 */
public class EmotionDetector {

    private static final int MAX_CHARS = 10_000;
    private static final int NEGATION_WINDOW = 2;
    private static final Set<String> NEGATORS = Set.of(
            "not", "no", "never", "isn't", "aren't", "don't", "didn't", "doesn't",
            "wasn't", "weren't", "hardly", "without");
    private static final Pattern TOKEN_SPLIT = Pattern.compile("[^a-z']+");
    private static final String BEFORE = "(?<![a-z])(?<![a-z]')";
    private static final String AFTER = "(?![a-z])(?!'[a-z])";

    private record Entry(Emotion emotion, Pattern pattern) {}

    private final List<Entry> entries = new ArrayList<>();

    public EmotionDetector() {
        for (Map.Entry<Emotion, String[]> e : lexicon().entrySet()) {
            for (String term : e.getValue()) {
                entries.add(new Entry(e.getKey(), compile(term)));
            }
        }
    }

    /** Emotions found in the text, in order of first appearance; empty if none. */
    public List<Emotion> detect(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String t = normalize(text);
        Map<Emotion, Integer> firstSeen = new EnumMap<>(Emotion.class);
        for (Entry entry : entries) {
            Matcher m = entry.pattern().matcher(t);
            while (m.find()) {
                if (!isNegated(t, m.start())) {
                    firstSeen.merge(entry.emotion(), m.start(), Math::min);
                }
            }
        }
        List<Map.Entry<Emotion, Integer>> sorted = new ArrayList<>(firstSeen.entrySet());
        sorted.sort(Map.Entry.comparingByValue());
        List<Emotion> result = new ArrayList<>();
        for (Map.Entry<Emotion, Integer> e : sorted) {
            result.add(e.getKey());
        }
        return List.copyOf(result);
    }

    static String normalize(String text) {
        String t = text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
        return t.toLowerCase(Locale.ROOT)
                .replace('’', '\'')
                .replace('‘', '\'')
                .replace('`', '\'');
    }

    private static boolean isNegated(String text, int matchStart) {
        // Negation does not carry across a clause boundary: "no, I'm angry" is not negated.
        String before = text.substring(0, matchStart);
        int boundary = Math.max(
                Math.max(before.lastIndexOf(','), before.lastIndexOf(';')),
                Math.max(Math.max(before.lastIndexOf('.'), before.lastIndexOf('!')),
                        Math.max(before.lastIndexOf('?'), before.lastIndexOf('\n'))));
        String[] tokens = TOKEN_SPLIT.split(before.substring(boundary + 1));
        int seen = 0;
        for (int i = tokens.length - 1; i >= 0 && seen < NEGATION_WINDOW; i--) {
            String token = tokens[i].replaceAll("^'+|'+$", "");
            if (token.isEmpty()) {
                continue;
            }
            if (NEGATORS.contains(token)) {
                return true;
            }
            seen++;
        }
        return false;
    }

    private static Pattern compile(String term) {
        StringBuilder sb = new StringBuilder(BEFORE);
        String[] words = term.split(" ");
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                sb.append("\\s+");
            }
            sb.append(Pattern.quote(words[i]));
        }
        sb.append(AFTER);
        return Pattern.compile(sb.toString());
    }

    private static Map<Emotion, String[]> lexicon() {
        Map<Emotion, String[]> m = new EnumMap<>(Emotion.class);
        m.put(Emotion.SADNESS, new String[] {
                "sad", "sadness", "depressed", "unhappy", "miserable", "heartbroken", "grief",
                "grieving", "crying", "tearful", "downcast", "feel down", "feeling down",
                "felt down", "feels down", "so down", "really down", "very down", "feel low",
                "feeling low", "felt low"});
        m.put(Emotion.ANXIETY, new String[] {
                "anxious", "anxiety", "worried", "worry", "worrying", "worries", "nervous",
                "panicking", "panic", "panicky", "uneasy", "on edge", "tense", "apprehensive"});
        m.put(Emotion.ANGER, new String[] {
                "angry", "anger", "mad", "furious", "rage", "enraged", "livid", "irritated",
                "annoyed", "resentful", "resentment"});
        m.put(Emotion.FRUSTRATION, new String[] {
                "frustrated", "frustrating", "frustration", "fed up", "stuck", "exasperated",
                "aggravated"});
        m.put(Emotion.GUILT, new String[] {
                "guilty", "guilt", "remorseful", "remorse", "regret", "regretful", "feel bad about",
                "feeling bad about"});
        m.put(Emotion.SHAME, new String[] {
                "ashamed", "shame", "embarrassed", "embarrassment", "humiliated", "humiliation",
                "mortified", "inadequate", "worthless", "like a failure"});
        m.put(Emotion.LONELINESS, new String[] {
                "lonely", "loneliness", "alone", "isolated", "isolation", "left out", "excluded",
                "abandoned", "disconnected", "nobody understands", "no one understands"});
        m.put(Emotion.OVERWHELM, new String[] {
                "overwhelmed", "overwhelming", "overwhelm", "stressed", "stress", "swamped",
                "drowning", "in over my head"});
        m.put(Emotion.DISAPPOINTMENT, new String[] {
                "disappointed", "disappointing", "disappointment", "let down", "discouraged", "deflated",
                "dejected", "bummed"});
        m.put(Emotion.FEAR, new String[] {
                "afraid", "scared", "frightened", "terrified", "fearful", "fear", "dread",
                "dreading", "petrified"});
        m.put(Emotion.EXHAUSTION, new String[] {
                "exhausted", "tired", "drained", "burnt out", "burned out", "burnout", "fatigued",
                "worn out", "run down", "no energy", "wiped out"});
        m.put(Emotion.JEALOUSY, new String[] {"jealous", "jealousy", "envious", "envy"});
        m.put(Emotion.NUMBNESS, new String[] {
                "numb", "numbness", "empty", "feel nothing", "feeling nothing", "hollow",
                "detached", "apathetic"});
        return m;
    }
}
