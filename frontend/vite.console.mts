import { env } from 'node:process';

import vue from '@vitejs/plugin-vue';
import autoprefixer from 'autoprefixer';
import tailwindcss from 'tailwindcss';
import { defineConfig } from 'vite';

export default defineConfig({
  plugins: [vue()],
  css: {
    postcss: {
      plugins: [
        tailwindcss({
          content: ['./index.html', './src/**/*.{vue,ts}'],
          theme: {
            extend: {
              fontSize: {
                base: '13px',
                sm: '12px',
                lg: '14px',
                xl: '15px',
                '2xl': '17px',
              },
            },
          },
        }),
        autoprefixer(),
      ],
    },
  },
  server: {
    port: 5667,
    strictPort: true,
    proxy: {
      '/api/': {
        target: env.AHA_GATEWAY_URL || 'http://localhost:15000',
        changeOrigin: true,
        rewrite: (path) => path.slice(4),
      },
    },
  },
});
