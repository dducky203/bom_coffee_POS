import { test, expect } from '@playwright/test'

function item(id, quantity, extra = {}) {
  return { id, version: 0, quantity, unitPrice: 10000, status: 'IN_PROGRESS', startedQuantity: quantity, completedQuantity: 0, servedQuantity: 0,
    createdAt: '2026-12-20T08:00:00', product: { id: 1, name: 'Nước cam', category: { name: 'Nước ép' } },
    order: { id: 100 + id, status: 'OPEN', table: { id, name: `Bàn ${id}` } }, ...extra }
}

async function setup(page, initial, { sound = false } = {}) {
  const state = { queue: initial, requests: [], itemCancellations: [], checkoutRequests: [], historyRequests: [], sockets: [], rejectNext: false, errors: [] }
  page.on('pageerror', error => state.errors.push(error.message))
  // All APIs are local fixtures; this suite never contacts the deployed POS.
  await page.addInitScript(({ soundEnabled }) => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', fullName: 'Pha chế thử nghiệm', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    localStorage.setItem('kds_sound_enabled', String(soundEnabled))
  }, { soundEnabled: sound })
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url())
    let data = []
    if (url.pathname === '/api/v1/kds/queue') data = state.queue
    if (url.pathname === '/api/v1/tables') data = [...new Map(state.queue.map(i => [i.order.table.id, { ...i.order.table, type: 'NORMAL', status: 'SERVING' }])).values()]
    if (url.pathname.startsWith('/api/v1/orders/table/')) {
      const tableId = Number(url.pathname.split('/').at(-1))
      const lines = state.queue.filter(i => i.order.table.id === tableId)
      const total = lines.reduce((sum, i) => sum + i.unitPrice * (i.quantity - (i.cancelledQuantity ?? (i.status === 'CANCELLED' ? i.quantity : 0))), 0)
      data = lines.length ? { ...lines[0].order, items: lines, billiardSessions: [], totalAmount: total, finalAmount: total } : null
    }
    const cancelItem = url.pathname.match(/\/orders\/(\d+)\/items\/(\d+)\/cancel$/)
    if (cancelItem) {
      const [, orderId, itemId] = cancelItem
      const line = state.queue.find(i => i.order.id === Number(orderId) && i.id === Number(itemId))
      if (!line || line.version !== Number(url.searchParams.get('expectedVersion'))) {
        return route.fulfill({ status: 409, json: { success: false, message: 'Dữ liệu cũ' } })
      }
      state.itemCancellations.push(line.id)
      line.status = 'CANCELLED'
      line.version++
    }
    if (/\/orders\/\d+\/checkout$/.test(url.pathname)) {
      const orderId = Number(url.pathname.split('/').at(-2))
      state.checkoutRequests.push(route.request().postDataJSON())
      for (const line of state.queue.filter(i => i.order.id === orderId)) {
        line.order.status = 'COMPLETED'
        if (line.status !== 'CANCELLED' && line.quantity > line.servedQuantity) {
          line.cancelledQuantity = line.quantity - line.servedQuantity
          line.status = 'CANCELLED'
          line.updatedAt = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh', dateStyle: 'short', timeStyle: 'medium' }).format(new Date()).replace(' ', 'T')
          line.version++
        }
      }
      data = []
    }
    if (url.pathname === '/api/v1/kds/history') {
      const filters = Object.fromEntries(url.searchParams)
      state.historyRequests.push(filters)
      const keyword = (filters.keyword || '').toLowerCase()
      const matches = state.queue.filter(i => ['DONE', 'SERVED', 'CANCELLED'].includes(i.status))
        .filter(i => !filters.status || i.status === filters.status)
        .filter(i => { const date = (i.updatedAt || i.createdAt).slice(0, 10); return date >= filters.from && date <= filters.to })
        .filter(i => !keyword || `${i.product.name} ${i.order.table.name}`.toLowerCase().includes(keyword) || String(i.order.id) === keyword.replace(/^#/, ''))
      const page = Number(filters.page || 0), size = Number(filters.size || 20)
      data = { content: matches.slice(page * size, (page + 1) * size), totalElements: matches.length, totalPages: Math.ceil(matches.length / size), number: page }
    }
    if (url.pathname === '/api/v1/kds/preparation') {
      const body = route.request().postDataJSON()
      state.requests.push(body)
      await state.beforePreparation?.(body)
      if (state.rejectNext) {
        state.rejectNext = false
        return route.fulfill({ status: 409, json: { success: false, message: 'Món đã thay đổi trên thiết bị khác', errorCode: 'STALE_PREPARATION' } })
      }
      for (const allocation of body.items) {
        const line = state.queue.find(i => i.id === allocation.itemId)
        if (line.version !== allocation.expectedVersion) return route.fulfill({ status: 409, json: { success: false, message: 'Dữ liệu cũ' } })
        const key = { START: 'startedQuantity', COMPLETE: 'completedQuantity', SERVE: 'servedQuantity' }[body.action]
        if (key) line[key] += allocation.quantity
        if (body.action === 'SERVE') {
          line.startedQuantity = Math.max(line.startedQuantity, line.servedQuantity)
          line.completedQuantity = Math.max(line.completedQuantity, line.servedQuantity)
        }
        line.status = body.action === 'CANCEL' ? 'CANCELLED' : line.startedQuantity < line.quantity ? 'PENDING'
          : line.completedQuantity < line.quantity ? 'IN_PROGRESS' : line.servedQuantity < line.quantity ? 'DONE' : 'SERVED'
        line.version++
      }
      data = state.queue
    }
    await route.fulfill({ json: { success: true, data } })
  })
  await page.routeWebSocket('**/ws/websocket', socket => {
    const connection = { socket, subscription: null }
    state.sockets.push(connection)
    socket.onMessage(message => {
      const frame = String(message)
      if (frame.startsWith('CONNECT\n') || frame.startsWith('STOMP\n')) socket.send('CONNECTED\nversion:1.2\nheart-beat:0,0\n\n\0')
      if (frame.startsWith('SUBSCRIBE') && frame.includes('destination:/topic/kds')) connection.subscription = frame.match(/\nid:([^\n]+)/)?.[1]
    })
  })
  state.emit = async () => {
    await expect.poll(() => state.sockets.at(-1)?.subscription).toBeTruthy()
    const connection = state.sockets.at(-1)
    connection.socket.send(`MESSAGE\nsubscription:${connection.subscription}\nmessage-id:${Date.now()}\ndestination:/topic/kds\n\n{}\0`)
  }
  await page.goto('/kds')
  await expect(page.getByRole('heading', { name: 'Pha chế', exact: true })).toBeVisible()
  if (initial.some(i => ['PENDING', 'IN_PROGRESS'].includes(i.status))) await expect(page.locator('article').first()).toBeVisible()
  return state
}

