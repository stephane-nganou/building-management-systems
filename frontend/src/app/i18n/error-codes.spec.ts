import { describe, expect, it } from 'vitest';

import { de } from './de';
import { en } from './en';
import codes from './error-codes.json';
import { fr } from './fr';

/** The backend's ErrorCodesFileTest keeps error-codes.json equal to the codes it can send. */
describe('error codes', () => {
  for (const [language, messages] of Object.entries({ en, fr, de })) {
    it(`has words in ${language} for every code the API can send`, () => {
      const missing = codes.filter((code) => !(`errors.${code}` in messages));
      expect(missing).toEqual([]);
    });
  }
});
