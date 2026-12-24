import { expect, test } from '@playwright/test'

const createdAt = '2026-12-20T08:00:00'

function preparationLine(id, status = 'IN_PROGRESS') {
  return {
    id, quantity: 1, status, createdAt,
    product: { id, name: `Món pha chế ${id}`, category: { name: 'Nước ép' } },
    order: { id, status: 'OPEN', table: { id: 1, name: 'Bàn 1' } },
  }
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    localStorage.setItem('kds_sound_enabled', 'false')
  })
  await page.routeWebSocket('**/ws/websocket', socket => socket.onMessage(() => {}))
})

test('server lists use the same pagination on desktop and mobile', async ({ page }) => {
  const visitedPages = new Map()
  const lists = [
    { route: '/dashboard/history', api: '/history/orders', row: id => ({ id, status: 'COMPLETED', closedAt: createdAt, finalAmount: 10000 }) },
    { route: '/dashboard/staff', api: '/users', row: id => ({ id, username: `staff${id}`, fullName: `Nhân viên ${id}`, role: 'WAITER', active: true }) },
    { route: '/dashboard/kds/history', api: '/kds/history', row: id => preparationLine(id, 'SERVED') },
    { route: '/dashboard/qr-support?tab=history', api: '/qr/requests/history', width: 320,
      row: id => ({ id, table_id: 1, table_name: 'Bàn 1', status: 'CONFIRMED', created_at: createdAt, items_json: [] }) },
  ]

  await page.route('**/api/v1/**', route => {
    const url = new URL(route.request().url())
    const endpoint = url.pathname.replace('/api/v1', '')
    const list = lists.find(entry => entry.api === endpoint)
    let data = []
    if (list) {
      const pageIndex = Number(url.searchParams.get('page'))
      const size = Number(url.searchParams.get('size'))
      const total = 2 * size + 1
      visitedPages.set(endpoint, pageIndex)
      const rows = [list.row(pageIndex + 20)]
      data = endpoint === '/qr/requests/history' ? { items: rows, total }
        : { content: rows, totalElements: total, totalPages: 3, number: pageIndex }
    }
    return route.fulfill({ json: { success: true, data } })
  })

  const pagination = page.getByRole('navigation', { name: 'Phân trang', exact: true })
  const previous = pagination.getByRole('button', { name: 'Trang trước', exact: true })
  const next = pagination.getByRole('button', { name: 'Trang sau', exact: true })
  for (const list of lists) {
    await page.setViewportSize({ width: list.width || 1366, height: 850 })
    await page.goto(list.route)
    await expect(pagination).toContainText('Trang 1 / 3')
    await expect(previous).toBeDisabled()
    if (list.width) {
      await next.click()
      await expect(pagination).toContainText('Trang 2 / 3')
      await next.click()
      await expect(pagination).toBeInViewport()
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    } else {
      await pagination.getByRole('button', { name: 'Trang 3', exact: true }).click()
      await expect(pagination.getByRole('button', { name: 'Trang 3', exact: true })).toHaveAttribute('aria-current', 'page')
    }
    await expect(pagination).toContainText('Trang 3 / 3')
    await expect(next).toBeDisabled()
    await expect.poll(() => visitedPages.get(list.api)).toBe(2)
    await previous.click()
    await expect(pagination).toContainText('Trang 2 / 3')
    await expect.poll(() => visitedPages.get(list.api)).toBe(1)
  }
})

test('the live preparation queue uses numbered pages and adjusts when the queue shrinks', async ({ page }) => {
  const lines = Array.from({ length: 25 }, (_, index) => preparationLine(index + 1))
  await page.route('**/api/v1/**', route => {
    const data = new URL(route.request().url()).pathname.endsWith('/kds/queue') ? lines : []
    return route.fulfill({ json: { success: true, data } })
  })
  await page.goto('/dashboard/kds')
  const pagination = page.getByRole('navigation', { name: 'Phân trang', exact: true })
  const queue = page.getByRole('region', { name: 'Danh sách pha chế' })
  await expect(queue.getByRole('article')).toHaveCount(24)
  await pagination.getByRole('button', { name: 'Trang sau', exact: true }).click()
  await expect(pagination).toContainText('Trang 2 / 2')
  await expect(queue.getByRole('heading', { name: 'Món pha chế 25', exact: true })).toBeVisible()

  lines.pop()
  await page.getByRole('button', { name: 'Làm mới', exact: true }).click()
  await expect(pagination).toHaveCount(0)
  await expect(queue.getByRole('article')).toHaveCount(24)
  await expect(queue.getByRole('heading', { name: 'Món pha chế 1', exact: true })).toBeVisible()
})
