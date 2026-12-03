/** Where the site and its API live. Set per environment; the defaults are production's site and a local API. */
export const SITE_URL = process.env.NEXT_PUBLIC_SITE_URL ?? "https://shunyalink.madhavv.me";
export const API_URL = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

/** The API as the Next.js server reaches it (inside Docker it has another name). */
export const SERVER_API_URL = process.env.INTERNAL_API_URL || API_URL;
