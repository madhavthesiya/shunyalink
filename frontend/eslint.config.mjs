import { defineConfig, globalIgnores } from "eslint/config"
import nextVitals from "eslint-config-next/core-web-vitals"
import nextTs from "eslint-config-next/typescript"

export default defineConfig([
  ...nextVitals,
  ...nextTs,
  {
    // Calls to the backend and the stored login each have one home (ADR 0037). Since the coding profile was rebuilt
    // (U10), no page is an exception any more.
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
