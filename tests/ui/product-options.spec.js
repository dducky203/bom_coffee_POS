import { expect, test } from '@playwright/test'

test('dashboard options work at the counter and by QR at the same price', async ({ page }) => {
  const names = ['Kem cheese', 'Kem muối', 'Không kem']
  const category = { id: 1, name: 'Đồ uống', active: true }
  const product = { id: 1, name: 'Trà sữa', basePrice: 30000, active: true, hasDrinkOptions: false, category }
  const table = { id: 1, name: 'Bàn 1', type: 'DRINK', status: 'EMPTY' }
  const visit = { id: 42, tableId: table.id, tableName: table.name, status: 'ACTIVE', accessToken: 'a'.repeat(64) }
  const counterItems = []
  const qrRequests = []

  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    localStorage.setItem('kds_sound_enabled', 'false')
  })
  await page.routeWebSocket('**/ws/websocket', socket => socket.onMessage(() => {}))
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.replace('/api/v1', '')
    let data = []
    if (path === '/categories') data = [category]
    if (path === '/products') data = [product]
    if (path === '/products/1' && route.request().method() === 'PUT') {
      const { optionGroup } = route.request().postDataJSON()
      product.optionGroup = {
        label: optionGroup.label,
        choices: optionGroup.choices.map((choice, index) => ({ ...choice, id: choice.id ?? `option-${index + 1}` })),
      }
      data = product
    }
    if (path === '/tables') data = [table]
    if (path === '/orders/table/1') data = null
    if (path === '/orders/submit') {
      counterItems.push(...route.request().postDataJSON().items)
      data = { id: 11 }
    }
    if (path === '/kds/queue') data = counterItems.map((line, index) => ({
      ...line, id: index + 1, status: 'IN_PROGRESS', startedQuantity: line.quantity,
      product, order: { id: 11, status: 'OPEN', table },
      optionLabel: product.optionGroup.choices.find(choice => choice.id === line.optionId)?.label,
    }))
    if (path === '/tables/public/table/1') data = { ...table, qrToken: 'fixture' }
    if (path === '/public/qr/tables/1/join') data = visit
    if (path === '/public/qr/menu') data = { products: [product], toppings: [] }
    if (path === '/public/qr/session') data = { session: visit, requests: qrRequests, items: [], help: [] }
    if (path === '/public/qr/order-requests') {
      const { items } = route.request().postDataJSON()
      qrRequests.push({
        id: 19, status: 'PENDING', items_json: items, unit_prices: items.map(() => product.basePrice),
        option_labels: items.map(line => product.optionGroup.choices.find(choice => choice.id === line.optionId)?.label),
      })
      data = { id: 19, status: 'PENDING' }
    }
    if (path === '/public/qr/events') return route.fulfill({ contentType: 'text/event-stream', body: 'event: ready\ndata: ready\n\n' })
    await route.fulfill({ json: { success: true, data } })
  })

  await page.goto('/menu')
  await page.getByRole('button', { name: 'Sửa món Trà sữa' }).click()
  const editor = page.getByRole('dialog', { name: 'Sửa món nước' })
  await editor.getByRole('button', { name: 'Thêm nhóm lựa chọn' }).click()
  await editor.getByRole('textbox', { name: 'Tên nhóm' }).fill('Loại kem')
  for (const [index, name] of names.entries()) {
    if (index) await editor.getByRole('button', { name: 'Thêm lựa chọn', exact: true }).click()
    await editor.getByRole('textbox', { name: `Lựa chọn ${index + 1}`, exact: true }).fill(name)
  }
  await editor.getByRole('button', { name: 'Lưu', exact: true }).click()
  await expect(editor).toBeHidden()
  expect(product.optionGroup.choices.map(choice => choice.label)).toEqual(names)

  const selectChoice = async name => {
    await page.getByRole('button', { name: 'Loại kem', exact: true }).click()
    await page.getByRole('option', { name, exact: true }).click()
  }
  const add = page.getByRole('button', { name: 'Thêm vào giỏ', exact: true })
  await page.goto('/order/1')
  for (const name of names) {
    await page.getByTitle('Trà sữa', { exact: true }).click()
    await expect(add).toBeDisabled()
    await selectChoice(name)
    await add.click()
    await expect(page.getByText(`Trà sữa · ${name}`, { exact: true })).toBeVisible()
  }
  const receipt = page.locator('[class~="print:block"]')
  for (const name of names) await expect(receipt.getByText(`Trà sữa · ${name} (Mới)`, { exact: true })).toHaveCount(1)
  await page.getByRole('button', { name: 'Gửi order — trả sau (3 món)', exact: true }).click()
  await expect.poll(() => counterItems.map(line => line.optionId)).toEqual(product.optionGroup.choices.map(choice => choice.id))
  expect(counterItems.every(line => line.quantity === 1 && !line.note)).toBe(true)
  await page.goto('/kds')
  for (const name of names) await expect(page.getByRole('heading', { name: `Trà sữa · ${name}`, exact: true })).toBeVisible()

  await page.setViewportSize({ width: 390, height: 820 })
  await page.goto('/table-1')
  for (const name of names) {
    await page.getByRole('button', { name: 'Chọn Trà sữa', exact: true }).click()
    await expect(add).toBeDisabled()
    await selectChoice(name)
    await add.click()
  }
  await page.getByRole('button', { name: /^Mở giỏ hàng/ }).click()
  for (const name of names) await expect(page.getByText(`Trà sữa · ${name}`, { exact: true })).toBeVisible()
  await page.getByRole('button', { name: /Gửi yêu cầu/ }).click()
  const confirmation = page.getByRole('dialog', { name: 'Xác nhận gửi món' })
  await expect(confirmation.getByText('90.000 ₫', { exact: true })).toBeVisible()
  await confirmation.getByRole('button', { name: 'Xác nhận gửi' }).click()
  for (const name of names) await expect(page.getByText(`1 × Trà sữa · ${name}`, { exact: false })).toBeVisible()
  expect(qrRequests[0].items_json.map(line => line.optionId)).toEqual(product.optionGroup.choices.map(choice => choice.id))
  expect(qrRequests[0].items_json.every(line => !line.note)).toBe(true)
})

