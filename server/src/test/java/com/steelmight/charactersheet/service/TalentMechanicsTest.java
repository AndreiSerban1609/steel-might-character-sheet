package com.steelmight.charactersheet.service;

import com.steelmight.charactersheet.dto.ApplyEffectRequest;
import com.steelmight.charactersheet.dto.CastRequest;
import com.steelmight.charactersheet.dto.DamageRequest;
import com.steelmight.charactersheet.dto.MonsterTemplateRequest;
import com.steelmight.charactersheet.dto.MonsterView;
import com.steelmight.charactersheet.dto.SpawnMonstersRequest;
import com.steelmight.charactersheet.dto.StartEncounterRequest;
import com.steelmight.charactersheet.dto.WeaponAttackRequest;
import com.steelmight.charactersheet.engine.RandomSource;
import com.steelmight.charactersheet.model.AbilityScore;
import com.steelmight.charactersheet.model.ActionPoints;
import com.steelmight.charactersheet.model.DamageType;
import com.steelmight.charactersheet.model.GameCharacter;
import com.steelmight.charactersheet.model.HitPoints;
import com.steelmight.charactersheet.model.InventoryEntry;
import com.steelmight.charactersheet.model.ManaPool;
import com.steelmight.charactersheet.model.OverridableStat;
import com.steelmight.charactersheet.model.Stats;
import com.steelmight.charactersheet.repository.CharacterRepository;
import com.steelmight.charactersheet.repository.MonsterInstanceRepository;
import com.steelmight.charactersheet.repository.MonsterTemplateRepository;
import com.steelmight.charactersheet.repository.RoomEncounterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Talents the server resolves on its own (talents.json entries carrying {@code automated}),
 * plus the attack formulas the combat log keeps for every action.
 */
@SpringBootTest
@Import(TalentMechanicsTest.FixedRandom.class)
class TalentMechanicsTest {

    @TestConfiguration
    static class FixedRandom {
        /** nextInt(bound) returns min(next, bound - 1); each die lands on next + 1 (capped by its faces). */
        static int next = 9;

        @Bean
        @Primary
        RandomSource fixedRandomSource() {
            return bound -> Math.min(next, bound - 1);
        }
    }

    private static final String ROOM = "talent-room";

    @Autowired private CharacterService service;
    @Autowired private MonsterService monsters;
    @Autowired private EncounterService encounters;
    @Autowired private AuditService audit;
    @Autowired private CharacterRepository characterRepo;
    @Autowired private MonsterTemplateRepository templateRepo;
    @Autowired private MonsterInstanceRepository instanceRepo;
    @Autowired private RoomEncounterRepository encounterRepo;

    @BeforeEach
    void setUp() {
        encounterRepo.deleteAll();
        instanceRepo.deleteAll();
        templateRepo.deleteAll();
        characterRepo.deleteAll();
        FixedRandom.next = 9;
    }

    /** Level-5 barbarian, STR 16 (+3), DEX 10, proficiency 3, greataxe (2d12 + 7 + 2×STR at level 5). */
    private GameCharacter barbarian(String id, Consumer<GameCharacter> setup, String... talents) {
        var c = new GameCharacter(id);
        c.setName(id);
        c.setRoomName(ROOM);
        c.setLevel(5);
        c.setPathId("warrior");
        c.setClassId("barbarian");
        c.setStats(new Stats(16, 10, 14, 8, 10, 10, 10));
        c.setHp(new HitPoints(100, 100, 0));
        c.setMana(new ManaPool(0, 0));
        c.setAp(new ActionPoints(6, 6, 10));
        c.addItem(new InventoryEntry("greataxe", 1, 1, true));
        c.getTalents().addAll(List.of(talents));
        setup.accept(c);
        return characterRepo.save(c);
    }

    private GameCharacter barbarian(String id, String... talents) {
        return barbarian(id, c -> { }, talents);
    }

    /** Level-5 sorcerer, INT 16 (+3), knows magic-bolt (attack spell). */
    private GameCharacter sorcerer(String... talents) {
        var c = new GameCharacter("sorc");
        c.setName("Sorc");
        c.setRoomName(ROOM);
        c.setLevel(5);
        c.setPathId("wizard");
        c.setClassId("sorcerer");
        c.setStats(new Stats(10, 10, 10, 16, 10, 14, 10));
        c.setHp(new HitPoints(100, 100, 0));
        c.setMana(new ManaPool(100, 100));
        c.setAp(new ActionPoints(6, 6, 10));
        c.getKnownSpells().add("magic-bolt");
        c.getTalents().addAll(List.of(talents));
        return characterRepo.save(c);
    }

