import { defineConfig } from "vitest/config";

export default defineConfig({
  resolve: { alias: { "@": import.meta.dirname } },
  test: { environment: "jsdom", include: ["{components,hooks,lib}/**/*.test.{ts,tsx}"], restoreMocks: true },
});
