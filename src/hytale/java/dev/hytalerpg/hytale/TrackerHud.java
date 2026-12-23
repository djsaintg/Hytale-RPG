package dev.hytalerpg.hytale;

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import dev.hytalerpg.core.Tracker;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nonnull;

/**
 * The one quest window (Zygor-guide style), right side of the screen: character line, then the focused
 * quest with its objectives, a navigation arrow and the distance, then every other quest (ours and Endless
 * Leveling's) as a title + short description. The panel grows with what's in it. Same technique as
 * Objective Tracker's GuideHud (inline markup, selector updates, only re-sent on change); the arrow is its
 * 64 pre-rotated images, turned every world tick by {@link #showArrow}.
 */
public final class TrackerHud extends CustomUIHud {
    public static final String KEY = "HytaleRPG";
    public static final int MAX_LINES = 5;
    public static final int MAX_OTHERS = 6;
    public static final int ARROW_DIRECTIONS = 64;
    public static final String ARROW_DOCUMENT = "HytaleRPG/TrackerArrow.ui";

    private static final String COLOR_DONE = "#6fcf73";
    private static final String COLOR_PENDING = "#e6e9ee";

    private static final String DOCUMENT = buildDocument();

    private final boolean arrows;
    private Tracker shown;
    private String charLine = "";
    private String distance = "";
    private int arrow = -1;
    private int arrowImage;

    public TrackerHud(@Nonnull PlayerRef playerRef, boolean arrows) {
        super(playerRef, KEY);
        this.arrows = arrows;
    }

