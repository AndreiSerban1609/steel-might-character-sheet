import { useEffect, useState } from 'react';
import { useCharacterStore } from '../application/characterStore';
import type { CustomAbilityView } from '../platform/types';
import {
  abilitiesForClass,
  abilityById,
  abilityCostParts,
  abilityText,
  formatGroup,
  KIND_LABELS,
  type AbilityEntry,
} from '../domain/abilityCatalog';
import { ResolutionLog } from './ResolutionLog';

const KIND_ORDER: AbilityEntry['kind'][] = ['active', 'attack-enhancer', 'reaction', 'passive'];

export function AbilitiesPanel() {
  const snapshot = useCharacterStore((s) => s.snapshot);
  const abilities = useCharacterStore((s) => s.abilities);
  const acting = useCharacterStore((s) => s.acting);
  const saving = useCharacterStore((s) => s.saving);
  const error = useCharacterStore((s) => s.error);
  const lastResolution = useCharacterStore((s) => s.lastResolution);
  const loadAbilities = useCharacterStore((s) => s.loadAbilities);
  const saveAbilities = useCharacterStore((s) => s.saveAbilities);
  const saveCustomAbilities = useCharacterStore((s) => s.saveCustomAbilities);
  const doUseAbility = useCharacterStore((s) => s.doUseAbility);
  const doUseCustomAbility = useCharacterStore((s) => s.doUseCustomAbility);
  const clearResolution = useCharacterStore((s) => s.clearResolution);

  const [draft, setDraft] = useState<Set<string> | null>(null);
  const [customDraft, setCustomDraft] = useState<CustomAbilityView[] | null>(null);
  // Rows collapse to name + cost + Use (demo feedback #20); several may be open (F18).
  const [expandedIds, setExpandedIds] = useState<Set<string>>(new Set());
  const toggleExpanded = (id: string) =>
    setExpandedIds((s) => {
      const next = new Set(s);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  // Story 2.3: abilities with a structured target effect can land it on a named combatant.
  const roster = useCharacterStore((s) => s.roster);
  const monsters = useCharacterStore((s) => s.monsters);
  const selectedPlayerId = useCharacterStore((s) => s.selectedPlayerId);
  const [abilityTarget, setAbilityTarget] = useState('');
  const party = roster.filter((r) => r.playerId !== selectedPlayerId);
  const foes = monsters.filter((m) => m.status !== 'DEAD');
  const targetValid =
    abilityTarget === 'self' ||
    party.some((r) => r.playerId === abilityTarget) ||
    foes.some((m) => m.combatantId === abilityTarget);
  const effectiveAbilityTarget = !targetValid
    ? undefined
    : abilityTarget === 'self'
      ? (selectedPlayerId ?? undefined)
      : abilityTarget;

  useEffect(() => {
    void loadAbilities();
  }, [loadAbilities]);

  if (!snapshot) return <div className="panel-msg">No character loaded.</div>;
  if (!abilities) return <div className="panel-msg">Loading abilities…</div>;

  const catalog = abilitiesForClass(snapshot.classId);
  const custom = abilities.custom ?? []; // tolerate an older backend
  const editing = draft !== null;

  // ── Custom editor: free-text abilities until the official rulings land ──
  if (customDraft !== null) {
    function setEntry(i: number, patch: Partial<CustomAbilityView>) {
      setCustomDraft((d) => (d ? d.map((a, idx) => (idx === i ? { ...a, ...patch } : a)) : d));
    }

    function move(i: number, by: number) {
      setCustomDraft((d) => {
        if (!d) return d;
        const next = [...d];
        [next[i], next[i + by]] = [next[i + by], next[i]];
        return next;
      });
    }

    async function saveCustom() {
      if (!customDraft) return;
      await saveCustomAbilities(customDraft);
      if (!useCharacterStore.getState().error) setCustomDraft(null);
    }

    return (
      <>
        <div className="sheet-actionbar">
          <div className="edit-actions">
            <button className="btn btn--ghost" onClick={() => setCustomDraft(null)} disabled={saving}>
              Cancel
            </button>
            <button className="btn btn--gold" onClick={() => void saveCustom()} disabled={saving}>
              {saving ? 'Saving…' : 'Save'}
            </button>
          </div>
        </div>
        <p className="skills-hint">
          Write abilities that aren't in the app yet, exactly as they read in your class document.
          Set the AP cost so "Use" spends it for you — everything else is resolved at the table
          until the official version lands.
        </p>
        {error && <p className="inline-error">{error}</p>}

        {customDraft.map((a, i) => (
          <div className="custom-edit" key={i}>
            <div className="custom-edit-head">
              <input
                className="custom-edit-name"
                placeholder="Ability name"
                value={a.name}
                onChange={(e) => setEntry(i, { name: e.target.value })}
              />
              <label className="custom-edit-ap" title="Optional — leave empty if the cost is a table call">
                AP
                <input
                  className="combat-num custom-edit-ap-num"
                  type="number"
                  min={0}
                  max={30}
                  placeholder="—"
                  value={a.apCost ?? ''}
                  onChange={(e) => {
                    const n = parseInt(e.target.value, 10);
                    setEntry(i, { apCost: Number.isNaN(n) ? null : n });
                  }}
                />
              </label>
              <button
                className="btn btn--ghost deck-remove"
                title="Move up"
                disabled={i === 0}
                onClick={() => move(i, -1)}
              >
                ↑
              </button>
              <button
                className="btn btn--ghost deck-remove"
                title="Move down"
                disabled={i === customDraft.length - 1}
                onClick={() => move(i, 1)}
              >
                ↓
              </button>
              <button
                className="btn btn--ghost deck-remove"
                onClick={() => setCustomDraft((d) => (d ? d.filter((_, idx) => idx !== i) : d))}
              >
                ×
              </button>
            </div>
            <div className="custom-edit-fields">
              {(['cost', 'range', 'duration'] as const).map((f) => (
                <label className="shop-field" key={f}>
                  {f}
                  <input
                    className="combat-text"
                    maxLength={100}
                    placeholder={f === 'cost' ? 'e.g. 10 mana' : f === 'range' ? 'e.g. 30 ft' : 'e.g. 2 rounds'}
                    value={a[f] ?? ''}
                    onChange={(e) => setEntry(i, { [f]: e.target.value })}
                  />
                </label>
              ))}
            </div>
            <textarea
              className="custom-edit-text"
              placeholder="Rules text — what it does, what it costs, how often…"
              value={a.text}
              onChange={(e) => setEntry(i, { text: e.target.value })}
            />
          </div>
        ))}
        <button
          className="btn btn--ghost"
          onClick={() => setCustomDraft((d) => [...(d ?? []), { name: '', text: '' }])}
        >
          + Add ability
        </button>
      </>
    );
  }

  // ── Picker (edit mode): choice-group abilities the character may learn ──
  if (editing) {
    const groups = new Map<string, AbilityEntry[]>();
    for (const entry of catalog) {
      if (!entry.group) continue; // class-granted, not pickable
      const list = groups.get(entry.group) ?? [];
      list.push(entry);
      groups.set(entry.group, list);
    }

    function toggle(id: string) {
      setDraft((d) => {
        if (!d) return d;
        const next = new Set(d);
        if (next.has(id)) next.delete(id);
        else next.add(id);
        return next;
      });
    }

    async function save() {
      if (!draft) return;
      await saveAbilities([...draft]);
      if (!useCharacterStore.getState().error) setDraft(null);
    }

    return (
      <>
        <div className="sheet-actionbar">
          <div className="edit-actions">
            <button className="btn btn--ghost" onClick={() => setDraft(null)} disabled={saving}>
              Cancel
            </button>
            <button className="btn btn--gold" onClick={() => void save()} disabled={saving}>
              {saving ? 'Saving…' : 'Save'}
            </button>
          </div>
        </div>
        <p className="skills-hint">
          Mark the abilities this character has chosen. Groups reflect level-up choices — the
          picker doesn't enforce pick counts (free-form by design); follow your class rules.
        </p>
        {error && <p className="inline-error">{error}</p>}

        {[...groups.entries()].map(([group, entries]) => (
          <div className="ability-group" key={group}>
            <h3 className="skills-group-title">
              <span>{formatGroup(group)}</span>
            </h3>
            {entries.map((entry) => {
              const locked = entry.minLevel > snapshot.level;
              return (
                <label className={'ability-pick' + (locked ? ' ability-pick--locked' : '')} key={entry.id}>
                  <input
                    type="checkbox"
                    checked={draft.has(entry.id)}
                    disabled={locked}
                    onChange={() => toggle(entry.id)}
                  />
                  <span className="ability-pick-name">
                    {entry.name} <span className="ability-lvl">lvl {entry.minLevel}</span>
                  </span>
                  <span className="ability-pick-desc">{abilityText(entry, snapshot.level)}</span>
                </label>
              );
            })}
          </div>
        ))}
      </>
    );
  }

  // ── View mode: known abilities grouped by kind ──
  const known = abilities.known
    .map((id) => abilityById(id))
    .filter((a): a is AbilityEntry => a !== undefined);
  const usesById = new Map((abilities.uses ?? []).map((u) => [u.abilityId, u]));

  return (
    <>
      <div className="sheet-actionbar">
        <div className="edit-actions">
          {catalog.length > 0 && (
            <button className="btn btn--ghost" onClick={() => setDraft(new Set(abilities.picked))}>
              Edit picks
            </button>
          )}
          <button className="btn btn--ghost" onClick={() => setCustomDraft(custom.map((a) => ({ ...a })))}>
            Edit custom
          </button>
        </div>
      </div>

      {error && <p className="inline-error">{error}</p>}
      {known.some((a) => a.targetEffect) && (party.length > 0 || foes.length > 0) && (
        <div className="combat-form">
          <span className="combat-form-label">Target</span>
          <select
            value={targetValid ? abilityTarget : ''}
            onChange={(e) => setAbilityTarget(e.target.value)}
            title="Abilities with a target effect land it on this combatant; leave empty to print the stacks for the table"
          >
            <option value="">none (print for the table)</option>
            <option value="self">{snapshot.name} (this sheet)</option>
            {party.length > 0 && (
              <optgroup label="Party">
                {party.map((r) => (
                  <option key={r.playerId} value={r.playerId}>
                    {r.name}
                  </option>
                ))}
              </optgroup>
            )}
            {foes.length > 0 && (
              <optgroup label="Monsters">
                {foes.map((m) => (
                  <option key={m.combatantId} value={m.combatantId}>
                    {m.name} · {m.hp.current}/{m.hp.max} HP
                  </option>
                ))}
              </optgroup>
            )}
          </select>
        </div>
      )}
      {known.length === 0 && catalog.length > 0 && (
        <p className="panel-msg">No abilities yet — pick your class choices via "Edit picks".</p>
      )}
      {catalog.length === 0 && custom.length === 0 && (
        <p className="panel-msg">
          This class's abilities aren't in the app yet — use "Edit custom" to write them in
          free text until the official data lands.
        </p>
      )}

      {KIND_ORDER.map((kind) => {
        const entries = known.filter((a) => a.kind === kind);
        if (entries.length === 0) return null;
        return (
          <div className="ability-group" key={kind}>
            <h3 className="skills-group-title">
              <span>{KIND_LABELS[kind]}</span>
            </h3>
            {entries.map((entry) => {
              const costs = abilityCostParts(entry, snapshot);
              const use = usesById.get(entry.id);
              const outOfUses = use?.perRestRemaining === 0;
              const usedThisTurn = use?.perTurnRemaining === 0;
              const short = costs.some((p) => p.short);
              const useTitle = outOfUses
                ? 'No uses left until a rest'
                : usedThisTurn
                  ? 'Already used this turn'
                  : entry.resolution === 'auto'
                    ? 'The server rolls and applies this'
                    : 'Spends the costs; the rules text lands in the log for the table';
              const expanded = expandedIds.has(entry.id);
              return (
                <div className={expanded ? 'ability-row ability-row--open' : 'ability-row'} key={entry.id}>
                  <div className="ability-row-head">
                    <button
                      className="ability-name ability-name--toggle"
                      title={expanded ? 'Collapse' : abilityText(entry, snapshot.level)}
                      onClick={() => toggleExpanded(entry.id)}
                    >
                      <span className="ability-caret" aria-hidden="true">
                        {expanded ? '▾' : '▸'}
                      </span>
                      {entry.name}
                    </button>
                    <span className="ability-cost">
                      {costs.length === 0 && 'free'}
                      {costs.map((p, i) => (
                        <span
                          key={i}
                          className={p.short ? 'ability-cost-part ability-cost-part--short' : 'ability-cost-part'}
                          title={p.available !== null ? `You have ${p.available}` : undefined}
                        >
                          {i > 0 && ' · '}
                          {p.label}
                        </span>
                      ))}
                    </span>
                    {use && use.perRestMax !== null && (
                      <span
                        className={outOfUses ? 'ability-budget ability-budget--spent' : 'ability-budget'}
                        title="Uses left until a rest"
                      >
                        {use.perRestRemaining}/{use.perRestMax} rest
                      </span>
                    )}
                    {use && use.perTurnMax !== null && (
                      <span
                        className={usedThisTurn ? 'ability-budget ability-budget--spent' : 'ability-budget'}
                        title="Uses left this turn"
                      >
                        {use.perTurnRemaining}/{use.perTurnMax} turn
                      </span>
                    )}
                    {kind !== 'passive' && (
                      <button
                        className="btn btn--gold ability-use"
                        title={useTitle}
                        onClick={() =>
                          void doUseAbility(entry.id, entry.targetEffect ? effectiveAbilityTarget : undefined)
                        }
                        disabled={acting || outOfUses || usedThisTurn}
                      >
                        Use
                      </button>
                    )}
                  </div>
                  {expanded && <div className="ability-desc">{abilityText(entry, snapshot.level)}</div>}
                  {short && !outOfUses && !usedThisTurn && (
                    <div className="ability-short-note">Not enough resources right now — highlighted costs exceed what you have.</div>
                  )}
                </div>
              );
            })}
          </div>
        );
      })}

      {custom.length > 0 && (
        <div className="ability-group">
          <h3 className="skills-group-title">
            <span>Custom — pending rulings</span>
          </h3>
          {custom.map((entry) => {
            const apCost = entry.apCost ?? 0;
            const short = apCost > 0 && apCost > snapshot.ap.current;
            const customKey = `custom:${entry.name}`;
            const expanded = expandedIds.has(customKey);
            return (
              <div className={expanded ? 'ability-row ability-row--open' : 'ability-row'} key={entry.name}>
                <div className="ability-row-head">
                  <button
                    className="ability-name ability-name--toggle"
                    title={expanded ? 'Collapse' : entry.text}
                    onClick={() => toggleExpanded(customKey)}
                  >
                    <span className="ability-caret" aria-hidden="true">
                      {expanded ? '▾' : '▸'}
                    </span>
                    {entry.name}
                  </button>
                  <span className="ability-cost">
                    {apCost > 0 ? (
                      <span
                        className={short ? 'ability-cost-part ability-cost-part--short' : 'ability-cost-part'}
                        title={`You have ${snapshot.ap.current}`}
                      >
                        {apCost} AP
                      </span>
                    ) : (
                      'free-text'
                    )}
                  </span>
                  <button
                    className="btn btn--gold ability-use"
                    title={
                      apCost > 0
                        ? 'Spends the AP cost; the rules text lands in the log — the table adjudicates the rest'
                        : 'Prints the rules text into the log — the table adjudicates costs and outcomes'
                    }
                    onClick={() => void doUseCustomAbility(entry.name)}
                    disabled={acting}
                  >
                    Use
                  </button>
                </div>
                {(entry.cost || entry.range || entry.duration) && (
                  <div className="ability-fields">
                    {entry.cost && <span>Cost: {entry.cost}</span>}
                    {entry.range && <span>Range: {entry.range}</span>}
                    {entry.duration && <span>Duration: {entry.duration}</span>}
                  </div>
                )}
                {expanded && <div className="ability-desc">{entry.text}</div>}
                {short && (
                  <div className="ability-short-note">Not enough AP right now — the server will reject the spend.</div>
                )}
              </div>
            );
          })}
        </div>
      )}

      {lastResolution && <ResolutionLog resolution={lastResolution} onClose={clearResolution} />}
    </>
  );
}
