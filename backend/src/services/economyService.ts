import crypto from 'node:crypto';
import type { Database, DbExecutor } from '../db/client.js';
import { isUuidLike, normalizeUuid } from '../utils/crypto.js';
import { BadRequestError, ForbiddenError, NotFoundError } from '../utils/errors.js';
import type { ActivityService } from './activityService.js';

export interface EconomyBalance {
  uuid: string;
  username: string;
  characterId: string | null;
  walletCents: number;
  bankCents: number;
  economyUpdatedAt: string | null;
}

interface PlayerEconomyRow {
  uuid: string;
  username: string;
  active_character_id?: string | null;
  wallet_cents: number | string;
  bank_cents: number | string;
  economy_initialized: number;
  economy_updated_at: string | null;
}

interface CharacterEconomyRow {
  id: string;
  player_uuid: string;
  wallet_cents: number | string;
  bank_cents: number | string;
  economy_initialized: number;
  economy_updated_at: string | null;
}

function toBalance(row: PlayerEconomyRow, characterId: string | null = null): EconomyBalance {
  return {
    uuid: row.uuid,
    username: row.username,
    characterId,
    walletCents: Number(row.wallet_cents ?? 0),
    bankCents: Number(row.bank_cents ?? 0),
    economyUpdatedAt: row.economy_updated_at ?? null,
  };
}

function toCharBalance(uuid: string, username: string, row: CharacterEconomyRow): EconomyBalance {
  return {
    uuid,
    username,
    characterId: row.id,
    walletCents: Number(row.wallet_cents ?? 0),
    bankCents: Number(row.bank_cents ?? 0),
    economyUpdatedAt: row.economy_updated_at ?? null,
  };
}

export class EconomyService {
  constructor(
    private readonly db: Database,
    private readonly activity: ActivityService
  ) {}

  async syncOrInitAccount(input: {
    uuid: string;
    username: string;
    characterId?: string;
    startingWalletCents?: number;
    startingBankCents?: number;
  }): Promise<EconomyBalance> {
    const uuid = normalizeUuid(input.uuid);
    const now = new Date().toISOString();
    const startWallet = Math.max(0, Math.floor(input.startingWalletCents ?? 0));
    const startBank = Math.max(0, Math.floor(input.startingBankCents ?? 0));

    return this.db.transaction(async (tx) => {
      const charRow = await this.resolveCharacterForWrite(tx, uuid, input.characterId);
      if (charRow) {
        if (!charRow.economy_initialized) {
          await tx.execute(
            `UPDATE characters
             SET wallet_cents = wallet_cents + ?,
                 bank_cents = bank_cents + ?,
                 economy_initialized = 1,
                 economy_updated_at = ?,
                 updated_at = ?
             WHERE id = ? AND economy_initialized = 0`,
            [startWallet, startBank, now, now, charRow.id]
          );
        }
        const freshChar = (await tx.queryOne<CharacterEconomyRow>(
          'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
          [charRow.id]
        ))!;
        return toCharBalance(uuid, input.username, freshChar);
      }

      const existing = await tx.queryOne<PlayerEconomyRow>(
        'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
        [uuid]
      );

      if (!existing) {
        await tx.execute(
          `INSERT INTO players (
            uuid, username, first_join, last_seen, is_online, updated_at,
            wallet_cents, bank_cents, economy_initialized, economy_updated_at
          ) VALUES (?, ?, ?, ?, 0, ?, ?, ?, 1, ?)`,
          [uuid, input.username, now, now, now, startWallet, startBank, now]
        );
        return {
          uuid,
          username: input.username,
          characterId: null,
          walletCents: startWallet,
          bankCents: startBank,
          economyUpdatedAt: now,
        };
      }

      if (!existing.economy_initialized) {
        await tx.execute(
          `UPDATE players
           SET username = ?,
               wallet_cents = wallet_cents + ?,
               bank_cents = bank_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE uuid = ? AND economy_initialized = 0`,
          [input.username, startWallet, startBank, now, now, uuid]
        );
      } else if (existing.username !== input.username) {
        await tx.execute('UPDATE players SET username = ?, updated_at = ? WHERE uuid = ?', [
          input.username,
          now,
          uuid,
        ]);
      }

      const fresh = (await tx.queryOne<PlayerEconomyRow>(
        'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
        [uuid]
      ))!;
      return toBalance(fresh);
    });
  }

