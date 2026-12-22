import React, { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { tablesQuery } from '../../shared/lib/queries'
import { Coffee, ShoppingBag, Search } from 'lucide-react'
import { Skeleton } from '../../shared/components/Loading'
import { qrApi } from '../../shared/lib/api'

const TAKEAWAY_NAME = 'Mang về'

function isTakeawayTable(table) {
  return (table?.name || '').trim().toLowerCase() === TAKEAWAY_NAME.toLowerCase()
}

export function TableMapPage() {
  const [filter, setFilter] = useState('ALL')
  const [statusFilter, setStatusFilter] = useState('ALL')
  const [zoneFilter, setZoneFilter] = useState('ALL')
  const [search, setSearch] = useState('')
  const navigate = useNavigate()
  const { data: tables = [], isLoading, error, refetch } = useQuery(tablesQuery)
  const { data: qrRequests = [] } = useQuery({ queryKey: ['qr-requests'], queryFn: qrApi.requests, refetchInterval: 10000 })
  const qrPendingByTable = useMemo(() => qrRequests.reduce((counts, request) => {
    counts[request.table_id] = (counts[request.table_id] || 0) + 1
    return counts
  }, {}), [qrRequests])

  const takeawayTable = useMemo(
    () => tables.find(isTakeawayTable),
    [tables]
  )

  const floorTables = useMemo(
    () => tables.filter(t => !isTakeawayTable(t)),
    [tables]
  )
  const zones = useMemo(() => [...new Map(floorTables.filter(table => table.zone?.id != null)
    .map(table => [table.zone.id, table.zone])).values()], [floorTables])

  const stats = useMemo(() => {
    const total = floorTables.length
    const serving = floorTables.filter(t => t.status === 'SERVING').length
    return { total, serving }
  }, [floorTables])

  const visible = useMemo(() => {
    return floorTables.filter(t => (filter === 'ALL' || t.type === filter) &&
      (statusFilter === 'ALL' || t.status === statusFilter) &&
      (zoneFilter === 'ALL' || String(t.zone?.id) === zoneFilter) &&
      t.name?.toLocaleLowerCase('vi').includes(search.trim().toLocaleLowerCase('vi')))
  }, [floorTables, filter, statusFilter, zoneFilter, search])

  const showTakeaway = (filter === 'ALL' || filter === 'DRINK') && zoneFilter === 'ALL' && takeawayTable &&
    (statusFilter === 'ALL' || takeawayTable.status === statusFilter) &&
    takeawayTable.name.toLocaleLowerCase('vi').includes(search.trim().toLocaleLowerCase('vi'))

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4">
        <div>
          <div className="flex items-center gap-3">
            <h1 className="text-2xl font-bold text-brand-900 dark:text-brand-50">Sơ đồ bàn</h1>
            <span className="text-xs font-semibold px-2.5 py-1 rounded-full bg-brand-100 dark:bg-brand-800 text-brand-700 dark:text-brand-300">
              Đang phục vụ: {stats.serving}/{stats.total} bàn
            </span>
          </div>
          <p className="text-sm text-brand-500 dark:text-brand-400 mt-0.5">Quản lý trạng thái bàn và order</p>
        </div>

        <div className="flex max-w-full overflow-x-auto bg-white dark:bg-brand-800 p-1 rounded-xl border border-brand-200 dark:border-brand-700 shadow-sm">
          <button
            aria-pressed={filter === 'ALL'}
            className={`min-h-11 px-4 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
              filter === 'ALL'
                ? 'bg-brand-700 text-white shadow-sm'
                : 'text-brand-600 dark:text-brand-300 hover:bg-brand-50 dark:hover:bg-brand-700'
            }`}
            onClick={() => setFilter('ALL')}
          >
            Tất cả
          </button>
          <button
            aria-pressed={filter === 'DRINK'}
            className={`min-h-11 px-4 py-1.5 rounded-lg text-xs font-semibold transition-colors flex items-center gap-1.5 whitespace-nowrap ${
              filter === 'DRINK'
                ? 'bg-brand-700 text-white shadow-sm'
                : 'text-brand-600 dark:text-brand-300 hover:bg-brand-50 dark:hover:bg-brand-700'
            }`}
            onClick={() => setFilter('DRINK')}
          >
            <Coffee size={14} /> Bàn nước
          </button>
          <button
            aria-pressed={filter === 'BILLIARD'}
            className={`min-h-11 px-4 py-1.5 rounded-lg text-xs font-semibold transition-colors flex items-center gap-1.5 whitespace-nowrap ${
              filter === 'BILLIARD'
                ? 'bg-brand-700 text-white shadow-sm'
                : 'text-brand-600 dark:text-brand-300 hover:bg-brand-50 dark:hover:bg-brand-700'
            }`}
            onClick={() => setFilter('BILLIARD')}
          >
            <span className="w-3.5 h-3.5 rounded-full bg-zinc-800 text-white text-[9px] font-bold text-center leading-[14px]">8</span>
            Bàn Bi-a
          </button>
        </div>
      </div>

      <div className="flex flex-col sm:flex-row gap-2">
        <label className="relative flex-1 min-w-0">
          <Search size={18} className="absolute left-3 top-1/2 -translate-y-1/2 text-brand-500" />
          <input type="search" value={search} onChange={event => setSearch(event.target.value)}
            placeholder="Tìm bàn…" aria-label="Tìm bàn" className="w-full min-h-11 rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800 pl-10 pr-3 text-sm" />
        </label>
        <select aria-label="Lọc trạng thái bàn" value={statusFilter} onChange={event => setStatusFilter(event.target.value)}
          className="min-h-11 min-w-40 rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800 px-3 text-sm">
          <option value="ALL">Mọi trạng thái</option><option value="EMPTY">Trống</option><option value="SERVING">Đang phục vụ</option><option value="RESERVED">Đặt trước</option>
        </select>
        {zones.length > 0 && <select aria-label="Lọc khu vực" value={zoneFilter} onChange={event => setZoneFilter(event.target.value)}
          className="min-h-11 min-w-40 rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800 px-3 text-sm">
          <option value="ALL">Mọi khu vực</option>
          {zones.map(zone => <option key={zone.id} value={zone.id}>{zone.name}</option>)}
        </select>}
      </div>
      {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 dark:bg-red-950 p-3 text-red-800 dark:text-red-200 text-sm">Không tải được sơ đồ bàn. <button type="button" onClick={() => refetch()} className="underline font-bold min-h-11 px-2">Thử lại</button></div>}
      {isLoading && <div role="status" aria-label="Đang tải sơ đồ bàn" className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,10rem),1fr))] gap-3">{Array.from({ length: 8 }, (_, index) => <Skeleton key={index} className="h-32" />)}</div>}

      <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,10rem),1fr))] gap-3 sm:gap-4">
        {showTakeaway && (
          <button
            type="button"
            onClick={() => navigate(`/dashboard/staff/order/${takeawayTable.id}`)}
            className={`flex flex-col min-h-32 rounded-xl p-4 transition-colors duration-200 text-left border shadow-sm hover:shadow-md touch-manipulation ${
              takeawayTable.status === 'SERVING'
                ? 'bg-emerald-600 border-emerald-700 text-white hover:bg-emerald-700'
                : 'bg-gradient-to-br from-emerald-50 to-teal-50 dark:from-emerald-950/40 dark:to-teal-950/30 border-emerald-200 dark:border-emerald-800 text-emerald-950 dark:text-emerald-50 hover:from-emerald-100 hover:to-teal-100'
            }`}
          >
            <div className="flex justify-between items-start w-full mb-auto">
              <div>
                <p className={`text-[11px] font-semibold uppercase tracking-wide ${
                  takeawayTable.status === 'SERVING' ? 'text-white/80' : 'text-emerald-600 dark:text-emerald-400'
                }`}>
                  Order mang về
                </p>
                <span className="font-bold text-base sm:text-lg tracking-tight">
                  {takeawayTable.name}
                </span>
              </div>
              <ShoppingBag
                size={20}
                className={takeawayTable.status === 'SERVING' ? 'text-white/90' : 'text-emerald-600 dark:text-emerald-400'}
              />
            </div>
            <div className="flex justify-between items-end w-full mt-2">
              <span className={`text-xs px-2 py-0.5 rounded-md font-medium ${
                takeawayTable.status === 'SERVING'
                  ? 'bg-black/20 text-white'
                  : 'bg-emerald-100/80 dark:bg-emerald-900/50 text-emerald-700 dark:text-emerald-300'
              }`}>
                Takeaway
              </span>
              <span className={`text-xs font-semibold ${
                takeawayTable.status === 'SERVING' ? 'text-white' : 'text-emerald-600 dark:text-emerald-400'
              }`}>
                {takeawayTable.status === 'SERVING' ? 'Đang có đơn' : 'Tạo đơn mới'}
              </span>
            </div>
          </button>
        )}

        {visible.map(table => {
          const isServing = table.status === 'SERVING'
          const isReserved = table.status === 'RESERVED'
          const isBilliard = table.type === 'BILLIARD'
          const qrPending = qrPendingByTable[table.id] || 0

          return (
            <button
              key={table.id}
              onClick={() => navigate(qrPending ? '/dashboard/qr-inbox' : `/dashboard/staff/order/${table.id}`)}
              className={`flex flex-col min-h-32 rounded-xl p-4 transition-colors duration-200 text-left border shadow-sm hover:shadow-md touch-manipulation ${
                qrPending
                  ? 'bg-amber-50 dark:bg-amber-950 border-amber-500 ring-2 ring-amber-300 text-brand-900 dark:text-brand-50'
                  : isServing
                  ? 'bg-brand-600 border-brand-700 text-white hover:bg-brand-700'
                  : isReserved
                  ? 'bg-amber-600 border-amber-700 text-white hover:bg-amber-700'
                  : 'bg-white dark:bg-brand-800/60 border-brand-200 dark:border-brand-700 text-brand-900 dark:text-brand-50 hover:bg-brand-50/60 dark:hover:bg-brand-800'
              }`}
            >
              <div className="flex justify-between items-start w-full mb-auto">
                <span className="min-w-0">
                  <span className="block font-bold text-base sm:text-lg tracking-tight break-words">{table.name}</span>
                  {qrPending > 0 && <span className="mt-1 inline-block rounded-md bg-amber-600 px-2 py-0.5 text-xs font-bold text-white">{qrPending} yêu cầu QR chờ duyệt</span>}
                  {table.zone?.name && <span className={`block text-xs mt-0.5 ${(isServing || isReserved) && !qrPending ? 'text-white/80' : 'text-brand-500 dark:text-brand-300'}`}>{table.zone.name}</span>}
                </span>
                <span className={isServing && !qrPending ? 'text-white/80' : 'text-brand-400'}>
                  {isBilliard ? (
                    <span className="inline-block w-4 h-4 rounded-full bg-zinc-800 text-white text-[10px] font-bold text-center leading-[16px]">8</span>
                  ) : (
                    <Coffee size={18} />
                  )}
                </span>
              </div>

              <div className="flex justify-between items-end w-full mt-2">
                <span className={`text-xs px-2 py-0.5 rounded-md font-medium ${
                  isServing && !qrPending
                    ? 'bg-black/20 text-white'
                    : 'bg-brand-100/70 dark:bg-brand-700 text-brand-600 dark:text-brand-300'
                }`}>
                  {table.capacity != null ? `${table.capacity} chỗ` : (isBilliard ? 'Bi-a' : 'Bàn nước')}
                </span>
                <span className={`text-xs font-semibold ${
                  isServing && !qrPending ? 'text-white font-bold' : 'text-brand-500 dark:text-brand-400'
                }`}>
                  {isServing ? 'Đang phục vụ' : isReserved ? 'Đặt trước' : table.status === 'EMPTY' ? 'Trống' : table.status}
                </span>
              </div>
            </button>
          )
        })}
      </div>

      {!showTakeaway && visible.length === 0 && !isLoading && (
        <div className="p-10 text-center bg-white dark:bg-brand-800/40 rounded-xl border border-brand-200 dark:border-brand-700">
          <p className="text-brand-500 text-sm">Không có bàn phù hợp bộ lọc.</p>
        </div>
      )}
    </div>
  )
}
