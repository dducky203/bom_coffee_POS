export const STATUS_LABELS = {
  PENDING: 'Chờ pha chế', IN_PROGRESS: 'Đang pha chế', DONE: 'Đã xong',
  SERVED: 'Đã phục vụ', CANCELLED: 'Đã hủy',
}
export const WORKING_STATUS_LABELS = { PENDING: STATUS_LABELS.PENDING, IN_PROGRESS: STATUS_LABELS.IN_PROGRESS }

export function isWorkingItem(item) {
  if (item.id == null || !item.product || item.product.category?.name?.trim().toLowerCase() === 'khác') return false
  if (item.order?.status === 'CANCELLED' || !['PENDING', 'IN_PROGRESS'].includes(item.status)) return false
  const counts = quantities(item)
  return counts.PENDING + counts.IN_PROGRESS > 0
}

export function workingItems(items) { return items.filter(isWorkingItem) }

export function quantities(item) {
  const total = Number(item.quantity) || 0
  if (item.status === 'CANCELLED') {
    const cancelled = item.cancelledQuantity ?? total
    return { PENDING: 0, IN_PROGRESS: 0, DONE: 0, SERVED: Math.min(item.servedQuantity ?? 0, total - cancelled), CANCELLED: cancelled }
  }
  const started = item.startedQuantity ?? (item.status === 'PENDING' ? 0 : total)
  const completed = item.completedQuantity ?? (['DONE', 'SERVED'].includes(item.status) ? total : 0)
  const served = item.servedQuantity ?? (item.status === 'SERVED' ? total : 0)
  return { PENDING: total - started, IN_PROGRESS: started - completed, DONE: completed - served, SERVED: served, CANCELLED: 0 }
}

export function tableNameOf(item) {
  return item.order?.table?.name || `Mang về · Đơn #${item.order?.id}`
}

export function pendingAnnouncementGroups(items) {
  const groups = new Map()
  for (const item of [...workingItems(items)].sort((a, b) => itemTime(a) - itemTime(b) || a.id - b.id)) {
    const remaining = quantities(item).PENDING + quantities(item).IN_PROGRESS
    if (remaining <= 0) continue
    const key = item.order?.id ?? `line-${item.id}`
    if (!groups.has(key)) groups.set(key, { tableName: tableNameOf(item), items: [] })
    groups.get(key).items.push({ ...item, quantity: remaining })
  }
  return [...groups.values()]
}

// Order-item DATETIME values from the database are UTC without an offset.
// Interpret them as UTC before displaying or comparing with the device clock.
export function itemTime(item) {
  const value = item.createdAt || item.order?.createdAt
  if (!value) return 0
  const normalized = String(value).trim().replace(' ', 'T')
  return Date.parse(/(?:[zZ]|[+-]\d{2}:?\d{2})$/.test(normalized) ? normalized : `${normalized}Z`)
}

export function recipeKey(item) {
  return JSON.stringify([
    item.product?.id ?? `unknown-${item.id}`, item.size ?? null, item.temperature ?? null,
    item.icePercent ?? null, item.sugarPercent ?? null,
    item.toppingKey ?? null, (item.note || '').trim(),
    item.optionId ?? null, item.optionLabel ?? null,
  ])
}

export function recipeLabel(item) {
  return [...new Set([
    item.size && `Size ${item.size}`,
    item.temperature && (item.temperature === 'HOT' ? 'Nóng' : 'Lạnh'),
    item.icePercent != null && `Đá ${item.icePercent}%`,
    item.sugarPercent != null && `Đường ${item.sugarPercent}%`,
    ...(item.note || '').split(' | '),
  ].filter(Boolean))].join(' · ') || 'Bình thường'
}

function searchKey(value) {
  return String(value).toLocaleLowerCase('vi').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd')
}

export function groupPreparation(items, { mode = 'dish', status = 'ALL', search = '' } = {}) {
  const groups = new Map()
  const needle = searchKey(search.trim())
  for (const item of items) {
    if (!isWorkingItem(item)) continue
    const counts = quantities(item)
    if (status !== 'ALL' && (!WORKING_STATUS_LABELS[status] || !counts[status])) continue
    if (needle && !searchKey(`${item.product.name} ${item.optionLabel || ''} ${tableNameOf(item)} #${item.order?.id}`).includes(needle)) continue
    const optionKey = item.optionLabel ? JSON.stringify([item.optionId, item.optionLabel]) : ''
    const key = mode === 'dish' ? `product-${item.product.id ?? `line-${item.id}`}${optionKey}` : `table-${item.order?.table?.id ?? `order-${item.order?.id}`}`
    if (!groups.has(key)) groups.set(key, { key, items: [], counts: Object.fromEntries(Object.keys(STATUS_LABELS).map(s => [s, 0])) })
    const group = groups.get(key)
    group.items.push(item)
    for (const s of Object.keys(group.counts)) group.counts[s] += counts[s]
  }
  return [...groups.values()].map(group => {
    group.items.sort((a, b) => itemTime(a) - itemTime(b) || a.id - b.id)
    const waiting = group.items.filter(i => quantities(i).PENDING > 0)
    group.time = itemTime(waiting[0] || group.items[0])
    group.hasWaiting = waiting.length > 0
    return group
  }).sort((a, b) => Number(b.hasWaiting) - Number(a.hasWaiting) || a.time - b.time || a.items[0].id - b.items[0].id)
}

export const ACTION_STATUS = { START: 'PENDING', COMPLETE: 'IN_PROGRESS', SERVE: 'DONE', CANCEL: 'CANCELLED' }
export function availableFor(item, action) {
  if (action === 'SERVE') return item.status === 'CANCELLED' ? 0 : Math.max(0, item.quantity - quantities(item).SERVED)
  return action === 'CANCEL' ? (item.status === 'CANCELLED' ? 0 : item.quantity) : quantities(item)[ACTION_STATUS[action]]
}

// The returned IDs, quantities and versions are a snapshot; new arrivals never enter it.
export function allocateOldest(items, action, quantity) {
  const available = items.reduce((sum, item) => sum + availableFor(item, action), 0)
  if (!Number.isInteger(quantity) || quantity <= 0 || quantity > available) throw new Error('Số lượng không hợp lệ')
  let remaining = quantity
  const allocations = []
  for (const item of [...items].sort((a, b) => itemTime(a) - itemTime(b) || a.id - b.id)) {
    const take = Math.min(remaining, availableFor(item, action))
    if (take > 0) allocations.push({ itemId: item.id, quantity: take, expectedVersion: item.version })
    remaining -= take
  }
  return allocations
}
