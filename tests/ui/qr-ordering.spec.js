import { test, expect } from '@playwright/test'

test('duyệt và từ chối QR chỉ khóa yêu cầu đang xử lý', async ({ page }) => {
  const waiting = [3, 4, 5].map(id => ({
    id,
    table_id: id === 5 ? 2 : 1,
    table_name: id === 5 ? 'Bàn 2' : 'Bàn 1',
    estimated_total: 20000,
    items_json: [{ productId: 1, quantity: 1 }],
  }))
  const decisions = []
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
    if (path.endsWith('/qr/requests')) data = waiting
    if (path.endsWith('/qr/requests/history')) data = { items: [], total: 0 }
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
    const first = page.getByRole('article', { name: /Bàn 1 · #3/ })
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
  } finally {
    finishRejection()
  }
})

for (const width of [390, 820]) {
  test(`QR gọi món và sửa giỏ trên màn ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 820 })
    const submitted = []
    let requests = []
    await page.route('**/api/v1/**', async route => {
      const url = new URL(route.request().url())
      let data = null
      if (url.pathname === '/api/v1/tables/public/table/2' || url.pathname === '/api/v1/tables/public/qr/qr-token') data = { id: 2, name: 'Bàn 2', type: 'DRINK', status: 'SERVING', qrToken: 'qr-token' }
      else if (url.pathname === '/api/v1/public/qr/tables/2/join') data = { id: 10, tableId: 2, tableName: 'Bàn 2', orderId: 5, status: 'ACTIVE', accessToken: 'a'.repeat(64) }
      else if (url.pathname === '/api/v1/public/qr/menu') data = { products: [{ id: 1, name: 'Cà phê sữa', description: 'Cà phê rang xay', imageUrl: '', basePrice: 20000, hasDrinkOptions: true, category: { id: 1, name: 'Cà phê' } }], toppings: [{ id: 3, name: 'Trân châu', extraPrice: 5000 }] }
      else if (url.pathname === '/api/v1/public/qr/session') data = { session: { id: 10, status: 'ACTIVE' }, requests, items: [], help: [], total: 0 }
      else if (url.pathname === '/api/v1/public/qr/order-requests') {
        const body = route.request().postDataJSON()
        submitted.push(body)
        requests = [{ id: 9, status: 'PENDING', items_json: JSON.stringify(body.items), estimated_total: 25000 }]
        data = { id: 9, status: 'PENDING' }
      } else if (url.pathname === '/api/v1/public/qr/events') {
        await route.fulfill({ status: 200, contentType: 'text/event-stream', body: 'event: ready\ndata: ready\n\n' }); return
      }
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
    })
    await page.goto('/table-2')
    await page.getByRole('button', { name: 'Thêm Cà phê sữa vào giỏ' }).click()
    await expect(page.getByRole('button', { name: 'Size đồ uống' })).toContainText('L')
    const topping = page.getByRole('button', { name: 'Topping' })
    await topping.click()
    await page.getByRole('option', { name: /Trân châu/ }).click()
    await topping.click()
    await page.getByRole('button', { name: 'Thêm vào giỏ' }).click()
    await page.getByRole('button', { name: 'Giỏ (1)' }).click()
    await page.getByRole('button', { name: 'Sửa' }).click()
    await page.getByRole('textbox', { name: 'Ghi chú' }).fill('Ít ngọt')
    await page.getByRole('button', { name: 'Lưu thay đổi' }).click()
    await expect(page.getByText('Ít ngọt')).toBeVisible()
    await expect(page.getByText('Tạm tính: 25.000')).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy()
    const sendRequest = page.getByRole('button', { name: 'Gửi yêu cầu gọi món' })
    const confirmation = page.getByRole('dialog', { name: 'Xác nhận gửi món' })
    await sendRequest.click()
    await expect(confirmation).toBeVisible()
    await expect(confirmation).toContainText('1 × Cà phê sữa')
    expect(submitted).toHaveLength(0)
    await confirmation.getByRole('button', { name: 'Quay lại' }).click()
    await expect(confirmation).toBeHidden()
    await expect(page.getByText('Ít ngọt')).toBeVisible()
    expect(submitted).toHaveLength(0)
    await sendRequest.click()
    await confirmation.getByRole('button', { name: 'Xác nhận gửi' }).click()
    await expect(confirmation).toBeHidden()
    await expect(page.getByText('Yêu cầu #9')).toBeVisible()
    expect(submitted).toHaveLength(1)
    expect(submitted[0].items[0]).toMatchObject({ productId: 1, quantity: 1, size: 'L', toppingIds: [3], note: 'Ít ngọt' })
    await page.close()
  })
}
