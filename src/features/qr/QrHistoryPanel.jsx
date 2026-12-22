import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { qrApi } from '../../shared/lib/api'
import { formatCurrency, formatDateTime } from '../../shared/lib/utils'
import { Select } from '../../shared/components/Select'
import { Button } from '../../shared/components/Button'

const statuses = [
  { value: 'RESOLVED', label: 'Đã xử lý' }, { value: '', label: 'Tất cả' },
  { value: 'PENDING', label: 'Chờ duyệt' }, { value: 'CONFIRMED', label: 'Đã xác nhận' },
  { value: 'PARTIAL', label: 'Duyệt một phần' }, { value: 'REJECTED', label: 'Đã từ chối' },
]
function parse(value) { try { return typeof value === 'string' ? JSON.parse(value) : value || [] } catch { return [] } }

const dateFieldClass = 'block h-11 w-full min-w-0 rounded-xl border border-brand-200 bg-white px-3 text-sm text-brand-900 shadow-sm dark:border-brand-700 dark:bg-brand-800 dark:text-brand-50'

export function QrHistoryPanel({ tables, products }) {
  const navigate = useNavigate()
  const [status, setStatus] = useState('RESOLVED')
  const [tableId, setTableId] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(0)
  const params = { status, tableId: tableId || undefined, from: from || undefined, to: to || undefined, page, size: 10 }
  const { data, isLoading, error } = useQuery({ queryKey: ['qr-history', params], queryFn: () => qrApi.history(params) })
  const update = setter => value => { setter(value); setPage(0) }
  const productName = id => products.find(product => product.id === id)?.name || `Món #${id}`
  return <section className="space-y-3 rounded-2xl border border-brand-200 bg-white p-4 dark:bg-brand-800 dark:border-brand-700">
    <h2 className="text-lg font-bold">Lịch sử yêu cầu QR</h2>
    <div className="grid items-end gap-x-3 gap-y-2 sm:grid-cols-2 lg:grid-cols-4">
      <div className="min-w-0 space-y-1 text-sm">
        <span className="block">Trạng thái</span>
        <Select aria-label="Lọc trạng thái QR" value={status} onChange={update(setStatus)} options={statuses} />
      </div>
      <div className="min-w-0 space-y-1 text-sm">
        <span className="block">Bàn</span>
        <Select aria-label="Lọc bàn QR" value={tableId} onChange={update(setTableId)} options={[
          { value: '', label: 'Mọi bàn' },
          ...tables.map(table => ({ value: String(table.id), label: table.name })),
        ]} />
      </div>
      <label className="block min-w-0 space-y-1 text-sm">
        <span className="block">Từ ngày</span>
        <input type="date" value={from} onChange={event => update(setFrom)(event.target.value)} className={dateFieldClass} />
      </label>
      <label className="block min-w-0 space-y-1 text-sm">
        <span className="block">Đến ngày</span>
        <input type="date" value={to} onChange={event => update(setTo)(event.target.value)} className={dateFieldClass} />
      </label>
    </div>
    {error && <p role="alert" className="text-red-600">{error.message}</p>}
    {isLoading && <p className="text-brand-500">Đang tải lịch sử...</p>}
    {!isLoading && !data?.items?.length && <p className="text-brand-500">Không có yêu cầu phù hợp bộ lọc.</p>}
    <div className="grid gap-3 md:grid-cols-2">{data?.items?.map(request => <article key={request.id} className="rounded-xl border border-brand-200 p-3 dark:border-brand-700">
      <div className="flex flex-wrap justify-between gap-2"><b>{request.table_name} · #{request.id}</b><span className="text-sm">{statuses.find(item => item.value === request.status)?.label || request.status}</span></div>
      <p className="text-xs text-brand-500">{formatDateTime(request.created_at)} · {formatCurrency(request.estimated_total)}</p>
      <ul className="mt-2 space-y-1 text-sm">{parse(request.items_json).map((line, index) => <li key={index}>{line.quantity} × {productName(line.productId)}{request.unit_prices?.[index] != null && ` · ${formatCurrency(Number(request.unit_prices[index]) * Number(line.quantity))}`}{request.status === 'PARTIAL' && !parse(request.accepted_indexes).includes(index) ? ' · Không nhận' : ''}</li>)}</ul>
      {request.rejection_reason && <p className="mt-2 text-sm text-red-600">Lý do: {request.rejection_reason}</p>}
      <button className="mt-2 text-sm font-semibold text-brand-700 underline" onClick={() => navigate(`/dashboard/staff/order/${request.table_id}`)}>Xem đơn bàn</button>
    </article>)}</div>
    {!!data?.total && <div className="flex items-center justify-between gap-3 text-sm"><span>{data.total} yêu cầu</span><div className="flex items-center gap-2"><Button variant="outline" disabled={page === 0} onClick={() => setPage(value => value - 1)}>Trước</Button><span>Trang {page + 1}</span><Button variant="outline" disabled={(page + 1) * 10 >= data.total} onClick={() => setPage(value => value + 1)}>Sau</Button></div></div>}
  </section>
}