test('new KDS work reads table, quantity, dish and note when sound is enabled', async ({ page }) => {
  await page.addInitScript(() => {
    window.Audio = class {
      constructor(url) { this.src = url }
      play() { setTimeout(() => this.onended?.(), 0); return Promise.resolve() }
      pause() {}
    }
  })
  const state = await setup(page, [], { sound: true })
  const spoken = []
  await page.route('**/api/v1/tts**', route => {
    spoken.push(new URL(route.request().url()).searchParams.get('text'))
    return route.fulfill({ contentType: 'audio/mpeg', body: Buffer.alloc(200) })
  })
  await expect(page.getByText('Chưa có món cần pha chế. Món mới sẽ hiện sau khi nhân viên gửi order.')).toBeVisible()
  state.queue.push(item(91, 2, { product: { id: 7, name: 'Cà phê sữa' }, note: 'Ít đường' }))
  await state.emit()
  await expect.poll(() => spoken.length).toBe(1)
  expect(spoken[0]).toContain('Bàn 91 có đơn mới')
  expect(spoken[0]).toContain('2 Cà phê sữa')
  expect(spoken[0]).toContain('Ít đường')

  state.queue.push(item(92, 1, { source: 'CUSTOMER_QR' }))
  await state.emit()
  await expect.poll(() => spoken).toEqual([
    'Bàn 91 có đơn mới. 2 Cà phê sữa, Ít đường.',
    'Bàn 92 có món cần pha. 1 Nước cam.',
  ])
  expect(state.errors).toEqual([])
})

