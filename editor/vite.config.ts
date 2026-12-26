import { defineConfig } from 'vite';

export default defineConfig(({ command }) => ({
  server: {
    port: 5197,
  },
  build:
    command === 'build'
      ? {
          lib: {
            entry: { 'modux-editor': 'src/index.ts' },
            formats: ['es'],
            fileName: (_format, entryName) => `${entryName}.js`,
          },
          outDir: 'dist',
        }
      : undefined,
}));
