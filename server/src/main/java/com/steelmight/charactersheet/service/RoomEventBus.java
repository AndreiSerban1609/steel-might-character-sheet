package com.steelmight.charactersheet.service;

import com.steelmight.charactersheet.dto.RoomEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Live sync, server side (ADR-002, 2026-10-01): one server-sent-event stream per room. The
 * server already owns every piece of combat state; what clients lacked was a way to learn
 * that someone ELSE changed it. Until now that was the OBR room-metadata mirror (and a 5 s
 * poll outside OBR). This bus lets the backend do the notifying itself: a mutation anywhere
 * in the room publishes a small {@link RoomEvent} and every subscribed client re-fetches
 * what it shows. The mirror stays in place as a fallback until the live table pass
 * confirms the stream.
 *
 * Not a message queue: events are not persisted, a client that reconnects simply re-fetches.
 * The last few events per room are kept in memory for diagnostics only.
 */
@Service
public class RoomEventBus {

    private static final Logger log = LoggerFactory.getLogger(RoomEventBus.class);

    /** Emitter lifetime; the browser's EventSource reconnects on its own when it lapses. */
    static final long EMITTER_TIMEOUT_MS = Duration.ofMinutes(30).toMillis();
    /** Comment pings keep proxies / tunnels from closing an idle stream. */
    static final long HEARTBEAT_MS = 20_000;
    private static final int RECENT_CAP = 50;

    private final Map<String, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> sequences = new ConcurrentHashMap<>();
    private final Map<String, Deque<RoomEvent>> recent = new ConcurrentHashMap<>();

    /** Open a stream for a room. The first frame is a {@code hello} carrying the current sequence. */
    public SseEmitter subscribe(String room) {
        var emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        var set = emitters.computeIfAbsent(room, r -> ConcurrentHashMap.newKeySet());
        set.add(emitter);
        Runnable drop = () -> set.remove(emitter);
        emitter.onCompletion(drop);
        emitter.onTimeout(drop);
        emitter.onError(e -> drop.run());
        try {
            emitter.send(SseEmitter.event().name("hello")
                    .data(Map.of("room", room, "seq", sequence(room).get()), MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            drop.run();
            emitter.completeWithError(e);
        }
        return emitter;
    }

    /** Publish a change to every subscriber of the room. Safe to call with no subscribers. */
    public RoomEvent publish(String room, String kind, String actor, String path) {
        var event = new RoomEvent(room, kind, actor, path, sequence(room).incrementAndGet(), Instant.now());
        remember(event);
        var set = emitters.get(room);
        if (set == null || set.isEmpty()) return event;
        for (var emitter : set) {
            try {
                emitter.send(SseEmitter.event().name("room").id(Long.toString(event.seq()))
                        .data(event, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                // A gone client: drop it quietly, the browser will reconnect if it is still there.
                set.remove(emitter);
                emitter.completeWithError(e);
            }
        }
        return event;
    }

    /** Keep-alive comment frames; dead emitters are swept here too. */
    @Scheduled(fixedRate = HEARTBEAT_MS)
    public void heartbeat() {
        emitters.forEach((room, set) -> {
            for (var emitter : set) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException e) {
                    set.remove(emitter);
                    emitter.completeWithError(e);
                }
            }
        });
    }

    public int subscribers(String room) {
        var set = emitters.get(room);
        return set == null ? 0 : set.size();
    }

    /** The last events published for a room, oldest first (diagnostics / tests). */
    public List<RoomEvent> recent(String room) {
        var deque = recent.get(room);
        return deque == null ? List.of() : new ArrayList<>(deque);
    }

    private AtomicLong sequence(String room) {
        return sequences.computeIfAbsent(room, r -> new AtomicLong());
    }

    private void remember(RoomEvent event) {
        var deque = recent.computeIfAbsent(event.room(), r -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(event);
            while (deque.size() > RECENT_CAP) deque.removeFirst();
        }
        if (log.isDebugEnabled()) {
            log.debug("room '{}' #{} {} {} ({} subscribers)", event.room(), event.seq(), event.kind(),
                    event.path(), subscribers(event.room()));
        }
    }
}
