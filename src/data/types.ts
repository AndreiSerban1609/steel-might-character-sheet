// ── Shared Enums ──

export type PhysicalDamageType = 'slashing' | 'piercing' | 'crushing';
export type MagicalDamageType =
  | 'shadow' | 'light' | 'fire' | 'ice' | 'lightning'
  | 'poison' | 'thunder' | 'psychic' | 'spectral' | 'pure' | 'force';
export type DamageType = PhysicalDamageType | MagicalDamageType | 'true';

export type AbilityScore = 'str' | 'dex' | 'const' | 'int' | 'wis' | 'will' | 'cha';
export type CasterType = 'major' | 'minor' | 'none';
export type SpellComponent = 'V' | 'S' | 'W';
export type ArmorType = 'light' | 'medium' | 'heavy' | 'shield';
export type CasterWeaponType = 'spellbook' | 'orb' | 'wand' | 'staff';

// ── Damage / Healing Formulas ──

export interface DiceFormula {
  modMultiplier: number;
  flat: number;
  dice: string; // e.g. "1d8", "2d6"
}

// ── Effects ──

export interface CorrodeApplication {
  order: number;
  effect: string;
  value?: number;
  duration: string;
}

export interface NegativeEffect {
  id: string;
  name: string;
  stackBased: boolean;
  multiInstance: boolean;
  applicationBased?: boolean;
  maxApplications?: number;
  applications?: CorrodeApplication[];
  composedOf?: string[];
  damageType?: DamageType;
  timing?: 'startOfTurn' | 'endOfTurn';
  standUpBaseCost?: number;
  additionalCostPerStack?: number;
  description: string;
}

export interface PositiveEffect {
  id: string;
  name: string;
  hasValue: boolean;
  timing?: 'startOfTurn' | 'endOfTurn';
  description: string;
}

export interface ConditionTerm {
  threshold: number;
  comparison: 'below';
}

export interface EffectsData {
  negative: NegativeEffect[];
  positive: PositiveEffect[];
  conditionTerms: Record<string, ConditionTerm>;
}

// ── Weapons ──

export interface WeaponProperty {
  id: string;
  description: string;
  hasRange?: boolean;
  hasApCost?: boolean;
  defaultRange?: number;
}

export interface Weapon {
  id: string;
  name: string;
  damage: DiceFormula;
  damageType: DamageType;
  scaling: number;
  stat: AbilityScore[];
  properties: string[];
  propertyDetails?: Record<string, string | number>;
  inventorySpace: number;
  apCost: number;
  proficientClasses: string[];
  priceTier: string;
}

// ── Armor ──

export interface ArmorAC {
  base: number;
  dexMod: boolean;
  dexMultiplier?: number;
  isBonus?: boolean;
}

export interface Armor {
  id: string;
  name: string;
  type: ArmorType;
  ac: ArmorAC;
  pa: number;
  ma: number;
  paScaling: number;
  maScaling: number;
  acBonusLevels: number[];
  acBonusPerLevel: number;
  properties: string[];
  proficientClasses: string[];
  priceTier: string;
}

// ── Pricing ──

export interface PricingTier {
  description: string;
  prices: number[]; // 20 entries, in coppers
}

export interface UpgradeKitRules {
  description: string;
  costTier: string;
  costDivisor: number;
  checkDC: { base: number; perLevel: number };
  inventorySpace: number;
}

// Money is ONE generic gold currency (Game Owner 2026-07-06) — every price below
// and in the item catalogs is already in it; there are no denominations.
export interface PricingData {
  tiers: Record<string, PricingTier>;
  upgradeKit: UpgradeKitRules;
  blacksmithUpgrade: { description: string; surchargePercent: number };
  silveringMultiplier: number;
  sellbackRatio: number;
}

// ── Skills ──

export interface Skill {
  id: string;
  name: string;
  ability: AbilityScore;
}

// ── Consumables ──

export interface HealingPotionSize {
  id: string;
  name: string;
  healPerLevel: number;
  apCost: number;
  inventorySpace: number;
}

export interface MagicShopItem {
  id: string;
  name: string;
  price: number;
  inventorySpace: number;
  slot?: string;
  apCost?: number;
  usesPerLongRest?: number;
  charges?: number | null;
  description: string;
}

