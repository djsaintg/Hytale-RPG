package dev.hytalerpg.core;

import java.util.List;

/**
 * What the quest tracker HUD shows: the character line, then every quest the player has going (and the
 * ones waiting to be picked up), the first one being the focused quest. Records compare by value, so the
 * HUD only redraws on change.
 */
public record Tracker(List<Entry> quests, int level, double xpFill, int skillPoints) {
    public record Line(String text, boolean done) {}

    /**
     * One quest. {@code target} is where its current step happens (for the arrow), or null when there's no
     * place to point at (e.g. "open your talents"). {@code available} = not accepted yet.
     */
    public record Entry(String id, String title, String summary, List<Line> lines, String hint,
                        double[] target, boolean available, String source) {
        @Override
        public boolean equals(Object o) {
            return o instanceof Entry e && id.equals(e.id) && title.equals(e.title) && summary.equals(e.summary)
                && lines.equals(e.lines) && hint.equals(e.hint) && java.util.Arrays.equals(target, e.target)
                && available == e.available && source.equals(e.source);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, title, summary, lines, hint, java.util.Arrays.hashCode(target), available, source);
        }
    }

    /** The focused quest (first entry), or null. */
    public Entry focused() {
        return quests.isEmpty() ? null : quests.get(0);
    }
}
