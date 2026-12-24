import { useCallback, useEffect, useMemo, useState } from 'react'
import { useMutation, useMutationState, useQueryClient } from '@tanstack/react-query'
import { useParams } from 'react-router-dom'
import { Coffee, Minus, Plus, ShoppingBag, Bell, CreditCard, RefreshCw, Trash2 } from 'lucide-react'
import { qrApi } from '../../shared/lib/api'
import { formatCurrency } from '../../shared/lib/utils'
import { Button } from '../../shared/components/Button'
import { Modal } from '../../shared/components/Modal'
import { ProductOptionSelect } from '../../shared/components/ProductOptionSelect'
import { Select } from '../../shared/components/Select'
import { DRINK_SIZE_OPTIONS, DRINK_TEMPERATURE_OPTIONS, PERCENT_OPTIONS, extraPriceOf, nameWithOption, productOption, selectedToppings } from '../../shared/lib/drinkOptions'
import { QrStatusBadge } from './QrStatusBadge'

const cls = 'rounded-xl border border-brand-200 bg-white px-3 py-2 text-brand-900 min-h-11'
const helpLabels = { CALL_STAFF: 'Gọi nhân viên', PAYMENT: 'Yêu cầu thanh toán', CANCEL_ITEM: 'Yêu cầu hủy món', OTHER: 'Hỗ trợ khác' }
function parseJson(value) { try { return typeof value === 'string' ? JSON.parse(value) : value || [] } catch { return [] } }

function CartToppings({ toppings }) {
  if (toppings.length === 0) return null
  return <p className="mt-1 break-words text-xs text-brand-600">Topping: {toppings.map(topping => topping.name).join(', ')}</p>
}

