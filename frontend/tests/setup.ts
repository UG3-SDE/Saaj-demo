import '@testing-library/jest-dom/vitest'
import { loadEnv } from 'vite'

// Make .env.local values available to tests (service key stays in process env only).
Object.assign(process.env, loadEnv('test', process.cwd(), ''))