  async getBalance(uuidRaw: string, characterId?: string): Promise<EconomyBalance> {
    const uuid = normalizeUuid(uuidRaw);
    if (characterId) {
      const charRow = await this.db.queryOne<CharacterEconomyRow>(
        'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
        [characterId]
      );
      if (!charRow) throw new NotFoundError('Character not found', 'CHARACTER_NOT_FOUND');
      if (charRow.player_uuid !== uuid) throw new ForbiddenError('Character ownership mismatch', 'CHARACTER_OWNERSHIP_DENIED');
      const playerRow = await this.db.queryOne<{ username: string }>('SELECT username FROM players WHERE uuid = ?', [uuid]);
      return toCharBalance(uuid, playerRow?.username ?? uuid, charRow);
    }

    const row = await this.db.queryOne<PlayerEconomyRow>(
      'SELECT uuid, username, active_character_id, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
      [uuid]
    );
    if (!row) {
      throw new NotFoundError('Player economy record not found', 'PLAYER_NOT_FOUND');
    }
    if (row.active_character_id) {
      const charRow = await this.db.queryOne<CharacterEconomyRow>(
        'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ? AND player_uuid = ?',
        [row.active_character_id, uuid]
      );
      if (charRow) {
        return toCharBalance(uuid, row.username, charRow);
      }
    }
    return toBalance(row);
  }

  async deposit(input: {
    uuid: string;
    username: string;
    characterId?: string;
    amountCents: number;
    transactionId?: string;
  }) {
    const uuid = normalizeUuid(input.uuid);
    const amountCents = this.validateAmountCents(input.amountCents);
    const now = new Date().toISOString();

    const result = await this.db.transaction(async (tx) => {
      if (input.transactionId) {
        const dup = await this.findIdempotentTx(tx, input.transactionId, uuid, input.username, input.characterId);
        if (dup) {
          return { ...dup, duplicate: true };
        }
      }

      await this.ensurePlayer(tx, uuid, input.username, now);
      const charRow = await this.resolveCharacterForWrite(tx, uuid, input.characterId);

      let bal: EconomyBalance;
      if (charRow) {
        const updated = await tx.execute(
          `UPDATE characters
           SET wallet_cents = wallet_cents - ?,
               bank_cents = bank_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE id = ? AND player_uuid = ? AND wallet_cents >= ?`,
          [amountCents, amountCents, now, now, charRow.id, uuid, amountCents]
        );
        if (updated.changes === 0) {
          throw new BadRequestError('Insufficient funds in wallet.', 'INSUFFICIENT_FUNDS');
        }
        const freshChar = (await tx.queryOne<CharacterEconomyRow>(
          'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
          [charRow.id]
        ))!;
        bal = toCharBalance(uuid, input.username, freshChar);
      } else {
        const updated = await tx.execute(
          `UPDATE players
           SET username = ?,
               wallet_cents = wallet_cents - ?,
               bank_cents = bank_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE uuid = ? AND wallet_cents >= ?`,
          [input.username, amountCents, amountCents, now, now, uuid, amountCents]
        );
        if (updated.changes === 0) {
          throw new BadRequestError('Insufficient funds in wallet.', 'INSUFFICIENT_FUNDS');
        }
        const row = (await tx.queryOne<PlayerEconomyRow>(
          'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
          [uuid]
        ))!;
        bal = toBalance(row);
      }

      await tx.execute(
        `INSERT INTO economy_transactions (
          id, idempotency_key, tx_type, actor_uuid, target_uuid, character_id, amount_cents, wallet_after_cents, bank_after_cents, note, created_at
        ) VALUES (?, ?, 'deposit', ?, NULL, ?, ?, ?, ?, 'Wallet to bank deposit', ?)`,
        [
          crypto.randomUUID(),
          input.transactionId ?? null,
          uuid,
          bal.characterId,
          amountCents,
          bal.walletCents,
          bal.bankCents,
          now,
        ]
      );

      return { ...bal, amountCents, transactionId: input.transactionId ?? null, duplicate: false };
    });

    if (!result.duplicate) {
      await this.activity.log({
        source: 'plugin',
        eventType: 'economy_deposit',
        message: `${input.username} deposited ${(amountCents / 100).toFixed(2)} to bank`,
        metadata: { uuid, characterId: result.characterId, amountCents },
      });
    }

    return result;
  }

