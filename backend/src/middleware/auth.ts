import type { NextFunction, Request, Response } from 'express';
import jwt from 'jsonwebtoken';
import type { AppEnv } from '../config/env.js';
import type { Database } from '../db/client.js';
import type { UserRecord } from '../types/domain.js';
import { timingSafeEqualStr } from '../utils/crypto.js';
import { ForbiddenError, UnauthorizedError } from '../utils/errors.js';

declare global {
  namespace Express {
    interface Request {
      user?: UserRecord;
    }
  }
}

interface JwtPayload {
  sub: string;
  tv: number;
}

export function createAuthMiddleware(db: Database, env: AppEnv) {
  const requireUser = async (req: Request, _res: Response, next: NextFunction) => {
    try {
      const authHeader = req.headers.authorization;
      const token = authHeader?.startsWith('Bearer ') ? authHeader.slice(7).trim() : null;
      if (!token) {
        return next(new UnauthorizedError('Missing authentication token'));
      }

      let decoded: JwtPayload;
      try {
        decoded = jwt.verify(token, env.JWT_SECRET) as JwtPayload;
      } catch {
        return next(new UnauthorizedError('Invalid or expired session token', 'INVALID_TOKEN'));
      }

      const user = await db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [decoded.sub]);
      if (!user || user.token_version !== decoded.tv) {
        return next(new UnauthorizedError('Session has been revoked', 'SESSION_REVOKED'));
      }

      req.user = user;
      next();
    } catch (err) {
      next(err);
    }
  };

  const requireAdmin = (req: Request, _res: Response, next: NextFunction) => {
    if (!req.user) {
      return next(new UnauthorizedError());
    }
    if (req.user.role !== 'admin') {
      return next(new ForbiddenError('Administrator privileges required'));
    }
    next();
  };

  const requirePluginKey = (req: Request, _res: Response, next: NextFunction) => {
    const key = String(req.headers['x-plugin-key'] || '');
    if (!key || !timingSafeEqualStr(key, env.PLUGIN_API_KEY)) {
      return next(new UnauthorizedError('Invalid plugin API key', 'INVALID_PLUGIN_KEY'));
    }
    next();
  };

  const requireBotKey = (req: Request, _res: Response, next: NextFunction) => {
    const key = String(req.headers['x-bot-key'] || '');
    if (!key || !timingSafeEqualStr(key, env.BOT_API_KEY)) {
      return next(new UnauthorizedError('Invalid bot API key', 'INVALID_BOT_KEY'));
    }
    next();
  };

  return { requireUser, requireAdmin, requirePluginKey, requireBotKey };
}
