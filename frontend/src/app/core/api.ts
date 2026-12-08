/**
 * Where the API is. The one place this app writes a version down.
 *
 * Every request is built on `API`, so moving to the next version is a build
 * variable and nothing else:
 *
 *     API_VERSION=v2 npm run build
 *
 * `scripts/ng.mjs` turns that into the esbuild define read here. The literal
 * is the fallback when no define is applied, and matches the backend's own
 * default, `bms.api.version` in `application.yml`.
 */
declare const BMS_API_VERSION: string | undefined;

const apiVersion = typeof BMS_API_VERSION === 'string' ? BMS_API_VERSION : 'v1';

/** The prefix every request in this app is built on. */
export const API = `/api/${apiVersion}`;