test('menu visibility switches work in both directions and permanent deletion requires confirmation', async ({ page }) => {
  const category = { id: 1, name: 'Đồ uống', sortOrder: 0, active: true }
  const product = { id: 2, name: 'Cacao', basePrice: 25000, active: true, category }
  const topping = { id: 3, name: 'Trân châu', extraPrice: 5000, sortOrder: 0, active: true }
  const entries = [
    { label: 'món', item: product, path: '/api/v1/products' },
    { label: 'danh mục', item: category, path: '/api/v1/categories' },
    { label: 'topping', item: topping, path: '/api/v1/toppings' },
  ]
  const visibilityChanges = []
  const deleted = new Set()

  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
  })
  await page.routeWebSocket('**/ws/websocket', socket => socket.onMessage(() => {}))
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname
    const list = entries.find(entry => entry.path === path)
    const target = entries.find(entry => `${entry.path}/${entry.item.id}/active` === path)
    const permanent = entries.find(entry => `${entry.path}/${entry.item.id}/permanent` === path)
    if (permanent && route.request().method() === 'DELETE') {
      if (permanent.item === category && !deleted.has(product.id)) {
        return route.fulfill({ status: 409, json: { success: false, message: 'Danh mục còn chứa món.' } })
      }
      deleted.add(permanent.item.id)
    }
    if (target && route.request().method() === 'PATCH') {
      const { active } = route.request().postDataJSON()
      visibilityChanges.push({ id: target.item.id, active })
      target.item.active = active
    }
    return route.fulfill({ json: { success: true, data: list && !deleted.has(list.item.id) ? [list.item] : [] } })
  })

  await page.goto('/menu')
  const productSwitch = page.getByRole('switch', { name: 'Hiển thị món Cacao', exact: true })
  await productSwitch.click()
  await page.getByRole('dialog', { name: 'Ẩn món?', exact: true }).getByRole('button', { name: 'Quay lại', exact: true }).click()
  await expect(productSwitch).toBeChecked()
  expect(visibilityChanges).toEqual([])

  for (const entry of entries) {
    const visibility = page.getByRole('switch', { name: `Hiển thị ${entry.label} ${entry.item.name}`, exact: true })
    await expect(visibility).toBeChecked()
    await visibility.click()
    const dialog = page.getByRole('dialog', { name: `Ẩn ${entry.label}?`, exact: true })
    await expect(dialog.getByText(entry.item.name, { exact: true })).toBeVisible()
    expect(visibilityChanges).not.toContainEqual({ id: entry.item.id, active: false })
    await dialog.getByRole('button', { name: `Ẩn ${entry.label}`, exact: true }).click()
    await expect(dialog).toBeHidden()
    await expect(visibility).not.toBeChecked()
    expect(visibilityChanges).toContainEqual({ id: entry.item.id, active: false })

    await visibility.click()
    await expect(visibility).toBeChecked()
    expect(visibilityChanges).toContainEqual({ id: entry.item.id, active: true })
  }
  expect(visibilityChanges).toHaveLength(entries.length * 2)

  await page.getByRole('button', { name: 'Xóa vĩnh viễn danh mục Đồ uống', exact: true }).click()
  const categoryDialog = page.getByRole('dialog', { name: 'Xóa vĩnh viễn danh mục?', exact: true })
  await categoryDialog.getByRole('button', { name: 'Xóa vĩnh viễn', exact: true }).click()
  await expect(categoryDialog.getByRole('alert')).toHaveText('Danh mục còn chứa món.')
  await categoryDialog.getByRole('button', { name: 'Quay lại', exact: true }).click()
  expect(deleted.size).toBe(0)

  for (const entry of entries) {
    const remove = page.getByRole('button', { name: `Xóa vĩnh viễn ${entry.label} ${entry.item.name}`, exact: true })
    await remove.click()
    const dialog = page.getByRole('dialog', { name: `Xóa vĩnh viễn ${entry.label}?`, exact: true })
    await expect(dialog.getByText(entry.item.name, { exact: true })).toBeVisible()
    expect(deleted.has(entry.item.id)).toBe(false)
    await dialog.getByRole('button', { name: 'Xóa vĩnh viễn', exact: true }).click()
    await expect(remove).toHaveCount(0)
  }
  expect(deleted.size).toBe(entries.length)
})