test('after three quiet minutes KDS reads unfinished work again and a new order resets the timer', async ({ page }) => {
  await page.clock.install()
  await page.addInitScript(() => {
    window.Audio = class {
      constructor(url) { this.src = url }
      play() { queueMicrotask(() => this.onended?.()); return Promise.resolve() }
      pause() {}
    }
  })
  const state = await setup(page, [
    item(501, 2, { note: 'Ít đá' }),
    item(502, 1, { status: 'DONE', completedQuantity: 1 }),
  ], { sound: true })
  const spoken = []
  await page.route('**/api/v1/tts**', route => {
    spoken.push(new URL(route.request().url()).searchParams.get('text'))
    return route.fulfill({ contentType: 'audio/mpeg', body: Buffer.alloc(200) })
  })
  await page.clock.fastForward(170_000)
  expect(spoken).toEqual([])
  await page.clock.fastForward(11_000)
  await expect.poll(() => spoken.length).toBe(1)
  expect(spoken[0]).toContain('Bàn 501')
  expect(spoken[0]).toContain('2 Nước cam')
  expect(spoken[0]).toContain('Ít đá')
  expect(spoken[0]).not.toContain('Bàn 502')

  state.queue.push(item(503, 1, { product: { id: 9, name: 'Bạc xỉu' } }))
  await state.emit()
  await expect.poll(() => spoken.length).toBe(2)
  expect(spoken[1]).toContain('Bàn 503 có đơn mới')
  await page.clock.fastForward(170_000)
  expect(spoken).toHaveLength(2)
  await page.clock.fastForward(11_000)
  await expect.poll(() => spoken.length).toBe(3)
  expect(spoken[2]).toContain('Bàn 501')
  expect(spoken[2]).toContain('Bàn 503')
  await page.clock.fastForward(181_000)
  await expect.poll(() => spoken.length).toBe(4)
  expect(spoken[3]).toContain('Bàn 501')
  expect(state.errors).toEqual([])
})

test('a newly submitted UTC database timestamp does not trigger the overdue warning', async ({ page }) => {
  const createdAt = new Date(Date.now() - 30_000).toISOString().replace(/Z$/, '')
  const state = await setup(page, [item(401, 1, { createdAt })])
  await expect(page.getByText(/Đã chờ [01] phút/)).toBeVisible()
  await expect(page.getByText('Chờ quá 10 phút')).toHaveCount(0)
  expect(state.errors).toEqual([])
})

test('history is a separate read-only mobile screen with server filters and pagination', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const history = Array.from({ length: 25 }, (_, index) => item(index + 70, 1, {
    status: 'DONE', startedQuantity: 1, completedQuantity: 1, createdAt: '2024-06-09T09:00:00',
  }))
  const state = await setup(page, history)
  await page.getByRole('link', { name: 'Lịch sử pha chế', exact: true }).click()
  await expect(page).toHaveURL(/\/kds\/history$/)
  await page.getByLabel('Từ ngày', { exact: true }).fill('2024-06-09')
  await page.getByLabel('Đến ngày', { exact: true }).fill('2024-06-09')
  await page.getByRole('combobox', { name: 'Trạng thái', exact: true }).selectOption('DONE')
  await page.getByRole('button', { name: 'Lọc lịch sử', exact: true }).click()
  await expect(page.locator('article')).toHaveCount(20)
  await page.getByRole('button', { name: 'Trang sau', exact: true }).click()
  await expect(page.locator('article')).toHaveCount(5)
  await page.getByLabel('Tìm món, bàn hoặc mã đơn', { exact: true }).fill('#171')
  await page.getByRole('button', { name: 'Lọc lịch sử', exact: true }).click()
  await expect(page.locator('article')).toHaveCount(1)
  expect(state.historyRequests.at(-1)).toMatchObject({ from: '2024-06-09', to: '2024-06-09', status: 'DONE', keyword: '#171', page: '0' })
  await expect(page.getByRole('button', { name: /^Nhận|^Xong|^Hủy món|^Đã phục vụ/ })).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: test.info().outputPath('kds-history-mobile.png') })
  await page.getByRole('link', { name: 'Quay lại pha chế', exact: true }).click()
  await expect(page.locator('article')).toHaveCount(0)
  expect(state.errors).toEqual([])
})


