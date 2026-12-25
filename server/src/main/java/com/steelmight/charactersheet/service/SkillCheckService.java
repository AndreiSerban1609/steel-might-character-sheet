package com.steelmight.charactersheet.service;

import com.steelmight.charactersheet.dto.Card;
import com.steelmight.charactersheet.dto.CardType;
import com.steelmight.charactersheet.dto.PassedCard;
import com.steelmight.charactersheet.dto.RedrawBonus;
import com.steelmight.charactersheet.dto.SkillCheckAccepted;
import com.steelmight.charactersheet.dto.SkillCheckResult;
import com.steelmight.charactersheet.engine.RandomSource;
import com.steelmight.charactersheet.engine.StatDerivationEngine;
import com.steelmight.charactersheet.gamedata.GameDataProvider;
import com.steelmight.charactersheet.model.AbilityScore;
import com.steelmight.charactersheet.model.GameCharacter;
import com.steelmight.charactersheet.repository.CharacterRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side port of the Deck of Fates draw for skill checks.
 *
 * Deck of Fates semantics (card-deck-modifier/src/components/CardDraw.jsx):
 * - The d10 is rolled ONCE per check and stays fixed across redraws.
 * - A redraw forfeits the current card and draws the next one from the remaining deck (no
 *   reshuffle); proficiency in the check grants proficiency-bonus-many redraws, else none.
 * - A CLASS card restricted to a different check auto-passes (wrong-check skip, costs nothing).
 * - A CLASS card with a redrawModifier is passed, its bonus accumulates for the whole check,
 *   and the draw continues (costs nothing). Wrong-check takes priority over the bonus.
 * - Either auto-pass resolves normally instead when it is the last card of the deck.
 * - Accepting the final card applies its removal mechanic: consume (out until rest) or burn.
 *
 * The in-flight check lives in memory per character (trusted table; a restart aborts open checks,
 * and a new draw replaces any previous session without applying removal — matching DoF's reset).
 */
@Service
@Transactional(readOnly = true)
public class SkillCheckService {

    private final CharacterRepository repo;
    private final GameDataProvider gameData;
    private final RandomSource random;
    private final DeckTemplateService deckTemplates;
    private final StatDerivationEngine engine;
    private final AuditService audit;

    private final Map<String, DrawSession> sessions = new ConcurrentHashMap<>();

    public SkillCheckService(CharacterRepository repo, GameDataProvider gameData, RandomSource random,
                             DeckTemplateService deckTemplates, StatDerivationEngine engine,
                             AuditService audit) {
        this.repo = repo;
        this.gameData = gameData;
        this.random = random;
        this.deckTemplates = deckTemplates;
        this.engine = engine;
        this.audit = audit;
    }

    /** State of one in-flight skill check. */
    private static final class DrawSession {
        final String skillId;
        final AbilityScore ability;
        final int d10;
        final List<Integer> d10Rolls;
        final String advantage;
        final boolean proficient;
        final Deque<Card> remaining;
        final List<RedrawBonus> bonuses = new ArrayList<>();
        Card current;
        int redrawsUsed;
        int redrawsRemaining;

        DrawSession(String skillId, AbilityScore ability, int d10, List<Integer> d10Rolls,
                    String advantage, boolean proficient, Deque<Card> remaining, int redrawsRemaining) {
            this.skillId = skillId;
            this.ability = ability;
            this.d10 = d10;
            this.d10Rolls = d10Rolls;
            this.advantage = advantage;
            this.proficient = proficient;
            this.remaining = remaining;
            this.redrawsRemaining = redrawsRemaining;
        }
    }

    public SkillCheckResult draw(String playerId, String skillId) {
        return draw(playerId, skillId, null);
    }

    /**
     * advantage ("advantage"/"disadvantage"/null) is chosen BEFORE the draw: two d10s are
     * rolled and the higher (advantage) or lower (disadvantage) becomes the check's die —
     * settled once, kept across redraws like a normal roll.
     * Writable transaction: draws land in the room audit trail (crits and redraw gambles
     * are exactly the adjudication surface the trail exists for).
     */
    @Transactional
    public SkillCheckResult draw(String playerId, String skillId, String advantage) {
        GameCharacter c = getCharacter(playerId);
        AbilityScore ability = abilityForSkill(skillId);
        String mode = normalizeAdvantage(advantage);

        Deque<Card> deck = new ArrayDeque<>(shuffle(deckTemplates.effectiveDeck(c)));
        var rolls = new ArrayList<Integer>();
        rolls.add(random.nextInt(10) + 1);
        if (mode != null) rolls.add(random.nextInt(10) + 1);
        int d10 = mode == null ? rolls.get(0)
                : "advantage".equals(mode)
                        ? Math.max(rolls.get(0), rolls.get(1))
                        : Math.min(rolls.get(0), rolls.get(1));
        boolean proficient = engine.effectiveProficiencies(c).contains(skillId);
        int redraws = proficient ? engine.computeProficiencyBonus(c) : 0;

        DrawSession session = new DrawSession(skillId, ability, d10, List.copyOf(rolls), mode,
                proficient, deck, redraws);
        sessions.put(playerId, session);
        List<PassedCard> passed = advanceToFinalCard(session);
        var result = resolve(session, passed, c);
        audit.log(c, "skill-check", drawSummary("Drew", session, result));
        return result;
    }

    private static String normalizeAdvantage(String advantage) {
        if (advantage == null || advantage.isBlank() || "none".equalsIgnoreCase(advantage)) return null;
        String v = advantage.toLowerCase();
        if ("advantage".equals(v) || "disadvantage".equals(v)) return v;
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "advantage must be \"advantage\", \"disadvantage\" or omitted");
    }

    private static String drawSummary(String verb, DrawSession session, SkillCheckResult result) {
        return verb + " " + session.skillId
                + (session.advantage != null ? " (" + session.advantage + ")" : "")
                + ": " + result.card().name()
                + (result.critical() ? " — GM decides"
                        : " (d10 " + result.d10() + ", total " + result.total() + ")");
    }

    /** Deck of Fates gamble: forfeit the current card, draw the next; the d10 stays. */
    @Transactional
    public SkillCheckResult redraw(String playerId) {
        DrawSession session = sessions.get(playerId);
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no skill check in progress — draw first");
        }
        if (session.redrawsRemaining <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no redraws remaining for this check");
        }
        if (session.remaining.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the deck is exhausted");
        }
        GameCharacter c = getCharacter(playerId);
        session.redrawsUsed++;
        session.redrawsRemaining--;
        List<PassedCard> passed = advanceToFinalCard(session);
        var result = resolve(session, passed, c);
        audit.log(c, "skill-check", drawSummary("Redrew", session, result)
                + " [" + result.redrawsRemaining() + " redraws left]");
        return result;
    }

    /**
     * Accept the check's final card, applying its removal mechanic (consume/burn) and closing
     * the session. Safe to call with no session open (dismissing an already-settled banner).
     */
    @Transactional
    public SkillCheckAccepted accept(String playerId) {
        DrawSession session = sessions.remove(playerId);
        if (session == null || session.current == null) return new SkillCheckAccepted(false, null);
        Card card = session.current;
        if (card.type() != CardType.CLASS || card.classCardIndex() == null) {
            return new SkillCheckAccepted(false, null);
        }
        String removal = deckTemplates.applyRemoval(playerId, card.classCardIndex());
        if (removal != null) {
            repo.findById(playerId).ifPresent(c -> audit.log(c, "skill-check",
                    "Card " + ("consume".equals(removal) ? "consumed" : "burned") + ": " + card.name()));
        }
        return new SkillCheckAccepted(removal != null, removal);
    }

    /**
     * Pop cards until one may resolve: CLASS cards restricted to another check are passed
     * (wrong-check, priority), CLASS cards with a redraw bonus are passed and their bonus
     * accumulates. Either resolves normally as the deck's last card. Auto-passes never cost
     * player redraws. Returns the cards passed on this advance.
     */
    private List<PassedCard> advanceToFinalCard(DrawSession session) {
        List<PassedCard> passed = new ArrayList<>();
        Card card = session.remaining.pop();
        while (card.type() == CardType.CLASS && !session.remaining.isEmpty()) {
            if (card.checkType() != null && !card.checkType().equals(session.skillId)) {
                passed.add(new PassedCard(card, "wrong-check"));
            } else if (card.redrawModifier() != null) {
                session.bonuses.add(new RedrawBonus(card.name(), card.redrawModifier()));
                passed.add(new PassedCard(card, "redraw-bonus"));
            } else {
                break;
            }
            card = session.remaining.pop();
        }
        session.current = card;
        return passed;
    }

    private SkillCheckResult resolve(DrawSession session, List<PassedCard> passed, GameCharacter c) {
        Card card = session.current;
        int bonusTotal = session.bonuses.stream().mapToInt(RedrawBonus::modifier).sum();
        boolean critical = card.type() == CardType.STEEL_CRITICAL || card.type() == CardType.MIGHT_CRITICAL;
        Integer effectiveModifier;
        Integer total;
        if (critical) {
            effectiveModifier = null;
            total = null;
        } else if (card.type() == CardType.STAT) {
            int statMod = c.getStats().modifier(session.ability);
            effectiveModifier = statMod;
            total = session.d10 + statMod + bonusTotal;
        } else {
            int m = card.modifier() != null ? card.modifier() : 0;
            effectiveModifier = m;
            total = session.d10 + m + bonusTotal;
        }
        return new SkillCheckResult(session.skillId, session.ability.name(), card, session.d10,
                session.d10Rolls, session.advantage,
                effectiveModifier, total, critical, session.proficient,
                session.redrawsUsed, session.redrawsRemaining,
                List.copyOf(passed), List.copyOf(session.bonuses), bonusTotal);
    }

    private GameCharacter getCharacter(String playerId) {
        return repo.findById(playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Character not found"));
    }

    private List<Card> shuffle(List<Card> deck) {
        var s = new ArrayList<>(deck);
        for (int i = s.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            Card tmp = s.get(i);
            s.set(i, s.get(j));
            s.set(j, tmp);
        }
        return s;
    }

    private AbilityScore abilityForSkill(String skillId) {
        var skills = gameData.getSkills();
        if (skills != null && skills.isArray()) {
            for (var s : skills) {
                if (skillId.equals(s.path("id").asText())) {
                    return parseAbility(s.path("ability").asText());
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown skill: " + skillId);
    }

    private AbilityScore parseAbility(String key) {
        return switch (key.toLowerCase()) {
            case "str" -> AbilityScore.STR;
            case "dex" -> AbilityScore.DEX;
            case "con", "const" -> AbilityScore.CON;
            case "int" -> AbilityScore.INT;
            case "wis" -> AbilityScore.WIS;
            case "will" -> AbilityScore.WILL;
            case "cha" -> AbilityScore.CHA;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid ability for skill: " + key);
        };
    }
}
