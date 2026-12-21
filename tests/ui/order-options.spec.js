import { test, expect } from '@playwright/test'

const product = { id: 1, name: 'Cà phê tùy chọn', basePrice: 30000, active: true, hasDrinkOptions: true, category: { id: 1, name: 'Cà phê', active: true } }
async function setup(page, drink = product) {
  const state = { submissions: [], errors: [] }
  page.on('pageerror', error => state.errors.push(error.message))
  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', fullName: 'Test', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    localStorage.setItem('kds_sound_enabled', 'false')
  })
  await page.routeWebSocket('**/ws/websocket', socket => socket.onMessage(() => {}))
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname
    let data = []
    if (path === '/api/v1/tables') data = [{ id: 1, name: 'Bàn 1', type: 'DRINK', status: 'EMPTY', zone: { id: 1, name: 'Khu A' } }]
    if (path === '/api/v1/products') data = [drink]
    if (path === '/api/v1/categories') data = [drink.category]
    if (path === '/api/v1/orders/table/1') data = null
    if (path === '/api/v1/orders/submit') { state.submissions.push(route.request().postDataJSON()); data = { id: 101 } }
    await route.fulfill({ json: { success: true, data } })
  })
  await page.goto('/order/1')
  await expect(page.getByTitle(drink.name, { exact: true })).toBeVisible()
  return state
}

test('POS layout keeps product and table controls reachable from phone to Full HD', async ({ page }) => {
  const state = await setup(page)
  for (const width of [320, 390, 820, 1024, 1366, 1920]) {
    await page.setViewportSize({ width, height: width <= 1024 ? 768 : 1080 })
    await expect(page.getByTitle(product.name, { exact: true })).toBeVisible()
    const productBounds = await page.getByTitle(product.name, { exact: true }).boundingBox()
    const layout = await page.evaluate(() => ({
      viewport: innerWidth,
      media768: matchMedia('(min-width: 768px)').matches,
      media1024: matchMedia('(min-width: 1024px)').matches,
      direction: getComputedStyle(document.querySelector('.app-shell')).flexDirection,
      sidebarCss: getComputedStyle(document.querySelector('aside')).width,
      sidebarClass: document.querySelector('aside')?.className,
      sidebar: document.querySelector('aside')?.getBoundingClientRect().width,
      main: document.querySelector('main')?.getBoundingClientRect().width,
      product: document.querySelector('[title="Cà phê tùy chọn"]')?.getBoundingClientRect().width,
    }))
    expect(productBounds.width, JSON.stringify(layout)).toBeGreaterThanOrEqual(140)
    expect(productBounds.x + productBounds.width).toBeLessThanOrEqual(width + 1)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1)).toBe(true)
    if (width < 1024) {
      await expect(page.getByRole('button', { name: /^0 món/ })).toBeInViewport()
    }
  }
  await page.goto('/')
  for (const width of [320, 820, 1024, 1366, 1920]) {
    await page.setViewportSize({ width, height: 768 })
    await expect(page.getByRole('button', { name: /Bàn 1/ })).toBeVisible()
    await expect(page.getByRole('combobox', { name: 'Lọc khu vực' })).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1)).toBe(true)
  }
  await page.getByRole('combobox', { name: 'Lọc khu vực' }).selectOption('1')
  await expect(page.getByRole('button', { name: /Bàn 1/ })).toBeVisible()
  expect(state.errors).toEqual([])
})

test('management screens open without console errors or page-wide horizontal scroll', async ({ page }) => {
  const state = await setup(page)
  const screens = [
    ['/menu', 'Quản lý món & giá'],
    ['/tables', 'Quản lý bàn'],
    ['/staff', 'Quản lý nhân viên'],
    ['/history', 'Lịch sử đơn hàng'],
    ['/dashboard', 'Báo cáo Doanh thu & Thống kê'],
  ]
  for (const width of [390, 1366]) {
    await page.setViewportSize({ width, height: 768 })
    for (const [path, heading] of screens) {
      await page.goto(path)
      await expect(page.getByRole('heading', { name: heading, exact: true })).toBeVisible()
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), `${path} at ${width}px`).toBe(true)
    }
  }
  expect(state.errors).toEqual([])
})

