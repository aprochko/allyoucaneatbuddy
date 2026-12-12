import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";

declare const process: { env: Record<string, string | undefined> };

/** The API server for dev and preview (default: a local bootRun). */
const API = process.env.NYAM_API ?? "http://localhost:8080";

/** Keep in sync with deploy/nginx/nyam.conf.template. */
export const SECURITY_HEADERS = {
  "Content-Security-Policy":
    "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; connect-src 'self'; img-src 'self' blob: data:; style-src 'self'; font-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'",
  "Permissions-Policy": "camera=(self), microphone=(self)",
};

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { port: 5173, proxy: { "/api": API, "/actuator": API } },
  preview: { headers: SECURITY_HEADERS, proxy: { "/api": API } },
  build: {
    outDir: "dist",
    sourcemap: false,
    assetsInlineLimit: (file: string) => (/\.(woff2?|ttf|otf)$/.test(file) ? false : undefined),
  },
});
