import { Fragment, useEffect, useState } from 'react';
import { useCharacterStore } from '../application/characterStore';
import { monsterHealthLabel } from '../domain/partyStatus';

/**
 * Room turn order. The server's event stream pushes updates (ADR-002); inside OBR the
 * room-metadata mirror still does too. Only when neither is live does the tracker fall
 * back to polling the server while mounted. GM gets start/skip/end + initiative
 * overrides; players see the order and whose turn it is.
 */
export function EncounterTracker() {
  const encounter = useCharacterStore((s) => s.encounter);
  const obrMode = useCharacterStore((s) => s.obrMode);
  const liveStream = useCharacterStore((s) => s.liveStream);
  const role = useCharacterStore((s) => s.role);
  const acting = useCharacterStore((s) => s.acting);
  const roster = useCharacterStore((s) => s.roster);
  const loadEncounter = useCharacterStore((s) => s.loadEncounter);
  const startEncounter = useCharacterStore((s) => s.startEncounter);
  const endEncounter = useCharacterStore((s) => s.endEncounter);
  const skipTurn = useCharacterStore((s) => s.skipTurn);
  const overrideInitiative = useCharacterStore((s) => s.overrideInitiative);
  const monsters = useCharacterStore((s) => s.monsters);
  const endMonsterTurn = useCharacterStore((s) => s.endMonsterTurn);
  const joinEncounter = useCharacterStore((s) => s.joinEncounter);
  const lastXpAward = useCharacterStore((s) => s.lastXpAward);
  const dismissXpAward = useCharacterStore((s) => s.dismissXpAward);

  // The payout of the combat that just ended (2026-08-27) — every client that ended it sees it.
  const awardBanner = lastXpAward && (
    <div className="xp-award" role="status">
      <span className="xp-award-title">
        Combat over — {lastXpAward.total} XP split {lastXpAward.recipients} ways: {lastXpAward.perPlayer} each
      </span>
      {lastXpAward.awarded.map((a) => (
        <span key={a.playerId}>
          {a.name} {a.xp}
          {a.xpToNext != null ? `/${a.xpToNext}` : ''}
          {a.levelAvailable && <span className="xp-award-level"> ✦ level {a.level + 1} unlocked</span>}
        </span>
      ))}
      <button className="btn btn--ghost" onClick={dismissXpAward}>
        OK
      </button>
    </div>
  );

  const isGm = role === 'gm';
  const [editing, setEditing] = useState<string | null>(null);
  const [editValue, setEditValue] = useState('');
  const [surprised, setSurprised] = useState<Set<string>>(new Set());

  useEffect(() => {
    void loadEncounter();
    if (obrMode || liveStream === 'open') return; // a push channel is live — no polling needed
    const timer = window.setInterval(() => void loadEncounter(), 5000);
    return () => window.clearInterval(timer);
  }, [loadEncounter, obrMode, liveStream]);

  const liveDot = (
    <span
      className={'live-dot live-dot--' + liveStream}
      title={
        liveStream === 'open'
          ? 'Live: the server pushes changes to this client'
          : liveStream === 'connecting'
            ? 'Reconnecting to the server event stream…'
            : obrMode
              ? 'Server stream closed — relying on the OBR mirror'
              : 'Server stream closed — polling every 5 s'
      }
    />
  );

  if (!encounter?.active) {
    if (!isGm) return awardBanner || null;

    function toggleSurprised(playerId: string) {
      setSurprised((prev) => {
        const next = new Set(prev);
        if (next.has(playerId)) next.delete(playerId);
        else next.add(playerId);
        return next;
      });
    }

    return (
      <div className="encounter encounter--idle">
        {awardBanner}
        <div className="encounter-idle-row">
          {liveDot}
          <span className="encounter-label">No encounter running</span>
          <button
            className="btn btn--gold"
            title="Rolls d20 + DEX mod + initiative bonus for everyone in the room; AP set to starting value. First turns give no AP recovery."
            onClick={() => {
              void startEncounter(surprised.size > 0 ? [...surprised] : undefined);
              setSurprised(new Set());
            }}
            disabled={acting}
          >
            Roll Initiative
          </button>
        </div>
        {roster.length > 0 && (
          <div className="encounter-surprise-setup">
            <span className="encounter-surprise-label" title="Ambushed characters skip the surprise round (round 0); the rest get a free round first">
              Surprised:
            </span>
            {roster.map((r) => (
              <label className="encounter-surprise-pick" key={r.playerId}>
                <input
                  type="checkbox"
                  checked={surprised.has(r.playerId)}
                  onChange={() => toggleSurprised(r.playerId)}
                />
                {r.name}
              </label>
            ))}
            {monsters
              .filter((m) => m.status !== 'DEAD')
              .map((m) => (
                <label className="encounter-surprise-pick" key={m.combatantId}>
                  <input
                    type="checkbox"
                    checked={surprised.has(m.combatantId)}
                    onChange={() => toggleSurprised(m.combatantId)}
                  />
                  {m.name}
                </label>
              ))}
          </div>
        )}
      </div>
    );
  }

  const current = encounter.entries.find((e) => e.playerId === encounter.currentPlayerId);
  // Characters in the room but not in this fight: the GM can bring them in late (2026-09-24 —
  // they roll initiative and go to the END of the order).
  const latecomers = roster.filter((r) => !encounter.entries.some((e) => e.playerId === r.playerId));

  function commitInitiative(playerId: string) {
    const v = Number.parseInt(editValue, 10);
    setEditing(null);
    if (!Number.isNaN(v)) void overrideInitiative(playerId, v);
  }

  return (
    <div className="encounter">
      <div className="encounter-head">
        {liveDot}
        <span className="encounter-round">
          {encounter.round === 0 ? 'Surprise round' : `Round ${encounter.round}`}
        </span>
        {encounter.xpPool > 0 && (
          <span className="encounter-xp" title="XP banked from kills — split evenly among the players when the combat ends">
            {encounter.xpPool} XP banked
          </span>
        )}
        <span className="encounter-turn">
          {current ? (
            <>
              <strong>{current.name}</strong>
              {"'s turn"}
            </>
          ) : (
            '—'
          )}
        </span>
        {isGm && (
          <span className="encounter-actions">
            {current?.combatantType === 'MONSTER' && (
              <button
                className="btn btn--gold"
                title="End this monster's turn — the order advances and the next turn begins"
                onClick={() => void endMonsterTurn(current.playerId)}
                disabled={acting}
              >
                End {current.name}'s turn
              </button>
            )}
            <button className="btn btn--ghost" title="Skip the current turn (AFK)" onClick={() => void skipTurn()} disabled={acting}>
              Skip
            </button>
            <button className="btn btn--ghost" onClick={() => void endEncounter()} disabled={acting}>
              End Combat
            </button>
          </span>
        )}
      </div>
      <div className="encounter-order">
        {encounter.entries.map((e, i) => {
          const isCurrent = e.playerId === encounter.currentPlayerId;
          const surprisedNow = encounter.round === 0 && e.surprised;
          // A new arrival wave starts here: everyone from this point joined after the order was rolled.
          const waveBreak = e.wave > 0 && (i === 0 || encounter.entries[i - 1].wave !== e.wave);
          const cls =
            'encounter-entry' +
            (isCurrent ? ' encounter-entry--current' : '') +
            (e.status === 'DEAD' ? ' encounter-entry--dead' : '') +
            (e.combatantType === 'MONSTER' ? ' encounter-entry--monster' : '') +
            (surprisedNow ? ' encounter-entry--surprised' : '');
          return (
            <Fragment key={e.playerId}>
              {waveBreak && (
                <span
                  className="encounter-wave-break"
                  title="Late arrivals — placed after everyone already in the order, sorted among themselves"
                >
                  ↳
                </span>
              )}
              <span
                className={cls}
                title={surprisedNow ? 'Surprised — skipped this round' : (e.status ?? undefined)}
              >
                {isCurrent && <span className="encounter-arrow">▶</span>}
                {e.name}
                {e.combatantType === 'MONSTER' && e.hp != null && isGm && (
                  <span className="encounter-hp" title="Monster HP (live)">
                    {e.hp}/{e.maxHp}
                  </span>
                )}
                {/* Players never see monster numbers — only the health status. */}
                {e.combatantType === 'MONSTER' && e.hp != null && !isGm && monsterHealthLabel(e.hp, e.maxHp ?? 0) && (
                  <span className="encounter-hp">{monsterHealthLabel(e.hp, e.maxHp ?? 0)}</span>
                )}
                {e.combatantType === 'MONSTER' && e.ap != null && isGm && (
                  <span className="encounter-ap" title="Monster AP (live) — the GM spends it from the board">
                    AP {e.ap}/{e.maxAp}
                  </span>
                )}
                {(e.prepared ?? []).map((note, i) => (
                  <span className="encounter-prepared" key={i} title={`Prepared reaction: ${note}`}>
                    ⚑ {note}
                  </span>
                ))}
                {isGm && editing === e.playerId ? (
                  <input
                    className="encounter-init-input"
                    type="number"
                    autoFocus
                    value={editValue}
                    onChange={(ev) => setEditValue(ev.target.value)}
                    onBlur={() => commitInitiative(e.playerId)}
                    onKeyDown={(ev) => ev.key === 'Enter' && commitInitiative(e.playerId)}
                  />
                ) : (
                  <span
                    className={'encounter-init' + (isGm ? ' encounter-init--editable' : '')}
                    title={isGm ? 'Click to override' : undefined}
                    onClick={
                      isGm
                        ? () => {
                            setEditing(e.playerId);
                            setEditValue(String(e.initiative));
                          }
                        : undefined
                    }
                  >
                    {e.initiative}
                  </span>
                )}
                {e.status === 'DOWNED' && <span className="encounter-status">↓</span>}
                {e.status === 'DEAD' && <span className="encounter-status">☠</span>}
              </span>
            </Fragment>
          );
        })}
      </div>
      {isGm && latecomers.length > 0 && (
        <div className="encounter-join">
          <span
            className="encounter-surprise-label"
            title="Characters in the room but not in this fight — they roll initiative and join at the END of the order"
          >
            Not in the fight:
          </span>
          {latecomers.map((r) => (
            <button
              key={r.playerId}
              className="btn btn--ghost"
              disabled={acting}
              title={`Bring ${r.name} in: initiative rolled, placed after everyone already in the order, AP to starting`}
              onClick={() => void joinEncounter([r.playerId])}
            >
              + {r.name}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
