package com.sky.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Command parsing and app-name matching. Plain Java, so it can be tested without a phone. */
final class AppMatcher {
    private static final Pattern OPEN = Pattern.compile(
            "^(?:(?:hey|ok|okay)\\s+)?(?:sky\\s+)?(?:(?:can|could|will) you\\s+)?(?:please\\s+)?"
            + "(?:open(?: up)?|launch|start|go to)\\s+(.+)$", Pattern.CASE_INSENSITIVE);

    /** The app name in "open X" / "launch X" / "go to X", or null if this is another command. */
    static String appName(String said) {
        Matcher m = OPEN.matcher(said.trim().replaceAll("[.!?]+$", ""));
        if (!m.matches()) return null;
        String name = m.group(1)
                .replaceAll("(?i)(\\s+(for me|please|now))+$", "")
                .replaceAll("(?i)^(the|my)\\s+", "")
                .trim();
        return name.isEmpty() ? null : name;
    }

    static String squash(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]", "");
    }

    /**
     * Indexes of the best matching labels: empty = none, more than one = ambiguous.
     * Order: exact name, whole word(s) inside a name, then a small mishearing.
     */
    static List<Integer> match(String wanted, List<String> labels) {
        List<Integer> found = matchName(wanted, labels);
        // "camera app" means Camera, but "what's app" must stay whole, so trim only after a miss.
        String shorter = wanted.replaceAll("(?i)\\s+(app|application)$", "");
        return found.isEmpty() && !shorter.equals(wanted) ? matchName(shorter, labels) : found;
    }

    private static List<Integer> matchName(String wanted, List<String> labels) {
        List<Integer> found = new ArrayList<>();
        String w = squash(wanted);
        if (w.isEmpty()) return found;
        for (int i = 0; i < labels.size(); i++)
            if (squash(labels.get(i)).equals(w)) found.add(i);
        if (!found.isEmpty()) return found;

        for (int i = 0; i < labels.size(); i++)
            if (containsWords(labels.get(i), w)) found.add(i);
        if (!found.isEmpty()) return found;

        int best = w.length() >= 9 ? 2 : w.length() >= 5 ? 1 : 0;
        for (int i = 0; i < labels.size() && best > 0; i++) {
            int d = distance(w, squash(labels.get(i)));
            if (d > best) continue;
            if (d < best) { best = d; found.clear(); }
            found.add(i);
        }
        return found;
    }

    private static boolean containsWords(String label, String w) {
        String[] words = label.split("[^\\p{L}\\p{M}\\p{N}]+");
        for (int a = 0; a < words.length; a++) {
            StringBuilder run = new StringBuilder();
            for (int b = a; b < words.length; b++) {
                run.append(squash(words[b]));
                if (run.toString().equals(w)) return true;
            }
        }
        return false;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1),
                        diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diagonal = above;
            }
        }
        return row[b.length()];
    }
}
