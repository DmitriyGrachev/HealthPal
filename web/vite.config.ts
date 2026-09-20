import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  base: '/app/',
  server: {
    host: '127.0.0.1', port: 5173, strictPort: true,
    proxy: { '/web-api': process.env.HEALTHPAL_DEV_BACKEND ?? 'http://127.0.0.1:8080' },
  },
  build: { outDir: 'dist', emptyOutDir: true },
})
