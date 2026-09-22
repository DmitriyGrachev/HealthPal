import { defineConfig } from '@playwright/test'

if (!['healthpal_shell_test', 'healthpal_context_test', 'healthpal_full_test'].includes(process.env.HEALTHPAL_E2E_DISPOSABLE || '')) {
  throw new Error('E2E changes account data. Use a marked disposable NativeAuth/NativePersonal/NativeJournal fixture and select healthpal_shell_test, healthpal_context_test or healthpal_full_test.')
}
const baseURL = process.env.HEALTHPAL_E2E_BASE_URL || 'http://127.0.0.1:18080'
if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(baseURL)) throw new Error('E2E requires an explicit loopback fixture URL.')

export default defineConfig({
  testDir: './e2e', fullyParallel: false, workers: 1, retries: 0,
  testMatch: process.env.HEALTHPAL_E2E_DISPOSABLE === 'healthpal_full_test' ? ['**/workouts.spec.ts', '**/nutrition.spec.ts', '**/fatsecret.spec.ts', '**/journal-chat.spec.ts', '**/overview.spec.ts', '**/shortcuts.spec.ts'] : process.env.HEALTHPAL_E2E_DISPOSABLE === 'healthpal_context_test' ? ['**/personal-context.spec.ts', '**/conversation.spec.ts', '**/chat-actions.spec.ts', '**/questions.spec.ts', '**/reviews.spec.ts'] : '**/local-shell.spec.ts',
  use: { baseURL, browserName: 'chromium', headless: true, trace: 'retain-on-failure' },
})