const emptyQueue = 'Chưa có món cần pha chế. Món mới sẽ hiện sau khi nhân viên gửi order.'
const coffee = { id: 1, name: 'Cà phê Đen / Sữa (Nóng, Đá)' }
const coffeeLines = () => [
  item(1, 1, { product: coffee, icePercent: 100, sugarPercent: 100 }),
  item(2, 1, { product: coffee, icePercent: 100, sugarPercent: 100, toppingKey: '8', note: 'Topping: Kem muối' }),
  item(3, 1, { product: { id: 2, name: 'Bạc xỉu' } }),
]

async function expectNoKitchenWorkflow(page) {
  await expect(page.getByRole('button', { name: /^Nhận|^Xong|^Đã phục vụ/ })).toHaveCount(0)
  await expect(page.getByRole('navigation', { name: 'Trạng thái pha chế' })).toHaveCount(0)
}

test('submitted dishes group automatically without receive or completion clicks; delivery updates live', async ({ page }) => {
  const state = await setup(page, coffeeLines())
  await expectNoKitchenWorkflow(page)
  await expect(page.locator('article')).toHaveCount(2)
  const card = page.locator('article').filter({ has: page.getByRole('heading', { name: coffee.name, exact: true }) })
  await expect(card.getByLabel('Tổng cần làm: 2 món', { exact: true })).toBeVisible()
  await expect(card.getByText('Đá 100% · Đường 100% · Topping: Kem muối', { exact: true })).toBeVisible()
  expect(state.requests).toEqual([])
  state.queue.push(item(4, 2, { product: coffee }))
  await state.emit()
  await expect(card.getByLabel('Tổng cần làm: 4 món', { exact: true })).toBeVisible()
  await expect(page.getByText('Đã nhận thêm 2 món', { exact: true })).toBeVisible()
  expect(state.requests).toEqual([])
  Object.assign(state.queue[0], { completedQuantity: 1, servedQuantity: 1, status: 'SERVED', version: 1 })
  await state.emit()
  await expect(card.getByLabel('Tổng cần làm: 3 món', { exact: true })).toBeVisible()
  await expect(card.getByRole('heading', { name: 'Bàn 1', exact: true })).toHaveCount(0)
  await page.reload()
  await expect(card.getByLabel('Tổng cần làm: 3 món', { exact: true })).toBeVisible()
  await expectNoKitchenWorkflow(page)
  expect(state.errors).toEqual([])
})

