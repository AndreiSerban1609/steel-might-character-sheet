package com.steelmight.charactersheet.dto;

import java.time.Instant;

/** One activity-log line, newest first in the room feed. {@code detail} = the action's
 *  resolution steps, one per line (null when the action had none). */
public record AuditView(Instant time, String playerId, String characterName,
                        String action, String summary, String detail) {}
