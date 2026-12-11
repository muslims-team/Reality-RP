import { BadRequestError } from '../utils/errors.js';
import type { CharacterAppearanceConfig, CharacterClothingConfig, CharacterClothingItem } from '../types/domain.js';

export const CENTER_SLOT_INDEX = 1;
export const TOTAL_CHARACTER_SLOTS = 3;

export const ALLOWED_NATIONALITIES: readonly string[] = [
  'Afghan', 'Albanian', 'Algerian', 'American', 'Argentine', 'Australian', 'Austrian',
  'Bangladeshi', 'Belgian', 'Bolivian', 'Bosnian', 'Brazilian', 'British', 'Bulgarian',
  'Cambodian', 'Canadian', 'Chilean', 'Chinese', 'Colombian', 'Costa Rican', 'Croatian',
  'Cuban', 'Czech', 'Danish', 'Dominican', 'Dutch', 'Ecuadorian', 'Egyptian', 'Emirati',
  'Estonian', 'Ethiopian', 'Filipino', 'Finnish', 'French', 'Georgian', 'German', 'Ghanaian',
  'Greek', 'Guatemalan', 'Honduran', 'Hungarian', 'Icelandic', 'Indian', 'Indonesian',
  'Iranian', 'Iraqi', 'Irish', 'Israeli', 'Italian', 'Jamaican', 'Japanese', 'Jordanian',
  'Kazakh', 'Kenyan', 'Kuwaiti', 'Latvian', 'Lebanese', 'Lithuanian', 'Malaysian', 'Mexican',
  'Moroccan', 'Nepalese', 'New Zealander', 'Nigerian', 'Norwegian', 'Pakistani', 'Panamanian',
  'Peruvian', 'Polish', 'Portuguese', 'Puerto Rican', 'Qatari', 'Romanian', 'Russian',
  'Saudi', 'Scottish', 'Serbian', 'Singaporean', 'Slovak', 'Slovenian', 'South African',
  'South Korean', 'Spanish', 'Sri Lankan', 'Swedish', 'Swiss', 'Syrian', 'Taiwanese',
  'Thai', 'Tunisian', 'Turkish', 'Ukrainian', 'Uruguayan', 'Venezuelan', 'Vietnamese', 'Welsh',
];

const NATIONALITY_LOOKUP = new Map(ALLOWED_NATIONALITIES.map((n) => [n.toLowerCase(), n]));

export const CLOTHING_CATEGORIES = [
  'tshirt',
  'hoodie',
  'jacket',
  'pants',
  'shorts',
  'shoes',
  'accessories',
] as const;

export type ClothingCategoryKey = (typeof CLOTHING_CATEGORIES)[number];

export interface ClothingItemRule {
  id: string;
  colors: readonly string[];
}

export const CLOTHING_RULES: Record<ClothingCategoryKey, readonly ClothingItemRule[]> = {
  tshirt: [
    { id: 'none', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'classic_tee', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'vneck_stripe', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'pocket_crew', colors: ['black', 'red', 'blue', 'white', 'gray'] },
  ],
  hoodie: [
    { id: 'none', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'pullover_hoodie', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'zip_hoodie', colors: ['black', 'red', 'blue', 'white', 'gray'] },
  ],
  jacket: [
    { id: 'none', colors: ['black', 'red', 'blue', 'white', 'gray', 'brown', 'navy'] },
    { id: 'bomber_jacket', colors: ['black', 'red', 'blue', 'white', 'gray', 'navy'] },
    { id: 'denim_jacket', colors: ['blue', 'black', 'gray', 'navy', 'white'] },
    { id: 'leather_jacket', colors: ['black', 'brown', 'red', 'gray'] },
  ],
  pants: [
    { id: 'none', colors: ['black', 'blue', 'gray', 'navy', 'khaki', 'white'] },
    { id: 'slim_jeans', colors: ['blue', 'black', 'gray', 'navy', 'white'] },
    { id: 'cargo_pants', colors: ['black', 'gray', 'khaki', 'navy'] },
    { id: 'chinos', colors: ['khaki', 'black', 'navy', 'gray', 'white'] },
  ],
  shorts: [
    { id: 'none', colors: ['black', 'red', 'blue', 'white', 'gray', 'khaki'] },
    { id: 'athletic_shorts', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'chino_shorts', colors: ['khaki', 'black', 'navy', 'gray', 'white'] },
  ],
  shoes: [
    { id: 'none', colors: ['black', 'red', 'blue', 'white', 'gray', 'brown'] },
    { id: 'street_sneakers', colors: ['white', 'black', 'red', 'blue', 'gray'] },
    { id: 'combat_boots', colors: ['black', 'brown', 'gray'] },
    { id: 'running_shoes', colors: ['blue', 'red', 'black', 'white', 'gray'] },
  ],
  accessories: [
    { id: 'none', colors: ['black', 'red', 'blue', 'white', 'gray', 'gold', 'silver'] },
    { id: 'baseball_cap', colors: ['black', 'red', 'blue', 'white', 'gray'] },
    { id: 'aviator_shades', colors: ['black', 'gold', 'silver', 'blue'] },
    { id: 'wristwatch', colors: ['silver', 'gold', 'black', 'gray'] },
    { id: 'gold_chain', colors: ['gold', 'silver'] },
  ],
};

export const SKIN_TONES = ['pale', 'fair', 'medium', 'olive', 'tan', 'brown', 'dark'] as const;
export const HAIR_STYLES = [
  'short_fade',
  'messy_crop',
  'side_part',
  'long_wavy',
  'bob_cut',
  'ponytail',
  'buzz_cut',
] as const;
export const HAIR_COLORS = ['black', 'dark_brown', 'chestnut', 'blonde', 'auburn', 'gray', 'white'] as const;
export const EYE_COLORS = ['brown', 'blue', 'green', 'hazel', 'gray', 'amber'] as const;

