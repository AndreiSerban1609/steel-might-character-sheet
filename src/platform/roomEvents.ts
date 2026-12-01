import { getApiBase } from './http';

/**
 * Live sync, client side (ADR-002): a server-sent-event stream per room. The server publishes
 * a small "something changed" hint after every successful mutation in the room; the store
 * re-fetches the views it shows. `EventSource` reconnects on its own after a drop, so the
 * only state worth surfacing is whether the stream is currently open — the tracker polls
 * while it isn't.
 */
export interface RoomEvent {
  room: string;
  kind: 'encounter' | 'monsters' | 'templates' | 'character' | 'deck' | 'room';
  /** The playerId / combatant id the mutated route was addressed to, when it had one. */
  actor: string | null;
  path: string;
  seq: number;
  at: string;
}

export type StreamStatus = 'connecting' | 'open' | 'closed';

/** Open the room's stream. Returns a function that closes it. */
export function subscribeRoomEvents(
  room: string,
  onEvent: (event: RoomEvent) => void,
  onStatus: (status: StreamStatus) => void,
): () => void {
  if (typeof EventSource === 'undefined') {
    onStatus('closed');
    return () => undefined;
  }
  const url = `${getApiBase()}/rooms/${encodeURIComponent(room)}/events`;
  const source = new EventSource(url);
  onStatus('connecting');
  // Open only once the server's hello frame arrives: a buffering proxy (Cloudflare quick tunnel)
  // answers the request but never delivers a frame, and the store must keep polling then.
  source.addEventListener('hello', () => onStatus('open'));
  // The browser keeps retrying by itself; CLOSED only happens for a fatal (e.g. CORS) failure.
  source.onerror = () => onStatus(source.readyState === EventSource.CLOSED ? 'closed' : 'connecting');
  source.addEventListener('room', (raw) => {
    try {
      onEvent(JSON.parse((raw as MessageEvent).data) as RoomEvent);
    } catch {
      /* a malformed frame is not worth breaking the stream over */
    }
  });
  return () => {
    source.close();
    onStatus('closed');
  };
}