    /** Level 4, 40 HP, AC 13, PA 2, MA 0. */
    private MonsterView goblin() {
        var t = monsters.createTemplate(ROOM, new MonsterTemplateRequest("Goblin", 4, 40, 13, 2, 0, 30, 3, 0,
                Map.of(AbilityScore.DEX, 14), List.of(), Map.of(), "Bites.", null));
        return monsters.spawn(ROOM, new SpawnMonstersRequest(t.id(), 1)).get(0);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    // ---- Conditional stat modifiers ----

    @Test
    void bloodRushHastensOnlyBelowHalfHp() {
        barbarian("healthy", "blood-rush");
        var healthy = service.getCombatSnapshot("healthy");
        barbarian("bloodied", c -> c.getHp().setCurrent(1), "blood-rush");
        var bloodied = service.getCombatSnapshot("bloodied");

        assertThat(bloodied.ap().recovery()).isEqualTo(healthy.ap().recovery() + 1);
        assertThat(bloodied.speed()).isEqualTo(healthy.speed() + 5);
    }

    @Test
    void protectionAddsAcWhileDualWielding() {
        barbarian("one", "protection");
        barbarian("two", c -> {
            var offHand = new InventoryEntry("dagger", 1, 1, true);
            offHand.setOffHand(true);
            c.addItem(offHand);
        }, "protection");

        assertThat(service.getCombatSnapshot("two").ac()).isEqualTo(service.getCombatSnapshot("one").ac() + 2);
    }

    @Test
    void allBrawnUsesStrForAc() {
        barbarian("plain");
        barbarian("brawny", "all-brawn");
        // unarmored: 10 + DEX 0 → 10 + STR 3
        assertThat(service.getCombatSnapshot("plain").ac()).isEqualTo(10);
        assertThat(service.getCombatSnapshot("brawny").ac()).isEqualTo(13);
    }

    // ---- Attacks ----

    @Test
    void overpowerMaxesDamageDiceAgainstAWeakerTarget() {
        barbarian("barb", "overpower"); // 100 HP vs the goblin's 40
        var g = goblin();

        var r = service.weaponAttack("barb", new WeaponAttackRequest(null, g.combatantId()));
        var damage = map(r.resolution().getPayload().get("damage"));
        // d12 would land on 10 (next + 1); Overpower makes both 12: 24 + 7 + 2×3 = 37
        assertThat(damage.get("rolls")).isEqualTo(List.of(12, 12));
        assertThat(damage.get("total")).isEqualTo(37);
        assertThat(damage.get("formula")).isEqualTo("2d12 + 7 + 6 (2×STR)");
        assertThat(r.resolution().getSteps()).anySatisfy(s -> assertThat(s.note()).startsWith("Overpower"));
    }

    @Test
    void predatorCritsAProneTarget() {
        barbarian("barb", "predator");
        var g = goblin();
        monsters.applyEffect(ROOM, g.id(), new ApplyEffectRequest("prone", 1, null, null, null, false, false, false, null));

        var r = service.weaponAttack("barb", new WeaponAttackRequest(null, g.combatantId()));
        var roll = map(r.resolution().getPayload().get("attackRoll"));
        assertThat(roll.get("roll")).isEqualTo(10); // not a natural crit
        assertThat(roll.get("critical")).isEqualTo(true);
        assertThat(map(r.resolution().getPayload().get("damage")).get("critMultiplier")).isEqualTo(2);
    }

    @Test
    void executionerRefundsApOnAKillOncePerTurn() {
        barbarian("barb", "executioner");
        var first = goblin();
        var second = goblin();
        FixedRandom.next = 19; // natural 20: (2×12 + 7 + 6) × 2 kills a 40-HP goblin outright

        var kill = service.weaponAttack("barb", new WeaponAttackRequest(null, first.combatantId()));
        assertThat(map(kill.resolution().getPayload().get("target")).get("status")).isEqualTo("DEAD");
        assertThat(kill.snapshot().ap().current()).isEqualTo(9); // 6 − 3 + recovery 6

        var again = service.weaponAttack("barb", new WeaponAttackRequest(null, second.combatantId()));
        assertThat(again.snapshot().ap().current()).isEqualTo(6); // 9 − 3, no second refund this turn
    }

    @Test
    void arcaneRepriseRefundsHalfTheManaOfAMissedSpell() {
        sorcerer("arcane-reprise");
        var g = goblin();
        FixedRandom.next = 0; // natural 1 — automatic miss

        var r = service.cast("sorc", new CastRequest("magic-bolt", null, null, null, g.combatantId(), null));
        var spent = r.resolution().getSteps().stream()
                .filter(s -> s.rule().equals("spend-mana")).findFirst().orElseThrow();
        int cost = spent.valueBefore() - spent.valueAfter();
        assertThat(cost).isPositive();
        assertThat(r.snapshot().mana().current()).isEqualTo(100 - cost + cost / 2);
    }

    // ---- Defence ----

    @Test
    void livingArmorReducesDamageOverTime() {
        barbarian("plain", c -> c.getStatOverrides().put(OverridableStat.MA.getKey(), 4));
        barbarian("living", c -> c.getStatOverrides().put(OverridableStat.MA.getKey(), 4), "living-armor");
        var burn = new DamageRequest(10, DamageType.FIRE, List.of("dot"), false, null, false);

        assertThat(service.damage("plain", burn).snapshot().hp().current()).isEqualTo(90);
        assertThat(service.damage("living", burn).snapshot().hp().current()).isEqualTo(94);
    }

    @Test
    void erraticPresenceRollsATeleportWheneverHpIsLost() {
        barbarian("barb", "erratic-presence");
        FixedRandom.next = 2; // 1d4 → 3 → 30 ft

        var r = service.damage("barb", new DamageRequest(10, DamageType.SLASHING, null, false, null, false));
        assertThat(r.resolution().getSteps()).anySatisfy(s -> {
            assertThat(s.rule()).isEqualTo("erratic-presence");
            assertThat(s.note()).contains("teleported 30 ft");
        });
    }

    // ---- Skills, initiative, inventory, counters ----

    @Test
    void alertGrantsPerceptionAndIsNeverSurprised() {
        barbarian("alert", "alert");
        barbarian("dozing");
        assertThat(service.getCombatSnapshot("alert").proficiencies()).contains("perception");

        var view = encounters.start(ROOM, new StartEncounterRequest(null, List.of("alert", "dozing")));
        assertThat(view.entries()).filteredOn(e -> e.playerId().equals("alert")).allMatch(e -> !e.surprised());
        assertThat(view.entries()).filteredOn(e -> e.playerId().equals("dozing")).allMatch(e -> e.surprised());
    }

    @Test
    void battleHoarderStacksTenIdenticalWeaponsIntoOne() {
        Consumer<GameCharacter> elevenDaggers = c -> c.addItem(new InventoryEntry("dagger", 11, 1, false));
        var plain = barbarian("plain", elevenDaggers);
        var hoarder = barbarian("hoarder", elevenDaggers, "battle-hoarder");
        // greataxe 2 + daggers 0.5 each: 11 → 5.5, or 2 stacks → 1.0 (the lone greataxe still counts as one)
        assertThat(service.buildInventorySnapshot(plain).carriedSpace()).isEqualTo(7.5);
        assertThat(service.buildInventorySnapshot(hoarder).carriedSpace()).isEqualTo(3.0);
    }

    @Test
    void changeFateIsAOncePerRestCounter() {
        barbarian("barb", "change-fate");
        assertThat(service.getCombatSnapshot("barb").pools())
                .anySatisfy(p -> {
                    assertThat(p.id()).isEqualTo("change-fate");
                    assertThat(p.name()).isEqualTo("Change Fate");
                    assertThat(p.current()).isEqualTo(1);
                    assertThat(p.max()).isEqualTo(1);
                });
    }

    // ---- Combat log ----

    @Test
    void theCombatLogKeepsTheFormulaOfEachAttack() {
        barbarian("barb");
        var g = goblin();

        service.weaponAttack("barb", new WeaponAttackRequest(null, g.combatantId()));
        var entry = audit.combatLogFor("barb", 5).stream()
                .filter(e -> e.action().equals("weapon-attack")).findFirst().orElseThrow();
        // d20 10 + 3 + 3 = 16 vs AC 13; 2d12 [10, 10] + 7 + 6 = 33 slashing; PA 2 → 31 HP lost
        assertThat(entry.summary()).isEqualTo("Greataxe → Goblin: HIT for 33 slashing");
        assertThat(entry.detail())
                .contains("Greataxe: d20 10 + 3 (proficiency) + 3 (STR) = 16 vs Goblin's AC 13 — HIT")
                .contains("Damage: 2d12 [10, 10] + 7 + 6 (2×STR) = 33")
                .contains("Goblin: PA 2 reduces slashing damage (33 → 31)");
    }
}