const DAYS_IN_MONTH: Record<number, number> = {
  1: 31,
  2: 29,
  3: 31,
  4: 30,
  5: 31,
  6: 30,
  7: 31,
  8: 31,
  9: 30,
  10: 31,
  11: 30,
  12: 31,
};

const NAME_PATTERN = /^[A-Za-zÀ-ÖØ-öø-ÿ][A-Za-zÀ-ÖØ-öø-ÿ'-]{1,23}$/;

export function normalizeAndValidateName(raw: string, fieldLabel: string): string {
  const cleaned = raw.trim().replace(/\s+/g, ' ');
  if (cleaned.length < 2 || cleaned.length > 24) {
    throw new BadRequestError(`${fieldLabel} must be between 2 and 24 characters.`, 'INVALID_CHARACTER_NAME');
  }
  if (!NAME_PATTERN.test(cleaned)) {
    throw new BadRequestError(
      `${fieldLabel} may only contain letters, hyphens, and apostrophes (no numbers or symbols).`,
      'INVALID_CHARACTER_NAME'
    );
  }
  return cleaned.charAt(0).toUpperCase() + cleaned.slice(1);
}

export function validateAge(age: number): number {
  if (!Number.isSafeInteger(age) || age < 18 || age > 99) {
    throw new BadRequestError('Age must be an integer between 18 and 99.', 'INVALID_AGE');
  }
  return age;
}

export function validateGender(raw: string): 'male' | 'female' {
  const normalized = raw.trim().toLowerCase();
  if (normalized !== 'male' && normalized !== 'female') {
    throw new BadRequestError('Gender must be male or female.', 'INVALID_GENDER');
  }
  return normalized;
}

export function validateNationality(raw: string): string {
  const clean = raw.trim().toLowerCase();
  const canonical = NATIONALITY_LOOKUP.get(clean);
  if (!canonical) {
    throw new BadRequestError('Please select a valid nationality from the list.', 'INVALID_NATIONALITY');
  }
  return canonical;
}

export function validateBirthDate(month: number, day: number): { birthMonth: number; birthDay: number } {
  if (!Number.isSafeInteger(month) || month < 1 || month > 12) {
    throw new BadRequestError('Birth month must be between 1 and 12.', 'INVALID_BIRTH_DATE');
  }
  const maxDay = DAYS_IN_MONTH[month];
  if (!Number.isSafeInteger(day) || day < 1 || day > maxDay) {
    throw new BadRequestError(`Birth day must be between 1 and ${maxDay} for month ${month}.`, 'INVALID_BIRTH_DATE');
  }
  return { birthMonth: month, birthDay: day };
}

export function validateAppearance(raw: Partial<CharacterAppearanceConfig> | undefined): CharacterAppearanceConfig {
  const modelType = raw?.modelType === 'slim' ? 'slim' : 'classic';
  const skinTone = (raw?.skinTone ?? 'medium').trim().toLowerCase();
  const hairStyle = (raw?.hairStyle ?? 'short_fade').trim().toLowerCase();
  const hairColor = (raw?.hairColor ?? 'dark_brown').trim().toLowerCase();
  const eyeColor = (raw?.eyeColor ?? 'brown').trim().toLowerCase();

  if (!SKIN_TONES.includes(skinTone as (typeof SKIN_TONES)[number])) {
    throw new BadRequestError(`Invalid skin tone: ${skinTone}`, 'INVALID_APPEARANCE');
  }
  if (!HAIR_STYLES.includes(hairStyle as (typeof HAIR_STYLES)[number])) {
    throw new BadRequestError(`Invalid hair style: ${hairStyle}`, 'INVALID_APPEARANCE');
  }
  if (!HAIR_COLORS.includes(hairColor as (typeof HAIR_COLORS)[number])) {
    throw new BadRequestError(`Invalid hair color: ${hairColor}`, 'INVALID_APPEARANCE');
  }
  if (!EYE_COLORS.includes(eyeColor as (typeof EYE_COLORS)[number])) {
    throw new BadRequestError(`Invalid eye color: ${eyeColor}`, 'INVALID_APPEARANCE');
  }

  return { modelType, skinTone, hairStyle, hairColor, eyeColor };
}

function validateClothingCategory(
  category: ClothingCategoryKey,
  item: Partial<CharacterClothingItem> | undefined
): CharacterClothingItem {
  const rules = CLOTHING_RULES[category];
  const id = (item?.id ?? 'none').trim().toLowerCase();
  const rule = rules.find((r) => r.id === id);
  if (!rule) {
    throw new BadRequestError(`Invalid ${category} item: ${id}`, 'INVALID_CLOTHING');
  }
  const color = (item?.color ?? rule.colors[0]).trim().toLowerCase();
  if (!rule.colors.includes(color)) {
    throw new BadRequestError(`Invalid color "${color}" for ${category} item "${id}"`, 'INVALID_CLOTHING_COLOR');
  }
  return { id, color };
}

export function validateClothing(raw: Partial<CharacterClothingConfig> | undefined): CharacterClothingConfig {
  return {
    tshirt: validateClothingCategory('tshirt', raw?.tshirt),
    hoodie: validateClothingCategory('hoodie', raw?.hoodie),
    jacket: validateClothingCategory('jacket', raw?.jacket),
    pants: validateClothingCategory('pants', raw?.pants),
    shorts: validateClothingCategory('shorts', raw?.shorts),
    shoes: validateClothingCategory('shoes', raw?.shoes),
    accessories: validateClothingCategory('accessories', raw?.accessories),
  };
}
