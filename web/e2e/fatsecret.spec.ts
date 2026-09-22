import { test, expect } from '@playwright/test'

test('FatSecret live view combines explicit choices and clears content on failure or disconnect', async ({ page }, testInfo) => {
  await page.goto('/app/today')
  await expect(page.getByLabel('Имя пользователя')).toBeVisible()
  await page.getByLabel('Имя пользователя').fill('journal_owner')
  await page.getByLabel('Пароль', { exact: true }).fill('Example123!')
  if (await page.getByRole('button', { name: 'Создать пространство' }).isVisible()) {
    await page.getByLabel('Электронная почта').fill('journal@example.invalid')
    await page.getByLabel('Часовой пояс').fill('UTC')
    await page.getByRole('button', { name: 'Создать пространство' }).click()
  } else await page.getByRole('button', { name: 'Войти', exact: true }).click()
  await page.getByRole('link', { name: 'Питание', exact: true }).click()
  const origin = new URL(page.url()).origin
  const csrf = await (await page.request.get('/web-api/auth/csrf')).json()
  const date = '2026-09-17', marker = 'fs-live-private-marker'
  await page.request.post('/web-api/nutrition/commands', { headers: { [csrf.headerName]: csrf.token }, data: {
    commandId: crypto.randomUUID(), action: 'CREATE_MEAL', meal: { date, title: 'Свой завтрак', note: null, lines: [{
      quantity: 150, unit: 'G', unitWeightGrams: null, food: { name: 'Свой йогурт', basisQuantity: 100, basisUnit: 'G', basisWeightGrams: null,
        numberSource: 'LABEL', macros: { kcal: 65, proteinG: null, fatG: null, carbsG: null } },
    }] },
  } })
  const own = await (await page.request.get('/web-api/nutrition/days/' + date)).json()
  let connected = false, fail = false
  const epoch = 'd67a56cc-a9f8-4b5e-a493-4c28fb0d2371'
  const entries = [{ id: '42', name: marker, description: '1 порция', meal: 'Breakfast', macros: { kcal: 97.5, proteinG: null, fatG: null, carbsG: null } },
    { id: '43', name: 'Перекус FatSecret', description: null, meal: 'Other', macros: { kcal: 10, proteinG: null, fatG: null, carbsG: null } }]
  const totals = (kcal: number) => ({ kcal: { knownTotal: kcal, missingLines: 0 }, proteinG: { knownTotal: 0, missingLines: 2 }, fatG: { knownTotal: 0, missingLines: 2 }, carbsG: { knownTotal: 0, missingLines: 2 }, lineCount: 2, nativeMeals: 1, externalEntries: 1 })
  let view = { date, connectionEpoch: epoch, fetchedAt: new Date().toISOString(), availability: 'AVAILABLE', own, entries, preference: null as unknown, needsReview: false, totals: totals(97.5) }
  await page.route('**/web-api/nutrition/fatsecret/**', async route => {
    const path = new URL(route.request().url()).pathname.split('/').at(-1)
    if (path === 'status') return route.fulfill({ json: { enabled: true, connected, connectionEpoch: connected ? epoch : null } })
    if (path === 'connect') return route.fulfill({ json: { url: 'https://authentication.fatsecret.com/oauth/authorize?oauth_token=synthetic' } })
    if (path === 'disconnect') { connected = false; return route.fulfill({ json: { enabled: true, connected, connectionEpoch: null } }) }
    if (path === 'selection') { const selection = route.request().postDataJSON(); expect(selection.excludedExternalIds).toEqual(['42']); view = { ...view, preference: { version: 1, selection }, totals: totals(107.5) }; return route.fulfill({ json: view }) }
    if (path === 'day') return fail ? route.fulfill({ status: 503, json: { status: 503, code: 'FATSECRET_UNAVAILABLE', message: 'Unavailable' } }) : route.fulfill({ json: view })
    return route.abort()
  })
  await page.route('https://authentication.fatsecret.com/**', async route => { connected = true; await route.fulfill({ status: 302, headers: { location: origin + '/app/nutrition?fatsecret=connected' } }) })
  await page.reload()
  await page.getByText('FatSecret', { exact: true }).click()
  await page.getByRole('button', { name: 'Подключить FatSecret', exact: true }).click()
  await page.waitForURL('**/app/nutrition?fatsecret=connected')
  await page.getByLabel('День питания').fill(date)
  await page.getByRole('button', { name: 'Прочитать день FatSecret', exact: true }).click()
  await expect(page.getByText(marker, { exact: true })).toBeVisible()
  await page.getByRole('combobox', { name: 'Что учитывать', exact: true }).selectOption('MIXED')
  await page.getByLabel('Учитывать: ' + marker, { exact: true }).uncheck()
  await page.getByRole('button', { name: 'Подтвердить учёт', exact: true }).click()
  await expect(page.locator('.external-totals')).toContainText('107,5')
  expect(await page.evaluate(() => JSON.stringify({ ...localStorage, ...sessionStorage }))).not.toContain(marker)
  await page.screenshot({ path: testInfo.outputPath('fatsecret-mixed.png'), fullPage: true })
  await page.setViewportSize({ width: 360, height: 800 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('fatsecret-mobile.png'), fullPage: true })
  fail = true
  await page.getByRole('button', { name: 'Обновить FatSecret', exact: true }).click()
  await expect(page.getByText(marker, { exact: true })).toHaveCount(0)
  await expect(page.locator('.meal-card')).toContainText('Свой йогурт')
  fail = false
  await page.getByRole('button', { name: 'Прочитать день FatSecret', exact: true }).click()
  await page.getByRole('button', { name: 'Отключить FatSecret', exact: true }).click()
  await expect(page.getByText(marker, { exact: true })).toHaveCount(0)
  await expect(page.locator('.meal-card')).toContainText('Свой йогурт')
})
