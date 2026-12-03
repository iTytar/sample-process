import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// Сборка Vite (design.md §7.2, ADR-003). base '/': собранный index.html
// ссылается на /assets/index-*.js — корректно при отдаче gateway'ем корня /.
// build.outDir 'dist' + emptyOutDir true — чистый вывод в frontend/dist.
export default defineConfig({
  plugins: [react()],
  base: '/',
  build: {
    outDir: 'dist',
    emptyOutDir: true,
  },
});
