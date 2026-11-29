package com.steelmight.charactersheet.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * Players arriving at a fight already under way (ruling 2026-09-24): they roll initiative but
 * are placed after everyone already in the order, sorted among themselves. Monsters join the
 * same way through the spawn route; this one is for characters.
 */
public record JoinEncounterRequest(@NotEmpty List<String> playerIds) {}
