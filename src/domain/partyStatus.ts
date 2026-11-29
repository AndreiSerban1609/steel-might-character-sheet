/** Coarse injury label for the party strip (F16): players see how hurt allies are, not exact HP. */
export function injuryLabel(current: number, max: number): 'Healthy' | 'Injured' | 'Bloodied' | 'Critical' | 'Down' {
  if (current <= 0) return 'Down';
  if (max <= 0 || current >= max) return 'Healthy';
  const pct = current / max;
  if (pct <= 0.25) return 'Critical';
  if (pct <= 0.5) return 'Bloodied';
  return 'Injured';
}
