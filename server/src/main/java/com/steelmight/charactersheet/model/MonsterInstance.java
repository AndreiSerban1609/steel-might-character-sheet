package com.steelmight.charactersheet.model;

import com.steelmight.charactersheet.gamedata.GameDataProvider;
import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A monster stamped into a room's fight (ADR-001 §2). Owns its own copy of the combat
 * block, HP, life status and effect stack, and flows through the SAME damage / healing /
 * effect / turn-tick pipelines as a player because it is a {@link Combatant}.
 *
 * Resources (ruling 2026-09-24, superseding E1's "no AP pool"): a monster runs the same
 * AP / mana / named-resource ledger as a player — AP recovers at turn start, resets to its
 * starting value at combat start, and the GM spends / restores by hand through the combatant
 * routes, because monster abilities stay free text (no automation). The live pools are
 * materialized lazily from the block so rows stamped before the ruling keep working.
 *
 * What a monster still does NOT have: decks, inventory, spellbooks, talents. Nor a downed
 * window: at 0 HP it is dead (ruling 2026-08-26, no exceptions for bosses).
 */
@Entity
@Table(name = "monster_instances")
public class MonsterInstance implements Combatant {

    public static final String ID_PREFIX = "monster:";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String roomName;
    private Long templateId;
    private String displayName;

    @Embedded
    private MonsterBlock block;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "currentHp", column = @Column(name = "hp_current")),
            @AttributeOverride(name = "maxHp", column = @Column(name = "hp_max")),
            @AttributeOverride(name = "tempHp", column = @Column(name = "hp_temp"))
    })
    private HitPoints hp;

    @Enumerated(EnumType.STRING)
    private LifeStatus lifeStatus;

    // Live resource pools (2026-09-24). Column names carry a live_ prefix so they never collide
    // with the embedded block's authored ap_max / mana_max / resource_max.
    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "currentAp", column = @Column(name = "live_ap_current")),
            @AttributeOverride(name = "recoveryAp", column = @Column(name = "live_ap_recovery")),
            @AttributeOverride(name = "maxAp", column = @Column(name = "live_ap_max"))
    })
    private ActionPoints ap;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "currentMana", column = @Column(name = "live_mana_current")),
            @AttributeOverride(name = "maxMana", column = @Column(name = "live_mana_max"))
    })
    private ManaPool mana;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "resourceType", column = @Column(name = "live_resource_type")),
            @AttributeOverride(name = "currentResource", column = @Column(name = "live_resource_current")),
            @AttributeOverride(name = "maxResource", column = @Column(name = "live_resource_max"))
    })
    private ClassResource resource;

    // Death-fight bookkeeping — always neutral for monsters (they never enter the downed state);
    // kept so DeathCheckRule stays one implementation.
    private Integer downedRoundsRemaining;
    private Boolean pendingDeathFight;
    private Integer downsThisCombat;
    @Column(name = "xp_credited")
    private Boolean xpCredited;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "monster_instance_saving_throw_profs", joinColumns = @JoinColumn(name = "monster_id"))
    @Column(name = "ability")
    @Enumerated(EnumType.STRING)
    private List<AbilityScore> savingThrowProficiencies = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "monster_instance_damage_taken", joinColumns = @JoinColumn(name = "monster_id"))
    @MapKeyColumn(name = "damage_type")
    @MapKeyEnumerated(EnumType.STRING)
    @Column(name = "multiplier")
    private Map<DamageType, Double> damageTaken = new HashMap<>();

    @OneToMany(mappedBy = "monster", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("appliedAt ASC")
    private List<ActiveEffect> activeEffects = new ArrayList<>();

    protected MonsterInstance() {}

    /** Stamp a template: copies the block so later template edits never touch this fight. */
    public MonsterInstance(MonsterTemplate template, String displayName) {
        this.roomName = template.getRoomName();
        this.templateId = template.getId();
        this.displayName = displayName;
        this.block = new MonsterBlock(template.getBlock());
        this.hp = new HitPoints(block.getMaxHp(), block.getMaxHp(), 0);
        this.lifeStatus = LifeStatus.ALIVE;
        this.savingThrowProficiencies.addAll(template.getSavingThrowProficiencies());
        this.damageTaken.putAll(template.getDamageTaken());
        // Pools open full: AP at its starting value, mana / resource at max (like a rested player).
        this.ap = new ActionPoints(startingAp(block), block.getApRecovery(), block.getApMax());
        this.mana = block.hasMana() ? new ManaPool(block.getManaMax(), block.getManaMax()) : null;
        this.resource = block.hasResource()
                ? new ClassResource(block.getResourceName(), block.getResourceMax(), block.getResourceMax()) : null;
    }

    /** Starting AP = recovery capped at max — the players' combat-start rule (Q18). */
    public static int startingAp(MonsterBlock block) {
        return Math.min(block.getApMax(), block.getApRecovery());
    }

    public static boolean isMonsterId(String combatantId) {
        return combatantId != null && combatantId.startsWith(ID_PREFIX);
    }

    /** The numeric instance id inside a {@code monster:{id}} combatant id, or null if malformed. */
    public static Long parseId(String combatantId) {
        if (!isMonsterId(combatantId)) return null;
        try {
            return Long.parseLong(combatantId.substring(ID_PREFIX.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- Combatant ----

    @Override
    public String getCombatantId() { return ID_PREFIX + id; }

    @Override
    public String getName() { return displayName; }

    @Override
    public int getLevel() { return block.getLevel(); }

    @Override
    public int getInitiativeBonus() { return block.getInitiativeBonus(); }

    @Override
    public Stats getStats() { return block.getStats(); }

    @Override
    public HitPoints getHp() { return hp; }

    /** The live AP pool — materialized from the block for rows stamped before 2026-09-24. */
    @Override
    public ActionPoints getAp() {
        if (ap == null) ap = new ActionPoints(startingAp(block), block.getApRecovery(), block.getApMax());
        return ap;
    }

    /** The live mana pool, or null when the block has no mana. */
    public ManaPool getMana() {
        if (!block.hasMana()) return null;
        if (mana == null) mana = new ManaPool(block.getManaMax(), block.getManaMax());
        return mana;
    }

    /** The live named resource, or null when the block has none. */
    public ClassResource getResource() {
        if (!block.hasResource()) return null;
        if (resource == null) {
            resource = new ClassResource(block.getResourceName(), block.getResourceMax(), block.getResourceMax());
        }
        return resource;
    }

    @Override
    public int getSpeed() { return block.getSpeed(); }

    @Override
    public LifeStatus getLifeStatus() { return lifeStatus != null ? lifeStatus : LifeStatus.ALIVE; }

    @Override
    public void setLifeStatus(LifeStatus status) { this.lifeStatus = status; }

    @Override
    public List<ActiveEffect> getActiveEffects() { return activeEffects; }

    @Override
    public void addEffect(ActiveEffect effect) {
        activeEffects.add(effect);
        effect.setMonster(this);
    }

    @Override
    public void removeEffect(ActiveEffect effect) {
        activeEffects.remove(effect);
        effect.setMonster(null);
    }

    @Override
    public List<AbilityScore> getSavingThrowProficiencies() { return savingThrowProficiencies; }

    /** The authored block IS the override for every combat stat; the rest has no monster meaning. */
    @Override
    public Integer overrideFor(OverridableStat stat) {
        return switch (stat) {
            case MAX_HP -> block.getMaxHp();
            case AC -> block.getAc();
            case PA -> block.getPa();
            case MA -> block.getMa();
            case SPEED -> block.getSpeed();
            default -> null;
        };
    }

    @Override
    public Integer authoredStackThreshold() { return block.getStackThreshold(); }

    @Override
    public Map<DamageType, Double> innateDamageTaken(GameDataProvider gameData) { return damageTaken; }

    @Override
    public String innateDamageTakenSource() { return "monster: " + displayName; }

    /** Ruling 2026-08-26: a downed monster is a dead monster — no window, no revival, ever. */
    @Override
    public boolean usesDeathRules() { return false; }

    @Override
    public Integer getDownedRoundsRemaining() { return downedRoundsRemaining; }

    @Override
    public void setDownedRoundsRemaining(Integer rounds) { this.downedRoundsRemaining = rounds; }

    @Override
    public int getDownsThisCombat() { return downsThisCombat != null ? downsThisCombat : 0; }

    @Override
    public void setDownsThisCombat(int downs) { this.downsThisCombat = downs; }

    /** Kill credited to the encounter's XP pool (ruling 2026-08-27) — once, whichever path killed it. */
    public boolean isXpCredited() { return xpCredited != null && xpCredited; }
    public void setXpCredited(boolean credited) { this.xpCredited = credited; }

    @Override
    public boolean isPendingDeathFight() { return Boolean.TRUE.equals(pendingDeathFight); }

    @Override
    public void setPendingDeathFight(boolean pending) { this.pendingDeathFight = pending; }

    // ---- Plain accessors ----

    public Long getId() { return id; }
    public String getRoomName() { return roomName; }
    public Long getTemplateId() { return templateId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public MonsterBlock getBlock() { return block; }
    public Map<DamageType, Double> getDamageTaken() { return damageTaken; }
}
