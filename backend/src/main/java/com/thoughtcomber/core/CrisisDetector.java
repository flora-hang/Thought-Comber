package com.thoughtcomber.core;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Flags language about suicide or self-harm so the app can show crisis resources.
 *
 * <p>It deliberately errs on the side of showing resources: a false alarm costs a banner,
 * a miss could cost far more. It does not try to understand negation ("I'm not suicidal" still flags).
 */
public class CrisisDetector {

    public static final String CRISIS_MESSAGE =
            "If you are thinking about harming yourself or ending your life, or you are in danger, "
                    + "please reach out right now: call or text 9-8-8 (Suicide Crisis Helpline, Canada, "
                    + "free, 24/7) or call 911. You do not have to go through this alone.";

    private static final List<Pattern> PATTERNS = List.of(
            p("kill(ing)?\\s+myself"),
            p("end(ing)?\\s+(my\\s+life|it\\s+all)"),
            p("suicid\\w*"),
            p("(want|wanna|going|plan(ning)?)\\s+(to\\s+)?(die|be\\s+dead)"),
            p("don'?t\\s+want\\s+to\\s+(live|be\\s+here|exist)"),
            p("no\\s+(reason|point)\\s+(in\\s+|to\\s+)?(living|live)"),
            p("better\\s+off\\s+(dead|without\\s+me)"),
            p("(hurt|harm|cut)(ting)?\\s+myself"),
            p("self[-\\s]?harm\\w*"),
            p("take\\s+my\\s+(own\\s+)?life"));

    public boolean isCrisis(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\'');
        for (Pattern pattern : PATTERNS) {
            if (pattern.matcher(t).find()) {
                return true;
            }
        }
        return false;
    }

    private static Pattern p(String body) {
        return Pattern.compile("(?<![a-z])" + body + "(?![a-z])");
    }
}