test('cancelling one table leaves the other table in the group; stale cancellation cannot be replayed', async ({ page }) => {
  const state = await setup(page, coffeeLines().slice(0, 2))
  const line = page.getByRole('region', { name: 'Dòng 2 của Bàn 2', exact: true })
  await line.getByRole('button', { name: 'Hủy món', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: 'Hủy món', exact: true })
  state.rejectNext = true
  await dialog.getByRole('button', { name: 'Xác nhận hủy', exact: true }).click()
  await expect.poll(() => state.requests.length).toBe(1)
  await expect(dialog).toHaveCount(0)
  expect(state.queue[1].status).toBe('IN_PROGRESS')
  await line.getByRole('button', { name: 'Hủy món', exact: true }).click()
  await dialog.getByRole('button', { name: 'Xác nhận hủy', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  await expect(page.getByLabel('Tổng cần làm: 1 món', { exact: true })).toBeVisible()
  expect(state.requests[1]).toEqual({ action: 'CANCEL', items: [{ itemId: 2, quantity: 1, expectedVersion: 0 }] })
  expect(state.queue[0].status).toBe('IN_PROGRESS')
  await expect(line).toHaveCount(0)
  expect(state.errors).toEqual([])
})

test('service staff can deliver directly from Order and KDS clears without barista clicks', async ({ page }) => {
  const state = await setup(page, [item(1, 2), item(2, 1)])
  await page.goto('/order/1')
  const cancelItem = page.getByRole('button', { name: 'Hủy món', exact: true })
  await expect(cancelItem).toBeEnabled()
  await page.getByRole('button', { name: 'Ra món', exact: true }).click()
  await expect.poll(() => state.requests.length).toBe(1)
  expect(state.requests[0]).toEqual({ action: 'SERVE', items: [{ itemId: 1, quantity: 2, expectedVersion: 0 }] })
  await expect(page.getByRole('button', { name: 'Ra món', exact: true })).toHaveCount(0)
  await expect(page.getByText('Đã phục vụ', { exact: true })).toBeVisible()
  await expect(cancelItem).toHaveCount(0)
  await page.goto('/kds')
  await expect(page.getByRole('region', { name: 'Dòng 1 của Bàn 1', exact: true })).toHaveCount(0)
  await expect(page.getByRole('region', { name: 'Dòng 2 của Bàn 2', exact: true })).toBeVisible()
  await expectNoKitchenWorkflow(page)
  expect(state.errors).toEqual([])
})

test('a pending line keeps other cancel and delivery controls usable, including bulk delivery', async ({ page }) => {
  const first = item(1, 2)
  const otherItems = [2, 3, 4, 5, 6].map(id => item(id, 1, { order: first.order }))
  const state = await setup(page, [first, ...otherItems])
  let resume
  state.beforePreparation = () => new Promise(resolve => { resume = resolve })
  try {
    const firstLine = page.getByRole('region', { name: 'Dòng 1 của Bàn 1', exact: true })
    const otherLine = page.getByRole('region', { name: 'Dòng 2 của Bàn 1', exact: true })
    await firstLine.getByRole('button', { name: 'Hủy món', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: 'Hủy món', exact: true })
    await dialog.getByRole('button', { name: 'Xác nhận hủy', exact: true }).click()
    await expect(dialog).toHaveCount(0)
    await expect.poll(() => state.requests.length).toBe(1)
    await expect(firstLine.getByRole('button', { name: 'Hủy món', exact: true })).toBeDisabled()
    await otherLine.getByRole('button', { name: 'Hủy món', exact: true }).click()
    await expect(dialog).toBeVisible()
    await dialog.getByRole('button', { name: 'Hủy', exact: true }).click()
    state.beforePreparation = undefined
    resume()
    await expect(firstLine).toHaveCount(0)

    await page.goto('/order/1')
    state.beforePreparation = () => new Promise(resolve => { resume = resolve })
    const deliverButtons = page.getByRole('button', { name: 'Ra món', exact: true })
    const deliverAll = page.getByRole('button', { name: 'Ra tất cả', exact: true })
    await deliverButtons.first().click()
    await expect.poll(() => state.requests.length).toBe(2)
    await expect(deliverButtons.first()).toBeDisabled()
    await expect(page.getByRole('button', { name: 'Thanh toán & trả bàn', exact: true })).toBeDisabled()
    await deliverButtons.nth(1).click()
    await expect(deliverButtons.nth(1)).toBeDisabled()

    await page.getByRole('button', { name: 'Hủy món', exact: true }).nth(2).click()
    const itemDialog = page.getByRole('dialog', { name: 'Hủy món đã gửi bếp?' })
    await itemDialog.getByRole('button', { name: 'Xác nhận hủy món', exact: true }).click()
    await expect(itemDialog).toHaveCount(0)
    await expect(deliverButtons.nth(2)).toBeDisabled()

    await deliverAll.click()
    await expect(deliverAll).toBeDisabled()
    await expect(deliverButtons.last()).toBeDisabled()
    expect(state.requests).toHaveLength(2)
    expect(state.itemCancellations).toEqual([])
    state.beforePreparation = undefined
    resume()
    await expect(deliverButtons).toHaveCount(0)
    expect(state.requests.map(request => request.items.map(line => line.itemId))).toEqual([[1], [2], [3], [5, 6]])
    expect(state.itemCancellations).toEqual([4])
    await expect(page.getByRole('button', { name: 'Thanh toán & trả bàn', exact: true })).toBeEnabled()
  } finally {
    state.beforePreparation = undefined
    resume?.()
  }
})

test('historical rows stay hidden and only submitted work appears after reconnect', async ({ page }) => {
  const state = await setup(page, [item(71, 70, { status: 'DONE', completedQuantity: 70 })])
  await expect(page.getByText(emptyQueue)).toBeVisible()
  state.sockets.at(-1).socket.close({ code: 1001, reason: 'fixture reconnect' })
  state.queue.push(item(1, 2))
  await expect(page.getByLabel('Tổng cần làm: 2 món', { exact: true })).toBeVisible({ timeout: 10000 })
  await expectNoKitchenWorkflow(page)
  expect(state.requests).toEqual([])
  expect(state.errors).toEqual([])
})

test.describe('responsive cards with separated table details', () => {
  test.use({ hasTouch: true })
  for (const viewport of [
    { width: 320, height: 568, columns: 1 }, { width: 390, height: 844, columns: 1 },
    { width: 844, height: 390, columns: 2 }, { width: 768, height: 1024, columns: 2 },
    { width: 820, height: 1180, columns: 2 }, { width: 1024, height: 768, columns: 2 },
    { width: 1180, height: 820, columns: 2 },
  ]) {
    test(`${viewport.width}x${viewport.height}: readable groups, spacing and cancel-only controls`, async ({ page }) => {
      await page.setViewportSize(viewport)
      const lines = coffeeLines()
      lines[1].note += ' · Ít đá, để riêng topping. ' + 'GhiChúDàiKhôngCóKhoảngTrắng'.repeat(4)
      const state = await setup(page, lines)
      const queue = page.getByRole('region', { name: 'Danh sách pha chế', exact: true })
      const grid = queue.locator(':scope > div').first()
      await expect.poll(() => grid.evaluate(el => getComputedStyle(el).gridTemplateColumns.split(' ').length)).toBe(viewport.columns)
      expect(await grid.evaluate(el => parseFloat(getComputedStyle(el).gap))).toBeGreaterThanOrEqual(20)
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
      expect(await page.locator('article').evaluateAll(cards => cards.every(card => card.scrollWidth <= card.clientWidth + 1))).toBe(true)
      const details = page.locator('article').first().getByRole('region')
      const first = await details.nth(0).boundingBox(), second = await details.nth(1).boundingBox()
      expect(second.y - (first.y + first.height)).toBeGreaterThanOrEqual(16)
      await expectNoKitchenWorkflow(page)
      await expect(page.getByRole('button', { name: 'Hủy món', exact: true })).toHaveCount(3)
      expect(await page.getByRole('button', { name: 'Hủy món', exact: true }).evaluateAll(buttons => buttons.every(b => b.getBoundingClientRect().height >= 44))).toBe(true)
      await page.screenshot({ path: test.info().outputPath(`cards-${viewport.width}x${viewport.height}.png`) })
      const settings = page.getByRole('button', { name: 'Tùy chọn', exact: true })
      await settings.tap()
      await page.getByLabel('Số phút cảnh báo').fill('15')
      await settings.tap()
      await page.getByRole('button', { name: 'Theo bàn', exact: true }).tap()
      await expect(page.locator('article')).toHaveCount(3)
      await page.getByLabel('Tìm món, bàn hoặc mã đơn').fill('ban 2')
      await expect(page.locator('article')).toHaveCount(1)
      const collapse = page.getByRole('button', { name: 'Chi tiết phân bổ (1 dòng món)', exact: true })
      await collapse.tap()
      await expect(collapse).toHaveAttribute('aria-expanded', 'false')
      await collapse.tap()
      await page.getByRole('button', { name: 'Hủy món', exact: true }).tap()
      const dialog = page.getByRole('dialog', { name: 'Hủy món', exact: true })
      await expect(dialog.getByRole('button', { name: 'Xác nhận hủy', exact: true })).toBeInViewport()
      if (viewport.width < 640) {
        await page.setViewportSize({ width: viewport.width, height: 340 })
        await expect(dialog.getByRole('button', { name: 'Xác nhận hủy', exact: true })).toBeInViewport()
      }
      expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth + 1)).toBe(true)
      expect(state.requests).toEqual([])
      expect(state.errors).toEqual([])
    })
  }
})

