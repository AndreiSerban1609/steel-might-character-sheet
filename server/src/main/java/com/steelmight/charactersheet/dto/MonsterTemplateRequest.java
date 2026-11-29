package com.steelmight.charactersheet.dto;

import com.steelmight.charactersheet.model.AbilityScore;
import com.steelmight.charactersheet.model.DamageType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.Map;

/**
 * Create / update / import shape for a monster template. Also the EXPORT shape: a
 * {@link MonsterTemplateView} minus id + room deserializes straight into this, so a stat
 * block can be copied between rooms (ruling E9).
 */
public record MonsterTemplateRequest(
        @NotBlank String name,
        @Min(1) int level,
        @Min(1) int maxHp,
        int ac,
        int pa,
        int ma,
        int speed,
        Integer might,
        int initiativeBonus,
        /** Missing scores default to 10. */
        Map<AbilityScore, Integer> stats,
        List<AbilityScore> savingThrowProficiencies,
        /** Multiplier per damage type: <1 resist, >1 vulnerable, 0 immune. */
        Map<DamageType, Double> damageTaken,
        String abilitiesText,
        /** Ruling E2: authored stack threshold; null = ceil(level/2). */
        Integer stackThreshold,
        /** AP regained per turn; null = players' default (6). Ruling 2026-09-24. */
        Integer apRecovery,
        /** AP ceiling; null = players' default (10). */
        Integer apMax,
        /** Mana pool; null/0 = none. */
        Integer manaMax,
        /** Optional named resource ("fury"); null = none. Not "ap"/"mana"/"hp". */
        String resourceName,
        /** Its size; required (>= 1) when resourceName is set. */
        Integer resourceMax
) {
    /** Pre-2026-09-24 shape: default resource economy (AP 6/10, no mana, no named resource). */
    public MonsterTemplateRequest(String name, int level, int maxHp, int ac, int pa, int ma, int speed,
                                  Integer might, int initiativeBonus, Map<AbilityScore, Integer> stats,
                                  List<AbilityScore> savingThrowProficiencies,
                                  Map<DamageType, Double> damageTaken, String abilitiesText,
                                  Integer stackThreshold) {
        this(name, level, maxHp, ac, pa, ma, speed, might, initiativeBonus, stats, savingThrowProficiencies,
                damageTaken, abilitiesText, stackThreshold, null, null, null, null, null);
    }
}
