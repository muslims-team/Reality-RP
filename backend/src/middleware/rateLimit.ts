import rateLimit from 'express-rate-limit';

export function createRateLimiters(isTest: boolean) {
  const skipInTest = () => isTest;

  return {
    publicApi: rateLimit({
      windowMs: 60 * 1000,
      max: 180,
      standardHeaders: true,
      legacyHeaders: false,
      skip: skipInTest,
      message: { error: { code: 'RATE_LIMITED', message: 'Too many requests, please slow down.' } },
    }),
    auth: rateLimit({
      windowMs: 15 * 60 * 1000,
      max: 40,
      standardHeaders: true,
      legacyHeaders: false,
      skip: skipInTest,
      message: { error: { code: 'RATE_LIMITED', message: 'Too many authentication attempts. Try again later.' } },
    }),
    linking: rateLimit({
      windowMs: 10 * 60 * 1000,
      max: 25,
      standardHeaders: true,
      legacyHeaders: false,
      skip: skipInTest,
      message: { error: { code: 'RATE_LIMITED', message: 'Too many account link attempts. Please wait a few minutes.' } },
    }),
    admin: rateLimit({
      windowMs: 60 * 1000,
      max: 120,
      standardHeaders: true,
      legacyHeaders: false,
      skip: skipInTest,
      message: { error: { code: 'RATE_LIMITED', message: 'Too many admin requests.' } },
    }),
  };
}
