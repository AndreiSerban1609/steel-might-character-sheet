/** Coarse injury label for the party strip (F16): players see how hurt allies are, not exact HP. */
export function injuryLabel(current: number, max: number): 'Healthy' | 'Injured' | 'Bloodied' | 'Critical' | 'Down' {
  if (current <= 0) return 'Down';
  if (max <= 0 || current >= max) return 'Healthy';
  const pct = current / max;
  if (pct <= 0.25) return 'Critical';
  if (pct <= 0.5) return 'Bloodied';
  return 'Injured';
}

/**
 * What players see of a monster's health in the turn tracker: the game's own condition terms
 * (effects.json conditionTerms — injured below 50%, severely injured below 10%), never numbers.
 */
export function monsterHealthLabel(current: number, max: number): '' | 'Injured' | 'Severely Injured' {
  if (max <= 0 || current <= 0) return ''; // dead is shown by the ☠ marker
  if (current < 0.1 * max) return 'Severely Injured';
  if (current < 0.5 * max) return 'Injured';
  return '';
}
