import { defineConfig, globalIgnores } from "eslint/config"
import nextVitals from "eslint-config-next/core-web-vitals"
import nextTs from "eslint-config-next/typescript"

export default defineConfig([
  ...nextVitals,
  ...nextTs,
  {
    // Calls to the backend and the stored login each have one home (ADR 0037). The pages that still do it themselves are
    // listed in eslint-suppressions.json, which only ever shrinks: U4-U8 rebuild them.
    files: ["app/**", "components/**", "hooks/**"],
    ignores: ["**/*.test.*", "app/api/**"],
    rules: {
      "no-restricted-globals": [
        "error",
        { name: "fetch", message: "Use api() from lib/api." },
        { name: "localStorage", message: "Use lib/session." },
      ],
    },
  },
  globalIgnores([".next/**", "out/**", "build/**", "next-env.d.ts"]),
])
