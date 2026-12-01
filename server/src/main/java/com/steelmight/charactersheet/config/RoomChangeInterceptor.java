package com.steelmight.charactersheet.config;

import com.steelmight.charactersheet.model.GameCharacter;
import com.steelmight.charactersheet.repository.CharacterRepository;
import com.steelmight.charactersheet.service.RoomEventBus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

/**
 * The one hook behind live sync (ADR-002): every state change enters the server as a
 * successful POST / PUT / DELETE under {@code /api}, so {@code afterCompletion} of such a
 * request — by which point the transaction has committed — is the complete, future-proof
 * place to say "this room changed". No per-service plumbing, no entity listeners: a new
 * endpoint is live-synced the day it is written.
 *
 * The room comes from the path for {@code /api/rooms/{room}/…}; character routes carry only
 * the playerId, so the room is looked up (one indexed read per mutation).
 */
@Component
public class RoomChangeInterceptor implements HandlerInterceptor {

    private static final Set<String> MUTATIONS = Set.of("POST", "PUT", "DELETE");

    private final RoomEventBus bus;
    private final CharacterRepository characters;

    private final com.steelmight.charactersheet.service.TurnFlowService turnFlow;

    public RoomChangeInterceptor(RoomEventBus bus, CharacterRepository characters,
                                 com.steelmight.charactersheet.service.TurnFlowService turnFlow) {
        this.turnFlow = turnFlow;
        this.bus = bus;
        this.characters = characters;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception ex) {
        if (ex != null || response.getStatus() < 200 || response.getStatus() >= 300) return;
        classify(request.getMethod(), request.getRequestURI()).ifPresent(change -> {
            String room = change.room();
            if (room == null && change.lookupPlayerId() != null) {
                room = characters.findById(change.lookupPlayerId()).map(GameCharacter::getRoomName).orElse(null);
            }
            if (room == null || room.isBlank()) return;
            turnFlow.passDeadTurns(room); // before the publish, so clients fetch the advanced order
            bus.publish(room, change.kind(), change.actor(), request.getRequestURI());
        });
    }

    /** What a mutated path means for the room; null room = resolve it from {@code lookupPlayerId}. */
    public record Change(String room, String kind, String actor, String lookupPlayerId) {}

    /** Pure mapping from (method, path) to a change, so it can be tested without a servlet. */
    public static Optional<Change> classify(String method, String path) {
        if (method == null || !MUTATIONS.contains(method.toUpperCase()) || path == null) return Optional.empty();
        String[] seg = path.split("/");
        // "", "api", "rooms" | "characters", id, …
        if (seg.length < 4 || !"api".equals(seg[1])) return Optional.empty();
        if ("rooms".equals(seg[2])) {
            String room = decode(seg[3]);
            String area = seg.length >= 5 ? seg[4] : "";
            return Optional.of(switch (area) {
                case "encounter" -> new Change(room, "encounter", null, null);
                case "monsters" -> new Change(room, "monsters", null, null);
                case "monster-templates" -> new Change(room, "templates", null, null);
                case "deck" -> new Change(room, "deck", null, null);
                case "combatants" -> {
                    String id = seg.length >= 6 ? decode(seg[5]) : null;
                    yield id != null && id.startsWith("monster:")
                            ? new Change(room, "monsters", id, null)
                            : new Change(room, "character", id, null);
                }
                default -> new Change(room, "room", null, null);
            });
        }
        if ("characters".equals(seg[2])) {
            String playerId = decode(seg[3]);
            return Optional.of(new Change(null, "character", playerId, playerId));
        }
        return Optional.empty();
    }

    private static String decode(String segment) {
        return URLDecoder.decode(segment, StandardCharsets.UTF_8);
    }
}
