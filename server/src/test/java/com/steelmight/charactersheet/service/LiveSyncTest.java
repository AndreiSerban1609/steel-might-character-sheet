package com.steelmight.charactersheet.service;

import com.steelmight.charactersheet.config.RoomChangeInterceptor;
import com.steelmight.charactersheet.dto.RoomEvent;
import com.steelmight.charactersheet.model.ActionPoints;
import com.steelmight.charactersheet.model.GameCharacter;
import com.steelmight.charactersheet.model.HitPoints;
import com.steelmight.charactersheet.model.ManaPool;
import com.steelmight.charactersheet.model.Stats;
import com.steelmight.charactersheet.repository.CharacterRepository;
import com.steelmight.charactersheet.repository.RoomEncounterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-002 live sync: every successful mutation under /api publishes a room event; the
 * stream endpoint hands out an SSE emitter. The interceptor is the single hook, so the
 * cases here are route-shape cases, not per-feature ones.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LiveSyncTest {

    private static final String ROOM = "live-room";

    @Autowired private MockMvc mvc;
    @Autowired private RoomEventBus bus;
    @Autowired private CharacterRepository characterRepo;
    @Autowired private RoomEncounterRepository encounterRepo;

    @BeforeEach
    void setUp() {
        encounterRepo.deleteAll();
        characterRepo.deleteAll();
        var c = new GameCharacter("live-p1");
        c.setName("Alpha");
        c.setRoomName(ROOM);
        c.setLevel(5);
        c.setPathId("warrior");
        c.setClassId("barbarian");
        c.setStats(new Stats(10, 12, 12, 10, 10, 10, 10));
        c.setHp(new HitPoints(100, 100, 0));
        c.setMana(new ManaPool(0, 0));
        c.setAp(new ActionPoints(6, 6, 10));
        characterRepo.save(c);
    }

    @Test
    void classifiesMutatedPathsIntoRoomChanges() {
        assertThat(RoomChangeInterceptor.classify("GET", "/api/rooms/r/encounter/start")).isEmpty();
        assertThat(RoomChangeInterceptor.classify("POST", "/api/health")).isEmpty();
        assertThat(RoomChangeInterceptor.classify("POST", "/api/characters")).isEmpty(); // create: no room in the path

        var enc = RoomChangeInterceptor.classify("POST", "/api/rooms/my%20room/encounter/join").orElseThrow();
        assertThat(enc.room()).isEqualTo("my room");
        assertThat(enc.kind()).isEqualTo("encounter");

        var mon = RoomChangeInterceptor.classify("POST", "/api/rooms/r/combatants/monster:3/actions/damage").orElseThrow();
        assertThat(mon.kind()).isEqualTo("monsters");
        assertThat(mon.actor()).isEqualTo("monster:3");

        var viaCombatant = RoomChangeInterceptor.classify("POST", "/api/rooms/r/combatants/p9/actions/heal").orElseThrow();
        assertThat(viaCombatant.kind()).isEqualTo("character");
        assertThat(viaCombatant.actor()).isEqualTo("p9");
        assertThat(viaCombatant.room()).isEqualTo("r");

        assertThat(RoomChangeInterceptor.classify("PUT", "/api/rooms/r/monster-templates/4").orElseThrow().kind())
                .isEqualTo("templates");
        assertThat(RoomChangeInterceptor.classify("DELETE", "/api/rooms/r/monsters").orElseThrow().kind())
                .isEqualTo("monsters");
        assertThat(RoomChangeInterceptor.classify("PUT", "/api/rooms/r/deck").orElseThrow().kind()).isEqualTo("deck");

        var chr = RoomChangeInterceptor.classify("POST", "/api/characters/p1/actions/rest").orElseThrow();
        assertThat(chr.room()).isNull();            // resolved from the character row
        assertThat(chr.lookupPlayerId()).isEqualTo("p1");
        assertThat(chr.actor()).isEqualTo("p1");
    }

    @Test
    void successfulMutationsPublishRoomEventsAndFailuresDoNot() throws Exception {
        bus.subscribe(ROOM); // a listener is not required, but prove sending to one is harmless
        int before = bus.recent(ROOM).size();

        // Room-addressed route: the room is in the path.
        mvc.perform(post("/api/rooms/" + ROOM + "/encounter/start")).andExpect(status().isOk());
        var events = bus.recent(ROOM);
        assertThat(events).hasSize(before + 1);
        RoomEvent started = events.get(events.size() - 1);
        assertThat(started.kind()).isEqualTo("encounter");
        assertThat(started.actor()).isNull();
        assertThat(started.seq()).isPositive();

        // Character-addressed route: the room is looked up from the character.
        mvc.perform(post("/api/characters/live-p1/actions/spend-resource")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"ap\",\"amount\":1}"))
                .andExpect(status().isOk());
        events = bus.recent(ROOM);
        assertThat(events).hasSize(before + 2);
        RoomEvent spent = events.get(events.size() - 1);
        assertThat(spent.kind()).isEqualTo("character");
        assertThat(spent.actor()).isEqualTo("live-p1");
        assertThat(spent.seq()).isEqualTo(started.seq() + 1);

        // A rejected mutation (validation 400) and a read publish nothing.
        mvc.perform(post("/api/characters/live-p1/actions/spend-resource")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"ap\",\"amount\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/rooms/" + ROOM + "/encounter")).andExpect(status().isOk());
        assertThat(bus.recent(ROOM)).hasSize(before + 2);

        // The diagnostics endpoint shows the same tail.
        mvc.perform(get("/api/rooms/" + ROOM + "/events/recent"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void theStreamEndpointOpensAnEventSource() throws Exception {
        int subscribersBefore = bus.subscribers(ROOM);
        var result = mvc.perform(get("/api/rooms/" + ROOM + "/events"))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(bus.subscribers(ROOM)).isEqualTo(subscribersBefore + 1);
        // The hello frame carries the room and the current sequence.
        assertThat(result.getResponse().getContentAsString()).contains("event:hello").contains("\"room\":\"" + ROOM + "\"");
    }
}
