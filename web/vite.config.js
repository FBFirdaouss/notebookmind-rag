import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Le proxy de developpement evite toute configuration CORS cote client.
// En production, le front est servi sur la meme origine que l'API.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: './src/test/setup.js',
    css: false,
    restoreMocks: true,
  },
})
