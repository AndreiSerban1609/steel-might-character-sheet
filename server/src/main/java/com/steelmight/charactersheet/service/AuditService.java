package com.steelmight.charactersheet.service;

import com.steelmight.charactersheet.dto.AuditView;
import com.steelmight.charactersheet.engine.ResolutionResult;
import com.steelmight.charactersheet.model.AuditEntry;
import com.steelmight.charactersheet.model.GameCharacter;
import com.steelmight.charactersheet.repository.AuditEntryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Room activity log. Every state-changing character action records one line —
 * the trusted-table counterpart to server-side validation: adjudications (a player
 * dismissing an effect the table resolved) are allowed but visible.
 */
@Service
@Transactional
public class AuditService {

    /** Per-room retention: prune down to KEEP once a room crosses CAP entries. */
    private static final int CAP = 400;
    private static final int KEEP = 300;
    private static final int MAX_SUMMARY = 300;
    private static final int MAX_DETAIL = 2000;
    /** Steps whose before/after values are not a "from → to" (a d20 and its total, a save and its DC). */
    private static final Set<String> NO_DELTA_RULES = Set.of("attack-roll", "roll-damage", "roll-healing", "save");

    private final AuditEntryRepository repo;

    /** Pruning is amortized — a COUNT on every single action is wasted work. */
    private final AtomicLong logCount = new AtomicLong();
    private static final int PRUNE_EVERY = 50;

    public AuditService(AuditEntryRepository repo) {
        this.repo = repo;
    }

    /** No-op for characters without a room (legacy dev rows) — nothing could query them. */
    public void log(GameCharacter c, String action, String summary) {
        log(c.getRoomName(), c.getPlayerId(), c.getName(), action, summary, null);
    }

    /** Same, keeping the action's resolution steps as the entry's detail. */
    public void log(GameCharacter c, String action, String summary, ResolutionResult resolution) {
        log(c.getRoomName(), c.getPlayerId(), c.getName(), action, summary, detailOf(resolution));
    }

    public void log(String room, String combatantId, String name, String action, String summary) {
        log(room, combatantId, name, action, summary, null);
    }

    /**
     * A resolution as log detail: every step's note on its own line, with its value change.
     * Steps relayed from a target ("Goblin:armor") name whose they are.
     */
    public static String detailOf(ResolutionResult resolution) {
        if (resolution == null || resolution.getSteps().isEmpty()) return null;
        return resolution.getSteps().stream()
                .map(s -> {
                    String rule = s.rule().substring(s.rule().lastIndexOf(':') + 1);
                    // Rule prefixes are either a target's name or a machine id ("burning:", "trigger:").
                    // ponytail: told apart by shape; a combatant named in lowercase-kebab loses its label.
                    String first = s.rule().substring(0, Math.max(0, s.rule().indexOf(':')));
                    String owner = first.isEmpty() || first.matches("[a-z0-9-]+") ? "" : first + ": ";
                    boolean delta = s.valueBefore() != s.valueAfter() && !NO_DELTA_RULES.contains(rule);
                    return owner + s.note() + (delta ? " (" + s.valueBefore() + " → " + s.valueAfter() + ")" : "");
                })
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    /**
     * Room-level entry for any combatant (monsters log under their {@code monster:{id}}
     * combatant id, so a player's own combat log — filtered by playerId — never shows them).
     */
    public void log(String room, String combatantId, String name, String action, String summary,
                    String detail) {
        if (room == null || room.isBlank()) return;
        String text = clip(summary, MAX_SUMMARY);
        repo.save(new AuditEntry(room, combatantId, name, action, text, clip(detail, MAX_DETAIL)));
        if (logCount.incrementAndGet() % PRUNE_EVERY == 0) {
            prune(room);
        }
    }

    private static String clip(String text, int max) {
        return text != null && text.length() > max ? text.substring(0, max - 1) + "…" : text;
    }

    private void prune(String room) {
        long count = repo.countByRoomName(room);
        if (count > CAP) {
            repo.deleteAll(repo.findByRoomNameOrderByIdAsc(room, PageRequest.of(0, (int) (count - KEEP))));
        }
    }

    /**
     * Actions a player may see in their own combat log (demo feedback #22, ruled
     * 2026-08-13: combat only, self only, always on). Deliberately an allowlist, not a
     * denylist — a new action type defaults to private rather than leaking gold, shopping
     * or bio edits into a log that's meant to be a fight recap.
     */
    private static final Set<String> COMBAT_ACTIONS = Set.of(
            "damage", "heal", "weapon-attack", "use-ability", "cast", "use-consumable",
            "apply-effect", "remove-effect", "revive", "rest",
            "spend-resource", "gain-resource", "skill-check");

    /** One character's own combat history, newest first. */
    @Transactional(readOnly = true)
    public List<AuditView> combatLogFor(String playerId, int limit) {
        int capped = Math.max(1, Math.min(limit, 200));
        return repo.findByPlayerIdAndActionInOrderByIdDesc(playerId, COMBAT_ACTIONS,
                        PageRequest.of(0, capped)).stream()
                .map(e -> new AuditView(e.getCreatedAt(), e.getPlayerId(), e.getCharacterName(),
                        e.getAction(), e.getSummary(), e.getDetail()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AuditView> recent(String room, int limit) {
        int capped = Math.max(1, Math.min(limit, 200));
        return repo.findByRoomNameOrderByIdDesc(room, PageRequest.of(0, capped)).stream()
                .map(e -> new AuditView(e.getCreatedAt(), e.getPlayerId(), e.getCharacterName(),
                        e.getAction(), e.getSummary(), e.getDetail()))
                .toList();
    }
}
