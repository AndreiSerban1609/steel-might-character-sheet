package com.steelmight.charactersheet.dto;

import java.time.Instant;

/**
 * "Something in this room changed" — pushed to every client subscribed to the room's event
 * stream (ADR-002, 2026-10-01). Deliberately a hint, not a payload: clients re-fetch the
 * views they show, so the stream never has to know what a view contains.
 *
 * {@code kind}: encounter | monsters | templates | character | deck | room.
 * {@code actor}: the playerId / combatant id the mutated route was addressed to, when it had
 * one (a client skips re-fetching its own sheet for its own actions — the action's response
 * already carried the fresh snapshot). {@code seq} is per-room and monotonic within one server
 * run, so a client can drop duplicates after a reconnect.
 */
public record RoomEvent(String room, String kind, String actor, String path, long seq, Instant at) {}
