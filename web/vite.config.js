import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
// Proxy ke backend Spring di :8080 supaya tidak perlu CORS.
const t = { target: 'http://localhost:8080', changeOrigin: true }
export default defineConfig({ plugins: [react()], server: { proxy: { '/accounts': t, '/transfers': t } } })
