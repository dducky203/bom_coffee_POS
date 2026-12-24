import { useMutation, useMutationState, useQuery, useQueryClient } from '@tanstack/react-query'
import { Coffee, History, Maximize2, RefreshCw, SlidersHorizontal, Volume2, VolumeX } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import toast from 'react-hot-toast'
import { Link, useOutletContext } from 'react-router-dom'
import { Button } from '../../shared/components/Button'
import { ConfirmModal } from '../../shared/components/ConfirmModal'
import { Skeleton } from '../../shared/components/Loading'
import { Pagination } from '../../shared/components/Pagination'
import { kdsApi } from '../../shared/lib/api'
import { audioService } from '../../shared/lib/audioService'
import { PreparationCard } from './PreparationCard'
import { groupPreparation, pendingAnnouncementGroups, quantities, recipeKey, tableNameOf, workingItems } from './preparation'

const REMINDER_INTERVAL_MS = 3 * 60 * 1000
const QUEUE_PAGE_SIZE = 24
const preparationKey = ['kds-preparation']

export function KdsPage() {
  const queryClient = useQueryClient()
  const { realtimeConnected = false } = useOutletContext() || {}
  const [mode, setMode] = useState('dish')
  const [search, setSearch] = useState('')
  const [showSettings, setShowSettings] = useState(false)
  const [page, setPage] = useState(0)
  const [warningMinutes, setWarningMinutes] = useState(() => {
    const value = Number(localStorage.getItem('kds-warning-minutes'))
    return value >= 1 && value <= 120 ? value : 10
  })
  const [sound, setSound] = useState(() => audioService.getSoundEnabled())
  const [now, setNow] = useState(Date.now())
  const [online, setOnline] = useState(navigator.onLine)
  const [cancel, setCancel] = useState(null)
  const previous = useRef(null)
  const queueRegion = useRef(null)
  const nextReminderAt = useRef(Date.now() + REMINDER_INTERVAL_MS)
  const { data: queue = [], isLoading, isFetching, error, refetch, dataUpdatedAt } = useQuery({
    queryKey: ['kds-queue'], queryFn: () => kdsApi.queue(), select: workingItems,
    refetchInterval: realtimeConnected ? 20000 : 5000,
    refetchIntervalInBackground: true, refetchOnReconnect: 'always', refetchOnWindowFocus: true,
  })
  useEffect(() => {
    audioService.setKdsActive(true)
    const onInteraction = () => audioService.unlock()
    window.addEventListener('pointerdown', onInteraction, { once: true })
    window.addEventListener('keydown', onInteraction, { once: true })
    return () => {
      window.removeEventListener('pointerdown', onInteraction)
      window.removeEventListener('keydown', onInteraction)
      audioService.setKdsActive(false)
    }
  }, [])
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 10000)
    const sync = () => setOnline(navigator.onLine)
    window.addEventListener('online', sync)
    window.addEventListener('offline', sync)
    return () => { clearInterval(timer); window.removeEventListener('online', sync); window.removeEventListener('offline', sync) }
  }, [])
  useEffect(() => {
    const onUpdate = event => {
      const old = previous.current?.get(event.detail?.itemId)
      if (event.detail?.status === 'CANCELLED' && old && old.startedQuantity > 0) {
        toast.error(`Món đang pha vừa bị hủy: ${tableNameOf(old)} · Đơn #${old.order?.id}: ${old.product.name}`, { duration: 12000 })
      }
    }
    window.addEventListener('kds-item-update', onUpdate)
    return () => window.removeEventListener('kds-item-update', onUpdate)
  }, [])
  useEffect(() => { setPage(0) }, [mode, search])
  useEffect(() => {
    if (!dataUpdatedAt) return
    if (previous.current) {
      let added = 0
      const newByOrder = new Map()
      const changes = []
      for (const item of queue) {
        const old = previous.current.get(item.id)
        const increase = old ? Math.max(0, item.quantity - old.quantity) : quantities(item).PENDING + quantities(item).IN_PROGRESS
        added += increase
        if (increase > 0) {
          const key = item.order?.id ?? item.id
          if (!newByOrder.has(key)) newByOrder.set(key, { tableName: tableNameOf(item), items: [] })
          newByOrder.get(key).items.push({ ...item, quantity: increase })
        }
        if (old && (old.startedQuantity > 0 || ['IN_PROGRESS', 'DONE', 'SERVED'].includes(old.status)) &&
          ((item.status === 'CANCELLED' && old.status !== 'CANCELLED') || item.quantity !== old.quantity || recipeKey(item) !== recipeKey(old))) {
          changes.push(`${tableNameOf(item)} · Đơn #${item.order?.id}: ${item.product?.name}`)
        }
      }
      if (added) {
        nextReminderAt.current = Date.now() + REMINDER_INTERVAL_MS
        toast.success(`Đã nhận thêm ${added} món`)
        if (sound) for (const order of newByOrder.values()) audioService.announceNewOrder(order)
      }
      if (changes.length) toast.error(`Lưu ý: món đang pha/đã xong vừa được sửa hoặc hủy.\n${changes.join('\n')}`, { duration: 12000 })
    }
    previous.current = new Map(queue.map(item => [item.id, item]))
  }, [queue, dataUpdatedAt, sound])
  useEffect(() => {
    if (!sound || !online || error || !queue.length || Date.now() < nextReminderAt.current) return
    if (audioService.announcePendingQueue(pendingAnnouncementGroups(queue))) {
      nextReminderAt.current = Date.now() + REMINDER_INTERVAL_MS
    }
  }, [now, queue, sound, online, error])

  const mutation = useMutation({
    mutationKey: preparationKey,
    // Cancelling separate lines can update the same order total.
    scope: { id: 'kds-preparation' },
    mutationFn: ({ action, items }) => kdsApi.prepare(action, items),
    retry: false,
    onSettled: () => Promise.all(['kds-queue', 'kds-history', 'order-by-table', 'tables']
      .map(key => queryClient.invalidateQueries({ queryKey: [key] }))),
  })
  const pendingAllocations = useMutationState({
    filters: { mutationKey: preparationKey, status: 'pending' },
    select: entry => entry.state.variables.items,
  })
  const pendingItemIds = new Set(pendingAllocations.flat().map(item => item.itemId))
  const groups = useMemo(() => groupPreparation(queue, { mode, search }), [queue, mode, search])
  const totalPages = Math.ceil(groups.length / QUEUE_PAGE_SIZE)
  const pageStart = Math.min(page, Math.max(0, totalPages - 1)) * QUEUE_PAGE_SIZE
  const changePage = nextPage => {
    setPage(nextPage)
    queueRegion.current?.scrollTo({ top: 0 })
    queueRegion.current?.scrollIntoView({ block: 'start' })
  }
  const total = useMemo(() => queue.reduce((result, item) => {
    const counts = quantities(item)
    return result + counts.PENDING + counts.IN_PROGRESS
  }, 0), [queue])
  const stale = items => items?.some(i => queue.find(q => q.id === i.id)?.version !== i.version)
  const disabled = !online || Boolean(error)
  const toggleSound = () => {
    audioService.unlock()
    audioService.setSoundEnabled(!sound)
    if (!sound) audioService.speakText('Đã bật tự động đọc đơn')
    else audioService.stop()
    setSound(!sound)
  }

  return <div className="kds-page flex flex-col min-h-0 min-w-0 h-full text-brand-900 dark:text-brand-50 gap-3">
    <header className="space-y-3 shrink-0">
      <div className="flex items-center justify-between gap-2">
        <h1 className="min-w-0 text-xl sm:text-2xl font-extrabold flex items-center gap-2"><Coffee className="hidden min-[360px]:block shrink-0" />Pha chế</h1>
        <div className="flex gap-1 sm:gap-2 shrink-0">
          <Button className="h-11 w-11 p-0 touch-manipulation" variant="outline" onClick={toggleSound} aria-label={sound ? 'Tắt âm thanh' : 'Bật âm thanh'}>{sound ? <Volume2 size={20} /> : <VolumeX size={20} />}</Button>
          <Button className="h-11 w-11 p-0 touch-manipulation" variant="outline" onClick={() => refetch()} disabled={isFetching || !online} aria-label="Làm mới"><RefreshCw size={20} className={isFetching ? 'animate-spin' : ''} /></Button>
          <Button className="h-11 w-11 p-0 touch-manipulation" variant="outline" onClick={() => {
            const promise = document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen?.()
            promise?.catch(() => toast.error('Thiết bị không hỗ trợ toàn màn hình'))
          }} aria-label="Toàn màn hình"><Maximize2 size={20} /></Button>
        </div>
      </div>
      <p className="text-xs text-brand-500" role="status">{!online ? 'Mất mạng — tạm dừng thao tác' : realtimeConnected ? 'Đang đồng bộ trực tiếp' : 'Đang kết nối trực tiếp · kiểm tra dữ liệu mỗi 5 giây'}</p>
      <div className="flex flex-wrap gap-2 items-center">
        <div className="flex shrink-0 rounded-xl border border-brand-200 dark:border-brand-700 overflow-hidden">
          {[['dish', 'Theo món'], ['table', 'Theo bàn']].map(([value, label]) => <button key={value} onClick={() => setMode(value)} aria-pressed={mode === value}
            className={`px-3 sm:px-4 min-h-11 touch-manipulation font-bold text-sm ${mode === value ? 'bg-brand-700 text-white' : 'bg-white dark:bg-brand-800'}`}>{label}</button>)}
        </div>
        <input value={search} onChange={e => setSearch(e.target.value)} type="search" aria-label="Tìm món, bàn hoặc mã đơn"
          placeholder="Tìm món, bàn, mã đơn…" className="order-last md:order-none w-full md:w-auto min-h-11 md:flex-1 min-w-0 text-base px-3 rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800" />
        <Button variant="outline" className="ml-auto min-h-11 rounded-xl gap-2 px-3 touch-manipulation" aria-expanded={showSettings} aria-controls="kds-settings" onClick={() => setShowSettings(v => !v)}>
          <SlidersHorizontal size={18} /><span>Tùy chọn</span>
        </Button>
      </div>
      {showSettings && <div id="kds-settings" className="flex flex-wrap gap-x-4 gap-y-2 items-center p-3 rounded-xl bg-brand-100/60 dark:bg-brand-800">
        <label className="text-xs flex items-center gap-2">Cảnh báo sau
          <input aria-label="Số phút cảnh báo" type="number" inputMode="numeric" min="1" max="120" step="1" value={warningMinutes} onChange={e => {
            const value = Number(e.target.value)
            if (Number.isInteger(value) && value >= 1 && value <= 120) { setWarningMinutes(value); localStorage.setItem('kds-warning-minutes', value) }
          }} className="w-20 min-h-11 text-base rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800 px-2" />phút
        </label>
      </div>}
      <div className="flex min-w-0 gap-3 items-center justify-between">
      <div className="min-w-0 text-sm"><p className="font-bold">Đã nhận tự động · {total} món cần làm</p><p className="text-xs text-brand-500 mt-1">Phục vụ xác nhận giao món trên màn Order.</p></div>
      <Link to="/kds/history" aria-label="Lịch sử pha chế" className="shrink-0 min-h-11 min-w-11 px-3 rounded-xl border border-brand-200 dark:border-brand-700 flex items-center justify-center gap-2 text-sm font-semibold bg-white dark:bg-brand-800">
        <History size={18} /><span className="hidden sm:inline">Lịch sử</span>
      </Link>
      </div>
    </header>
    {error && <div role="alert" className="p-3 rounded-xl bg-red-50 dark:bg-red-950 text-red-800 dark:text-red-200">Không tải được dữ liệu mới. Thao tác đang tạm khóa. <button type="button" onClick={() => refetch()} className="min-h-11 px-2 underline font-bold">Thử lại</button></div>}
    <section ref={queueRegion} aria-label="Danh sách pha chế" className="kds-queue flex-1 overflow-y-auto overscroll-y-contain min-h-0 min-w-0 rounded-2xl bg-brand-100/70 dark:bg-brand-950 p-3 sm:p-4">
      {isLoading ? <div role="status" aria-label="Đang tải hàng đợi pha chế" className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,17.5rem),1fr))] gap-5">{Array.from({ length: 6 }, (_, index) => <Skeleton key={index} className="h-64" />)}</div> : groups.length === 0 ? <p className="p-8 text-center text-brand-500">{queue.length ? 'Không có món phù hợp.' : 'Chưa có món cần pha chế. Món mới sẽ hiện sau khi nhân viên gửi order.'}</p> : <>
        <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,17.5rem),1fr))] gap-5 sm:gap-6 items-start">
          {groups.slice(pageStart, pageStart + QUEUE_PAGE_SIZE).map(group => <PreparationCard key={`${mode}-${group.key}`} group={group} mode={mode} now={now} warningMinutes={warningMinutes}
            disabled={disabled} pendingItemIds={pendingItemIds} onCancel={setCancel} />)}
        </div>
      </>}
    </section>
    <Pagination page={page} totalPages={totalPages} totalItems={groups.length} itemLabel="nhóm món"
      onPageChange={changePage} showSinglePage={false} />
    <ConfirmModal isOpen={Boolean(cancel)} title="Hủy món" isDestructive
      onClose={() => setCancel(null)} confirmText="Xác nhận hủy"
      message={cancel ? `${cancel.some(i => i.startedQuantity > 0 || i.status !== 'PENDING') ? 'CẢNH BÁO: Có món đang pha, đã xong hoặc đã phục vụ. Kiểm tra với phục vụ trước khi hủy.\n\n' : ''}Hủy toàn bộ các dòng sau và trừ khỏi hóa đơn:\n${cancel.map(i => `${tableNameOf(i)} · Đơn #${i.order?.id}: ${i.quantity} ${i.product.name}`).join('\n')}` : ''}
      onConfirm={() => {
        if (!cancel || disabled) return
        const ids = new Set(cancel.map(item => item.id))
        if (queryClient.isMutating({
          mutationKey: preparationKey,
          predicate: entry => entry.state.variables.items.some(item => ids.has(item.itemId)),
        })) return
        if (stale(cancel)) { toast.error('Món đã thay đổi, hãy kiểm tra và chọn lại.'); setCancel(null); return }
        mutation.mutate({ action: 'CANCEL', items: cancel.map(i => ({ itemId: i.id, quantity: i.quantity, expectedVersion: i.version })) })
        setCancel(null)
      }} />
  </div>
}
