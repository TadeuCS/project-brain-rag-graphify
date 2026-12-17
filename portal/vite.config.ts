/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    // Engine real e mock escutam em 8000. /contracts-api e o contrato proprio do contracts-worker (backlog).
    proxy: {
      '/api': { target: 'http://127.0.0.1:8000', rewrite: (p) => p.replace(/^\/api/, '') },
      '/contracts-api': {
        target: process.env.CONTRACTS_API_TARGET ?? 'http://127.0.0.1:8000',
        rewrite: (p) => p.replace(/^\/contracts-api/, ''),
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['src/test/setup.ts'],
    coverage: { provider: 'v8', reporter: ['text', 'lcov', 'json-summary'], thresholds: { lines: 90, statements: 90, functions: 90, branches: 90 }, include: ['src/**/*.{ts,tsx}'], exclude: ['src/test/**', 'src/main.tsx', 'src/**/*.test.*'] },
  },
});
