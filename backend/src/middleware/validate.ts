import type { NextFunction, Request, Response } from 'express';
import type { ZodSchema } from 'zod';
import { BadRequestError } from '../utils/errors.js';

export function validateBody<T>(schema: ZodSchema<T>) {
  return (req: Request, _res: Response, next: NextFunction) => {
    const parsed = schema.safeParse(req.body);
    if (!parsed.success) {
      return next(
        new BadRequestError(
          'Invalid request payload',
          'VALIDATION_ERROR',
          parsed.error.issues.map((i) => ({ path: i.path.join('.'), message: i.message }))
        )
      );
    }
    req.body = parsed.data;
    next();
  };
}

export function validateQuery<T>(schema: ZodSchema<T>) {
  return (req: Request, _res: Response, next: NextFunction) => {
    const parsed = schema.safeParse(req.query);
    if (!parsed.success) {
      return next(
        new BadRequestError(
          'Invalid query parameters',
          'VALIDATION_ERROR',
          parsed.error.issues.map((i) => ({ path: i.path.join('.'), message: i.message }))
        )
      );
    }
    req.query = parsed.data as unknown as Request['query'];
    next();
  };
}
