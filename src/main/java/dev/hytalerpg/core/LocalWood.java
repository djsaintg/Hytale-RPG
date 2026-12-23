package dev.hytalerpg.core;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The tutorial's log quest asks for the wood that actually grows near town (djsaintg, 2026-12-18: oak could be a
 * long walk away). The town build counts the trees in a ring 1-50 blocks outside the safe zone; the most common
 * ordinary wood wins and replaces oak in the quest, its dialogues and the shops. Pure logic, no Hytale types.
 */
public final class LocalWood {
    public static final String DEFAULT = "Wood_Oak_Trunk";
    /** Fewer trees than this of the winning kind: keep oak (nothing worth sending a new player to). */
    public static final int MIN_TREES = 3;
    /** Odd woods a tutorial shouldn't ask for (dead, magic or rare trees). */
    static final Set<String> SKIP = Set.of("Burnt", "Petrified", "Crystal", "Fire", "Ice", "Poisoned", "Spiral",
        "Stormbark", "Azure", "Amber", "Dry");
    private static final Map<String, String> NAMES = Map.of(
        "Sadwillow", "sad willow", "Windwillow", "wind willow", "Bottletree", "bottle tree", "Palo", "palo verde");
    private static final Pattern TRUNK = Pattern.compile("Wood_([A-Za-z]+)_Trunk");

    private LocalWood() {}

    /** "Wood_Birch_Trunk" -> "Birch" (null if it isn't a plain trunk id). */
    static String kind(String itemId) {
        Matcher m = TRUNK.matcher(itemId == null ? "" : itemId);
        return m.matches() ? m.group(1) : null;
    }

    /** Whether a trunk block / item id counts as a quest wood. */
    public static boolean eligible(String itemId) {
        String k = kind(itemId);
        return k != null && !SKIP.contains(k);
    }

    /** Lower-case wood name for quest text: "Wood_Birch_Trunk" -> "birch". */
    public static String displayName(String itemId) {
        String k = kind(itemId);
        if (k == null) return "oak";
        return NAMES.getOrDefault(k, k.toLowerCase(java.util.Locale.ROOT));
    }

    /** The most common eligible wood (trees per trunk id), or {@link #DEFAULT} if none has enough trees. */
    public static String pick(Map<String, Integer> treesByTrunk) {
        String best = null;
        int most = 0;
        for (var e : treesByTrunk.entrySet()) {
            if (!eligible(e.getKey())) continue;
            // ties go to oak (the text was written for it), then alphabetically, so the pick is stable
            boolean better = e.getValue() > most || (e.getValue() == most && best != null
                && (e.getKey().equals(DEFAULT) || (!best.equals(DEFAULT) && e.getKey().compareTo(best) < 0)));
            if (better) {
                best = e.getKey();
                most = e.getValue();
            }
        }
        return best == null || most < MIN_TREES ? DEFAULT : best;
    }

    /**
     * Rewrites the content for this town's wood: every quest collecting oak logs asks for {@code itemId}
     * instead (target, label, hint, summary, and the words in its offer / waiting / complete dialogues), any
     * dialogue mentioning "oak log(s)" follows, and shops buying or selling oak logs trade this wood.
     * Does nothing for oak or a null id. Returns the number of changes, for the log.
     */
    public static int apply(Content c, String itemId) {
        if (itemId == null || itemId.equals(DEFAULT) || kind(itemId) == null) return 0;
        String name = displayName(itemId);
        int changes = 0;
        java.util.Set<String> questDialogues = new java.util.HashSet<>();
        for (Content.Quest q : c.quests) {
            boolean oak = false;
            for (Content.Objective o : q.objectives) {
                if (DEFAULT.equals(o.target)) {
                    o.target = itemId;
                    o.label = swapWords(o.label, name);
                    oak = true;
                    changes++;
                }
            }
            if (!oak) continue;
            q.hint = swapWords(q.hint, name);
            q.hintExternal = swapWords(q.hintExternal, name);
            q.summary = swapWords(q.summary, name);
            questDialogues.addAll(java.util.Arrays.asList(q.offer, q.offerExternal, q.waiting, q.complete, q.completeExternal));
        }
        for (var e : c.dialogues.entrySet()) {
            Content.Dialogue d = e.getValue();
            boolean all = questDialogues.contains(e.getKey());
            for (int i = 0; i < d.text.size(); i++) {
                String t = d.text.get(i);
                String n = all ? swapWords(t, name) : swapLogs(t, name);
                if (!n.equals(t)) {
                    d.text.set(i, n);
                    changes++;
                }
            }
            for (Content.Choice ch : d.choices) {
                String n = all ? swapWords(ch.label, name) : swapLogs(ch.label, name);
                if (!n.equals(ch.label)) {
                    ch.label = n;
                    changes++;
                }
            }
        }
        for (Content.Shop s : c.shops.values()) {
            for (List<Content.Trade> list : List.of(s.buy, s.sell)) {
                for (Content.Trade t : list) {
                    if (DEFAULT.equals(t.item)) {
                        t.item = itemId;
                        changes++;
                    }
                }
            }
        }
        return changes;
    }

    /** Every "oak" / "Oak" as a word (quest texts written around the oak logs). */
    static String swapWords(String s, String name) {
        if (s == null || s.isEmpty()) return s;
        String cap = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        return s.replaceAll("\\bOAK\\b", name.toUpperCase(java.util.Locale.ROOT))
            .replaceAll("\\bOak\\b", Matcher.quoteReplacement(cap))
            .replaceAll("\\boak\\b", Matcher.quoteReplacement(name));
    }

    /** Only "oak log(s)" (dialogues that mention the logs in passing). */
    static String swapLogs(String s, String name) {
        if (s == null || s.isEmpty()) return s;
        String cap = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        return s.replaceAll("\\boak log", Matcher.quoteReplacement(name + " log"))
            .replaceAll("\\bOak log", Matcher.quoteReplacement(cap + " log"));
    }
}
