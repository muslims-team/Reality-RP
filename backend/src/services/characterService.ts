import crypto from 'node:crypto';
import type { Database, DbExecutor } from '../db/client.js';
import type {
  CharacterAppearanceConfig,
  CharacterClothingConfig,
  CharacterGender,
  CharacterRecord,
  CharacterRpStateRecord,
  CharacterStatus,
} from '../types/domain.js';
import { normalizeUuid } from '../utils/crypto.js';
import { BadRequestError, ConflictError, ForbiddenError, NotFoundError } from '../utils/errors.js';
import type { ActivityService } from './activityService.js';
import {
  CENTER_SLOT_INDEX,
  TOTAL_CHARACTER_SLOTS,
  normalizeAndValidateName,
  validateAge,
  validateAppearance,
  validateBirthDate,
  validateClothing,
  validateGender,
  validateNationality,
} from './characterCatalog.js';

export interface PublicCharacterDto {
  characterId: string;
  playerUuid: string;
  slotIndex: number;
  firstName: string;
  lastName: string;
  fullName: string;
  age: number;
  gender: CharacterGender;
  nationality: string;
  birthMonth: number;
  birthDay: number;
  appearance: CharacterAppearanceConfig;
  clothing: CharacterClothingConfig;
  status: CharacterStatus;
  walletCents: number;
  bankCents: number;
  phoneNumber: string | null;
  identityNumber: string | null;
  createdAt: string;
  lastPlayedAt: string | null;
}

export interface CharacterSlotDto {
  slotIndex: number;
  locked: boolean;
  label: string;
  character: PublicCharacterDto | null;
}

export interface CharacterRpStateDto {
  characterId: string;
  inventory: Record<string, unknown>;
  jobs: Record<string, unknown>;
  vehicles: unknown[];
  properties: unknown[];
  phone: Record<string, unknown>;
  licenses: unknown[];
  skills: Record<string, unknown>;
  progression: Record<string, unknown>;
  history: unknown[];
  updatedAt: string;
}

