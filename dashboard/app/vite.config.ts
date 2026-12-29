import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import path from 'path'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
  server: {
    host: '0.0.0.0',  // Allow external connections (needed for Docker)
    port: 3000,
    proxy: {
      '/api': {
        target: process.env.VITE_API_BASE_URL || process.env.API_BASE_URL || 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  test: {
    globals: true,
    include: ['src/**/*.test.{ts,tsx}'],
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts'
  }
})
