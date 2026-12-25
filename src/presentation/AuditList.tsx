import type { AuditView } from '../platform/types';

/** How a history line reads at a glance: what kind of thing happened. */
const TONE: Record<string, string> = {
  'weapon-attack': 'attack',
  cast: 'attack',
  'use-ability': 'attack',
  damage: 'harm',
  'apply-effect': 'harm',
  heal: 'help',
  revive: 'help',
  rest: 'help',
};

/**
 * History rows shared by the player's combat log and the GM's activity log: one headline
 * per action, and under it the action's resolution steps (the attack and damage formulas,
 * what reduced a hit) when `details` is on.
 */
export function AuditList({
  entries,
  details,
  showName = false,
}: {
  entries: AuditView[];
  details: boolean;
  /** The GM's room-wide log names who acted; a player's own log doesn't need to. */
  showName?: boolean;
}) {
  return (
    <div className="audit-list">
      {entries.map((e, i) => (
        <div className={`audit-row audit-row--${TONE[e.action] ?? 'plain'}`} key={i}>
          <div className="audit-line">
            <span className="audit-time">
              {new Date(e.time).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
            </span>
            {showName && <span className="audit-name">{e.characterName}</span>}
            <span className="audit-summary">{e.summary}</span>
            <span className="audit-action">{e.action}</span>
          </div>
          {details && e.detail && (
            <ul className="audit-detail">
              {e.detail.split('\n').map((line, j) => (
                <li key={j}>{line}</li>
              ))}
            </ul>
          )}
        </div>
      ))}
    </div>
  );
}