function safeJsonParse<T>(raw: string, fallback: T): T {
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export function toPublicCharacter(row: CharacterRecord): PublicCharacterDto {
  return {
    characterId: row.id,
    playerUuid: row.player_uuid,
    slotIndex: Number(row.slot_index),
    firstName: row.first_name,
    lastName: row.last_name,
    fullName: `${row.first_name} ${row.last_name}`,
    age: Number(row.age),
    gender: row.gender,
    nationality: row.nationality,
    birthMonth: Number(row.birth_month),
    birthDay: Number(row.birth_day),
    appearance: safeJsonParse<CharacterAppearanceConfig>(row.appearance_json, {
      modelType: 'classic',
      skinTone: 'medium',
      hairStyle: 'short_fade',
      hairColor: 'dark_brown',
      eyeColor: 'brown',
    }),
    clothing: safeJsonParse<CharacterClothingConfig>(row.clothing_json, {
      tshirt: { id: 'none', color: 'black' },
      hoodie: { id: 'none', color: 'black' },
      jacket: { id: 'none', color: 'black' },
      pants: { id: 'none', color: 'black' },
      shorts: { id: 'none', color: 'black' },
      shoes: { id: 'none', color: 'black' },
      accessories: { id: 'none', color: 'black' },
    }),
    status: row.status,
    walletCents: Number(row.wallet_cents ?? 0),
    bankCents: Number(row.bank_cents ?? 0),
    phoneNumber: row.phone_number ?? null,
    identityNumber: row.identity_number ?? null,
    createdAt: row.created_at,
    lastPlayedAt: row.last_played_at ?? null,
  };
}

function toRpStateDto(row: CharacterRpStateRecord): CharacterRpStateDto {
  return {
    characterId: row.character_id,
    inventory: safeJsonParse<Record<string, unknown>>(row.inventory_json, {}),
    jobs: safeJsonParse<Record<string, unknown>>(row.jobs_json, {}),
    vehicles: safeJsonParse<unknown[]>(row.vehicles_json, []),
    properties: safeJsonParse<unknown[]>(row.properties_json, []),
    phone: safeJsonParse<Record<string, unknown>>(row.phone_json, {}),
    licenses: safeJsonParse<unknown[]>(row.licenses_json, []),
    skills: safeJsonParse<Record<string, unknown>>(row.skills_json, {}),
    progression: safeJsonParse<Record<string, unknown>>(row.progression_json, {}),
    history: safeJsonParse<unknown[]>(row.history_json, []),
    updatedAt: row.updated_at,
  };
}

export class CharacterService {
  constructor(
    private readonly db: Database,
    private readonly activity: ActivityService
  ) {}

  async getSelectionState(playerUuidRaw: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const rows = await this.db.query<CharacterRecord>(
      `SELECT * FROM characters WHERE player_uuid = ? ORDER BY slot_index ASC`,
      [playerUuid]
    );

    // Authoritative enforcement: only slot 1 (center) is unlocked; 0 and 2 are ALWAYS locked.
    const centerChar = rows.find((r) => Number(r.slot_index) === CENTER_SLOT_INDEX && r.status === 'active') ?? null;
    const playerRow = await this.db.queryOne<{ active_character_id: string | null }>(
      'SELECT active_character_id FROM players WHERE uuid = ?',
      [playerUuid]
    );

    const slots: CharacterSlotDto[] = [];
    for (let i = 0; i < TOTAL_CHARACTER_SLOTS; i++) {
      if (i === CENTER_SLOT_INDEX) {
        slots.push({
          slotIndex: i,
          locked: false,
          label: centerChar ? 'READY' : 'AVAILABLE',
          character: centerChar ? toPublicCharacter(centerChar) : null,
        });
      } else {
        slots.push({
          slotIndex: i,
          locked: true,
          label: 'LOCKED',
          character: null,
        });
      }
    }

    return {
      playerUuid,
      maxCharacters: 1,
      hasCharacter: Boolean(centerChar),
      activeCharacterId: centerChar ? (playerRow?.active_character_id ?? centerChar.id) : null,
      slots,
    };
  }

  async createCharacter(input: {
    playerUuid: string;
    username: string;
    slotIndex: number;
    firstName: string;
    lastName: string;
    age: number;
    gender: string;
    nationality: string;
    birthMonth: number;
    birthDay: number;
    appearance?: Partial<CharacterAppearanceConfig>;
    clothing?: Partial<CharacterClothingConfig>;
    startingWalletCents?: number;
    startingBankCents?: number;
  }): Promise<PublicCharacterDto> {
    const playerUuid = normalizeUuid(input.playerUuid);
    if (input.slotIndex !== CENTER_SLOT_INDEX) {
      throw new ForbiddenError('This character slot is permanently locked.', 'SLOT_LOCKED');
    }

    const firstName = normalizeAndValidateName(input.firstName, 'First name');
    const lastName = normalizeAndValidateName(input.lastName, 'Last name');
    const age = validateAge(input.age);
    const gender = validateGender(input.gender);
    const nationality = validateNationality(input.nationality);
    const { birthMonth, birthDay } = validateBirthDate(input.birthMonth, input.birthDay);
    const appearance = validateAppearance(input.appearance);
    const clothing = validateClothing(input.clothing);

    const startWallet = Math.max(0, Math.floor(input.startingWalletCents ?? 0));
    const startBank = Math.max(0, Math.floor(input.startingBankCents ?? 0));
    const now = new Date().toISOString();
    const characterId = crypto.randomUUID();

    const created = await this.db.transaction(async (tx) => {
      await this.ensurePlayerRow(tx, playerUuid, input.username, now);

      const existing = await tx.queryOne<{ id: string }>(
        'SELECT id FROM characters WHERE player_uuid = ? LIMIT 1',
        [playerUuid]
      );
      if (existing) {
        throw new ConflictError('You have already created your character.', 'CHARACTER_ALREADY_EXISTS');
      }

      const initialHistory = [
        {
          event: 'character_created',
          timestamp: now,
          summary: `${firstName} ${lastName} arrived in RealityRP`,
        },
      ];

      const phoneNumber = await this.generateUniquePhoneNumber(tx);
      const identityNumber = await this.generateUniqueIdentityNumber(tx);

      await tx.execute(
        `INSERT INTO characters (
          id, player_uuid, slot_index, first_name, last_name, age, gender, nationality,
          birth_month, birth_day, appearance_json, clothing_json, status,
          wallet_cents, bank_cents, economy_initialized, economy_updated_at,
          phone_number, identity_number, created_at, last_played_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'active', ?, ?, 1, ?, ?, ?, ?, NULL, ?)`,
        [
          characterId,
          playerUuid,
          CENTER_SLOT_INDEX,
          firstName,
          lastName,
          age,
          gender,
          nationality,
          birthMonth,
          birthDay,
          JSON.stringify(appearance),
          JSON.stringify(clothing),
          startWallet,
          startBank,
          now,
          phoneNumber,
          identityNumber,
          now,
          now,
        ]
      );

      await tx.execute(
        `INSERT INTO character_items (id, character_id, item_id, serial_number, metadata_json, created_at)
         VALUES (?, ?, 'identity_card', ?, ?, ?)`,
        [
          crypto.randomUUID(),
          characterId,
          identityNumber,
          JSON.stringify({ firstName, lastName, nationality, identityNumber }),
          now,
        ]
      );
      await tx.execute(
        `INSERT INTO character_items (id, character_id, item_id, serial_number, metadata_json, created_at)
         VALUES (?, ?, 'smartphone', ?, ?, ?)`,
        [
          crypto.randomUUID(),
          characterId,
          phoneNumber,
          JSON.stringify({ phoneNumber, ownerCharacterId: characterId }),
          now,
        ]
      );

      await tx.execute(
        `INSERT INTO character_rp_state (
          character_id, inventory_json, jobs_json, vehicles_json, properties_json,
          phone_json, licenses_json, skills_json, progression_json, history_json, updated_at
        ) VALUES (?, '{}', '{}', '[]', '[]', '{}', '[]', '{}', '{}', ?, ?)`,
        [characterId, JSON.stringify(initialHistory), now]
      );

      await tx.execute('UPDATE players SET active_character_id = ?, updated_at = ? WHERE uuid = ?', [
        characterId,
        now,
        playerUuid,
      ]);

      const row = (await tx.queryOne<CharacterRecord>('SELECT * FROM characters WHERE id = ?', [characterId]))!;
      return toPublicCharacter(row);
    });

    await this.activity.log({
      source: 'plugin',
      eventType: 'character_created',
      message: `${input.username} created character ${created.fullName}`,
      metadata: { playerUuid, characterId: created.characterId, nationality: created.nationality },
    });

    return created;
  }

  async selectCharacter(input: {
    playerUuid: string;
    username: string;
    characterId: string;
    slotIndex?: number;
  }): Promise<{ character: PublicCharacterDto; rpState: CharacterRpStateDto }> {
    const playerUuid = normalizeUuid(input.playerUuid);
    if (input.slotIndex !== undefined && input.slotIndex !== CENTER_SLOT_INDEX) {
      throw new ForbiddenError('This character slot is permanently locked.', 'SLOT_LOCKED');
    }

    const now = new Date().toISOString();
    return this.db.transaction(async (tx) => {
      await this.ensurePlayerRow(tx, playerUuid, input.username, now);

      const row = await tx.queryOne<CharacterRecord>('SELECT * FROM characters WHERE id = ?', [input.characterId]);
      if (!row) {
        throw new NotFoundError('Character not found.', 'CHARACTER_NOT_FOUND');
      }
      if (row.player_uuid !== playerUuid) {
        throw new ForbiddenError('You do not own this character.', 'CHARACTER_OWNERSHIP_DENIED');
      }
      if (Number(row.slot_index) !== CENTER_SLOT_INDEX) {
        throw new ForbiddenError('This character slot is permanently locked.', 'SLOT_LOCKED');
      }
      if (row.status !== 'active') {
        throw new ForbiddenError('This character is not active.', 'CHARACTER_INACTIVE');
      }

      await this.ensureIdentityAndPhoneBackfill(tx, row, now);
      await tx.execute('UPDATE characters SET last_played_at = ?, updated_at = ? WHERE id = ?', [
        now,
        now,
        row.id,
      ]);
      await tx.execute('UPDATE players SET active_character_id = ?, username = ?, updated_at = ? WHERE uuid = ?', [
        row.id,
        input.username,
        now,
        playerUuid,
      ]);

      const rpRow = await this.ensureRpStateRow(tx, row.id, now);
      const updated = (await tx.queryOne<CharacterRecord>('SELECT * FROM characters WHERE id = ?', [row.id]))!;

      return {
        character: toPublicCharacter(updated),
        rpState: toRpStateDto(rpRow),
      };
    });
  }

  async updateAppearance(input: {
    playerUuid: string;
    characterId: string;
    appearance?: Partial<CharacterAppearanceConfig>;
    clothing?: Partial<CharacterClothingConfig>;
  }): Promise<PublicCharacterDto> {
    const playerUuid = normalizeUuid(input.playerUuid);
    const now = new Date().toISOString();

    return this.db.transaction(async (tx) => {
      const row = await tx.queryOne<CharacterRecord>('SELECT * FROM characters WHERE id = ?', [input.characterId]);
      if (!row) {
        throw new NotFoundError('Character not found.', 'CHARACTER_NOT_FOUND');
      }
      if (row.player_uuid !== playerUuid) {
        throw new ForbiddenError('You do not own this character.', 'CHARACTER_OWNERSHIP_DENIED');
      }

      const nextAppearance = input.appearance
        ? validateAppearance(input.appearance)
        : toPublicCharacter(row).appearance;
      const nextClothing = input.clothing
        ? validateClothing(input.clothing)
        : toPublicCharacter(row).clothing;

      await tx.execute(
        'UPDATE characters SET appearance_json = ?, clothing_json = ?, updated_at = ? WHERE id = ?',
        [JSON.stringify(nextAppearance), JSON.stringify(nextClothing), now, row.id]
      );

      const updated = (await tx.queryOne<CharacterRecord>('SELECT * FROM characters WHERE id = ?', [row.id]))!;
      return toPublicCharacter(updated);
    });
  }

  async getActiveCharacter(playerUuidRaw: string): Promise<{
    character: PublicCharacterDto | null;
    rpState: CharacterRpStateDto | null;
  }> {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const row = await this.db.queryOne<CharacterRecord>(
      `SELECT c.*
       FROM characters c
       JOIN players p ON p.active_character_id = c.id
       WHERE p.uuid = ? AND c.player_uuid = ? AND c.slot_index = ? AND c.status = 'active'`,
      [playerUuid, playerUuid, CENTER_SLOT_INDEX]
    );
    if (!row) {
      return { character: null, rpState: null };
    }
    const rpRow = await this.db.queryOne<CharacterRpStateRecord>(
      'SELECT * FROM character_rp_state WHERE character_id = ?',
      [row.id]
    );
    return {
      character: toPublicCharacter(row),
      rpState: rpRow ? toRpStateDto(rpRow) : null,
    };
  }

  async saveRpState(input: {
    playerUuid: string;
    characterId: string;
    inventory?: Record<string, unknown>;
    jobs?: Record<string, unknown>;
    vehicles?: unknown[];
    properties?: unknown[];
    phone?: Record<string, unknown>;
    licenses?: unknown[];
    skills?: Record<string, unknown>;
    progression?: Record<string, unknown>;
    history?: unknown[];
  }): Promise<CharacterRpStateDto> {
    const playerUuid = normalizeUuid(input.playerUuid);
    const now = new Date().toISOString();

    return this.db.transaction(async (tx) => {
      const charRow = await tx.queryOne<{ id: string; player_uuid: string }>(
        'SELECT id, player_uuid FROM characters WHERE id = ?',
        [input.characterId]
      );
      if (!charRow) {
        throw new NotFoundError('Character not found.', 'CHARACTER_NOT_FOUND');
      }
      if (charRow.player_uuid !== playerUuid) {
        throw new ForbiddenError('You do not own this character.', 'CHARACTER_OWNERSHIP_DENIED');
      }

      const existing = await this.ensureRpStateRow(tx, charRow.id, now);
      const nextInventory = input.inventory !== undefined ? JSON.stringify(input.inventory) : existing.inventory_json;
      const nextJobs = input.jobs !== undefined ? JSON.stringify(input.jobs) : existing.jobs_json;
      const nextVehicles = input.vehicles !== undefined ? JSON.stringify(input.vehicles) : existing.vehicles_json;
      const nextProperties = input.properties !== undefined ? JSON.stringify(input.properties) : existing.properties_json;
      const nextPhone = input.phone !== undefined ? JSON.stringify(input.phone) : existing.phone_json;
      const nextLicenses = input.licenses !== undefined ? JSON.stringify(input.licenses) : existing.licenses_json;
      const nextSkills = input.skills !== undefined ? JSON.stringify(input.skills) : existing.skills_json;
      const nextProgression = input.progression !== undefined ? JSON.stringify(input.progression) : existing.progression_json;
      const nextHistory = input.history !== undefined ? JSON.stringify(input.history) : existing.history_json;

      await tx.execute(
        `UPDATE character_rp_state
         SET inventory_json = ?, jobs_json = ?, vehicles_json = ?, properties_json = ?,
             phone_json = ?, licenses_json = ?, skills_json = ?, progression_json = ?,
             history_json = ?, updated_at = ?
         WHERE character_id = ?`,
        [
          nextInventory,
          nextJobs,
          nextVehicles,
          nextProperties,
          nextPhone,
          nextLicenses,
          nextSkills,
          nextProgression,
          nextHistory,
          now,
          charRow.id,
        ]
      );

      const updated = (await tx.queryOne<CharacterRpStateRecord>(
        'SELECT * FROM character_rp_state WHERE character_id = ?',
        [charRow.id]
      ))!;
      return toRpStateDto(updated);
    });
  }

  private async ensureIdentityAndPhoneBackfill(tx: DbExecutor, row: CharacterRecord, now: string) {
    let phoneNumber = row.phone_number ?? null;
    let identityNumber = row.identity_number ?? null;
    if (!phoneNumber || !identityNumber) {
      if (!phoneNumber) phoneNumber = await this.generateUniquePhoneNumber(tx);
      if (!identityNumber) identityNumber = await this.generateUniqueIdentityNumber(tx);
      await tx.execute(
        'UPDATE characters SET phone_number = ?, identity_number = ?, updated_at = ? WHERE id = ?',
        [phoneNumber, identityNumber, now, row.id]
      );
    }

    const existingIdItem = await tx.queryOne<{ id: string }>(
      `SELECT id FROM character_items WHERE character_id = ? AND item_id = 'identity_card'`,
      [row.id]
    );
    if (!existingIdItem) {
      await tx.execute(
        `INSERT INTO character_items (id, character_id, item_id, serial_number, metadata_json, created_at)
         VALUES (?, ?, 'identity_card', ?, ?, ?)`,
        [
          crypto.randomUUID(),
          row.id,
          identityNumber,
          JSON.stringify({
            firstName: row.first_name,
            lastName: row.last_name,
            nationality: row.nationality,
            identityNumber,
          }),
          now,
        ]
      );
    }

    const existingPhoneItem = await tx.queryOne<{ id: string }>(
      `SELECT id FROM character_items WHERE character_id = ? AND item_id = 'smartphone'`,
      [row.id]
    );
    if (!existingPhoneItem) {
      await tx.execute(
        `INSERT INTO character_items (id, character_id, item_id, serial_number, metadata_json, created_at)
         VALUES (?, ?, 'smartphone', ?, ?, ?)`,
        [
          crypto.randomUUID(),
          row.id,
          phoneNumber,
          JSON.stringify({ phoneNumber, ownerCharacterId: row.id }),
          now,
        ]
      );
    }
  }

  private async generateUniquePhoneNumber(tx: DbExecutor): Promise<string> {
    for (let attempt = 0; attempt < 25; attempt++) {
      const n = crypto.randomInt(1000, 9999);
      const mid = crypto.randomInt(100, 999);
      const candidate = `555-${mid}-${n}`;
      const dup = await tx.queryOne<{ id: string }>(
        'SELECT id FROM characters WHERE phone_number = ?',
        [candidate]
      );
      if (!dup) return candidate;
    }
    throw new Error('Failed to generate unique phone number');
  }

  private async generateUniqueIdentityNumber(tx: DbExecutor): Promise<string> {
    const alphabet = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';
    for (let attempt = 0; attempt < 25; attempt++) {
      const bytes = crypto.randomBytes(6);
      let suffix = '';
      for (let i = 0; i < 6; i++) {
        suffix += alphabet[bytes[i] % alphabet.length];
      }
      const candidate = `RRP-${suffix}`;
      const dup = await tx.queryOne<{ id: string }>(
        'SELECT id FROM characters WHERE identity_number = ?',
        [candidate]
      );
      if (!dup) return candidate;
    }
    throw new Error('Failed to generate unique identity number');
  }

  private async ensurePlayerRow(tx: DbExecutor, uuid: string, username: string, now: string) {
    const existing = await tx.queryOne<{ uuid: string }>('SELECT uuid FROM players WHERE uuid = ?', [uuid]);
    if (!existing) {
      await tx.execute(
        `INSERT INTO players (uuid, username, first_join, last_seen, is_online, updated_at)
         VALUES (?, ?, ?, ?, 0, ?)`,
        [uuid, username, now, now, now]
      );
    } else if (username) {
      await tx.execute('UPDATE players SET username = ?, updated_at = ? WHERE uuid = ?', [username, now, uuid]);
    }
  }

  private async ensureRpStateRow(tx: DbExecutor, characterId: string, now: string): Promise<CharacterRpStateRecord> {
    const existing = await tx.queryOne<CharacterRpStateRecord>(
      'SELECT * FROM character_rp_state WHERE character_id = ?',
      [characterId]
    );
    if (existing) return existing;
    await tx.execute(
      `INSERT INTO character_rp_state (
        character_id, inventory_json, jobs_json, vehicles_json, properties_json,
        phone_json, licenses_json, skills_json, progression_json, history_json, updated_at
      ) VALUES (?, '{}', '{}', '[]', '[]', '{}', '[]', '{}', '{}', '[]', ?)`,
      [characterId, now]
    );
    return (await tx.queryOne<CharacterRpStateRecord>(
      'SELECT * FROM character_rp_state WHERE character_id = ?',
      [characterId]
    ))!;
  }
}