  async withdraw(input: {
    uuid: string;
    username: string;
    characterId?: string;
    amountCents: number;
    transactionId?: string;
  }) {
    const uuid = normalizeUuid(input.uuid);
    const amountCents = this.validateAmountCents(input.amountCents);
    const now = new Date().toISOString();

    const result = await this.db.transaction(async (tx) => {
      if (input.transactionId) {
        const dup = await this.findIdempotentTx(tx, input.transactionId, uuid, input.username, input.characterId);
        if (dup) {
          return { ...dup, duplicate: true };
        }
      }

      await this.ensurePlayer(tx, uuid, input.username, now);
      const charRow = await this.resolveCharacterForWrite(tx, uuid, input.characterId);

      let bal: EconomyBalance;
      if (charRow) {
        const updated = await tx.execute(
          `UPDATE characters
           SET bank_cents = bank_cents - ?,
               wallet_cents = wallet_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE id = ? AND player_uuid = ? AND bank_cents >= ?`,
          [amountCents, amountCents, now, now, charRow.id, uuid, amountCents]
        );
        if (updated.changes === 0) {
          throw new BadRequestError('Insufficient funds in bank.', 'INSUFFICIENT_FUNDS');
        }
        const freshChar = (await tx.queryOne<CharacterEconomyRow>(
          'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
          [charRow.id]
        ))!;
        bal = toCharBalance(uuid, input.username, freshChar);
      } else {
        const updated = await tx.execute(
          `UPDATE players
           SET username = ?,
               bank_cents = bank_cents - ?,
               wallet_cents = wallet_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE uuid = ? AND bank_cents >= ?`,
          [input.username, amountCents, amountCents, now, now, uuid, amountCents]
        );
        if (updated.changes === 0) {
          throw new BadRequestError('Insufficient funds in bank.', 'INSUFFICIENT_FUNDS');
        }
        const row = (await tx.queryOne<PlayerEconomyRow>(
          'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
          [uuid]
        ))!;
        bal = toBalance(row);
      }

      await tx.execute(
        `INSERT INTO economy_transactions (
          id, idempotency_key, tx_type, actor_uuid, target_uuid, character_id, amount_cents, wallet_after_cents, bank_after_cents, note, created_at
        ) VALUES (?, ?, 'withdraw', ?, NULL, ?, ?, ?, ?, 'Bank to wallet withdrawal', ?)`,
        [
          crypto.randomUUID(),
          input.transactionId ?? null,
          uuid,
          bal.characterId,
          amountCents,
          bal.walletCents,
          bal.bankCents,
          now,
        ]
      );

      return { ...bal, amountCents, transactionId: input.transactionId ?? null, duplicate: false };
    });

    if (!result.duplicate) {
      await this.activity.log({
        source: 'plugin',
        eventType: 'economy_withdraw',
        message: `${input.username} withdrew ${(amountCents / 100).toFixed(2)} from bank`,
        metadata: { uuid, characterId: result.characterId, amountCents },
      });
    }

    return result;
  }

