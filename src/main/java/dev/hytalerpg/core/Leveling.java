package dev.hytalerpg.core;

/**
 * Character levels: XP never gets spent, and every level makes you stronger (health, mana, stamina
 * and a damage/spell-power multiplier), up to the power cap. Same rules as the Minecraft version.
 */
public final class Leveling {
    private final Content.Leveling rules;

    public Leveling(Content.Leveling rules) {
        this.rules = rules;
    }

    /** XP needed to go from {@code level} to {@code level + 1}. */
    public int xpToNext(int level) {
        return (int) Math.round(rules.base + rules.perLevel * level + rules.square * level * level);
    }

    /**
     * Adds XP and returns how many levels were gained (0 if none). XP over the max level is kept in
     * the bar but no more levels are granted.
     */
    public int addXp(PlayerState p, int amount) {
        if (amount <= 0) {
            return 0;
        }
        int gained = 0;
        p.xp += amount;
        while (p.level < rules.maxLevel && p.xp >= xpToNext(p.level)) {
            p.xp -= xpToNext(p.level);
            p.level++;
            gained++;
        }
        if (p.level >= rules.maxLevel) {
            p.xp = Math.min(p.xp, xpToNext(p.level) - 1);
        }
        return gained;
    }

    /** Share of the bar filled, 0..1 (for an XP bar). */
    public double barFill(PlayerState p) {
        return Math.min(1.0, p.xp / (double) xpToNext(p.level));
    }

    /** Power from levels alone. Level 1 gives nothing; each level after adds the per-level amounts. */
    public Content.Stats levelPower(int level) {
        int n = Math.max(0, Math.min(level, rules.powerCap) - 1);
        Content.Stats s = new Content.Stats();
        s.health = rules.healthPerLevel * n;
        s.mana = rules.manaPerLevel * n;
        s.stamina = rules.staminaPerLevel * n;
        s.damage = rules.damagePerLevel * n;
        s.spellPower = rules.damagePerLevel * n;
        return s;
    }

    /** Race + class + level, the total the Hytale layer applies to the player. */
    public Content.Stats totalStats(Content content, PlayerState p) {
        Content.Stats s = levelPower(p.level);
        Content.Race race = content.races.get(p.race);
        if (race != null) {
            s = s.plus(race.stats);
        }
        Content.PlayerClass cls = content.classes.get(p.playerClass);
        if (cls != null) {
            s = s.plus(cls.stats);
        }
        return s;
    }

    public double scale(Content content, PlayerState p) {
        Content.Race race = content.races.get(p.race);
        return race == null ? 1.0 : race.scale;
    }
}
