package com.steelmight.charactersheet.controller;

import com.steelmight.charactersheet.dto.RoomEvent;
import com.steelmight.charactersheet.service.RoomEventBus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * Live sync (ADR-002): a server-sent-event stream per room. A client opens it once on
 * entering the room; every mutation in the room then arrives as a {@code room} event
 * ({@link RoomEvent}) and the client re-fetches what it shows. Comment pings every 20 s keep
 * tunnels from dropping the idle connection; the browser reconnects on its own when the
 * emitter lapses.
 */
@RestController
@RequestMapping("/api/rooms/{room}/events")
public class LiveSyncController {

    private final RoomEventBus bus;

    public LiveSyncController(RoomEventBus bus) {
        this.bus = bus;
    }

    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String room) {
        return bus.subscribe(room);
    }

    /** The last events published for the room — for checking what fired at a live table. */
    @GetMapping("/recent")
    public List<RoomEvent> recent(@PathVariable String room) {
        return bus.recent(room);
    }
}
