import { Router } from 'express';
import { z } from 'zod';
import type { AppEnv } from '../config/env.js';
import { validateBody } from '../middleware/validate.js';
import type { AuthService } from '../services/authService.js';

const exchangeSchema = z.object({
  code: z.string().min(8).max(200),
});

const clientStartSchema = z.object({
  callbackPort: z.number().int().min(1024).max(65535),
  username: z.string().trim().min(1).max(32).optional(),
});

const clientProofSchema = z.object({
  transactionId: z.string().uuid(),
  pollSecret: z.string().min(16).max(200),
  username: z.string().trim().min(1).max(32),
});

const clientExchangeSchema = z.object({
  transactionId: z.string().uuid(),
  code: z.string().min(8).max(200),
  pollSecret: z.string().min(16).max(200),
});

const clientStatusSchema = z.object({
  transactionId: z.string().uuid(),
  pollSecret: z.string().min(16).max(200),
});

export function createAuthRoutes(
  authService: AuthService,
  env: AppEnv,
  middleware: { requireUser: import('express').RequestHandler; authLimiter: import('express').RequestHandler }
) {
  const router = Router();

  router.get('/discord', middleware.authLimiter, async (req, res, next) => {
    try {
      const url = await authService.createDiscordAuthorizeUrl();
      if (req.query.mode === 'json') {
        res.json({ url });
        return;
      }
      res.redirect(url);
    } catch (err) {
      next(err);
    }
  });

  router.get('/discord/callback', middleware.authLimiter, async (req, res) => {
    const errorParam = typeof req.query.error === 'string' ? req.query.error : null;
    const stateParam = typeof req.query.state === 'string' ? req.query.state : '';

    if (errorParam) {
      const clientRedirect = await authService.resolveClientErrorRedirect(stateParam, errorParam).catch(() => null);
      if (clientRedirect) {
        res.redirect(clientRedirect);
        return;
      }
      const target = `${env.FRONTEND_URL.replace(/\/$/, '')}/auth/callback?error=${encodeURIComponent(errorParam)}`;
      res.redirect(target);
      return;
    }

    const code = typeof req.query.code === 'string' ? req.query.code : '';
    const state = stateParam;

    if (!code || !state) {
      const target = `${env.FRONTEND_URL.replace(/\/$/, '')}/auth/callback?error=missing_parameters`;
      res.redirect(target);
      return;
    }

    try {
      const redirectTarget = await authService.handleDiscordCallback(code, state);
      res.redirect(redirectTarget);
    } catch (err) {
      const reason = err instanceof Error ? err.message : 'oauth_failed';
      const target = `${env.FRONTEND_URL.replace(/\/$/, '')}/auth/callback?error=${encodeURIComponent(reason)}`;
      res.redirect(target);
    }
  });

  router.post('/exchange', middleware.authLimiter, validateBody(exchangeSchema), async (req, res, next) => {
    try {
      const session = await authService.exchangeOneTimeCode(req.body.code);
      res.json(session);
    } catch (err) {
      next(err);
    }
  });

  router.post('/client/start', middleware.authLimiter, validateBody(clientStartSchema), async (req, res, next) => {
    try {
      const tx = await authService.startClientAuth(req.body);
      res.json(tx);
    } catch (err) {
      next(err);
    }
  });

  router.post('/client/mc-proof', middleware.authLimiter, validateBody(clientProofSchema), async (req, res, next) => {
    try {
      const result = await authService.verifyClientMojangProof(req.body);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/client/exchange', middleware.authLimiter, validateBody(clientExchangeSchema), async (req, res, next) => {
    try {
      const session = await authService.exchangeClientAuthCode(req.body);
      res.json(session);
    } catch (err) {
      next(err);
    }
  });

  router.post('/client/status', middleware.authLimiter, validateBody(clientStatusSchema), async (req, res, next) => {
    try {
      const status = await authService.getClientAuthStatus(req.body.transactionId, req.body.pollSecret);
      res.json(status);
    } catch (err) {
      next(err);
    }
  });

  router.post('/logout', middleware.requireUser, async (req, res, next) => {
    try {
      await authService.revokeUserSessions(req.user!.id);
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
