package com.steelmight.charactersheet.dto;

import com.steelmight.charactersheet.model.CombatantType;

import java.util.List;

/**
 * A room's turn-order state. {@code active} false → no encounter running (other
 * fields empty/zero). {@code currentPlayerId} is whose turn it is — a COMBATANT id
 * (playerId or {@code monster:{id}}); the field keeps its name for existing clients.
 * {@code turnStarted} tracks the strict start → end alternation. {@code round} 0 =
 * surprise round: surprised entries are auto-skipped until round 1.
 */
public record EncounterView(
        boolean active,
        int round,
        String currentPlayerId,
        boolean turnStarted,
        List<Entry> entries,
        /** XP banked from kills so far, split among the players when the combat ends (2026-08-27). */
        int xpPool
) {
    /**
     * {@code playerId} is a combatant id. Monster entries carry their vitals inline
     * (ADR-001 §6: monster HP rides inside the encounter mirror slice, no extra
     * metadata keys); {@code hp}/{@code maxHp} are null for players, whose vitals live
     * in their own mirrored sheet slices.
     */
    /**
     * {@code prepared}: the notes of a player's readied reactions (2026-08-27); empty for monsters.
     * {@code ap}/{@code maxAp}: a monster's action points, live (ruling 2026-09-24 — monsters run
     * the resource economy, the GM spends for them); null for players. {@code wave}: 0 for the
     * original order, N for the N-th batch of late arrivals — they sit after everyone before them.
     */
    public record Entry(String playerId, String name, int initiative, String status, boolean surprised,
                        CombatantType combatantType, Integer hp, Integer maxHp, List<String> prepared,
                        Integer ap, Integer maxAp, int wave) {}

    public static EncounterView inactive() {
        return new EncounterView(false, 0, null, false, List.of(), 0);
    }
}