export interface Scroll {
  id: string;
  name: string;
  spellLevel: number;
  casterType: CasterType;
  minCharLevel?: number;
  price: number;
}

export interface GeneralShopItem {
  id: string;
  name: string;
  price: number;
  inventorySpace: number;
  description?: string;
}

export interface ConsumablesData {
  healingPotions: {
    sizes: HealingPotionSize[];
    pricesBySize: Record<string, number[]>;
  };
  magicShopItems: MagicShopItem[];
  scrolls: Scroll[];
  generalShop: GeneralShopItem[];
}

// ── Spellcasting System ──

export interface SpellcastingData {
  spellLevelAccess: Record<string, number[]>;
  spellsKnownProgression: Record<string, { description: string; perLevel: number[] }>;
  intModifierSpells: { description: string; minorRestrictions: string; majorRestrictions: string };
  spellComponents: SpellComponent[];
  concentrationSaveDC: { description: string };
  proficiencyProgression: number[];
  proficiencyMilestones: number[];
}

// ── Character Creation ──

export interface CharacterCreationData {
  statArray: number[];
  bonusPoints: number;
  maxBonusPerStat: number;
  statIncreaseLevels: number[];
  abilities: AbilityScore[];
  modifierFormula: string;
  hpFormula: string;
  defaultAP: { starting: number; recovery: number; maximum: number };
  standardWeaponAttackAP: number;
  movementCost: { apPerMove: number; movementPerAP: string };
  defaultSkillProficiencies: number;
  baseInitiative: string;
  stackThreshold: { player: string };
}

// ── Races ──

export interface RaceAbility {
  name: string;
  description: string;
  apCost?: number;
  duration?: string;
  consumed?: boolean;
  cooldown?: string;
}

export interface RaceSkillAbility {
  type: 'deckModification' | 'proficiency' | 'bonus';
  name: string;
  description: string;
}

export interface Race {
  id: string;
  name: string;
  replaces?: string;
  description: string;
  /** DEPRECATED (N16/N17, round 4): does NOT constrain creation — the +5 bonus may go to any stats (max 2 each). Kept only as an optional UI hint. */
  levelOneStats?: AbilityScore[];
  movementSpeed: number | null;
  senses: Record<string, number> | null;
  sizeRange: Record<string, { heightCm: number[]; weightKg: number[] }> | null;
  alignmentTendency: string | null;
  active: RaceAbility | null;
  passive: RaceAbility | null;
  skillAbility: RaceSkillAbility | null;
}

export interface RacesData {
  _note: string;
  races: Race[];
}

// ── Paths (top-level archetypes; e.g. Musician, Disciple) ──

export interface PathDef {
  id: string;
  name: string;
  description: string;
  classes: string[];
  roles: string[];
  armorProficiencies: string[];
  /** NOTE (N16): saving throws are conceptually per-class; values still sit here on the path pending the per-class data migration */
  savingThrowProficiencies: AbilityScore[];
}

// ── Classes / Specializations ──

export interface SpecializationFeat {
  name: string;
  description: string;
  apCost?: number;
  cooldown?: string;
  modifies?: string;
}

export interface SpecializationTalent {
  id: string;
  name: string;
  description: string;
}

export interface Specialization {
  id: string;
  name: string;
  active: SpecializationFeat;
  passive: SpecializationFeat;
  modification: SpecializationFeat;
  startingTalent: string;
  additionalTalents: SpecializationTalent[];
}

export interface ClassDef {
  id: string;
  name: string;
  pathId: string;
  description: string;
  specializations: Specialization[];
}

// ── Talents ──

export interface Talent {
  id: string;
  name: string;
  description: string;
  /** What the server resolves on its own for this talent; absent = the table adjudicates it. */
  automated?: string;
  /** Permanent stat modifiers (effects.json mechanic shape); `condition` limits when they apply. */
  mechanics?: { type: string; stat?: string; value?: number; override?: boolean; condition?: string }[];
  /** A skill this talent makes the character proficient in. */
  grantsProficiency?: string;
  /** A tracked counter the talent brings (once-per-rest uses). */
  pool?: { id: string; name: string; initial: number; max: number; restore: 'on-rest' | 'manual' };
}

