import { defineConfig } from 'vitest/config';

// jsdom: el store de auth y el interceptor usan localStorage/sessionStorage
export default defineConfig({
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
  },
});
