/** The history list shows each action's steps (attack and damage formulas) under its headline. */
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { AuditList } from './AuditList';

afterEach(cleanup);

const entry = {
  time: '2026-12-25T10:00:00Z',
  playerId: 'p1',
  characterName: 'Barb',
  action: 'weapon-attack',
  summary: 'Greataxe → Goblin: HIT for 33 slashing',
  detail:
    "Greataxe: d20 10 + 3 (proficiency) + 3 (STR) = 16 vs Goblin's AC 13 — HIT\n" +
    'Damage: 2d12 [10, 10] + 7 + 6 (2×STR) = 33',
};

it('lists the steps of an action under its headline, and hides them on request', () => {
  const { rerender } = render(<AuditList entries={[entry]} details />);
  expect(screen.getByText('Greataxe → Goblin: HIT for 33 slashing')).toBeTruthy();
  expect(screen.getByText('Damage: 2d12 [10, 10] + 7 + 6 (2×STR) = 33')).toBeTruthy();

  rerender(<AuditList entries={[entry]} details={false} />);
  expect(screen.queryByText(/2d12/)).toBeNull();
});
