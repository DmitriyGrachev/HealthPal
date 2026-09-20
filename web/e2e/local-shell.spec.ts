import { test, expect, type Page } from '@playwright/test'

// Synthetic credentials only. Start NativeAuthTestApplication with --reset-fixture before this suite.
const username = 'shell_e2e_owner'
const password = 'Example123!'
async function login(page: Page) {
  await page.getByLabel('Имя пользователя').fill(username)
  await page.getByLabel('Пароль', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Войти', exact: true }).click()
  await expect(page.getByRole('link', { name: 'Настройки', exact: true })).toBeVisible()
}
test.describe.serial('local owner shell', () => {
  test('setup, direct routes, timezone persistence and logout/login', async ({ page }) => {
    const errors: string[] = []
    page.on('pageerror', error => errors.push(error.message))
    await page.goto('/app/')
    await expect(page.getByRole('heading', { name: 'Твоё личное пространство' })).toBeVisible()
    await page.getByLabel('Имя пользователя').fill(username)
    await page.getByLabel('Электронная почта').fill('shell_e2e@example.invalid')
    await page.getByLabel('Пароль', { exact: true }).fill(password)
    await page.getByLabel('Часовой пояс').fill('Europe/Chisinau')
    await page.getByRole('button', { name: 'Создать пространство' }).click()
    await expect(page.getByRole('heading', { name: 'Мой день', exact: true })).toBeVisible()
    for (const [route, title] of [['today', 'Мой день'], ['chat', 'Диалог'], ['me', 'Обо мне']]) {
      await page.goto('/app/' + route)
      await page.reload()
      await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
    }
    await page.goto('/app/settings')
    await page.getByLabel('Часовой пояс').fill('Europe/Paris')
    await page.getByRole('button', { name: 'Сохранить', exact: true }).click()
    await expect(page.getByText('Часовой пояс сохранён.', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: 'Выйти из аккаунта' }).click()
    await expect(page.getByRole('heading', { name: 'С возвращением' })).toBeVisible()
    await expect(page.getByText(username, { exact: true })).toHaveCount(0)
    await login(page)
    await expect(page.getByLabel('Часовой пояс')).toHaveValue('Europe/Paris')
    expect(errors).toEqual([])
  })

  test('failed bootstrap never becomes setup; lost save reply is reconciled by readback', async ({ page }) => {
    await page.route('**/web-api/auth/setup-status', route => route.abort('timedout'))
    await page.goto('/app/')
    await expect(page.getByRole('button', { name: 'Попробовать ещё раз' })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Создать пространство' })).toHaveCount(0)
    await page.unroute('**/web-api/auth/setup-status')
    await page.getByRole('button', { name: 'Попробовать ещё раз' }).click()
    await login(page)
    await page.goto('/app/settings')
    let writes = 0
    await page.route('**/web-api/settings', async route => {
      if (route.request().method() !== 'PATCH') return route.continue()
      writes++
      const response = await route.fetch() // Real server commits; only its reply is lost.
      expect(response.status()).toBe(200)
      await route.abort('timedout')
    })
    await page.getByLabel('Часовой пояс').fill('Asia/Tokyo')
    await page.getByRole('button', { name: 'Сохранить', exact: true }).click()
    await expect(page.getByText('Проверили: часовой пояс сохранён.', { exact: true })).toBeVisible()
    await page.reload()
    await expect(page.getByLabel('Часовой пояс')).toHaveValue('Asia/Tokyo')
    expect(writes).toBe(1)
  })
})
