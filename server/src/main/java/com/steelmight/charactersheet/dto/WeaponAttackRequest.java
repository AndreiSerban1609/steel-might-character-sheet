package com.steelmight.charactersheet.dto;

/**
 * POST /actions/weapon-attack — attack with the equipped weapon.
 *
 * @param itemId            the main-hand weapon when dual-wielding; optional (default: the
 *                          first equipped weapon), ignored with a single equipped weapon
 * @param targetCombatantId who is attacked (a playerId or {@code monster:{id}}). Named: the
 *                          roll is compared to THEIR AC and a hit's damage lands through their
 *                          pipeline. Omitted: the numbers are printed for the table (legacy).
 * @param mode              dual-wielding only: "main" (default, 2 AP, main hand only) or
 *                          "both" (3 AP, main then off-hand, each with its own attack roll;
 *                          the off-hand adds no stat modifier to damage unless Agile)
 */
public record WeaponAttackRequest(String itemId, String targetCombatantId, String mode) {
    public WeaponAttackRequest(String itemId) {
        this(itemId, null, null);
    }

    public WeaponAttackRequest(String itemId, String targetCombatantId) {
        this(itemId, targetCombatantId, null);
    }
}