  async pay(input: {
    fromUuid: string;
    fromUsername: string;
    fromCharacterId?: string;
    targetIdentifier: string;
    amountCents: number;
    transactionId?: string;
  }) {
    const senderUuid = normalizeUuid(input.fromUuid);
    const amountCents = this.validateAmountCents(input.amountCents);
    const targetClean = input.targetIdentifier.trim();
    if (!targetClean) {
      throw new BadRequestError('Target player is required.', 'INVALID_TARGET');
    }

    const now = new Date().toISOString();

    const result = await this.db.transaction(async (tx) => {
      const targetRow = isUuidLike(targetClean)
        ? await tx.queryOne<PlayerEconomyRow>(
            'SELECT uuid, username, active_character_id, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
            [normalizeUuid(targetClean)]
          )
        : await tx.queryOne<PlayerEconomyRow>(
            'SELECT uuid, username, active_character_id, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE LOWER(username) = LOWER(?)',
            [targetClean]
          );

      if (!targetRow) {
        throw new NotFoundError(`Player "${targetClean}" has never joined the server.`, 'PLAYER_NOT_FOUND');
      }

      if (targetRow.uuid === senderUuid) {
        throw new BadRequestError('You cannot pay yourself.', 'SELF_PAYMENT');
      }

      await this.ensurePlayer(tx, senderUuid, input.fromUsername, now);
      const senderChar = await this.resolveCharacterForWrite(tx, senderUuid, input.fromCharacterId);
      const targetChar = targetRow.active_character_id
        ? await tx.queryOne<CharacterEconomyRow>(
            'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ? AND player_uuid = ?',
            [targetRow.active_character_id, targetRow.uuid]
          )
        : null;

      if (input.transactionId) {
        const existingTx = await tx.queryOne<{ id: string }>(
          'SELECT id FROM economy_transactions WHERE idempotency_key = ?',
          [input.transactionId]
        );
        if (existingTx) {
          const senderNow = senderChar
            ? toCharBalance(
                senderUuid,
                input.fromUsername,
                (await tx.queryOne<CharacterEconomyRow>(
                  'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
                  [senderChar.id]
                ))!
              )
            : toBalance(
                (await tx.queryOne<PlayerEconomyRow>(
                  'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
                  [senderUuid]
                ))!
              );
          const targetNow = targetChar
            ? toCharBalance(
                targetRow.uuid,
                targetRow.username,
                (await tx.queryOne<CharacterEconomyRow>(
                  'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
                  [targetChar.id]
                ))!
              )
            : toBalance(
                (await tx.queryOne<PlayerEconomyRow>(
                  'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
                  [targetRow.uuid]
                ))!
              );
          return {
            sender: senderNow,
            recipient: targetNow,
            amountCents,
            transactionId: input.transactionId,
            duplicate: true,
          };
        }
      }

      if (senderChar) {
        const deducted = await tx.execute(
          `UPDATE characters
           SET wallet_cents = wallet_cents - ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE id = ? AND player_uuid = ? AND wallet_cents >= ?`,
          [amountCents, now, now, senderChar.id, senderUuid, amountCents]
        );
        if (deducted.changes === 0) {
          throw new BadRequestError('Insufficient funds in wallet.', 'INSUFFICIENT_FUNDS');
        }
      } else {
        const deducted = await tx.execute(
          `UPDATE players
           SET username = ?,
               wallet_cents = wallet_cents - ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE uuid = ? AND wallet_cents >= ?`,
          [input.fromUsername, amountCents, now, now, senderUuid, amountCents]
        );
        if (deducted.changes === 0) {
          throw new BadRequestError('Insufficient funds in wallet.', 'INSUFFICIENT_FUNDS');
        }
      }

      if (targetChar) {
        await tx.execute(
          `UPDATE characters
           SET wallet_cents = wallet_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE id = ?`,
          [amountCents, now, now, targetChar.id]
        );
      } else {
        await tx.execute(
          `UPDATE players
           SET wallet_cents = wallet_cents + ?,
               economy_initialized = 1,
               economy_updated_at = ?,
               updated_at = ?
           WHERE uuid = ?`,
          [amountCents, now, now, targetRow.uuid]
        );
      }

      const senderAfter = senderChar
        ? toCharBalance(
            senderUuid,
            input.fromUsername,
            (await tx.queryOne<CharacterEconomyRow>(
              'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
              [senderChar.id]
            ))!
          )
        : toBalance(
            (await tx.queryOne<PlayerEconomyRow>(
              'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
              [senderUuid]
            ))!
          );

      const recipientAfter = targetChar
        ? toCharBalance(
            targetRow.uuid,
            targetRow.username,
            (await tx.queryOne<CharacterEconomyRow>(
              'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
              [targetChar.id]
            ))!
          )
        : toBalance(
            (await tx.queryOne<PlayerEconomyRow>(
              'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
              [targetRow.uuid]
            ))!
          );

      await tx.execute(
        `INSERT INTO economy_transactions (
          id, idempotency_key, tx_type, actor_uuid, target_uuid, character_id, amount_cents, wallet_after_cents, bank_after_cents, note, created_at
        ) VALUES (?, ?, 'pay', ?, ?, ?, ?, ?, ?, ?, ?)`,
        [
          crypto.randomUUID(),
          input.transactionId ?? null,
          senderUuid,
          recipientAfter.uuid,
          senderAfter.characterId,
          amountCents,
          senderAfter.walletCents,
          senderAfter.bankCents,
          `Payment to ${recipientAfter.username}`,
          now,
        ]
      );

      return {
        sender: senderAfter,
        recipient: recipientAfter,
        amountCents,
        transactionId: input.transactionId ?? null,
        duplicate: false,
      };
    });

    if (!result.duplicate) {
      await this.activity.log({
        source: 'plugin',
        eventType: 'economy_pay',
        message: `${result.sender.username} paid ${result.recipient.username} ${(amountCents / 100).toFixed(2)}`,
        metadata: {
          fromUuid: senderUuid,
          fromCharacterId: result.sender.characterId,
          toUuid: result.recipient.uuid,
          toCharacterId: result.recipient.characterId,
          amountCents,
        },
      });
    }

    return result;
  }

