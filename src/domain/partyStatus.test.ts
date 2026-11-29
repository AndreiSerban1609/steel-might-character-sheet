import { describe, expect, it } from 'vitest';
import { injuryLabel } from './partyStatus';

describe('injuryLabel', () => {
  it('buckets HP into coarse labels', () => {
    expect(injuryLabel(40, 40)).toBe('Healthy');
    expect(injuryLabel(39, 40)).toBe('Injured');
    expect(injuryLabel(20, 40)).toBe('Bloodied');
    expect(injuryLabel(10, 40)).toBe('Critical');
    expect(injuryLabel(0, 40)).toBe('Down');
  });
});