export function QrCustomerPage() {
  const queryClient = useQueryClient()
  const { qrToken, tableId, tableSlug } = useParams()
  const slugId = tableId || tableSlug?.match(/^table-(\d+)$/)?.[1]
  const routeKey = slugId ? `table-${slugId}` : qrToken
  const [session, setSession] = useState(null)
  const [tableInfo, setTableInfo] = useState(null)
  const [effectiveQrToken, setEffectiveQrToken] = useState(qrToken || null)
  const [menu, setMenu] = useState({ products: [], toppings: [] })
  const [state, setState] = useState({ requests: [], items: [] })
  const [cart, setCart] = useState([])
  const [showSubmitConfirmation, setShowSubmitConfirmation] = useState(false)
  const [selectedId, setSelected] = useState(null)
  const selected = menu.products.find(product => product.id === selectedId)
  const [editingIndex, setEditingIndex] = useState(null)
  const [options, setOptions] = useState({ quantity: 1, size: 'L', temperature: '', icePercent: 100, sugarPercent: 100, toppingIds: [], note: '' })
  const [tab, setTab] = useState('menu')
  const [search, setSearch] = useState('')
  const [helpNote, setHelpNote] = useState('')
  const [category, setCategory] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [restoring, setRestoring] = useState(true)
  const [online, setOnline] = useState(navigator.onLine)
  const storageKey = session && session.status !== 'CLOSED' ? `qr-cart-${session.id}` : null
  const savedSessionKey = `qr-session-${routeKey}`

  const finishSession = useCallback(ended => {
    sessionStorage.removeItem(savedSessionKey)
    sessionStorage.removeItem(`qr-cart-${ended.id}`)
    sessionStorage.removeItem(`qr-submit-${ended.id}`)
    setSession({ ...ended, status: 'CLOSED' })
    setCart([])
    setShowSubmitConfirmation(false)
    setState({ requests: [], items: [] })
    setSelected(null)
    setEditingIndex(null)
    setError('')
  }, [savedSessionKey])

  const helpKey = ['qr-customer-help', session?.id]
  const helpMutation = useMutation({
    mutationKey: helpKey,
    scope: { id: `qr-customer-help-${session?.id}` },
    mutationFn: async ({ visit, type, note }) => {
      await qrApi.help(visit.accessToken, type, note.trim())
      return qrApi.session(visit.accessToken)
    },
    onSuccess: (current, { note }) => {
      setHelpNote(draft => draft === note ? '' : draft)
      setState(current)
    },
    onError: (e, { visit }) => {
      if (e.code === 'QR_SESSION_CLOSED' || e.status === 410) finishSession(visit)
      else setError(e.message)
    },
  })
  const pendingHelp = useMutationState({
    filters: { mutationKey: helpKey, status: 'pending' },
    select: entry => entry.state.variables.type,
  })

  useEffect(() => {
    let alive = true
    const load = async () => {
      setRestoring(true)
      setError('')
      try {
        const table = await (slugId ? qrApi.resolveTableSlug(slugId) : qrApi.resolveTable(qrToken))
        if (!alive) return
        setTableInfo(table)
        const accessQrToken = table.qrToken || qrToken
        setEffectiveQrToken(accessQrToken)
        const previous = parseJson(sessionStorage.getItem(savedSessionKey))
        if (previous?.accessToken) {
          try {
            const [products, current] = await Promise.all([qrApi.menu(previous.accessToken), qrApi.session(previous.accessToken)])
            if (!alive) return
            setSession({ ...previous, status: current.session.status })
            setCart(JSON.parse(sessionStorage.getItem(`qr-cart-${previous.id}`) || '[]'))
            setMenu(products)
            setState(current)
            return
          } catch (e) {
            if (!alive) return
            sessionStorage.removeItem(savedSessionKey)
            if (e.code === 'QR_SESSION_CLOSED' || e.status === 410) {
              sessionStorage.removeItem(`qr-cart-${previous.id}`)
              sessionStorage.removeItem(`qr-submit-${previous.id}`)
            }
          }
        }
        setBusy(true)
        const joined = slugId ? await qrApi.joinTable(table.id) : await qrApi.join(accessQrToken)
        const [products, current] = await Promise.all([qrApi.menu(joined.accessToken), qrApi.session(joined.accessToken)])
        if (!alive) return
        setSession(joined)
        sessionStorage.setItem(savedSessionKey, JSON.stringify(joined))
        setCart(JSON.parse(sessionStorage.getItem(`qr-cart-${joined.id}`) || '[]'))
        setMenu(products)
        setState(current)
      } catch (e) {
        if (alive) setError(e.message || 'Không thể mở menu. Vui lòng thử quét lại mã QR.')
      } finally {
        if (alive) {
          setBusy(false)
          setRestoring(false)
        }
      }
    }
    load()
    return () => { alive = false }
  }, [savedSessionKey, slugId, qrToken])
  useEffect(() => {
    if (storageKey) sessionStorage.setItem(storageKey, JSON.stringify(cart))
  }, [cart, storageKey])
  useEffect(() => {
    if (!session || session.status === 'CLOSED') return
    let disposed = false
    const stream = new AbortController()
    const poll = () => qrApi.session(session.accessToken).then(next => {
      if (disposed) return
      if (next.session.status === 'CLOSED') { finishSession(session); return }
      setState(next)
      setSession(current => !current || current.status === 'CLOSED' || current.status === next.session.status
        ? current
        : { ...current, status: next.session.status })
    }).catch(e => {
      if (disposed) return
      if (e.code === 'QR_SESSION_CLOSED' || e.status === 410) {
        finishSession(session)
      } else if (['QR_SESSION_INVALID', 'QR_TOKEN_EXPIRED', 'QR_DISABLED'].includes(e.code)) {
        sessionStorage.removeItem(savedSessionKey)
        setError('Phiên QR đã thay đổi. Vui lòng quét lại mã QR.')
        setSession(null)
      }
    })
    const listen = async () => {
      while (!disposed && session.status !== 'CLOSED') {
        try {
          const response = await fetch(qrApi.eventsUrl(), { headers: { 'X-QR-Session': session.accessToken, Accept: 'text/event-stream' }, signal: stream.signal })
          if (!response.ok || !response.body) throw new Error('Kênh trạng thái không sẵn sàng')
          const reader = response.body.getReader()
          const decoder = new TextDecoder()
          let buffer = ''
          while (!disposed) {
            const { value, done } = await reader.read()
            if (done) break
            buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')
            let boundary
            while ((boundary = buffer.indexOf('\n\n')) !== -1) {
              const event = buffer.slice(0, boundary)
              buffer = buffer.slice(boundary + 2)
              if (event.includes('event:refresh') || event.includes('event:closed')) poll()
            }
          }
        } catch { /* Polling remains available while SSE reconnects. */ }
        if (!disposed) await new Promise(resolve => setTimeout(resolve, 5000))
      }
    }
    listen()
    const timer = setInterval(poll, 10000)
    const onOnline = () => { setOnline(true); poll() }
    const onOffline = () => setOnline(false)
    window.addEventListener('online', onOnline)
    window.addEventListener('offline', onOffline)
    return () => { disposed = true; stream.abort(); clearInterval(timer); window.removeEventListener('online', onOnline); window.removeEventListener('offline', onOffline) }
  }, [session, savedSessionKey, finishSession])

  const products = useMemo(() => menu.products.filter(p => p.active !== false && (!category || p.category?.id === Number(category)) && (!search || `${p.name} ${p.description || ''}`.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().includes(search.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()))), [menu, category, search])
  const categories = [...new Map(menu.products.map(p => [p.category?.id, p.category]).filter(([id]) => id)).values()]
  const toppingsOf = line => selectedToppings(menu.toppings, line.toppingIds || [])
  const unitPriceOf = line => {
    const basePrice = menu.products.find(product => product.id === line.productId)?.basePrice ?? line.basePrice
    return Number(basePrice) + extraPriceOf(toppingsOf(line))
  }
  const cartTotal = cart.reduce((sum, line) => sum + Number(line.quantity) * unitPriceOf(line), 0)
  const cartLineProblem = line => {
    const product = menu.products.find(entry => entry.id === line.productId)
    if (!product || product.soldOut) return 'Món đã hết hoặc ngừng bán'
    if (product.optionGroup ? !productOption(product, line.optionId) : line.optionId) {
      return 'Lựa chọn đã thay đổi. Hãy sửa món.'
    }
    if (line.toppingIds?.some(id => !menu.toppings.some(topping => topping.id === id))) {
      return 'Topping đã ngừng phục vụ. Hãy sửa món.'
    }
    return ''
  }
  const cartUnavailable = cart.some(cartLineProblem)
  const selectedOption = productOption(selected, options.optionId)
  const canAddSelected = Boolean(selected && !selected.soldOut && (!selected.optionGroup || selectedOption))
  const canOrder = session?.status === 'ACTIVE' || session?.status === 'PAYMENT_REQUESTED'
  const helpDisabled = type => !online || !canOrder || pendingHelp.includes(type)
  const paymentRequested = state.help?.some(request => request.type === 'PAYMENT'
    && ['PENDING', 'ACKNOWLEDGED'].includes(request.status))
  const hasOrder = Boolean(state.session?.orderId ?? session?.orderId)
    && (state.session?.tableStatus == null || state.session.tableStatus === 'SERVING')
  const canSubmit = cart.length > 0 && !cartUnavailable && !busy && online && canOrder
  const openSubmitConfirmation = () => {
    setError('')
    setShowSubmitConfirmation(true)
  }
  const closeSubmitConfirmation = () => {
    if (!busy) setShowSubmitConfirmation(false)
  }
  const openProduct = product => {
    if (!product || product.soldOut || !canOrder) return
    setSelected(product.id)
    setEditingIndex(null)
    setOptions({ quantity: 1, size: 'L', temperature: '', icePercent: 100, sugarPercent: 100, toppingIds: [], note: '' })
  }
  const add = () => {
    if (!canAddSelected) return
    const line = {
      productId: selected.id,
      name: selected.name,
      basePrice: selected.basePrice,
      quantity: Number(options.quantity),
      optionId: selectedOption?.id,
      optionLabel: selectedOption?.label,
      note: options.note.trim(),
      size: selected.hasDrinkOptions ? options.size : null,
      temperature: selected.hasDrinkOptions ? options.temperature || null : null,
      icePercent: selected.hasDrinkOptions ? Number(options.icePercent) : null,
      sugarPercent: selected.hasDrinkOptions ? Number(options.sugarPercent) : null,
      toppingIds: options.toppingIds,
    }
    setCart(current => editingIndex === null ? [...current, line] : current.map((item, index) => index === editingIndex ? line : item)); setSelected(null); setEditingIndex(null)
  }
  const edit = (line, index) => {
    const product = menu.products.find(item => item.id === line.productId)
    if (!product) return
    setSelected(product.id); setEditingIndex(index)
    setOptions({ quantity: line.quantity, size: line.size || 'L', temperature: line.temperature || '', icePercent: line.icePercent ?? 100, sugarPercent: line.sugarPercent ?? 100, toppingIds: toppingsOf(line).map(topping => topping.id), note: line.note || '', optionId: productOption(product, line.optionId)?.id })
  }
  const submit = async () => {
    if (!showSubmitConfirmation || !canSubmit) return
    setBusy(true); setError('')
    const cartSnapshot = JSON.stringify(cart)
    const payload = cart.map(({ productId, quantity, note, size, temperature, icePercent, sugarPercent, toppingIds, optionId }) => ({ productId, quantity, note, size, temperature, icePercent, sugarPercent, toppingIds, optionId }))
    const payloadText = JSON.stringify(payload)
    const pendingKey = `qr-submit-${session.id}`
    let previous
    try { previous = JSON.parse(sessionStorage.getItem(pendingKey) || 'null') } catch { previous = null }
    try {
      const key = previous?.payload === payloadText ? previous.key : crypto.randomUUID()
      sessionStorage.setItem(pendingKey, JSON.stringify({ key, payload: payloadText }))
      const send = accessToken => qrApi.submit(accessToken, { idempotencyKey: key, items: payload })
      let activeSession = session
      try {
        await send(activeSession.accessToken)
      } catch (requestError) {
        if (!['QR_SESSION_INVALID', 'QR_TOKEN_EXPIRED'].includes(requestError.code) || !tableInfo?.id) throw requestError
        const renewed = await qrApi.joinTable(tableInfo.id, session.id)
        if (renewed.id !== session.id) { finishSession(session); return }
        activeSession = renewed
        setSession(renewed)
        sessionStorage.setItem(savedSessionKey, JSON.stringify(renewed))
        await send(renewed.accessToken)
      }
      sessionStorage.removeItem(pendingKey)
      setShowSubmitConfirmation(false)
      setCart(current => JSON.stringify(current) === cartSnapshot ? [] : current); setTab('orders')
      setState(await qrApi.session(activeSession.accessToken))
    } catch (e) {
      if (e.code === 'QR_SESSION_CLOSED' || e.status === 410) finishSession(session)
      else {
        setError(e.message)
        if (['INVALID_PRODUCT_OPTION', 'QR_INVALID_OPTION', 'QR_INVALID_PRODUCT', 'QR_PRODUCT_UNAVAILABLE'].includes(e.code)) {
          setShowSubmitConfirmation(false)
          qrApi.menu(session.accessToken).then(setMenu, () => {})
        }
      }
    } finally { setBusy(false) }
  }
  const help = type => {
    if (!online || !canOrder || queryClient.isMutating({
      mutationKey: helpKey,
      predicate: entry => entry.state.variables.type === type,
    })) return
    if (['CANCEL_ITEM', 'OTHER'].includes(type) && !helpNote.trim()) { setError('Vui lòng ghi nội dung yêu cầu.'); return }
    setError('')
    helpMutation.mutate({ visit: session, type, note: helpNote })
  }

  if (!tableInfo && error) return <div className="min-h-screen flex items-center justify-center bg-brand-50 p-5"><div className="max-w-sm rounded-2xl bg-white p-6 text-center shadow"><Coffee className="mx-auto mb-3" /><h1 className="text-xl font-bold">Chưa thể gọi món</h1><p className="mt-2 text-brand-600">{error}</p><p className="mt-3 text-sm">Vui lòng thử lại hoặc liên hệ nhân viên.</p><Button className="mt-4 w-full" onClick={() => window.location.reload()}>Thử lại</Button></div></div>
  if (!tableInfo || restoring) return <div className="min-h-screen bg-brand-50 p-5"><div className="mx-auto max-w-sm animate-pulse space-y-4"><div className="h-16 rounded-2xl bg-brand-200" /><div className="h-40 rounded-2xl bg-white" /><div className="h-12 rounded-xl bg-brand-200" /></div></div>
  if (!session) return <div className="min-h-screen grid place-items-center bg-brand-50 p-4"><div className="w-full max-w-sm rounded-2xl bg-white p-6 shadow space-y-4 text-center"><img src="/images/logo.png" alt="Bom Coffee" className="h-16 mx-auto" /><h1 className="text-xl font-bold">{tableInfo.name}</h1><p className="text-sm text-brand-600">{busy || restoring ? 'Đang mở menu...' : error || 'Đang kết nối phiên gọi món...'}</p>{error && <Button disabled={busy || !effectiveQrToken} className="w-full" onClick={() => window.location.reload()}>Thử lại</Button>}</div></div>
  if (session.status === 'CLOSED') return (
    <main className="grid min-h-screen place-items-center bg-brand-50 p-4 text-brand-900">
      <div className="w-full max-w-sm rounded-2xl bg-white p-6 text-center shadow-sm">
        <Coffee className="mx-auto mb-3" />
        <h1 className="text-xl font-bold">Phiên phục vụ đã kết thúc</h1>
        <p className="mt-2 text-sm text-brand-600">Cảm ơn quý khách. Quét lại mã QR tại bàn để bắt đầu lượt mới.</p>
      </div>
    </main>
  )

  return <div className="min-h-screen bg-brand-50 text-brand-900 pb-40">
    <header className="sticky top-0 z-10 bg-white shadow-sm"><div className="mx-auto max-w-3xl px-4 py-3 flex items-center gap-3"><img src="/images/logo.png" alt="Bom Coffee" className="h-12 w-12 object-contain" /><div><h1 className="font-bold text-lg">Bom Coffee</h1><p className="text-sm text-brand-600">{session.tableName} · {paymentRequested ? 'Đã báo thanh toán' : hasOrder ? 'Đang phục vụ' : 'Chưa gửi món'}</p></div></div></header>
    {!online && <p className="bg-amber-100 p-2 text-center text-sm">Mất kết nối Internet. Vui lòng thử lại khi có mạng.</p>}
    {error && !showSubmitConfirmation && <p role="alert" className="mx-auto max-w-3xl px-4 py-2 text-red-700">{error}</p>}
    <main className="mx-auto max-w-3xl p-4">
      {tab === 'menu' && <><input className={`${cls} w-full mb-3 rounded-lg`} placeholder="Tìm món..." aria-label="Tìm món" value={search} onChange={e => setSearch(e.target.value)} /><div className="-mx-4 mb-3 overflow-x-auto px-4 sm:mx-0 sm:px-0"><div className="flex min-w-max gap-1 border-b border-brand-200">{[['', 'Tất cả'], ...categories.map(c => [String(c.id), c.name])].map(([id, label]) => <button key={id || 'all'} aria-pressed={category === id} className={`min-h-11 whitespace-nowrap border-b-2 px-3 text-sm transition ${category === id ? 'border-brand-700 font-semibold text-brand-800' : 'border-transparent text-brand-500 hover:text-brand-800'}`} onClick={() => setCategory(id)}>{label}</button>)}</div></div><div className="grid gap-3 sm:grid-cols-2">{products.map(p => <article key={p.id} role="button" tabIndex={p.soldOut || !canOrder ? -1 : 0} aria-label={`Chọn ${p.name}`} onClick={() => openProduct(p)} onKeyDown={event => { if (event.target === event.currentTarget && (event.key === 'Enter' || event.key === ' ')) { event.preventDefault(); openProduct(p) } }} className={`flex gap-3 rounded-xl bg-white p-3 shadow-sm ${p.soldOut || !canOrder ? 'cursor-not-allowed opacity-70' : 'cursor-pointer transition hover:shadow-md active:scale-[0.99]'}`}><img src={p.imageUrl || '/images/logo.png'} alt={p.name} className="h-20 w-20 shrink-0 rounded-lg object-cover" /><div className="flex min-w-0 flex-1 items-center gap-2"><div className="min-w-0 flex-1"><h2 className="font-bold">{p.name}</h2><p className="text-brand-700">{formatCurrency(p.basePrice)}</p>{p.description && <p className="text-xs text-brand-500 line-clamp-2">{p.description}</p>}</div><Button aria-label={p.soldOut ? `${p.name} hết món` : `Thêm ${p.name} vào giỏ`} title={p.soldOut ? 'Hết món' : 'Thêm món'} disabled={!canOrder || p.soldOut} className="mt-1 grid h-10 w-10 shrink-0 place-items-center rounded-lg p-0 text-xl leading-none" onClick={event => { event.stopPropagation(); openProduct(p) }}>{p.soldOut ? '–' : <Plus size={20} />}</Button></div></article>)}</div>{products.length === 0 && <p className="rounded-lg bg-white p-4 text-brand-600">Không tìm thấy món phù hợp.</p>}</>}
      {tab === 'cart' && (
        <div className="space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-xl font-bold">Giỏ hàng</h2>
            {cart.length > 0 && <button className="text-sm text-red-600" onClick={() => setCart([])}>Xóa toàn bộ</button>}
          </div>
          {cart.length === 0 && <p className="rounded-xl bg-white p-4 text-brand-600">Giỏ hàng đang trống. Hãy chọn món trong menu.</p>}
          {cart.map((line, index) => {
            const problem = cartLineProblem(line)
            return (
              <div key={index} className="space-y-2 rounded-xl border border-brand-200 bg-white p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0 break-words">
                    <b>{nameWithOption(line.name, line.optionLabel)}</b>
                    {problem && <p className="text-xs text-red-600">{problem}</p>}
                    <p className="text-xs text-brand-600">
                      {[line.size && `Size ${line.size}`, line.temperature === 'HOT' ? 'Nóng' : line.temperature === 'COLD' ? 'Lạnh' : '', line.note].filter(Boolean).join(' · ')}
                    </p>
                    <CartToppings toppings={toppingsOf(line)} />
                  </div>
                  <span className="shrink-0 font-semibold">{formatCurrency(line.quantity * unitPriceOf(line))}</span>
                </div>
                <div className="flex items-center gap-3">
                  <button aria-label="Giảm" className="grid min-h-11 min-w-11 place-items-center rounded-lg border" onClick={() => setCart(c => c.map((x, i) => i === index ? { ...x, quantity: Math.max(1, x.quantity - 1) } : x))}><Minus size={18} /></button>
                  {line.quantity}
                  <button aria-label="Tăng" className="grid min-h-11 min-w-11 place-items-center rounded-lg border" onClick={() => setCart(c => c.map((x, i) => i === index ? { ...x, quantity: Math.min(20, x.quantity + 1) } : x))}><Plus size={18} /></button>
                  <button className="ml-auto text-brand-700" onClick={() => edit(line, index)}>Sửa</button>
                  <button aria-label={`Xóa ${line.name} khỏi giỏ`} title="Xóa món" className="grid min-h-10 min-w-10 place-items-center rounded-lg text-red-600 hover:bg-red-50" onClick={() => setCart(c => c.filter((_, i) => i !== index))}><Trash2 size={18} /></button>
                </div>
              </div>
            )
          })}
          <p className="text-right font-bold">Tạm tính: {formatCurrency(cartTotal)}</p>
          <Button className="w-full" disabled={!canSubmit} onClick={openSubmitConfirmation}>{busy ? 'Đang gửi...' : 'Gửi yêu cầu gọi món'}</Button>
        </div>
      )}
      {tab === 'orders' && (
        <div className="space-y-3">
          <h2 className="text-xl font-bold">Món đã gọi</h2>
          {state.showTotal !== false && (
            <div className="rounded-xl bg-white p-3 text-sm">
              <p>Tiền món: {formatCurrency(state.billing?.subtotal || 0)}</p>
              <p>Giảm giá: {formatCurrency(state.billing?.discount || 0)}</p>
              <p className="font-bold">Cần thanh toán: {formatCurrency(state.total || 0)}</p>
            </div>
          )}
          {state.requests?.filter(request => request.status !== 'CONFIRMED').map(request => {
            const accepted = request.status === 'PARTIAL' ? parseJson(request.accepted_indexes) : null
            return (
              <article key={request.id} className="space-y-2 rounded-xl bg-white p-4">
                <QrStatusBadge status={request.status} />
                <ul className="space-y-2 text-sm">
                  {parseJson(request.items_json).map((line, index) => {
                    // Approved lines already appear below with their actual order status.
                    if (accepted?.includes(index)) return null
                    const name = menu.products.find(product => product.id === line.productId)?.name || 'Món đã gọi'
                    const price = request.unit_prices?.[index]
                    return (
                      <li key={index} className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
                        <span className="min-w-0 break-words">
                          {line.quantity} × {nameWithOption(name, request.option_labels?.[index])}
                          {price != null && ` · ${formatCurrency(Number(price) * Number(line.quantity))}`}
                        </span>
                        {accepted && <QrStatusBadge status="NOT_ACCEPTED" />}
                      </li>
                    )
                  })}
                </ul>
                {request.rejection_reason && <p className="text-sm text-red-700">{request.rejection_reason}</p>}
              </article>
            )
          })}
          {state.items?.map(item => (
            <article key={item.id} className="space-y-2 rounded-xl bg-white p-4">
              <div className="flex flex-wrap items-center gap-2">
                {item.source === 'CUSTOMER_QR' && item.status !== 'CANCELLED' && <QrStatusBadge status="CONFIRMED" />}
                <QrStatusBadge status={item.status} label={item.status === 'PENDING' ? 'Chờ pha chế' : undefined} />
              </div>
              <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
                <span className="min-w-0 break-words">{item.quantity} × {nameWithOption(item.product_name, item.option_label)}</span>
                <span className="shrink-0 text-sm">{formatCurrency(item.unit_price)}{item.quantity > 1 && ' / món'}</span>
              </div>
              {Number(item.completed_quantity || 0) > 0 && Number(item.completed_quantity || 0) < Number(item.quantity) && <small className="block">Đã xong {item.completed_quantity}/{item.quantity}</small>}
              {Number(item.served_quantity || 0) > 0 && Number(item.served_quantity || 0) < Number(item.quantity) && <small className="block">Đã phục vụ {item.served_quantity}/{item.quantity}</small>}
            </article>
          ))}
        </div>
      )}
      {tab === 'help' && (
        <div className="space-y-3">
          <h2 className="text-xl font-bold">Hỗ trợ</h2>
          {state.allowStaffCall !== false && <Button className="w-full gap-2" disabled={helpDisabled('CALL_STAFF')} onClick={() => help('CALL_STAFF')}><Bell size={18} />Gọi nhân viên</Button>}
          {state.allowPaymentRequest !== false && <Button className="w-full gap-2" disabled={!hasOrder || helpDisabled('PAYMENT') || paymentRequested} onClick={() => help('PAYMENT')}><CreditCard size={18} />{paymentRequested ? 'Đã báo thanh toán' : 'Yêu cầu thanh toán'}</Button>}
          <label className="block text-sm font-medium">Nội dung yêu cầu hỗ trợ<input className={`${cls} w-full mt-1`} maxLength={500} value={helpNote} onChange={e => setHelpNote(e.target.value)} placeholder="Ví dụ: 1 cà phê sữa gọi nhầm, hoặc cần thêm ghế" /></label>
          <Button variant="outline" className="w-full gap-2" disabled={helpDisabled('CANCEL_ITEM')} onClick={() => help('CANCEL_ITEM')}>Yêu cầu hủy món</Button>
          <Button variant="outline" className="w-full gap-2" disabled={helpDisabled('OTHER')} onClick={() => help('OTHER')}>Hỗ trợ khác</Button>
          {state.help?.map(item => (
            <div key={item.id} className="rounded-xl border border-brand-200 bg-white p-3 text-sm">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <b>{helpLabels[item.type] || item.type}</b>
                <QrStatusBadge status={item.status} label={item.status === 'PENDING' ? 'Chờ tiếp nhận' : undefined} />
              </div>
              {item.note && <p className="mt-1 break-words">{item.note}</p>}
            </div>
          ))}
        </div>
      )}
    </main>
    <Modal
      isOpen={showSubmitConfirmation && tab === 'cart'}
      onClose={closeSubmitConfirmation}
      title="Xác nhận gửi món"
      subtitle={session.tableName || tableInfo.name}
      className="max-w-md"
      footer={
        <div className="grid grid-cols-2 gap-2">
          <Button variant="outline" onClick={closeSubmitConfirmation} disabled={busy}>Quay lại</Button>
          <Button onClick={submit} disabled={!canSubmit}>{busy ? 'Đang gửi...' : 'Xác nhận gửi'}</Button>
        </div>
      }
    >
      <ul className="divide-y divide-brand-100 dark:divide-brand-700">
        {cart.map((line, index) => (
          <li key={index} className="flex justify-between gap-3 py-2 first:pt-0">
            <div className="min-w-0 break-words">
              <span>{line.quantity} × {nameWithOption(line.name, line.optionLabel)}</span>
              <CartToppings toppings={toppingsOf(line)} />
            </div>
            <span className="shrink-0">{formatCurrency(line.quantity * unitPriceOf(line))}</span>
          </li>
        ))}
      </ul>
      <div className="mt-2 flex justify-between gap-3 border-t border-brand-200 pt-3 font-semibold">
        <span>Tạm tính · {cart.reduce((total, line) => total + line.quantity, 0)} món</span>
        <span className="shrink-0">{formatCurrency(cartTotal)}</span>
      </div>
      {error && <p role="alert" className="mt-3 text-sm text-red-700">{error}</p>}
      {!online && <p role="status" className="mt-3 text-sm text-amber-800">Mất kết nối Internet.</p>}
      {online && !canOrder && <p role="status" className="mt-3 text-sm text-amber-800">Bàn hiện không nhận thêm món.</p>}
    </Modal>
    {selected && (
      <div className="fixed inset-0 z-20 flex items-end justify-center bg-black/50 sm:items-center" onClick={() => { setSelected(null); setEditingIndex(null) }}>
        <div className="max-h-[90vh] w-full space-y-3 overflow-auto rounded-t-2xl bg-white p-5 sm:max-w-lg sm:rounded-2xl" onClick={event => event.stopPropagation()}>
          <h2 className="text-xl font-bold">{selected.name}</h2>
          {selected.imageUrl && <img src={selected.imageUrl} alt="" className="h-32 w-full rounded-lg object-cover" />}
          {selected.description && <p className="text-sm text-brand-600">{selected.description}</p>}
          <p>{formatCurrency(selected.basePrice)}</p>
          <ProductOptionSelect group={selected.optionGroup} value={options.optionId}
            onChange={optionId => setOptions(previous => ({ ...previous, optionId }))} />
          {selected.hasDrinkOptions && (
            <>
              <div className="grid grid-cols-2 gap-x-3 gap-y-2">
                <label className="block text-sm">Size<Select aria-label="Size đồ uống" value={options.size} options={DRINK_SIZE_OPTIONS} onChange={value => setOptions(o => ({ ...o, size: value }))} /></label>
                <label className="block text-sm">Nóng / lạnh<Select aria-label="Nóng hoặc lạnh" value={options.temperature} options={DRINK_TEMPERATURE_OPTIONS} onChange={value => setOptions(o => ({ ...o, temperature: value }))} /></label>
                <label className="block text-sm">Đá<Select aria-label="Đá" value={options.icePercent} options={PERCENT_OPTIONS.map(value => ({ value, label: `${value}%` }))} onChange={value => setOptions(o => ({ ...o, icePercent: Number(value) }))} /></label>
                <label className="block text-sm">Đường<Select aria-label="Đường" value={options.sugarPercent} options={PERCENT_OPTIONS.map(value => ({ value, label: `${value}%` }))} onChange={value => setOptions(o => ({ ...o, sugarPercent: Number(value) }))} /></label>
              </div>
              {menu.toppings.length > 0 && (
                <label className="block text-sm">Topping<Select aria-label="Topping" multiple value={options.toppingIds} placeholder="Không chọn topping" options={menu.toppings.map(t => ({ value: t.id, label: `${t.name} (+${formatCurrency(t.extraPrice)})` }))} onChange={toppingIds => setOptions(o => ({ ...o, toppingIds }))} /></label>
              )}
            </>
          )}
          <label className="block text-sm">Ghi chú<input className={`${cls} mt-1 w-full rounded-lg`} maxLength={300} value={options.note} onChange={e => setOptions(o => ({ ...o, note: e.target.value }))} /></label>
          <p className="font-bold">Tạm tính: {formatCurrency(options.quantity * (Number(selected.basePrice) + extraPriceOf(toppingsOf(options))))}</p>
          <div className="grid grid-cols-3 items-end gap-3">
            <div>
              <span className="mb-1 block text-sm">Số lượng</span>
              <div className="flex h-11 items-center justify-between rounded-lg border border-brand-200">
                <button type="button" aria-label="Giảm số lượng" disabled={options.quantity <= 1} className="grid h-full w-9 place-items-center disabled:opacity-40" onClick={() => setOptions(o => ({ ...o, quantity: Math.max(1, o.quantity - 1) }))}><Minus size={16} /></button>
                <span className="min-w-5 text-center font-semibold">{options.quantity}</span>
                <button type="button" aria-label="Tăng số lượng" disabled={options.quantity >= 20} className="grid h-full w-9 place-items-center disabled:opacity-40" onClick={() => setOptions(o => ({ ...o, quantity: Math.min(20, o.quantity + 1) }))}><Plus size={16} /></button>
              </div>
            </div>
            <Button className="col-span-2 w-full rounded-lg" onClick={add} disabled={!canAddSelected}>{editingIndex === null ? 'Thêm vào giỏ' : 'Lưu thay đổi'}</Button>
          </div>
        </div>
      </div>
    )}
    {cart.length > 0 && tab === 'menu' && !selected && <button onClick={() => setTab('cart')} aria-label={`Mở giỏ hàng, ${cart.reduce((n, item) => n + item.quantity, 0)} món`} title={`Giỏ hàng · ${formatCurrency(cartTotal)}`} className="fixed bottom-[calc(5rem+env(safe-area-inset-bottom))] right-4 z-20 grid h-14 w-14 place-items-center rounded-full bg-brand-200/50 text-brand-900 shadow-sm ring-1 ring-white/80 backdrop-blur-sm transition hover:bg-brand-200/70 focus-visible:bg-brand-200/70 active:scale-95"><ShoppingBag size={22} /><span className="absolute -right-1 -top-1 grid min-h-6 min-w-6 place-items-center rounded-full border-2 border-white bg-red-600 px-1 text-xs font-bold text-white">{cart.reduce((n, item) => n + item.quantity, 0)}</span></button>}
    <nav className="fixed bottom-0 inset-x-0 z-10 bg-white border-t border-brand-200"><div className="max-w-3xl mx-auto grid grid-cols-4 text-xs">{[['menu', 'Menu', Coffee], ['cart', `Giỏ (${cart.reduce((n, i) => n + i.quantity, 0)})`, ShoppingBag], ['orders', 'Đã gọi', RefreshCw], ['help', 'Hỗ trợ', Bell]].map(([key, label, Icon]) => <button key={key} className={`min-h-16 flex flex-col items-center justify-center ${tab === key ? 'text-brand-700 font-bold' : 'text-brand-500'}`} onClick={() => setTab(key)}><Icon size={20} />{label}</button>)}</div></nav>
  </div>
}
