import { expect, test } from '@playwright/test'

test('staff deletion requires confirmation and refreshes the list', async ({ page }) => {
  const staff = [
    { id: 1, username: 'manager', fullName: 'Quản lý', role: 'ADMIN', active: true },
    { id: 2, username: 'demo-staff', fullName: 'Nhân viên thử', role: 'WAITER', active: true },
  ]
  const attempts = []
  let reject = true

  await page.addInitScript(() => {
    localStorage.setItem('bom_user', JSON.stringify({ id: 1, username: 'manager', role: 'ADMIN' }))
    localStorage.setItem('bom_token', `fixture.${btoa(JSON.stringify({ exp: 4102444800 }))}.fixture`)
  })
  await page.routeWebSocket('**/ws/websocket', socket => socket.onMessage(() => {}))
  await page.route('**/api/v1/**', route => {
    const path = new URL(route.request().url()).pathname
    let data = []
    if (path.endsWith('/users')) data = { content: staff, totalPages: 1, totalElements: staff.length }
    if (path.endsWith('/users/stats')) data = { total: staff.length, active: staff.length, locked: 0 }
    if (path.endsWith('/users/2') && route.request().method() === 'DELETE') {
      attempts.push(path)
      if (reject) {
        return route.fulfill({ status: 400, json: { success: false, message: 'Tài khoản còn liên kết với dữ liệu cần giữ lại.' } })
      }
      staff.splice(1, 1)
      data = null
    }
    return route.fulfill({ json: { success: true, data } })
  })

  await page.goto('/dashboard/staff')
  const remove = page.getByRole('button', { name: 'Xóa vĩnh viễn tài khoản demo-staff' })
  const dialog = page.getByRole('dialog', { name: 'Xóa vĩnh viễn tài khoản?' })
  await expect(page.getByRole('button', { name: 'Xóa vĩnh viễn tài khoản manager' })).toBeDisabled()
  await remove.click()
  await expect(dialog.getByText('@demo-staff', { exact: true })).toBeVisible()
  await dialog.getByRole('button', { name: 'Giữ tài khoản', exact: true }).click()
  expect(attempts).toHaveLength(0)

  await page.setViewportSize({ width: 390, height: 820 })
  await remove.click()
  const confirm = dialog.getByRole('button', { name: 'Xóa vĩnh viễn', exact: true })
  await confirm.click()
  await expect(dialog.getByRole('alert')).toContainText('Tài khoản còn liên kết')
  await expect(remove).toBeVisible()
  reject = false
  await confirm.click()
  await expect(dialog).toBeHidden()
  await expect(remove).toBeHidden()
  await expect(page.getByRole('navigation', { name: 'Phân trang' })).toContainText('1 nhân viên')
  expect(attempts).toHaveLength(2)
})
