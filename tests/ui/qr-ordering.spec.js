import { test, expect } from '@playwright/test'

test.use({ timezoneId: 'Asia/Ho_Chi_Minh' })

test('duyệt và từ chối QR chỉ khóa yêu cầu đang xử lý', async ({ page }) => {
  const waiting = [3, 4, 5].map(id => ({
    id,
    table_id: id === 5 ? 2 : 1,
    table_name: id === 5 ? 'Bàn 2' : 'Bàn 1',
    estimated_total: 20000,
    wait_seconds: 65,
    items_json: [{ productId: 1, quantity: 1 }],
  }))
  const decisions = []
  const created_at = new Date(Date.now() - 5000).toISOString().slice(0, -1)
  let helps = [
    { id: 1, table_name: 'Bàn 1', status: 'PENDING', type: 'CALL_STAFF', created_at, wait_seconds: 125 },
    { id: 2, table_name: 'Bàn 2', status: 'PENDING', type: 'CALL_STAFF', created_at },
  ]
  let finishAction
  const actionPending = new Promise(resolve => { finishAction = resolve })
  let finishRejection
  const rejectionPending = new Promise(resolve => { finishRejection = resolve })
  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', fullName: 'Nhân viên', role: 'WAITER' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
  })
  await page.routeWebSocket('**/ws/websocket', () => {})
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname
    const action = path.match(/\/qr\/requests\/(\d+)\/(reject|confirm)$/)
    let data = []
    if (path.endsWith('/tables')) data = [1, 2].map(id => ({ id, name: `Bàn ${id}`, type: 'DRINK' }))
    if (path.endsWith('/qr/help')) data = helps
    if (path.endsWith('/qr/tables/1/sessions')) await actionPending
    if (path.endsWith('/qr/help/1/acknowledge')) {
      await actionPending
      helps = helps.map(help => help.id === 1 ? { ...help, status: 'ACKNOWLEDGED' } : help)
    }
    if (path.endsWith('/qr/help/2/complete')) helps = helps.filter(help => help.id !== 2)
    if (path.endsWith('/qr/requests')) data = waiting
    if (path.endsWith('/qr/requests/history')) {
      data = { items: [{ id: 2, table_id: 1, table_name: 'Bàn 1', status: 'CONFIRMED', items_json: [] }], total: 1 }
    }
    if (action) {
      const id = Number(action[1])
      decisions.push({ id, action: action[2], body: route.request().postDataJSON() })
      if (action[2] === 'reject') await rejectionPending
      const index = waiting.findIndex(request => request.id === id)
      if (index >= 0) waiting.splice(index, 1)
      data = { id, status: action[2] === 'reject' ? 'REJECTED' : 'CONFIRMED' }
    }
    await route.fulfill({ json: { success: true, data } })
  })

  try {
    await page.goto('/dashboard/qr-inbox')
    await expect(page.getByRole('heading', { name: 'Yêu cầu hỗ trợ', exact: true })).toHaveCount(0)
    await expect(page.getByRole('heading', { name: 'Lịch sử yêu cầu QR', exact: true })).toHaveCount(0)
    const first = page.getByRole('article', { name: /Bàn 1 · #3/ })
    await expect(first.getByText('Chờ 1 phút', { exact: true })).toBeVisible()
    const sameTable = page.getByRole('article', { name: /Bàn 1 · #4/ })
    const otherTable = page.getByRole('article', { name: /Bàn 2 · #5/ })

    await first.getByRole('textbox', { name: 'Lý do từ chối #3' }).fill('Hết món')
    await first.getByRole('button', { name: 'Từ chối', exact: true }).click()
    await expect(first.getByRole('button', { name: 'Đang từ chối…' })).toBeDisabled()
    await expect(first.getByRole('button', { name: 'Xác nhận', exact: true })).toBeDisabled()
    await expect(sameTable.getByRole('button', { name: 'Từ chối', exact: true })).toBeEnabled()
    await expect(otherTable.getByRole('button', { name: 'Xác nhận', exact: true })).toBeEnabled()
    await expect(page.getByRole('button', { name: 'Bàn 2 (1)', exact: true })).toBeEnabled()
    await otherTable.getByRole('button', { name: 'Xác nhận', exact: true }).click()
    await expect(otherTable).toHaveCount(0)
    await expect(first).toBeVisible()
    finishRejection()
    await expect(first).toHaveCount(0)
    await expect(sameTable).toBeVisible()
    expect(decisions).toEqual([
      { id: 3, action: 'reject', body: { reason: 'Hết món' } },
      { id: 5, action: 'confirm', body: { lineIndexes: [0], rejectionReason: null } },
    ])

    const openFirst = page.getByRole('button', { name: 'Bàn 1', exact: true })
    const openSecond = page.getByRole('button', { name: 'Bàn 2', exact: true })
    const firstHelp = page.getByRole('article', { name: 'Hỗ trợ · Bàn 1', exact: true })
    const secondHelp = page.getByRole('article', { name: 'Hỗ trợ · Bàn 2', exact: true })
    await openFirst.click()
    await expect(openFirst).toBeDisabled()
    await expect(openSecond).toBeEnabled()
    await page.getByRole('link', { name: 'Hỗ trợ và lịch sử QR', exact: true }).click()
    await expect(page).toHaveURL('/dashboard/qr-support')
    await expect(firstHelp.getByText('Chờ tiếp nhận · 2 phút', { exact: true })).toBeVisible()
    await expect(secondHelp.getByText('Chờ tiếp nhận · 0 phút', { exact: true })).toBeVisible()
    await firstHelp.getByRole('button', { name: 'Tiếp nhận' }).click()
    await expect(firstHelp.getByRole('button', { name: 'Đã xử lý' })).toBeDisabled()
    await secondHelp.getByRole('button', { name: 'Đã xử lý' }).click()
    await expect(secondHelp).toHaveCount(0)
    finishAction()
    await expect(firstHelp.getByText(/Đã tiếp nhận/)).toBeVisible()
    await page.getByRole('link', { name: 'Lịch sử yêu cầu QR', exact: true }).click()
    await expect(page).toHaveURL('/dashboard/qr-support?tab=history')
    await expect(firstHelp).toHaveCount(0)
    const historyRequest = page.getByRole('article').filter({ hasText: 'Bàn 1 · #2' })
    await expect(historyRequest.getByText('Đã xác nhận', { exact: true })).toHaveClass(/bg-emerald-100/)
    await page.getByRole('main').getByRole('link', { name: 'Đơn khách tự gọi', exact: true }).click()
    await expect(openFirst).toBeEnabled()
  } finally {
    finishRejection()
    finishAction()
  }
})

test('new QR alerts update the mobile navigation and notify the operating system in the background', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 820 })
  const help = [{ id: 1, table_name: 'Bàn 1', status: 'PENDING', type: 'CALL_STAFF', wait_seconds: 0 }]
  const requests = []
  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', role: 'WAITER' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    document.hasFocus = () => false
    window.sentNotifications = []
    window.Notification = class {
      static permission = 'default'
      static async requestPermission() {
        this.permission = 'granted'
        return this.permission
      }
      constructor(title, options) {
        this.title = title
        this.options = options
        window.sentNotifications.push(this)
      }
      close() {}
    }
  })
  await page.routeWebSocket('**/ws/websocket', () => {})
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname
    const data = path.endsWith('/qr/help') ? help : path.endsWith('/qr/requests') ? requests : []
    return route.fulfill({ json: { success: true, data } })
  })

  await page.goto('/dashboard/qr-support')
  await expect(page.getByRole('link', { name: 'Hỗ trợ QR (1)', exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Bật thông báo máy', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Tắt thông báo máy', exact: true })).toBeVisible()
  expect(await page.evaluate(() => window.sentNotifications.length)).toBe(0)
  await page.getByRole('main').getByRole('link', { name: 'Đơn khách tự gọi', exact: true }).click()
  help.push({ id: 2, table_name: 'Bàn 2', status: 'PENDING', type: 'PAYMENT', wait_seconds: 0 })
  requests.push({ id: 3, table_id: 2, table_name: 'Bàn 2', items_json: [], wait_seconds: 0 })
  await expect(page.getByRole('link', { name: 'Hỗ trợ QR (2)', exact: true })).toBeVisible({ timeout: 10000 })
  await expect(page.getByRole('button', { name: 'Khác (1)', exact: true })).toBeVisible()
  await expect.poll(() => page.evaluate(() => window.sentNotifications.map(entry => entry.title))).toEqual(expect.arrayContaining([
    'Yêu cầu hỗ trợ mới', 'Yêu cầu gọi món mới',
  ]))
  await page.evaluate(() => window.sentNotifications.find(entry => entry.title === 'Yêu cầu hỗ trợ mới').onclick())
  await expect(page).toHaveURL('/dashboard/qr-support')
  await expect(page.getByRole('article', { name: 'Hỗ trợ · Bàn 2', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
})

test('dashboard đếm và đọc một lần theo bàn đến khi xử lý hết đơn QR chờ duyệt', async ({ page }) => {
  const announcements = [{ id: 1, tableName: 'Bàn cũ' }]
  let pending = []
  const spoken = []
  let qrSocket
  let subscription
  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', role: 'WAITER' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    localStorage.setItem('kds_sound_enabled', 'false')
    window.Audio = class {
      play() {
        setTimeout(() => this.onended?.(), 0)
        return Promise.resolve()
      }
      pause() {}
    }
  })
  await page.routeWebSocket('**/ws/websocket', socket => {
    qrSocket = socket
    socket.onMessage(message => {
      const frame = String(message)
      if (frame.startsWith('CONNECT\n')) socket.send('CONNECTED\nversion:1.2\nheart-beat:0,0\n\n\0')
      if (frame.startsWith('SUBSCRIBE') && frame.includes('destination:/topic/qr-requests')) {
        subscription = frame.match(/\nid:([^\n]+)/)?.[1]
      }
    })
  })
  await page.route('**/api/v1/**', route => {
    const url = new URL(route.request().url())
    if (url.pathname.endsWith('/tts')) {
      spoken.push(url.searchParams.get('text'))
      return route.fulfill({ contentType: 'audio/mpeg', body: Buffer.alloc(200) })
    }
    let data = []
    if (url.pathname.endsWith('/qr/settings')) data = { sound_enabled: true }
    if (url.pathname.endsWith('/qr/requests')) data = pending
    if (url.pathname.endsWith('/qr/requests/announcements')) data = announcements
    return route.fulfill({ json: { success: true, data } })
  })
  const initialSnapshot = page.waitForResponse('**/qr/requests/announcements')
  await page.goto('/dashboard/qr-inbox')
  await (await initialSnapshot).finished()
  await page.getByRole('heading', { name: 'Đơn khách tự gọi' }).click()
  await expect.poll(() => subscription).toBeTruthy()

  const submit = (id, tableId, { announce = true, needsReview = true } = {}) => {
    const tableName = `Bàn ${tableId}`
    if (needsReview) pending.push({ id, table_id: tableId, table_name: tableName, items_json: [] })
    if (announce) announcements.unshift({ id, tableName })
  }
  const refresh = () => qrSocket.send(
    `MESSAGE\nsubscription:${subscription}\nmessage-id:${Date.now()}\ndestination:/topic/qr-requests\n\n{}\0`
  )
  const nav = count => page.getByRole('link', { name: `Đơn khách tự gọi (${count})`, exact: true })

  submit(2, 2)
  refresh()
  await expect(nav(1)).toBeVisible()
  await expect.poll(() => spoken).toEqual(['Bàn 2 có đơn mới'])

  submit(3, 2, { announce: false })
  submit(4, 2, { announce: false })
  refresh()
  await expect(page.getByRole('heading', { name: 'Yêu cầu món chờ duyệt (3)' })).toBeVisible()
  await expect(nav(1)).toBeVisible()

  submit(5, 3)
  submit(6, 4, { needsReview: false })
  refresh()
  await expect(nav(2)).toBeVisible()
  await expect.poll(() => spoken).toEqual(['Bàn 2 có đơn mới', 'Bàn 3 có đơn mới', 'Bàn 4 có đơn mới'])

  pending = pending.filter(request => request.id !== 2)
  refresh()
  await expect(page.getByRole('heading', { name: 'Yêu cầu món chờ duyệt (3)' })).toBeVisible()
  await expect(nav(2)).toBeVisible()

  pending = pending.filter(request => request.table_id !== 2)
  refresh()
  await expect(nav(1)).toBeVisible()

  submit(7, 2)
  refresh()
  await expect(nav(2)).toBeVisible()
  await expect.poll(() => spoken).toEqual([
    'Bàn 2 có đơn mới', 'Bàn 3 có đơn mới', 'Bàn 4 có đơn mới', 'Bàn 2 có đơn mới',
  ])
})

