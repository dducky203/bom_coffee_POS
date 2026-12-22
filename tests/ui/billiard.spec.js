import { test, expect } from '@playwright/test'

async function setup(page, playing = []) {
  const state = { requests: [], pending: new Map(), sessions: new Map(), finished: [], errors: [] }
  const tables = [1, 2, 3, 4].map(id => ({ id, name: `Bida ${id}`, type: 'BILLIARD', status: playing.includes(id) ? 'SERVING' : 'EMPTY' }))
  const session = id => ({ id: 100 + id, sessionId: 100 + id, status: 'PLAYING', startTime: new Date().toISOString(), currentAmount: 0, elapsedSeconds: 0 })
  for (const id of playing) state.sessions.set(id, session(id))
  page.on('pageerror', error => state.errors.push(error.message))
  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'fixture', fullName: 'Test', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
    localStorage.setItem('kds_sound_enabled', 'false')
  })
  await page.routeWebSocket('**/ws/websocket', socket => socket.onMessage(() => {}))
  await page.route('**/api/v1/**', async route => {
    if (route.request().method() === 'OPTIONS') return route.fulfill({ status: 204, headers: { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Headers': '*', 'Access-Control-Allow-Methods': '*' } })
    const path = new URL(route.request().url()).pathname
    const match = path.match(/\/billiard\/(\d+)\/(current|start|stop)$/)
    let data = []
    if (path === '/api/v1/tables') data = tables
    if (path === '/api/v1/orders/table/1') data = { id: 101, status: 'OPEN', table: tables[0], items: [], billiardSessions: [
      ...state.finished, ...[...state.sessions.values()].filter(s => s.sessionId === 101).map(s => ({ ...s, status: 'PLAYING', totalAmount: 0 }))
    ], totalAmount: state.finished.reduce((sum, s) => sum + s.totalAmount, 0), finalAmount: state.finished.reduce((sum, s) => sum + s.totalAmount, 0) }
    if (match) {
      const id = Number(match[1]), action = match[2]
      if (action === 'current') data = state.sessions.get(id) || null
      else {
        state.requests.push({ id, action, body: route.request().postDataJSON() })
        const failure = await new Promise(resolve => state.pending.set(`${id}/${action}`, resolve))
        state.pending.delete(`${id}/${action}`)
        if (failure) return route.fulfill({ status: 409, json: { success: false, message: failure } })
        if (action === 'start') { data = session(id); state.sessions.set(id, data) }
        else { data = { ...state.sessions.get(id), endTime: new Date().toISOString(), totalAmount: 5000, status: 'FINISHED', sessionNo: state.finished.length + 1 }; state.sessions.delete(id); state.finished.push(data) }
      }
    }
    await route.fulfill({ json: { success: true, data } })
  })
  state.complete = async (id, action, error = null) => {
    await expect.poll(() => state.pending.has(`${id}/${action}`)).toBe(true)
    state.pending.get(`${id}/${action}`)(error)
  }
  await page.goto('/billiard')
  for (const id of [1, 2, 3, 4]) await expect(page.getByRole('region', { name: `Bida ${id}`, exact: true })).toBeVisible()
  return state
}
const card = (page, id) => page.getByRole('region', { name: `Bida ${id}`, exact: true })
const start = (page, id) => card(page, id).getByRole('button', { name: 'Bắt đầu tính giờ', exact: true })

test('starting two tables concurrently only locks each pending table and handles reversed responses', async ({ page }) => {
  const state = await setup(page)
  await start(page, 1).evaluate(button => { button.click(); button.click() })
  await expect(card(page, 1).getByRole('button', { name: 'Đang bắt đầu…', exact: true })).toBeDisabled()
  for (const id of [2, 3, 4]) await expect(start(page, id)).toBeEnabled()
  await start(page, 2).click()
  await expect.poll(() => state.requests.length).toBe(2)
  expect(state.requests.map(r => r.id)).toEqual([1, 2])
  await expect(card(page, 1)).toHaveAttribute('aria-busy', 'true')
  await expect(card(page, 2)).toHaveAttribute('aria-busy', 'true')
  await state.complete(2, 'start')
  await expect(card(page, 2).getByRole('button', { name: 'Kết thúc', exact: true })).toBeEnabled()
  await expect(card(page, 1).getByRole('button', { name: 'Đang bắt đầu…', exact: true })).toBeDisabled()
  await expect(start(page, 3)).toBeEnabled()
  await expect(start(page, 4)).toBeEnabled()
  await state.complete(1, 'start')
  await expect(card(page, 1).getByRole('button', { name: 'Kết thúc', exact: true })).toBeEnabled()
  expect(state.errors).toEqual([])
})

test('a failed start unlocks only its own table and can be retried while another request is pending', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const state = await setup(page)
  await start(page, 1).click()
  await start(page, 2).click()
  await state.complete(1, 'start', 'Không thể bắt đầu phiên thử nghiệm')
  await expect(start(page, 1)).toBeEnabled()
  await expect(page.getByRole('alert')).toContainText('Không thể bắt đầu phiên thử nghiệm')
  await expect(card(page, 2).getByRole('button', { name: 'Đang bắt đầu…', exact: true })).toBeDisabled()
  await start(page, 1).click()
  await expect.poll(() => state.requests.length).toBe(3)
  await state.complete(1, 'start')
  await state.complete(2, 'start')
  await expect(card(page, 1).getByRole('button', { name: 'Kết thúc', exact: true })).toBeEnabled()
  await expect(card(page, 2).getByRole('button', { name: 'Kết thúc', exact: true })).toBeEnabled()
  expect(state.errors).toEqual([])
})

test('stopping one table closes confirmation and keeps other cards usable', async ({ page }) => {
  const state = await setup(page, [1, 2])
  await start(page, 3).click()
  await card(page, 1).getByRole('button', { name: 'Kết thúc', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: 'Kết thúc giờ chơi Bi-a', exact: true })
  await dialog.getByRole('button', { name: 'Xác nhận', exact: true }).evaluate(button => { button.click(); button.click() })
  await expect(dialog).toHaveCount(0)
  await expect(card(page, 1).getByRole('button', { name: 'Đang kết thúc…', exact: true })).toBeDisabled()
  await expect(card(page, 2).getByRole('button', { name: 'Kết thúc', exact: true })).toBeEnabled()
  await expect(start(page, 4)).toBeEnabled()
  await start(page, 4).click()
  await expect(card(page, 4).getByRole('button', { name: 'Đang bắt đầu…', exact: true })).toBeDisabled()
  await expect.poll(() => state.requests.filter(r => r.action === 'stop').length).toBe(1)
  expect(state.requests.find(r => r.action === 'stop').body).toEqual({ sessionId: 101 })
  await state.complete(1, 'stop')
  await expect(dialog).toHaveCount(0)
  await expect(start(page, 1)).toBeEnabled()
  await expect(card(page, 3).getByRole('button', { name: 'Đang bắt đầu…', exact: true })).toBeDisabled()
  await state.complete(3, 'start')
  await state.complete(4, 'start')
  await expect(card(page, 3).getByRole('button', { name: 'Kết thúc', exact: true })).toBeEnabled()
  expect(state.errors).toEqual([])
})

test('Order chốt tiền stops the timer and cannot start another session by a repeated tap', async ({ page }) => {
  const state = await setup(page, [1])
  await page.goto('/order/1')
  await expect(page.getByRole('button', { name: 'Kết thúc (Chốt tiền)', exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Kết thúc (Chốt tiền)', exact: true }).click()
  await expect.poll(() => state.requests.filter(r => r.action === 'stop').length).toBe(1)
  await state.complete(1, 'stop')
  await expect(page.getByRole('button', { name: 'Kết thúc (Chốt tiền)', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Bắt đầu phiên mới', exact: true })).toBeVisible()
  await expect(page.getByText('Phiên 1', { exact: true }).first()).toBeVisible()
  await page.getByRole('button', { name: 'Bắt đầu phiên mới', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: 'Bắt đầu phiên Bi-a mới?', exact: true })
  await expect(dialog).toBeVisible()
  expect(state.requests.filter(r => r.action === 'start')).toHaveLength(0)
  await dialog.getByRole('button', { name: 'Hủy', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.requests.filter(r => r.action === 'start')).toHaveLength(0)
  await page.getByRole('button', { name: 'Bắt đầu phiên mới', exact: true }).click()
  await dialog.getByRole('button', { name: 'Bắt đầu phiên mới', exact: true }).click()
  await expect.poll(() => state.requests.filter(r => r.action === 'start').length).toBe(1)
  await state.complete(1, 'start')
  await expect(page.getByRole('button', { name: 'Kết thúc (Chốt tiền)', exact: true })).toBeVisible()
  expect(state.errors).toEqual([])
})
