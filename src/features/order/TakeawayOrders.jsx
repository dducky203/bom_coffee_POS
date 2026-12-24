import { useQuery } from '@tanstack/react-query'
import { ChevronLeft, Plus } from 'lucide-react'
import { Link } from 'react-router-dom'
import { orderApi } from '../../shared/lib/api'
import { formatCurrency } from '../../shared/lib/utils'
import { nameWithOption } from '../../shared/lib/drinkOptions'
import { Button } from '../../shared/components/Button'
import { availableFor } from '../kds/preparation'

export function TakeawayOrders({ tableId, path }) {
  const { data: orders = [], isLoading, error } = useQuery({
    queryKey: ['orders', 'takeaway', tableId],
    queryFn: () => orderApi.listTakeaway(tableId),
    refetchInterval: 10000,
    refetchOnWindowFocus: true,
  })

  return (
    <section className="mx-auto min-h-0 w-full max-w-4xl space-y-4 overflow-y-auto text-brand-900 dark:text-brand-50">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <Link to="/dashboard" aria-label="Quay lại sơ đồ bàn" className="grid h-11 w-11 place-items-center rounded-lg hover:bg-brand-100 dark:hover:bg-brand-800">
            <ChevronLeft size={22} />
          </Link>
          <h1 className="text-2xl font-bold">Đơn mang về</h1>
        </div>
        <Link to={`${path}?new=1`} className="inline-flex min-h-11 items-center gap-2 rounded-lg bg-brand-600 px-4 text-sm font-semibold text-white hover:bg-brand-700">
          <Plus size={18} /> Tạo đơn mang về
        </Link>
      </header>
      <h2 className="text-lg font-semibold">Đơn cần xử lý ({orders.length})</h2>
      {isLoading && <p role="status" className="text-sm text-brand-600">Đang tải đơn mang về...</p>}
      {error && <p role="alert" className="text-sm text-red-600">{error.message}</p>}
      {!isLoading && !error && orders.length === 0 && <p className="rounded-lg border border-brand-200 bg-white p-4 text-sm text-brand-600 dark:border-brand-700 dark:bg-brand-800 dark:text-brand-300">Chưa có đơn mang về cần xử lý.</p>}
      <div className="grid gap-3 sm:grid-cols-2">
        {orders.map(order => (
          <Link key={order.id} to={`${path}?orderId=${order.id}`} className="flex min-w-0 items-start justify-between gap-3 rounded-xl border border-brand-200 bg-white p-4 hover:border-brand-500 dark:border-brand-700 dark:bg-brand-800">
            <div className="min-w-0 break-words">
              <p className="font-semibold">{order.customerName || 'Chưa có tên khách'}</p>
              <p className="text-sm text-brand-600 dark:text-brand-300">Đơn #{order.id}</p>
              {['COMPLETED', 'PAID'].includes(order.status) && <p className="text-sm text-brand-600 dark:text-brand-300">Đã thanh toán · Chờ giao</p>}
            </div>
            <span className="shrink-0 font-semibold">{formatCurrency(order.finalAmount)}</span>
          </Link>
        ))}
      </div>
    </section>
  )
}

export function TakeawayPickup({ order, path, pendingItemIds, onServeItems, error }) {
  const readyItems = order.items.filter(item => availableFor(item, 'SERVE') > 0)
  const availableItems = readyItems.filter(item => !pendingItemIds.has(item.id))
  return (
    <section className="mx-auto min-h-0 w-full max-w-4xl space-y-4 overflow-y-auto text-brand-900 dark:text-brand-50">
      <Link to={path} className="inline-flex min-h-11 items-center gap-2 text-sm font-semibold"><ChevronLeft size={18} />Đơn mang về</Link>
      <header>
        <h1 className="break-words text-2xl font-bold">{order.customerName || 'Khách mang về'}</h1>
        <p className="text-sm text-brand-600 dark:text-brand-300">Đơn #{order.id} · Đã thanh toán</p>
      </header>
      {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
      {readyItems.length === 0 && <p className="text-sm font-semibold text-emerald-700 dark:text-emerald-300">Đã giao toàn bộ món.</p>}
      {readyItems.length > 1 && (
        <Button disabled={availableItems.length === 0} onClick={() => onServeItems(availableItems)}>Đã giao tất cả</Button>
      )}
      <ul className="space-y-2">
        {readyItems.map(item => (
          <li key={item.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-brand-200 bg-white p-4 dark:border-brand-700 dark:bg-brand-800">
            <div className="min-w-0 break-words">
              <p className="font-semibold">{nameWithOption(item.product?.name, item.optionLabel)}</p>
              {item.note && <p className="text-sm text-brand-600 dark:text-brand-300">{item.note}</p>}
            </div>
            <Button variant="outline" disabled={pendingItemIds.has(item.id)} onClick={() => onServeItems([item])}>Đã giao {availableFor(item, 'SERVE')}</Button>
          </li>
        ))}
      </ul>
    </section>
  )
}
