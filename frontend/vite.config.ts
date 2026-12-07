import { defineConfig } from 'vite';

// The Spring Boot backend runs on :8083 (see backend/app/.../application.yml).
// We proxy /api and /actuator through the dev server so the browser talks to a
// same-origin URL (no CORS config needed on the backend, which we must not touch).
const BACKEND = process.env.VITE_BACKEND_ORIGIN ?? 'http://localhost:8083';

export default defineConfig({
  server: {
    port: 5173,
    proxy: {
      '/api': { target: BACKEND, changeOrigin: true },
      '/actuator': { target: BACKEND, changeOrigin: true },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: true,
  },
});
