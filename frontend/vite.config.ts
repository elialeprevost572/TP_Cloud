import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// En local, le proxy reproduit l'Ingress : un préfixe /api/<service> par service.
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api/catalog': 'http://localhost:8081',
      '/api/characters': 'http://localhost:8082',
      '/api/analysis': 'http://localhost:8083',
    },
  },
})
