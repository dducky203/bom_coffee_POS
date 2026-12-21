import { useId, useState } from 'react'
import { ChevronDown, ChevronUp, Coffee, Clock } from 'lucide-react'
import { quantities, recipeKey, recipeLabel, tableNameOf, itemTime, STATUS_LABELS } from './preparation'

const colors = {
  PENDING: 'bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-200',
  IN_PROGRESS: 'bg-blue-100 text-blue-900 dark:bg-blue-950 dark:text-blue-200',
  DONE: 'bg-emerald-100 text-emerald-900 dark:bg-emerald-950 dark:text-emerald-200',
  SERVED: 'bg-brand-100 text-brand-700 dark:bg-brand-800 dark:text-brand-200',
  CANCELLED: 'bg-red-100 text-red-800 dark:bg-red-950 dark:text-red-200',
}

export function CountBadges({ counts }) {
  return <div className="flex flex-wrap gap-1.5">
    {Object.entries(counts).filter(([, n]) => n > 0).map(([status, n]) =>
      <span key={status} className={`px-2 py-1 rounded-lg text-xs font-semibold ${colors[status]}`}>
        {STATUS_LABELS[status]}: {n}
      </span>)}
  </div>
}

export function PreparationCard({ group, mode, now, warningMinutes, disabled, onCancel }) {
  const [expanded, setExpanded] = useState(true)
  const detailsId = useId()
  const first = group.items[0]
  const recipeCount = new Set(group.items.map(recipeKey)).size
  const needed = group.counts.PENDING + group.counts.IN_PROGRESS
  const overdue = needed > 0 && now - group.time >= warningMinutes * 60000
  const tableCount = new Set(group.items.map(i => i.order?.table?.id ?? `order-${i.order?.id}`)).size
  return <article className={`min-w-0 rounded-2xl border-2 bg-white dark:bg-brand-900 overflow-hidden shadow-md ${overdue ? 'border-amber-400 dark:border-amber-600' : 'border-brand-300 dark:border-brand-600'}`}>
    <div className={`h-1.5 ${overdue ? 'bg-amber-400' : 'bg-brand-600 dark:bg-brand-400'}`} />
    <header className="p-4 sm:p-5 space-y-4">
      <div className="flex items-start gap-3">
        {mode === 'dish' && (first.product.imageUrl
          ? <img className="w-11 h-11 shrink-0 rounded-xl object-cover" src={first.product.imageUrl} alt="" loading="lazy" />
          : <div className="w-11 h-11 rounded-xl bg-brand-100 dark:bg-brand-800 flex items-center justify-center shrink-0"><Coffee size={23} /></div>)}
        <div className="min-w-0 flex-1">
          <h2 className="text-lg sm:text-xl font-extrabold leading-snug break-words">{mode === 'dish' ? first.product.name : tableNameOf(first)}</h2>
          <p className="text-sm text-brand-600 dark:text-brand-300 mt-1">{tableCount} bàn/khách · {group.items.length} lượt gọi</p>
        </div>
      </div>
      <div className="flex items-center justify-between gap-3 rounded-xl bg-brand-100 dark:bg-brand-800 px-4 py-3">
        <div className="min-w-0"><p className="text-sm font-bold">Tổng cần làm</p><p className="text-xs text-brand-600 dark:text-brand-300 mt-1">Đã nhận tự động</p></div>
        <p className="shrink-0 text-right" aria-label={`Tổng cần làm: ${needed} món`}><strong className="text-4xl font-extrabold tabular-nums">{needed}</strong><span className="ml-1 text-sm">món</span></p>
      </div>
      {mode === 'dish' && recipeCount > 1 && <p className="text-sm font-semibold text-brand-700 dark:text-brand-200">{recipeCount} yêu cầu pha chế khác nhau — xem từng bàn bên dưới</p>}
      {overdue && <p className="text-sm text-amber-800 dark:text-amber-300 font-semibold flex items-center gap-2"><Clock size={16} className="shrink-0" />Chờ quá {warningMinutes} phút</p>}
    </header>
    <button className="w-full min-h-12 px-4 sm:px-5 py-3 gap-2 touch-manipulation flex justify-between items-center text-left text-sm font-bold border-t border-brand-200 dark:border-brand-700 bg-brand-50 dark:bg-brand-800"
      onClick={() => setExpanded(v => !v)} aria-expanded={expanded} aria-controls={detailsId}>
      Chi tiết phân bổ ({group.items.length} dòng món) {expanded ? <ChevronUp size={18} className="shrink-0" /> : <ChevronDown size={18} className="shrink-0" />}
    </button>
    {expanded && <div id={detailsId} className="p-3 sm:p-4 space-y-4 bg-brand-50 dark:bg-brand-950/50">
      {group.items.map(item => {
        const counts = quantities(item)
        const remaining = counts.PENDING + counts.IN_PROGRESS
        const wait = Math.max(0, Math.floor((now - itemTime(item)) / 60000))
        return <section key={item.id} aria-label={`Dòng ${item.id} của ${tableNameOf(item)}`} className="min-w-0 rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-900 p-3 sm:p-4 space-y-3 shadow-sm">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 flex-1 break-words"><h3 className="text-base font-extrabold">{tableNameOf(item)}</h3>
              <p className="text-xs text-brand-500 mt-1">Đơn #{item.order?.id} · Dòng #{item.id}{item.order?.customerName ? ` · ${item.order.customerName}` : ''}</p>
            </div>
            <strong className="shrink-0 rounded-lg bg-brand-100 dark:bg-brand-800 px-2.5 py-1 text-lg tabular-nums">{remaining} <span className="text-xs font-semibold">món</span></strong>
          </div>
          <div className="min-w-0 break-words border-l-4 border-brand-300 dark:border-brand-500 pl-3">{mode === 'table' && <p className="font-bold mb-1">{item.product.name}</p>}<p className="text-sm leading-relaxed font-medium">{recipeLabel(item)}</p></div>
          <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-2 border-t border-brand-100 dark:border-brand-800 pt-2">
            <div className="text-xs text-brand-500 leading-relaxed">
              <time>{new Date(itemTime(item)).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })}</time>
              <p className={wait >= warningMinutes ? 'font-semibold text-amber-800 dark:text-amber-300' : ''}>Đã chờ {wait} phút</p>
              {counts.SERVED > 0 && <p>Đã giao {counts.SERVED} món</p>}
            </div>
            {item.order?.status === 'OPEN' && <button type="button" disabled={disabled}
              className="min-h-11 px-3 rounded-lg text-sm font-semibold text-red-700 dark:text-red-300 hover:bg-red-50 dark:hover:bg-red-950/50 disabled:opacity-40 touch-manipulation border border-red-200 dark:border-red-900"
              onClick={() => onCancel([item])}>Hủy món</button>}
          </div>
        </section>
      })}
    </div>}
  </article>
}
