import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { ArrowLeft, RefreshCw } from 'lucide-react'
import { kdsApi } from '../../shared/lib/api'
import { Button } from '../../shared/components/Button'
import { CountBadges } from './PreparationCard'
import { itemTime, quantities, recipeLabel, STATUS_LABELS, tableNameOf } from './preparation'

const today = () => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
const defaults = () => ({ from: today(), to: today(), status: '', keyword: '', page: 0, size: 20 })
const field = 'min-h-11 min-w-0 w-full px-3 rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800 text-base'
const formatTime = value => value ? new Date(itemTime({ createdAt: value })).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' }) : '—'

export function KdsHistoryPage() {
  const [filters, setFilters] = useState(defaults)
  const [params, setParams] = useState(defaults)
  const { data, isLoading, isFetching, error, refetch } = useQuery({
    queryKey: ['kds-history', params], queryFn: () => kdsApi.history(params),
    refetchOnReconnect: 'always', refetchOnWindowFocus: true,
  })
  const validDates = Boolean(filters.from && filters.to && filters.from <= filters.to)
  const reset = () => { const values = defaults(); setFilters(values); setParams(values) }
  return <div className="h-full min-h-0 overflow-y-auto text-brand-900 dark:text-brand-50 space-y-4 pb-4">
    <header className="flex flex-wrap justify-between items-center gap-3">
      <div><h1 className="text-xl sm:text-2xl font-bold">Lịch sử pha chế</h1>
        <p className="text-sm text-brand-500 mt-1">Tra cứu món đã xong, đã phục vụ và đã hủy.</p>
      </div>
      <Link to="/kds" className="min-h-11 px-3 rounded-xl border border-brand-200 dark:border-brand-700 flex items-center gap-2 text-sm font-bold"><ArrowLeft size={18} />Quay lại pha chế</Link>
    </header>
    <form className="rounded-2xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-900 p-3 sm:p-4 space-y-3"
      onSubmit={event => { event.preventDefault(); if (validDates) setParams({ ...filters, keyword: filters.keyword.trim(), page: 0 }) }}>
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <label className="text-sm min-w-0 space-y-1 block">Từ ngày<input type="date" required className={field} value={filters.from} onChange={e => setFilters({ ...filters, from: e.target.value })} /></label>
        <label className="text-sm min-w-0 space-y-1 block">Đến ngày<input type="date" required className={field} value={filters.to} onChange={e => setFilters({ ...filters, to: e.target.value })} /></label>
        <label className="text-sm min-w-0 space-y-1 block">Trạng thái<select className={field} value={filters.status} onChange={e => setFilters({ ...filters, status: e.target.value })}>
          <option value="">Tất cả lịch sử</option>{['DONE', 'SERVED', 'CANCELLED'].map(s => <option key={s} value={s}>{STATUS_LABELS[s]}</option>)}
        </select></label>
        <label className="text-sm min-w-0 space-y-1 block">Số dòng/trang<select className={field} value={filters.size} onChange={e => setFilters({ ...filters, size: Number(e.target.value) })}>
          {[20, 50, 100].map(size => <option key={size} value={size}>{size}</option>)}
        </select></label>
      </div>
      <label className="text-sm block space-y-1">Tìm món, bàn hoặc mã đơn<input type="search" className={field} placeholder="Tên món, bàn, #mã đơn…" value={filters.keyword} onChange={e => setFilters({ ...filters, keyword: e.target.value })} /></label>
      <div className="flex flex-wrap items-center gap-2">
        <Button type="submit" className="min-h-11 rounded-xl" disabled={!validDates || isFetching}>Lọc lịch sử</Button>
        <Button variant="outline" className="min-h-11 rounded-xl" onClick={reset}>Hôm nay</Button>
        <Button variant="outline" className="h-11 w-11 p-0 rounded-xl" onClick={() => refetch()} disabled={isFetching} aria-label="Làm mới lịch sử"><RefreshCw size={18} /></Button>
        <span className="text-xs text-brand-500">Lọc theo thời điểm cập nhật gần nhất (giờ Việt Nam).</span>
      </div>
      {!validDates && <p role="alert" className="text-sm text-red-600">Chọn ngày bắt đầu không sau ngày kết thúc.</p>}
    </form>
    {error ? <p role="alert" className="text-red-600">Không tải được lịch sử: {error.message}</p>
      : isLoading ? <p className="text-center p-6">Đang tải lịch sử…</p>
        : <section aria-label="Kết quả lịch sử pha chế" className="space-y-3">
          <p className="text-sm text-brand-500">{data?.totalElements ?? 0} dòng món phù hợp</p>
          {!data?.content?.length ? <p className="text-center p-8">Không có lịch sử phù hợp với bộ lọc.</p> :
            <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,20rem),1fr))] gap-3">
              {data.content.map(item => <article key={item.id} className="min-w-0 break-words rounded-2xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-900 p-4 space-y-2">
                <h2 className="text-lg font-bold">{item.product?.name} · {item.quantity} món</h2>
                <p className="text-sm font-semibold">{tableNameOf(item)} · Đơn #{item.order?.id}</p>
                <p className="text-sm text-brand-600 dark:text-brand-300">{recipeLabel(item)}</p>
                <CountBadges counts={quantities(item)} />
                <div className="text-xs text-brand-500 space-y-1"><p>Gọi món: {formatTime(item.createdAt)}</p><p>Cập nhật: {formatTime(item.updatedAt || item.createdAt)}</p><p>Dòng món #{item.id}</p></div>
              </article>)}
            </div>}
          {(data?.totalPages ?? 0) > 0 && <div className="flex flex-wrap items-center justify-center gap-3 pt-2">
            <Button className="min-h-11" variant="outline" disabled={params.page === 0 || isFetching} onClick={() => setParams(p => ({ ...p, page: p.page - 1 }))}>Trang trước</Button>
            <span className="text-sm">Trang {params.page + 1} / {data.totalPages}</span>
            <Button className="min-h-11" variant="outline" disabled={params.page + 1 >= data.totalPages || isFetching} onClick={() => setParams(p => ({ ...p, page: p.page + 1 }))}>Trang sau</Button>
          </div>}
        </section>}
  </div>
}
