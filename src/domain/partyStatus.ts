/**
 * Health status by the game's condition terms (effects.json conditionTerms): injured at 50% HP
 * and below, severely injured below 10%. Players see this, never exact HP.
 */
export function injuryLabel(current: number, max: number): 'Healthy' | 'Injured' | 'Severely Injured' | 'Down' {
  if (current <= 0) return 'Down';
  if (max <= 0) return 'Healthy';
  if (current < 0.1 * max) return 'Severely Injured';
  if (current <= 0.5 * max) return 'Injured';
  return 'Healthy';
}

/** What players see of a monster: only the health status, nothing while healthy or dead (the skull marks dead). */
export function monsterHealthLabel(current: number, max: number): '' | 'Injured' | 'Severely Injured' {
  const label = injuryLabel(current, max);
  return label === 'Injured' || label === 'Severely Injured' ? label : '';
}