    private static String buildDocument() {
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < MAX_LINES; i++) {
            lines.append("""
                    Label #RpgFLine%d { Anchor: (Top: 2); Visible: false; Style: (FontSize: 13, TextColor: #e6e9ee, Wrap: true); }
                """.formatted(i));
        }
        StringBuilder others = new StringBuilder();
        for (int i = 0; i < MAX_OTHERS; i++) {
            others.append("""
                  Group #RpgO%1$d {
                    Anchor: (Top: 6);
                    LayoutMode: Top;
                    Visible: false;
                    Label #RpgO%1$dT { Style: (FontSize: 13, TextColor: #e6e9ee, RenderBold: true, Wrap: true); }
                    Label #RpgO%1$dS { Anchor: (Top: 1); Style: (FontSize: 11, TextColor: #9aa3b2, Wrap: true); }
                  }
                """.formatted(i));
        }
        return """
            Group #RpgRoot {
              Anchor: (Top: 170, Right: 18, Width: 330);
              LayoutMode: Top;
              Group #RpgPanel {
                LayoutMode: Top;
                Padding: (Horizontal: 12, Vertical: 10);
                Background: #0b0d12(0.66);
                Label #RpgChar { Style: (FontSize: 13, TextColor: #e0b85a, RenderBold: true); }
                Label #RpgXp { Style: (FontSize: 11, TextColor: #9aa3b2); }

                Group #RpgFocus {
                  Anchor: (Top: 8);
                  LayoutMode: Top;
                  Visible: false;
                  Label #RpgFTitle { Style: (FontSize: 16, TextColor: #ffd36a, RenderBold: true, Wrap: true); }
                  Group #RpgFLines {
                    Anchor: (Top: 2);
                    LayoutMode: Top;
            %s
                  }
                  Group #RpgNavRow {
                    Anchor: (Top: 6);
                    LayoutMode: Left;
                    Visible: false;
                    Group #RpgArrowSlot {
                      Anchor: (Width: 44, Height: 44, Right: 10);
                      Visible: false;
                    }
                    Label #RpgNav {
                      FlexWeight: 1;
                      Style: (FontSize: 13, TextColor: #f2c14e, RenderBold: true, Wrap: true, VerticalAlignment: Center);
                    }
                  }
                }

                Label #RpgNone { Anchor: (Top: 8); Visible: false; Style: (FontSize: 13, TextColor: #9aa3b2, RenderItalics: true); }

                Label #RpgOthersHead {
                  Anchor: (Top: 10);
                  Visible: false;
                  Style: (FontSize: 11, TextColor: #e0b85a, RenderBold: true, RenderUppercase: true, LetterSpacing: 1.0);
                }
            %s
              }
            }
            """.formatted(lines, others);
    }

    @Override
    protected void build(@Nonnull UICommandBuilder commands) {
        commands.appendInline(null, DOCUMENT);
        if (arrows) {
            commands.append("#RpgArrowSlot", ARROW_DOCUMENT);
            arrowImage = 0;
            int wanted = arrow;
            arrow = -1;
            applyArrow(wanted, commands);
        }
        Tracker t = shown;
        shown = null;
        String d = distance;
        distance = "";
        if (t != null) apply(t, charLine, commands);
        if (!d.isEmpty()) applyNav(d, commands);
    }

    /** Redraws only what changed. */
    public void render(@Nonnull Tracker t, @Nonnull String character) {
        if (t.equals(shown) && character.equals(charLine)) return;
        UICommandBuilder c = new UICommandBuilder();
        apply(t, character, c);
        update(false, c);
    }

    /** The current focused quest, for the arrow (null = none shown yet). */
    public Tracker shown() {
        return shown;
    }

    /**
     * Turns the arrow ({@link #ARROW_DIRECTIONS} steps clockwise from straight ahead; -1 hides it) and sets
     * the line next to it. Cheap to call every tick: nothing is sent unless something changed.
     */
    public void showNav(int direction, String text) {
        boolean arrowChange = arrows && direction != arrow;
        boolean textChange = !text.equals(distance);
        if (!arrowChange && !textChange) return;
        UICommandBuilder c = new UICommandBuilder();
        if (arrowChange) applyArrow(direction, c);
        if (textChange) applyNav(text, c);
        update(false, c);
    }

    private void applyNav(String text, UICommandBuilder c) {
        c.set("#RpgNavRow.Visible", !text.isEmpty());
        c.set("#RpgNav.Text", text);
        distance = text;
    }

    private void applyArrow(int direction, UICommandBuilder c) {
        if ((direction >= 0) != (arrow >= 0)) c.set("#RpgArrowSlot.Visible", direction >= 0);
        if (direction >= 0 && direction != arrowImage) {
            c.set("#RpgArrow%02d.Visible".formatted(arrowImage), false);
            c.set("#RpgArrow%02d.Visible".formatted(direction), true);
            arrowImage = direction;
        }
        arrow = direction;
    }

    private void apply(Tracker t, String character, UICommandBuilder c) {
        Tracker old = shown;
        if (old == null || !character.equals(charLine)) c.set("#RpgChar.Text", character);
        String xp = "Level " + t.level() + "  -  " + bar(t.xpFill()) + (t.skillPoints() > 0 ? "  -  " + t.skillPoints() + " talent pt" : "");
        if (old == null || old.level() != t.level() || old.xpFill() != t.xpFill() || old.skillPoints() != t.skillPoints()) {
            c.set("#RpgXp.Text", xp);
        }
        Tracker.Entry f = t.focused(), of = old == null ? null : old.focused();
        if (old == null || !Objects.equals(f, of)) {
            c.set("#RpgFocus.Visible", f != null);
            c.set("#RpgNone.Visible", f == null);
            if (f == null) {
                c.set("#RpgNone.Text", "No quests right now. Explore the world.");
            } else {
                c.set("#RpgFTitle.Text", (f.available() ? "[!] " : "") + f.title());
                List<Tracker.Line> lines = f.lines();
                for (int i = 0; i < MAX_LINES; i++) {
                    Tracker.Line line = i < lines.size() ? lines.get(i) : null;
                    String id = "#RpgFLine" + i;
                    c.set(id + ".Visible", line != null);
                    if (line != null) {
                        c.set(id + ".Text", (line.done() ? "[x] " : "› ") + line.text());
                        c.set(id + ".Style.TextColor", line.done() ? COLOR_DONE : COLOR_PENDING);
                    }
                }
            }
        }
        List<Tracker.Entry> others = t.quests().size() > 1 ? t.quests().subList(1, t.quests().size()) : List.of();
        List<Tracker.Entry> oldOthers = old == null || old.quests().size() <= 1 ? List.of() : old.quests().subList(1, old.quests().size());
        if (old == null || others.isEmpty() != oldOthers.isEmpty()) {
            c.set("#RpgOthersHead.Visible", !others.isEmpty());
            c.set("#RpgOthersHead.Text", "Also in your journal");
        }
        for (int i = 0; i < MAX_OTHERS; i++) {
            Tracker.Entry e = i < others.size() ? others.get(i) : null;
            Tracker.Entry before = i < oldOthers.size() ? oldOthers.get(i) : null;
            if (old != null && Objects.equals(e, before)) continue;
            String id = "#RpgO" + i;
            c.set(id + ".Visible", e != null);
            if (e != null) {
                String tag = e.available() ? "[!] " : "";
                String src = e.source().isEmpty() ? "" : "  (" + e.source() + ")";
                c.set(id + "T.Text", tag + e.title() + src);
                c.set(id + "S.Text", otherLine(e));
            }
        }
        shown = t;
        charLine = character;
    }

    /** A non-focused quest's second line: its short description, or its first objective if it has none. */
    private static String otherLine(Tracker.Entry e) {
        if (!e.summary().isEmpty()) return e.summary();
        return e.lines().isEmpty() ? e.hint() : e.lines().get(0).text();
    }

    /** XP progress as plain text ("XP 45%"): the game font has no block/bar characters. */
    static String bar(double fill) {
        return "XP " + (int) Math.floor(Math.max(0, Math.min(1, fill)) * 100) + "%";
    }
}