for (const width of [320, 390, 820, 1440]) {
  test(`${width}px: custom drink dropdowns default to L and allow both options to be omitted`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 })
    const state = await setup(page)
    const open = async () => {
      await page.getByTitle(product.name, { exact: true }).click()
      return page.getByRole('dialog', { name: 'Chi tiết đơn món', exact: true })
    }
    let dialog = await open()
    const size = () => dialog.getByRole('button', { name: 'Size đồ uống', exact: true })
    const temperature = () => dialog.getByRole('button', { name: 'Nóng / lạnh', exact: true })
    await expect(size()).toHaveText('L')
    await expect(temperature()).toHaveText('Không chọn')
    await expect(dialog.locator('select')).toHaveCount(0)
    if (width === 1440) {
      await size().focus()
      await page.keyboard.press('ArrowUp')
      await expect(dialog.getByRole('option', { name: 'L', exact: true })).toBeFocused()
      await page.keyboard.press('Escape')
      await expect(dialog).toBeVisible()
      await expect(size()).toHaveAttribute('aria-expanded', 'false')
    }
    await dialog.getByRole('button', { name: 'Thêm vào giỏ', exact: true }).click()

    dialog = await open()
    await size().click()
    await expect(dialog.getByRole('option')).toHaveCount(4)
    await dialog.getByRole('option', { name: 'M', exact: true }).click()
    await expect(size()).toHaveText('M')
    await temperature().click()
    await dialog.getByRole('option', { name: 'Nóng', exact: true }).click()
    await expect(temperature()).toHaveText('Nóng')
    await dialog.getByRole('button', { name: 'Thêm vào giỏ', exact: true }).click()

    dialog = await open()
    await size().click()
    await dialog.getByRole('option', { name: 'Không chọn', exact: true }).click()
    await temperature().click()
    await dialog.getByRole('option', { name: 'Lạnh', exact: true }).click()
    await temperature().click()
    await dialog.getByRole('option', { name: 'Không chọn', exact: true }).click()
    await expect(size()).toHaveText('Không chọn')
    await expect(temperature()).toHaveText('Không chọn')
    expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth + 1)).toBe(true)
    await expect(dialog.getByRole('button', { name: 'Thêm vào giỏ', exact: true })).toBeInViewport()
    await page.screenshot({ path: test.info().outputPath(`drink-options-${width}.png`) })
    await dialog.getByRole('button', { name: 'Thêm vào giỏ', exact: true }).click()
    if (width < 1024) await page.getByRole('button', { name: /^3 món/ }).click()
    await page.getByRole('button', { name: 'Gửi order — trả sau (3 món)', exact: true }).click()
    await expect.poll(() => state.submissions.length).toBe(1)
    const lines = state.submissions[0].items
    expect(lines[0]).toMatchObject({ productId: 1, size: 'L' })
    expect(lines[0]).not.toHaveProperty('temperature')
    expect(lines[1]).toMatchObject({ size: 'M', temperature: 'HOT' })
    expect(lines[2]).not.toHaveProperty('size')
    expect(lines[2]).not.toHaveProperty('temperature')
    expect(state.errors).toEqual([])
  })
}

test('products without drink options do not receive hidden size or temperature defaults', async ({ page }) => {
  const state = await setup(page, { ...product, hasDrinkOptions: false })
  await page.getByTitle(product.name, { exact: true }).click()
  const dialog = page.getByRole('dialog', { name: 'Chi tiết đơn món', exact: true })
  await expect(dialog.getByRole('button', { name: 'Size đồ uống', exact: true })).toHaveCount(0)
  await expect(dialog.getByRole('button', { name: 'Nóng / lạnh', exact: true })).toHaveCount(0)
  await dialog.getByRole('button', { name: 'Thêm vào giỏ', exact: true }).click()
  await page.getByRole('button', { name: 'Gửi order — trả sau (1 món)', exact: true }).click()
  await expect.poll(() => state.submissions.length).toBe(1)
  expect(state.submissions[0].items[0]).not.toHaveProperty('size')
  expect(state.submissions[0].items[0]).not.toHaveProperty('temperature')
  expect(state.errors).toEqual([])
})
