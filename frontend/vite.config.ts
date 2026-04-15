import type { IncomingMessage } from 'node:http';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

const bypassHtml = (req: IncomingMessage) => {
  if (req.headers.accept?.includes('text/html')) {
    return '/index.html';
  }
};

export default defineConfig({
  plugins: [react(), tailwindcss()],
  // Dev server only: `vite build` (used by the Docker image) ignores this
  // proxy block entirely, and nginx serves the built assets in production.
  server: {
    proxy: {
      '/auth': { target: 'http://localhost:8080', bypass: bypassHtml },
      '/users': { target: 'http://localhost:8080', bypass: bypassHtml },
      '/workspaces': { target: 'http://localhost:8080', bypass: bypassHtml },
      '/invites': { target: 'http://localhost:8080', bypass: bypassHtml },
      '/admin': { target: 'http://localhost:8080', bypass: bypassHtml },
      '/ws': {
        target: 'http://localhost:8080',
        ws: true,
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReqWs', (proxyReq) => {
            proxyReq.setHeader('Origin', 'http://localhost:8080');
          });
        },
      },
    },
  },
});