// ── Spells ──

export interface SpellScaling {
  manaCostIncrease: number;
  damageIncrease?: DiceFormula;
  healingIncrease?: DiceFormula;
  description?: string;
}

/**
 * Spell tags (demo feedback #21, taxonomy ruled 2026-08-13). A spell carries as many as
 * apply — a fireball is `damage` + `fire` + `aoe`. Role tags describe what the spell DOES;
 * the 11 element tags mirror the damage types so "show me every ice spell" is one filter.
 * Generated by `npm run tag-spells`, which is re-runnable and idempotent.
 */
export type SpellRoleTag =
  | 'damage' | 'healing' | 'buff' | 'debuff' | 'control' | 'utility'
  | 'summon' | 'movement' | 'defense' | 'ritual' | 'aoe';

export type SpellTag = SpellRoleTag | DamageType;

export interface Spell {
  id: string;
  name: string;
  classId: string;
  level: number;
  apCost: number;
  manaCost: number;
  range: string;
  components: SpellComponent[];
  duration: string | null;
  concentration: boolean;
  channeling: boolean;
  damageType: DamageType | null;
  attackType: 'rangedSpellAttack' | 'meleeSpellAttack' | 'savingThrow' | null;
  saveStat?: AbilityScore;
  /**
   * Save outcome (Game Owner ruling 2026-08-27): a successful save means NO damage and no
   * effects, unless the description says the target still takes half — then this is true.
   * Generated by `npm run flag-half-on-save` from the description text; absent = false.
   */
  halfDamageOnSave?: boolean;
  damage?: DiceFormula;
  healing?: DiceFormula;
  effects?: string[];
  scaling?: SpellScaling;
  tags: SpellTag[];
  description: string;
}

// ── Class Abilities ──

export interface ClassAbilityOption {
  id: string;
  description: string;
}

export interface ClassAbility {
  level: number;
  name: string;
  type: 'passive' | 'active' | 'scaling' | 'choice' | 'system';
  apCost?: number;
  values?: Record<string, string | number>;
  options?: (ClassAbilityOption | string)[];
  description: string;
}

export interface ClassAbilitiesEntry {
  pathId: string;
  classId: string;
  name: string;
  hpPerLevel: number;
  casterType: CasterType;
  spellStat: AbilityScore | null;
  resourceType: string | null;
  manaPerLevel?: number;
  manaIncreases?: number[];
  /** What this caster may take instead of mana at 5/9/13/17 when it is not weapon damage. */
  manaIncreaseChoice?: string;
  resourcePerLevel?: number[];
  maxEnergy?: number;
  sacredEnergyPerLevel?: number[];
  rageScaling?: { acBonus: number[]; damageBonus: number[] };
  proficiencyChoice?: string;
  fistDamageScaling?: string;
  abilities: ClassAbility[];
}

// ── Caster Weapons ──

export interface CasterWeapon {
  id: string;
  name: string;
  type: CasterWeaponType;
  itemLevel: number;
  spellModifier: number;
  spellDamage: number;
  manaCostReduction: number;
  extraSpellsKnown: number;
  damageType: DamageType | null;
  uniqueEffect: string | null;
  wandAttack?: {
    apCost: number;
    damage: DiceFormula & { scalingPerLevel: number };
    manaRestored: string;
    autoHit: boolean;
  };
  staffAccuracy?: {
    spellAttackBonus: number;
    spellSaveDCBonus: number;
  };
  priceTier: string;
}

// ── Mounts ──

export interface Mount {
  id: string;
  name: string;
  price: number;
  carryCapacity: number;
  movementSpeed: number;
  requirements: {
    race: string;
    animalHandling: number;
    proficiency: number;
  };
  abilities: string[];
  stats: Partial<Record<AbilityScore, number>>;
}

// ── Experience ──

/**
 * One row of xp-table.json (Game Owner ruling 2026-08-27). `monsterXp`: what a slain creature
 * of this might (level when might is unset) is worth to the party before the even split.
 * `xpToNext`: LIFETIME XP at which a character of this level qualifies for the next one
 * (cumulative — assumption pending the Game Owner); null on the last row (level cap).
 */
export interface XpRow {
  level: number;
  monsterXp: number;
  xpToNext: number | null;
}