  private validateAmountCents(amountCents: number): number {
    if (!Number.isFinite(amountCents) || !Number.isSafeInteger(amountCents) || amountCents <= 0) {
      throw new BadRequestError('Amount must be greater than zero.', 'INVALID_AMOUNT');
    }
    return amountCents;
  }

  private async resolveCharacterForWrite(
    tx: DbExecutor,
    uuid: string,
    explicitCharacterId?: string
  ): Promise<CharacterEconomyRow | null> {
    if (explicitCharacterId) {
      const row = await tx.queryOne<CharacterEconomyRow>(
        'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ?',
        [explicitCharacterId]
      );
      if (!row) {
        throw new NotFoundError('Character not found.', 'CHARACTER_NOT_FOUND');
      }
      if (row.player_uuid !== uuid) {
        throw new ForbiddenError('You do not own this character.', 'CHARACTER_OWNERSHIP_DENIED');
      }
      return row;
    }

    const playerRow = await tx.queryOne<{ active_character_id: string | null }>(
      'SELECT active_character_id FROM players WHERE uuid = ?',
      [uuid]
    );
    if (!playerRow?.active_character_id) {
      return null;
    }
    return tx.queryOne<CharacterEconomyRow>(
      'SELECT id, player_uuid, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM characters WHERE id = ? AND player_uuid = ?',
      [playerRow.active_character_id, uuid]
    );
  }

  private async ensurePlayer(tx: DbExecutor, uuid: string, username: string, now: string) {
    const row = await tx.queryOne<{ uuid: string }>('SELECT uuid FROM players WHERE uuid = ?', [uuid]);
    if (!row) {
      await tx.execute(
        `INSERT INTO players (uuid, username, first_join, last_seen, is_online, updated_at, wallet_cents, bank_cents, economy_initialized)
         VALUES (?, ?, ?, ?, 1, ?, 0, 0, 1)`,
        [uuid, username, now, now, now]
      );
    }
  }

  private async findIdempotentTx(
    tx: DbExecutor,
    idempotencyKey: string,
    uuid: string,
    username: string,
    characterId?: string
  ) {
    const existing = await tx.queryOne<{ amount_cents: number | string }>(
      'SELECT amount_cents FROM economy_transactions WHERE idempotency_key = ?',
      [idempotencyKey]
    );
    if (!existing) return null;
    const charRow = await this.resolveCharacterForWrite(tx, uuid, characterId);
    if (charRow) {
      return {
        ...toCharBalance(uuid, username, charRow),
        amountCents: Number(existing.amount_cents),
        transactionId: idempotencyKey,
      };
    }
    const row = (await tx.queryOne<PlayerEconomyRow>(
      'SELECT uuid, username, wallet_cents, bank_cents, economy_initialized, economy_updated_at FROM players WHERE uuid = ?',
      [uuid]
    ))!;
    return {
      ...toBalance(row),
      amountCents: Number(existing.amount_cents),
      transactionId: idempotencyKey,
    };
  }
}
