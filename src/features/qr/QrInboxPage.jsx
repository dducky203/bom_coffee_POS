import { useQuery, useQueryClient, useMutation, useMutationState } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Bell, QrCode, RefreshCw } from 'lucide-react'
import { productApi, qrApi, tableApi, toppingApi } from '../../shared/lib/api'
import { Button } from '../../shared/components/Button'
import { formatCurrency } from '../../shared/lib/utils'
import { nameWithOption } from '../../shared/lib/drinkOptions'
import { useAuthStore } from '../../app/store'
import { isTakeawayTable } from '../order/takeaway'
import { QrSettingsPanel } from './QrSettingsPanel'
import { qrHelpQuery, qrWaitMinutes, QR_SUPPORT_PATH } from './qrStaff'

const requestsKey = ['qr-requests']
const reviewKey = ['qr-request-review']
const openKey = ['qr-open-table']

function parseItems(value) {
  try { return typeof value === 'string' ? JSON.parse(value) : value || [] } catch { return [] }
}
export function QrInboxPage() {
  const client = useQueryClient()
  const navigate = useNavigate()
  const user = useAuthStore(state => state.user)
  const [reason, setReason] = useState({})
  const [requestErrors, setRequestErrors] = useState({})
  const [selectedLines, setSelectedLines] = useState({})
  const [error, setError] = useState('')
  const [now, setNow] = useState(Date.now())
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 30000); return () => clearInterval(timer) }, [])
  const { data: requests = [], refetch } = useQuery({ queryKey: requestsKey, queryFn: qrApi.requests, refetchInterval: 5000 })
  const { data: helps = [] } = useQuery(qrHelpQuery)
  const { data: tables = [] } = useQuery({ queryKey: ['qr-tables'], queryFn: tableApi.list })
  const { data: activeSessions = [] } = useQuery({ queryKey: ['qr-active-sessions'], queryFn: qrApi.activeSessions, refetchInterval: 10000 })
  const { data: products = [] } = useQuery({ queryKey: ['qr-products'], queryFn: () => productApi.list() })
  const { data: toppings = [] } = useQuery({ queryKey: ['qr-toppings'], queryFn: () => toppingApi.list() })
  const openTable = useMutation({
    mutationKey: openKey,
    mutationFn: ({ id, close }) => close ? qrApi.close(id) : qrApi.open(id),
    onSuccess: () => Promise.all(['qr-requests', 'qr-help', 'qr-tables', 'qr-active-sessions', 'qr-history']
      .map(key => client.invalidateQueries({ queryKey: [key] }))),
    onError: e => setError(e.message),
  })
  const openingTables = useMutationState({
    filters: { mutationKey: openKey, status: 'pending' },
    select: mutation => mutation.state.variables.id,
  })
  const updateVisit = (id, close = false) => {
    if (client.isMutating({
      mutationKey: openKey,
      predicate: entry => entry.state.variables.id === id,
    })) return
    setError('')
    openTable.mutate({ id, close })
  }
  const requestsByTable = requests.reduce((groups, request) => {
    const key = String(request.table_id)
    if (!groups[key]) groups[key] = { tableId: request.table_id, tableName: request.table_name, requests: [] }
    groups[key].requests.push(request)
    return groups
  }, {})
  const review = useMutation({
    mutationKey: reviewKey,
    mutationFn: async decisions => {
      for (const decision of decisions) {
        try {
          if (decision.type === 'reject') {
            await qrApi.reject(decision.id, decision.reason)
          } else {
            await qrApi.confirm(decision.id, decision.lineIndexes, decision.reason)
          }
        } catch (e) {
          setRequestErrors(current => ({ ...current, [decision.id]: e.message }))
          break
        }
        await client.cancelQueries({ queryKey: requestsKey })
        client.setQueryData(requestsKey, current => current?.filter(request => request.id !== decision.id))
        setReason(({ [decision.id]: _removed, ...rest }) => rest)
        setSelectedLines(({ [decision.id]: _removed, ...rest }) => rest)
      }
    },
    onSettled: () => Promise.all([
      client.invalidateQueries({ queryKey: requestsKey }),
      client.invalidateQueries({ queryKey: ['qr-history'] }),
    ]),
  })
  const pendingDecisions = useMutationState({
    filters: { mutationKey: reviewKey, status: 'pending' },
    select: mutation => mutation.state.variables,
  }).flat()
  const busyRequests = new Map(pendingDecisions.map(decision => [decision.id, decision.type]))
  const startReview = decisions => {
    const ids = new Set(decisions.map(decision => decision.id))
    if (client.isMutating({
      mutationKey: reviewKey,
      predicate: mutation => mutation.state.variables?.some(decision => ids.has(decision.id)),
    })) return

    setRequestErrors(current => {
      const next = { ...current }
      ids.forEach(id => delete next[id])
      return next
    })
    review.mutate(decisions)
  }
  const requireReason = (id, message) => {
    setRequestErrors(current => ({ ...current, [id]: message }))
    document.getElementById(`qr-reject-reason-${id}`)?.focus()
  }
  const confirmRequest = (request, items) => {
    const lineIndexes = items.map((_, index) => index).filter(index => selectedLines[request.id]?.[index] !== false)
    if (!lineIndexes.length) {
      setRequestErrors(current => ({ ...current, [request.id]: 'Chọn ít nhất một món để xác nhận.' }))
      return
    }
    const note = reason[request.id]?.trim()
    if (lineIndexes.length < items.length && !note) {
      requireReason(request.id, 'Nhập lý do cho món không nhận.')
      return
    }
    startReview([{ type: 'confirm', id: request.id, lineIndexes, reason: note || null }])
  }
  const rejectRequest = request => {
    const note = reason[request.id]?.trim()
    if (!note) {
      requireReason(request.id, 'Nhập lý do trước khi từ chối yêu cầu.')
      return
    }
    startReview([{ type: 'reject', id: request.id, reason: note }])
  }
  const confirmBatch = (batch, scope) => {
    if (!batch.length || batch.some(request => busyRequests.has(request.id))) return
    if (!window.confirm(`Xác nhận ${scope}? Tất cả món trong các yêu cầu này sẽ được nhận.`)) return
    startReview(batch.map(request => ({ type: 'confirm', id: request.id })))
  }
  return <div className="max-w-6xl mx-auto space-y-5 text-brand-900 dark:text-brand-50">
    <header className="flex flex-wrap items-center justify-between gap-3">
      <div><h1 className="text-2xl font-bold">Đơn khách tự gọi</h1><p className="text-sm text-brand-500">Duyệt yêu cầu trước khi chuyển món xuống pha chế.</p></div>
      <div className="flex items-center gap-2">
        <Link to={QR_SUPPORT_PATH} className="inline-flex min-h-11 items-center gap-2 rounded-lg border border-brand-200 bg-white px-3 text-sm font-semibold dark:border-brand-700 dark:bg-brand-800">
          <Bell size={17} />Hỗ trợ và lịch sử QR
        </Link>
        <Button variant="outline" aria-label="Làm mới yêu cầu gọi món" onClick={() => refetch()}><RefreshCw size={17} /></Button>
      </div>
    </header>
    {error && <p role="alert" className="text-red-600">{error}</p>}
    {user?.role === 'ADMIN' && <QrSettingsPanel />}
    <section className="rounded-2xl bg-white dark:bg-brand-800 border border-brand-200 p-4">
      <h2 className="font-bold flex gap-2"><QrCode size={18} />Mở phiên QR cho bàn</h2>
      <div className="mt-3 flex gap-2 overflow-x-auto pb-2">{tables.filter(t => t.active !== false && t.type === 'DRINK' && !isTakeawayTable(t) && t.qrEnabled !== false).map(t => <Button key={t.id} variant="outline" disabled={openingTables.includes(t.id)} onClick={() => updateVisit(t.id)}>{t.name}</Button>)}</div>
    </section>
    <section className="rounded-2xl bg-white dark:bg-brand-800 border border-brand-200 p-4">
      <h2 className="font-bold">Phiên QR đang mở ({activeSessions.length})</h2>
      <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {activeSessions.map(s => <article key={s.id} className="rounded-xl border border-brand-200 dark:border-brand-700 p-3 space-y-2">
          <div>
            <b>{s.table_name}</b>
            <p className="text-xs text-brand-500">
              {s.order_id == null || (s.table_status != null && s.table_status !== 'SERVING')
                ? 'Chưa gửi món'
                : `Đơn #${s.order_id} · ${helps.some(help => help.table_id === s.table_id && help.type === 'PAYMENT') ? 'Đã báo thanh toán' : 'Đang phục vụ'}`}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            {s.order_id == null
              ? <Button variant="outline" disabled={openingTables.includes(s.table_id)} onClick={() => updateVisit(s.table_id, true)}>Đóng phiên QR</Button>
              : <Button onClick={() => navigate(`/dashboard/staff/order/${s.table_id}`)}>Mở đơn / trả bàn</Button>}
          </div>
        </article>)}
        {!activeSessions.length && <p className="text-sm text-brand-500">Chưa có phiên QR đang mở.</p>}
      </div>
    </section>
    <section>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-bold">Yêu cầu món chờ duyệt ({requests.length})</h2>
        {requests.length > 0 && (
          <Button
            disabled={requests.some(request => busyRequests.has(request.id))}
            onClick={() => confirmBatch(requests, 'tất cả yêu cầu đang chờ')}
          >
            Xác nhận tất cả ({requests.length})
          </Button>
        )}
      </div>
      {requests.length > 0 && (
        <div className="mb-4 flex flex-wrap items-center gap-2 rounded-xl border border-brand-200 bg-white p-3 dark:bg-brand-800">
          <span className="mr-1 text-sm font-semibold text-brand-700 dark:text-brand-200">Xác nhận theo bàn:</span>
          {Object.values(requestsByTable).map(group => (
            <Button
              key={group.tableId}
              variant="outline"
              disabled={group.requests.some(request => busyRequests.has(request.id))}
              onClick={() => confirmBatch(group.requests, `các yêu cầu của ${group.tableName}`)}
            >
              {group.tableName} ({group.requests.length})
            </Button>
          ))}
        </div>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        {requests.map(request => {
          const lines = parseItems(request.items_json)
          const processing = busyRequests.get(request.id)
          const requestError = requestErrors[request.id]
          const reasonId = `qr-reject-reason-${request.id}`
          const titleId = `qr-request-${request.id}`
          return (
            <article
              key={request.id}
              aria-labelledby={titleId}
              aria-busy={Boolean(processing)}
              className="rounded-2xl border border-brand-200 bg-white p-4 shadow-sm dark:bg-brand-800"
            >
              <div className="flex flex-wrap justify-between gap-2">
                <b id={titleId}>{request.table_name} · #{request.id} · {formatCurrency(request.estimated_total)}</b>
                <span className="text-xs text-brand-500">Chờ {qrWaitMinutes(request, now)} phút</span>
              </div>
              <p className="mt-1 text-xs text-brand-500">Khách tự gọi qua QR · {String(request.created_at || '').replace('T', ' ')}</p>
              <button
                type="button"
                className="mt-1 text-sm font-semibold text-brand-700 underline"
                onClick={() => navigate(`/dashboard/staff/order/${request.table_id}`)}
              >
                Xem đơn hiện tại của bàn
              </button>
              <div className="mt-3 space-y-2">
                {lines.map((line, index) => {
                  const price = request.unit_prices?.[index]
                  const details = [
                    line.size && `Size ${line.size}`,
                    line.temperature === 'HOT' ? 'Nóng' : line.temperature === 'COLD' ? 'Lạnh' : '',
                    line.icePercent != null && `Đá ${line.icePercent}%`,
                    line.sugarPercent != null && `Đường ${line.sugarPercent}%`,
                    ...(line.toppingIds || []).map(id => toppings.find(topping => topping.id === id)?.name || `Topping #${id}`),
                    line.note,
                  ].filter(Boolean).join(' · ')
                  return (
                    <div key={index} className="border-t border-brand-100 pt-2">
                      <label className="flex items-center gap-2">
                        <input
                          type="checkbox"
                          disabled={Boolean(processing)}
                          checked={selectedLines[request.id]?.[index] !== false}
                          onChange={event => {
                            const checked = event.target.checked
                            setSelectedLines(current => ({
                              ...current,
                              [request.id]: { ...current[request.id], [index]: checked },
                            }))
                          }}
                        />
                        <b>
                          {line.quantity} × {nameWithOption(products.find(product => product.id === line.productId)?.name || `Món #${line.productId}`, request.option_labels?.[index])}
                          {price != null && ` · ${formatCurrency(Number(price) * Number(line.quantity))}`}
                        </b>
                      </label>
                      {details && <p className="text-sm text-brand-600">{details}</p>}
                    </div>
                  )
                })}
              </div>
              <div className="mt-4 grid grid-cols-2 gap-2">
                <Button disabled={Boolean(processing)} onClick={() => confirmRequest(request, lines)}>
                  {processing === 'confirm' ? 'Đang xác nhận…' : 'Xác nhận'}
                </Button>
                <Button variant="outline" disabled={Boolean(processing)} onClick={() => rejectRequest(request)}>
                  {processing === 'reject' ? 'Đang từ chối…' : 'Từ chối'}
                </Button>
              </div>
              <input
                id={reasonId}
                aria-label={`Lý do từ chối #${request.id}`}
                aria-invalid={Boolean(requestError)}
                aria-describedby={requestError ? `${reasonId}-error` : undefined}
                disabled={Boolean(processing)}
                maxLength={500}
                className={`mt-2 min-h-11 w-full rounded-xl border bg-white px-3 text-brand-900 ${requestError ? 'border-red-500' : 'border-brand-200'}`}
                placeholder="Lý do từ chối toàn bộ hoặc món bỏ chọn"
                value={reason[request.id] || ''}
                onChange={event => {
                  const value = event.target.value
                  setReason(current => ({ ...current, [request.id]: value }))
                  if (requestError) setRequestErrors(current => ({ ...current, [request.id]: '' }))
                }}
              />
              {requestError && <p id={`${reasonId}-error`} role="alert" className="mt-1 text-sm text-red-600">{requestError}</p>}
            </article>
          )
        })}
        {!requests.length && <p className="text-brand-500">Chưa có yêu cầu mới.</p>}
      </div>
    </section>
  </div>
}
