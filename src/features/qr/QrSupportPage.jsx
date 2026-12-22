import { useMutation, useMutationState, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Bell, BellOff, RefreshCw } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useOutletContext, useSearchParams } from 'react-router-dom'
import { productApi, qrApi, tableApi } from '../../shared/lib/api'
import { Button } from '../../shared/components/Button'
import { QrHistoryPanel } from './QrHistoryPanel'
import { qrHelpQuery, qrWaitMinutes, QR_INBOX_PATH, QR_SUPPORT_PATH } from './qrStaff'

const helpActionKey = ['qr-support-action']
const helpLabels = {
  CALL_STAFF: 'Gọi nhân viên',
  PAYMENT: 'Yêu cầu thanh toán',
  CANCEL_ITEM: 'Yêu cầu hủy món',
  OTHER: 'Hỗ trợ khác',
}

export function QrSupportPage() {
  const client = useQueryClient()
  const { qrNotifications } = useOutletContext()
  const [searchParams] = useSearchParams()
  const showHistory = searchParams.get('tab') === 'history'
  const { data: helps = [], isLoading, error, refetch, isFetching } = useQuery(qrHelpQuery)
  const { data: tables = [] } = useQuery({ queryKey: ['qr-tables'], queryFn: tableApi.list, enabled: showHistory })
  const { data: products = [] } = useQuery({ queryKey: ['qr-products'], queryFn: () => productApi.list(), enabled: showHistory })
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 30000)
    return () => clearInterval(timer)
  }, [])

  const action = useMutation({
    mutationKey: helpActionKey,
    mutationFn: ({ type, id }) => type === 'ack' ? qrApi.acknowledgeHelp(id) : qrApi.completeHelp(id),
    onSettled: () => client.invalidateQueries({ queryKey: qrHelpQuery.queryKey }),
  })
  const busyIds = useMutationState({
    filters: { mutationKey: helpActionKey, status: 'pending' },
    select: mutation => mutation.state.variables.id,
  })
  const runAction = (type, id) => {
    if (client.isMutating({
      mutationKey: helpActionKey,
      predicate: entry => entry.state.variables.id === id,
    })) return
    action.mutate({ type, id })
  }

  return (
    <div className="mx-auto max-w-6xl space-y-5 text-brand-900 dark:text-brand-50">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Hỗ trợ QR</h1>
        <div className="flex flex-wrap items-center gap-2">
          <Link to={QR_INBOX_PATH} className="inline-flex min-h-11 items-center gap-2 px-2 text-sm font-semibold text-brand-700 dark:text-brand-200">
            <ArrowLeft size={16} />Đơn khách tự gọi
          </Link>
          {qrNotifications?.desktopSupported && (
            <Button variant="outline" className="min-h-11 gap-2" onClick={qrNotifications.toggleDesktop}>
              {qrNotifications.desktopEnabled ? <BellOff size={16} /> : <Bell size={16} />}
              {qrNotifications.desktopEnabled ? 'Tắt thông báo máy' : 'Bật thông báo máy'}
            </Button>
          )}
        </div>
      </header>
      <nav aria-label="Nội dung hỗ trợ QR" className="flex flex-wrap gap-2">
        {[
          { path: QR_SUPPORT_PATH, label: `Yêu cầu hỗ trợ (${helps.length})`, active: !showHistory },
          { path: `${QR_SUPPORT_PATH}?tab=history`, label: 'Lịch sử yêu cầu QR', active: showHistory },
        ].map(tab => (
          <Link key={tab.path} to={tab.path} aria-current={tab.active ? 'page' : undefined}
            className={`flex min-h-11 items-center rounded-lg border border-brand-200 px-3 text-sm font-semibold dark:border-brand-700 ${tab.active ? 'bg-brand-700 text-white' : 'bg-white hover:bg-brand-100 dark:bg-brand-800 dark:hover:bg-brand-700'}`}>
            {tab.label}
          </Link>
        ))}
      </nav>
      {showHistory ? <QrHistoryPanel tables={tables} products={products} /> : (
        <section aria-labelledby="qr-support-title">
          <div className="mb-3 flex items-center justify-between gap-2">
            <h2 id="qr-support-title" className="flex items-center gap-2 text-lg font-bold"><Bell size={18} />Yêu cầu hỗ trợ</h2>
            <Button variant="outline" aria-label="Làm mới yêu cầu hỗ trợ" disabled={isFetching} onClick={() => refetch()}>
              <RefreshCw size={16} />
            </Button>
          </div>
          {error && <p role="alert" className="mb-3 text-sm text-red-600">{error.message}</p>}
          {isLoading && <p role="status" className="text-sm text-brand-600 dark:text-brand-300">Đang tải yêu cầu...</p>}
          {!isLoading && !error && !helps.length && (
            <p className="rounded-xl border border-brand-200 bg-white p-4 text-sm text-brand-600 dark:border-brand-700 dark:bg-brand-800 dark:text-brand-300">
              Chưa có yêu cầu hỗ trợ cần xử lý.
            </p>
          )}
          <div className="grid gap-3 md:grid-cols-2">
            {helps.map(help => {
              const busy = busyIds.includes(help.id)
              return (
                <article key={help.id} aria-label={`Hỗ trợ · ${help.table_name}`} aria-busy={busy}
                  className="flex flex-wrap justify-between gap-3 rounded-xl border border-brand-200 bg-white p-4 dark:border-brand-700 dark:bg-brand-800">
                  <div className="min-w-0 flex-1 break-words">
                    <b>{help.table_name}</b>
                    <p className="text-xs text-brand-500">{help.status === 'ACKNOWLEDGED' ? 'Đã tiếp nhận' : 'Chờ tiếp nhận'} · {qrWaitMinutes(help, now)} phút</p>
                    <p className="text-sm">{helpLabels[help.type] || help.type}</p>
                    {help.note && <p className="mt-1 text-sm text-brand-600 dark:text-brand-300">{help.note}</p>}
                  </div>
                  <div className="flex shrink-0 flex-col gap-2">
                    {help.status === 'PENDING' && <Button variant="outline" disabled={busy} onClick={() => runAction('ack', help.id)}>Tiếp nhận</Button>}
                    <Button variant="outline" disabled={busy} onClick={() => runAction('complete', help.id)}>Đã xử lý</Button>
                  </div>
                </article>
              )
            })}
          </div>
        </section>
      )}
    </div>
  )
}