for (const width of [390, 820]) {
  test(`QR gọi món và sửa giỏ trên màn ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 820 })
    const submitted = []
    let requests = []
    let items = []
    const helpRequests = []
    let finishStaffCall
    const staffCallPending = new Promise(resolve => { finishStaffCall = resolve })
    const routeApi = async route => {
      const url = new URL(route.request().url())
      let data = null
      if (url.pathname === '/api/v1/tables/public/table/2' || url.pathname === '/api/v1/tables/public/qr/qr-token') data = { id: 2, name: 'Bàn 2', type: 'DRINK', status: submitted.length ? 'SERVING' : 'EMPTY', qrToken: 'qr-token' }
      else if (url.pathname === '/api/v1/tables') data = [{ id: 2, name: 'Bàn 2', type: 'DRINK', status: submitted.length ? 'SERVING' : 'EMPTY' }]
      else if (url.pathname === '/api/v1/qr/requests') data = submitted.length ? [{ id: 9, table_id: 2, status: 'PENDING' }] : []
      else if (url.pathname === '/api/v1/qr/help') data = []
      else if (url.pathname === '/api/v1/public/qr/tables/2/join') data = { id: 10, tableId: 2, tableName: 'Bàn 2', orderId: null, status: 'ACTIVE', accessToken: 'a'.repeat(64) }
      else if (url.pathname === '/api/v1/public/qr/menu') data = {
        products: [{ id: 1, name: 'Cà phê sữa', description: 'Cà phê rang xay', imageUrl: '', basePrice: 20000, hasDrinkOptions: true, category: { id: 1, name: 'Cà phê' } }],
        toppings: [
          { id: 3, name: 'Trân châu', extraPrice: 5000 },
          { id: 4, name: 'Kem muối', extraPrice: 7000 },
        ],
      }
      else if (url.pathname === '/api/v1/public/qr/session') data = {
        session: { id: 10, status: 'ACTIVE', orderId: submitted.length ? 5 : null, tableStatus: submitted.length ? 'SERVING' : 'EMPTY' },
        requests, items, help: helpRequests, total: 0,
      }
      else if (url.pathname === '/api/v1/public/qr/help') {
        const { type, note } = route.request().postDataJSON()
        if (type === 'CALL_STAFF') await staffCallPending
        helpRequests.push({ id: helpRequests.length + 1, type, note, status: 'PENDING' })
      }
      else if (url.pathname === '/api/v1/public/qr/order-requests') {
        const body = route.request().postDataJSON()
        submitted.push(body)
        requests = [
          { id: 9, status: 'PENDING', items_json: JSON.stringify(body.items) },
          { id: 8, status: 'CONFIRMED', items_json: [{ productId: 1, quantity: 2 }], unit_prices: [20000] },
          { id: 7, status: 'PARTIAL', items_json: [{ productId: 1, quantity: 3 }, { productId: 42, quantity: 1 }], accepted_indexes: [0] },
          { id: 6, status: 'REJECTED', items_json: [{ productId: 1, quantity: 1 }], rejection_reason: 'Hết món' },
        ]
        items = [
          { id: 11, product_name: 'Cà phê sữa', quantity: 2, unit_price: 20000, source: 'CUSTOMER_QR', status: 'SERVED' },
          { id: 12, product_name: 'Cà phê sữa', quantity: 3, unit_price: 20000, source: 'CUSTOMER_QR', status: 'IN_PROGRESS' },
        ]
        data = { id: 9, status: 'PENDING' }
      } else if (url.pathname === '/api/v1/public/qr/events') {
        await route.fulfill({ status: 200, contentType: 'text/event-stream', body: 'event: ready\ndata: ready\n\n' }); return
      }
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
    }
    await page.route('**/api/v1/**', routeApi)
    await page.goto('/table-2')
    await expect(page.getByText('Bàn 2 · Chưa gửi món', { exact: true })).toBeVisible()
    const dashboard = width === 390 ? await page.context().newPage() : null
    if (dashboard) {
      await dashboard.addInitScript(() => {
        localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', role: 'WAITER' }))
        localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
      })
      await dashboard.routeWebSocket('**/ws/websocket', () => {})
      await dashboard.route('**/api/v1/**', routeApi)
      await dashboard.goto('/dashboard')
      await expect(dashboard.getByRole('button', { name: /Bàn 2.*Trống/ })).toBeVisible()
      await page.bringToFront()
    }
    await page.getByRole('button', { name: 'Thêm Cà phê sữa vào giỏ' }).click()
    await expect(page.getByRole('button', { name: 'Size đồ uống' })).toContainText('L')
    const topping = page.getByRole('button', { name: 'Topping' })
    await topping.click()
    await page.getByRole('option', { name: /Trân châu/ }).click()
    await page.getByRole('option', { name: /Kem muối/ }).click()
    await topping.click()
    await page.getByRole('button', { name: 'Thêm vào giỏ' }).click()
    await page.getByRole('button', { name: 'Giỏ (1)' }).click()
    await expect(page.getByText('Topping: Trân châu, Kem muối', { exact: true })).toBeVisible()
    await expect(page.getByText('Tạm tính: 32.000')).toBeVisible()
    await page.getByRole('button', { name: 'Sửa' }).click()
    await topping.click()
    await page.getByRole('option', { name: /Kem muối/ }).click()
    await topping.click()
    await page.getByRole('textbox', { name: 'Ghi chú' }).fill('Ít ngọt')
    await page.getByRole('button', { name: 'Lưu thay đổi' }).click()
    await expect(page.getByText('Ít ngọt')).toBeVisible()
    await expect(page.getByText('Topping: Trân châu', { exact: true })).toBeVisible()
    await expect(page.getByText('Topping: Trân châu, Kem muối', { exact: true })).toHaveCount(0)
    await expect(page.getByText('Tạm tính: 25.000')).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
    const sendRequest = page.getByRole('button', { name: 'Gửi yêu cầu gọi món' })
    const confirmation = page.getByRole('dialog', { name: 'Xác nhận gửi món' })
    await sendRequest.click()
    await expect(confirmation).toBeVisible()
    await expect(confirmation).toContainText('1 × Cà phê sữa')
    await expect(confirmation).toContainText('Topping: Trân châu')
    expect(submitted).toHaveLength(0)
    await confirmation.getByRole('button', { name: 'Quay lại' }).click()
    await expect(confirmation).toBeHidden()
    await expect(page.getByText('Ít ngọt')).toBeVisible()
    expect(submitted).toHaveLength(0)
    await sendRequest.click()
    await confirmation.getByRole('button', { name: 'Xác nhận gửi' }).click()
    await expect(confirmation).toBeHidden()
    await expect(page.getByText('Bàn 2 · Đang phục vụ', { exact: true })).toBeVisible()
    if (dashboard) {
      await dashboard.bringToFront()
      const servingTable = dashboard.getByRole('button', { name: /Bàn 2.*Đang phục vụ/ })
      await expect(servingTable).toBeVisible({ timeout: 10000 })
      await expect(servingTable.getByText('1 yêu cầu QR chờ duyệt')).toBeVisible({ timeout: 10000 })
      await dashboard.close()
    }
    const orders = page.getByRole('main')
    await expect(orders.getByText('Chờ xác nhận', { exact: true })).toHaveClass(/bg-amber-100/)
    const servedCard = orders.getByRole('article').filter({ has: page.getByText('Đã phục vụ', { exact: true }) })
    await expect(servedCard.getByText('Đã xác nhận', { exact: true })).toHaveClass(/bg-emerald-100/)
    await expect(servedCard.getByText('2 × Cà phê sữa', { exact: true })).toBeVisible()
    await expect(servedCard.getByText('20.000', { exact: false })).toBeVisible()
    await expect(orders.getByText(/^2 × Cà phê sữa/)).toHaveCount(1)
    await expect(orders.getByText(/^3 × Cà phê sữa/)).toHaveCount(1)
    await expect(orders.getByText('Đã xác nhận một phần', { exact: true })).toHaveClass(/bg-blue-100/)
    await expect(orders.getByText('Đã từ chối', { exact: true })).toHaveClass(/bg-red-100/)
    await expect(orders.getByText('Không nhận', { exact: true })).toBeVisible()
    await expect(orders).not.toContainText(/#\d+/)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
    expect(submitted).toHaveLength(1)
    expect(submitted[0].items[0]).toMatchObject({ productId: 1, quantity: 1, size: 'L', toppingIds: [3], note: 'Ít ngọt' })
    if (width === 390) {
      try {
        await page.getByRole('button', { name: 'Hỗ trợ', exact: true }).click()
        const callStaff = page.getByRole('button', { name: 'Gọi nhân viên', exact: true })
        const requestPayment = page.getByRole('button', { name: 'Yêu cầu thanh toán', exact: true })
        await callStaff.click()
        await expect(callStaff).toBeDisabled()
        await expect(page.getByRole('button', { name: 'Hỗ trợ khác', exact: true })).toBeEnabled()
        await requestPayment.click()
        await expect(requestPayment).toBeDisabled()
        finishStaffCall()
        await expect(page.getByRole('button', { name: 'Đã báo thanh toán', exact: true })).toBeDisabled()
        await expect(callStaff).toBeEnabled()
        expect(helpRequests.map(request => request.type)).toEqual(['CALL_STAFF', 'PAYMENT'])
      } finally {
        finishStaffCall()
      }
    }
    await page.close()
  })
}
