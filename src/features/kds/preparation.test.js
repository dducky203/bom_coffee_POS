import test from 'node:test'
import assert from 'node:assert/strict'
import { allocateOldest, availableFor, groupPreparation, itemTime, pendingAnnouncementGroups, quantities, recipeKey } from './preparation.js'
import { billableQuantityOf, drinkAmountOf, drinkCountOf, mergeOrderItems } from '../../shared/lib/utils.js'

const item = (id, overrides = {}) => ({
  id, version: 0, quantity: 1, status: 'PENDING', createdAt: `2026-12-20T10:0${id}:00`,
  product: { id: 1, name: 'Nước cam', category: { name: 'Nước ép' } },
  order: { id: id + 100, status: 'OPEN', table: { id, name: `Bàn ${id}` } },
  ...overrides,
})

test('queue timestamps without an offset use UTC, so a new order does not look seven hours old', () => {
  const placedAt = '2026-12-21T09:42:00.000'
  const expected = Date.parse('2026-12-21T09:42:00.000Z')
  assert.equal(itemTime(item(1, { createdAt: placedAt })), expected)
  assert.equal(itemTime(item(1, { createdAt: `${placedAt}Z` })), expected)
  assert.equal(itemTime(item(1, { createdAt: '2026-12-21T16:42:00+07:00' })), expected)
  assert.equal(Math.floor((expected + 60_000 - itemTime(item(1, { createdAt: placedAt }))) / 60_000), 1)
})

test('reminder reads only unfinished quantities in order and keeps each table separate', () => {
  const first = item(1, { quantity: 3, status: 'IN_PROGRESS', startedQuantity: 3, completedQuantity: 1, note: 'Ít đường' })
  const second = item(2, { quantity: 2, order: first.order })
  const later = item(3, { quantity: 1 })
  const done = item(4, { status: 'DONE' })
  const groups = pendingAnnouncementGroups([later, done, second, first])
  assert.deepEqual(groups.map(group => group.tableName), ['Bàn 1', 'Bàn 3'])
  assert.deepEqual(groups[0].items.map(line => [line.id, line.quantity]), [[1, 2], [2, 2]])
  assert.equal(groups[0].items[0].note, 'Ít đường')
  assert.deepEqual(groups[1].items.map(line => [line.id, line.quantity]), [[3, 1]])
  assert.equal(pendingAnnouncementGroups([done]).length, 0)
})

test('groups by product ID and preserves original lines, tables and total quantities', () => {
  const input = [item(1), item(2, { quantity: 2 }), item(3, { quantity: 2, product: { id: 2, name: 'Cà phê sữa' } }), item(4, { quantity: 3, product: { id: 2, name: 'Cà phê sữa' } })]
  const copy = structuredClone(input)
  const groups = groupPreparation(input)
  assert.deepEqual(groups.map(g => g.counts.PENDING), [3, 5])
  assert.deepEqual(groups[0].items.map(i => i.order.table.id), [1, 2])
  assert.deepEqual(input, copy)
  assert.equal(groupPreparation([item(1), item(2, { product: { id: 2, name: 'Nước cam' } })]).length, 2)
})

test('dish grouping combines recipe differences while preserving each original preparation request', () => {
  const base = item(1)
  for (const change of [{ size: 'L' }, { temperature: 'HOT' }, { sugarPercent: 0 }, { icePercent: 0 }, { toppingKey: '8' }, { note: 'Không đường' }]) {
    assert.notEqual(recipeKey(base), recipeKey({ ...base, ...change }))
    const other = item(2, change)
    const groups = groupPreparation([base, other])
    assert.equal(groups.length, 1)
    assert.equal(groups[0].counts.PENDING, 2)
    assert.deepEqual(groups[0].items, [base, other])
  }
  assert.equal(groupPreparation([item(1), item(2, { note: 'Không đường', quantity: 2 }), item(3)])[0].counts.PENDING, 4)
  assert.equal(groupPreparation([item(1), item(2, { note: 'Không đường' })], { mode: 'table' }).length, 2)
})

test('partial completion and serving conserve quantities; late arrivals stay pending', () => {
  const working = item(1, { quantity: 5, status: 'IN_PROGRESS', startedQuantity: 5, completedQuantity: 3, servedQuantity: 1 })
  assert.deepEqual(quantities(working), { PENDING: 0, IN_PROGRESS: 2, DONE: 2, SERVED: 1, CANCELLED: 0 })
  const group = groupPreparation([working, item(2, { quantity: 2 })])[0]
  assert.equal(group.counts.PENDING, 2)
  assert.equal(group.counts.IN_PROGRESS, 2)
  assert.deepEqual(allocateOldest(group.items, 'COMPLETE', 2), [{ itemId: 1, quantity: 2, expectedVersion: 0 }])
})

