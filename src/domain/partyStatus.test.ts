import { describe, expect, it } from 'vitest';
import { injuryLabel, monsterHealthLabel } from './partyStatus';

describe('injuryLabel', () => {
  it('buckets HP into coarse labels', () => {
    expect(injuryLabel(40, 40)).toBe('Healthy');
    expect(injuryLabel(21, 40)).toBe('Healthy');
    expect(injuryLabel(20, 40)).toBe('Injured');
    expect(injuryLabel(3, 40)).toBe('Severely Injured');
    expect(injuryLabel(0, 40)).toBe('Down');
  });
});

describe('monsterHealthLabel', () => {
  it('shows players only the condition terms, never numbers', () => {
    expect(monsterHealthLabel(18, 18)).toBe('');
    expect(monsterHealthLabel(10, 18)).toBe('');
    expect(monsterHealthLabel(9, 18)).toBe('Injured');
    expect(monsterHealthLabel(8, 18)).toBe('Injured');
    expect(monsterHealthLabel(1, 18)).toBe('Severely Injured');
    expect(monsterHealthLabel(0, 18)).toBe('');
  });
});