test('return-table checkout confirms the deduction and removes only that order from KDS', async ({ page }) => {
  const state = await setup(page, [item(1, 5, { completedQuantity: 3, servedQuantity: 3 }), item(2, 2)])
  await page.setViewportSize({ width: 390, height: 820 })
  await page.goto('/order/1')
  await page.getByRole('button', { name: /^0 món/ }).click()
  const warning = 'Trả bàn sẽ hủy 2 món chưa giao, trừ 20.000 ₫.'
  const checkoutButton = page.getByRole('button', { name: 'Thanh toán & trả bàn', exact: true })
  const dialog = page.getByRole('dialog', { name: 'Xác nhận trả bàn', exact: true })
  await expect(page.getByText(warning, { exact: true })).toHaveCount(0)
  await checkoutButton.click()
  await expect(dialog.getByText(warning, { exact: true })).toBeVisible()
  await expect(dialog.getByText('Cần thanh toán khi trả bàn: 30.000 ₫', { exact: true })).toBeVisible()
  await expect(dialog.getByText('Hãy xác nhận đúng các món đã ra bàn trước khi thanh toán. Gửi & thanh toán trả trước vẫn giữ món để pha.', { exact: true })).toBeVisible()
  await dialog.getByRole('button', { name: 'Quay lại', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.checkoutRequests).toHaveLength(0)
  await checkoutButton.click()
  await dialog.getByRole('button', { name: 'Xác nhận', exact: true }).click()
  await expect.poll(() => state.checkoutRequests.length).toBe(1)
  expect(state.checkoutRequests[0].payments[0].amount).toBe(30000)
  await expect(page).toHaveURL('/dashboard')
  await page.goto('/kds')
  await expect(page.getByRole('region', { name: 'Dòng 1 của Bàn 1', exact: true })).toHaveCount(0)
  await expect(page.getByRole('region', { name: 'Dòng 2 của Bàn 2', exact: true })).toBeVisible()
  await page.getByRole('link', { name: 'Lịch sử pha chế', exact: true }).click()
  await page.getByRole('combobox', { name: 'Trạng thái', exact: true }).selectOption('CANCELLED')
  await page.getByRole('button', { name: 'Lọc lịch sử', exact: true }).click()
  await expect(page.getByText('Đã hủy: 2', { exact: true })).toBeVisible()
  await expect(page.getByText('Đã phục vụ: 3', { exact: true })).toBeVisible()
  expect(state.errors).toEqual([])
})

test('return-table checkout proceeds directly when every item was served', async ({ page }) => {
  const state = await setup(page, [item(1, 2, { status: 'SERVED', completedQuantity: 2, servedQuantity: 2 })])
  await page.goto('/order/1')
  await page.getByRole('button', { name: 'Thanh toán & trả bàn', exact: true }).click()
  await expect(page).toHaveURL('/dashboard')
  expect(state.checkoutRequests.map(request => request.payments[0].amount)).toEqual([20000])
})