test('partial completion allocates FIFO across orders and accepts a specific table', () => {
  const a = item(1, { status: 'IN_PROGRESS', quantity: 2, version: 3 })
  const b = item(2, { status: 'IN_PROGRESS', quantity: 3 })
  assert.deepEqual(allocateOldest([b, a], 'COMPLETE', 3), [
    { itemId: 1, quantity: 2, expectedVersion: 3 }, { itemId: 2, quantity: 1, expectedVersion: 0 },
  ])
  assert.deepEqual(allocateOldest([b], 'COMPLETE', 1), [{ itemId: 2, quantity: 1, expectedVersion: 0 }])
  for (const invalid of [0, -1, 6, 1.5, NaN]) assert.throws(() => allocateOldest([a, b], 'COMPLETE', invalid))
})

test('cancelled/non-kitchen items are excluded from active work and pending filter hides zero-pending groups', () => {
  const input = [item(1, { status: 'CANCELLED' }), item(2, { product: { id: 2, name: 'Khăn', category: { name: 'Khác' } } }), item(3, { status: 'DONE' })]
  assert.equal(groupPreparation(input).length, 0)
  assert.equal(groupPreparation(input, { status: 'PENDING' }).length, 0)
  assert.equal(groupPreparation(input, { status: 'CANCELLED' }).length, 0)
  assert.equal(groupPreparation([item(1, { order: { status: 'CANCELLED' } })]).length, 0)
})

test('working screen never includes historical rows, even with stale cached data or a historical filter', () => {
  const history = ['DONE', 'SERVED', 'CANCELLED'].map((status, index) => item(index + 1, { status, createdAt: '2024-06-09T09:00:00' }))
  for (const status of ['ALL', 'DONE', 'SERVED', 'CANCELLED']) assert.equal(groupPreparation(history, { status }).length, 0)
  const progress = item(4, { quantity: 5, startedQuantity: 5, completedQuantity: 3, status: 'IN_PROGRESS' })
  assert.equal(groupPreparation([...history, progress])[0].counts.IN_PROGRESS, 2)
  assert.equal(groupPreparation([...history, { ...progress, status: 'DONE', completedQuantity: 5 }]).length, 0)
})

test('search, oldest-first order and table mode keep distinct order IDs', () => {
  const a = item(1)
  const b = item(2, { order: { id: 102, table: { id: 1, name: 'Bàn 1' } } })
  assert.equal(groupPreparation([b, a], { search: 'nuoc cam' })[0].items[0].id, 1)
  assert.equal(groupPreparation([a, b], { search: '#102' })[0].items.length, 1)
  assert.equal(groupPreparation([a, b], { search: 'ban 1', mode: 'table' }).length, 1)
  assert.deepEqual(groupPreparation([a, b], { mode: 'table' })[0].items.map(i => i.order.id), [101, 102])
})

test('delivery needs no kitchen completion and allocates only undelivered quantities', () => {
  const accepted = item(1, { quantity: 3, status: 'IN_PROGRESS', startedQuantity: 3, completedQuantity: 1, servedQuantity: 1 })
  const late = item(2, { quantity: 2, status: 'IN_PROGRESS', startedQuantity: 2, completedQuantity: 0, servedQuantity: 0 })
  assert.equal(availableFor(accepted, 'SERVE'), 2)
  assert.equal(availableFor(item(3, { status: 'CANCELLED' }), 'SERVE'), 0)
  assert.equal(availableFor(item(4, { status: 'SERVED' }), 'SERVE'), 0)
  assert.deepEqual(allocateOldest([accepted, late], 'SERVE', 4), [
    { itemId: 1, quantity: 2, expectedVersion: 0 }, { itemId: 2, quantity: 2, expectedVersion: 0 },
  ])
})

test('checkout cancellation preserves served quantities in history, totals and merged invoice rows', () => {
  const partial = item(1, { quantity: 5, unitPrice: 10000, status: 'CANCELLED', servedQuantity: 3, cancelledQuantity: 2 })
  const full = item(2, { quantity: 2, unitPrice: 10000, status: 'CANCELLED' })
  assert.deepEqual(quantities(partial), { PENDING: 0, IN_PROGRESS: 0, DONE: 0, SERVED: 3, CANCELLED: 2 })
  assert.equal(billableQuantityOf(partial), 3)
  assert.equal(billableQuantityOf(full), 0)
  assert.equal(drinkCountOf({ items: [partial, full] }), 3)
  assert.equal(drinkAmountOf({ items: [partial, full] }), 30000)
  const [merged] = mergeOrderItems([partial, full])
  assert.equal(merged.quantity, 7)
  assert.equal(merged.billableQuantity, 3)
  assert.equal(merged.cancelledQuantity, 4)
  assert.equal(groupPreparation([partial, full]).length, 0)
})
