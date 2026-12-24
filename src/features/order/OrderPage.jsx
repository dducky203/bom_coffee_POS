import { useMutation, useMutationState, useQuery, useQueryClient } from '@tanstack/react-query'
import { Ban, CheckCheck, CheckCircle2, ChevronLeft, Coffee, Flame, Minus, MoreHorizontal, PanelRightClose, PanelRightOpen, Plus, Printer, Search, ShoppingBag, Trash2, X } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useStore } from 'zustand'
import { createOrderCartStore } from '../../app/store'
import { Badge } from '../../shared/components/Badge'
import { Button } from '../../shared/components/Button'
import { ConfirmModal } from '../../shared/components/ConfirmModal'
import { LoadingPage } from '../../shared/components/Loading'
import { Modal } from '../../shared/components/Modal'
import { billiardApi, kdsApi, orderApi, qrApi } from '../../shared/lib/api'
import { buildDrinkNote, nameWithOption } from '../../shared/lib/drinkOptions'
import { categoriesQuery, productsQuery, tablesQuery, toppingsQuery } from '../../shared/lib/queries'
import { durationSecondsBetween, formatCurrency, formatPlayDuration, formatTimeOnly, liveElapsedSeconds } from '../../shared/lib/utils'
import { OrderHeader } from './components/OrderHeader'
import { ProductList } from './components/ProductList'
import { OrderCart } from './components/OrderCart'
import { DrinkOptionModal } from './DrinkOptionModal'
import { InvoicePrint } from './InvoicePrint'
import { allocateOldest, availableFor } from '../kds/preparation'
import { TakeawayOrders, TakeawayPickup } from './TakeawayOrders'
import { isTakeawayTable } from './takeaway'

const PAYMENT_METHODS = [
  { value: 'CASH', label: 'Tiền mặt' },
  { value: 'BANK_TRANSFER', label: 'Chuyển khoản' },
]

function itemStatusLabel(status) {
  switch (status) {
    case 'PENDING': return 'Đã nhận'
    case 'IN_PROGRESS': return 'Đã nhận'
    case 'DONE': return 'Đã xong'
    case 'SERVED': return 'Đã phục vụ'
    case 'CANCELLED': return 'Đã hủy'
    default: return status
  }
}

export function OrderPage() {
  const { tableId } = useParams()
  const [params] = useSearchParams()
  const numericTableId = Number(tableId)
  const { data: tables = [], isLoading, error } = useQuery(tablesQuery)
  const table = tables.find(entry => entry.id === numericTableId)
  if (isLoading) return <LoadingPage text="Đang tải dữ liệu bàn..." />
  if (!table) return <p role="alert">{error?.message || 'Không tìm thấy bàn đang hoạt động.'}</p>

  const takeaway = isTakeawayTable(table)
  const orderId = Number(params.get('orderId'))
  const takeawayOrderId = takeaway && Number.isSafeInteger(orderId) && orderId > 0 ? orderId : null
  const orderPath = `/dashboard/staff/order/${numericTableId}`
  if (takeaway && !takeawayOrderId && params.get('new') !== '1') {
    return <TakeawayOrders tableId={numericTableId} path={orderPath} />
  }

  return <OrderEditor key={`${numericTableId}:${takeawayOrderId ?? (takeaway ? 'new' : 'table')}`}
    table={table} takeaway={takeaway} takeawayOrderId={takeawayOrderId} orderPath={orderPath} />
}

function OrderEditor({ table, takeaway, takeawayOrderId, orderPath }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const numericTableId = table.id
  const backPath = takeaway ? orderPath : '/dashboard'
  const orderKey = takeawayOrderId ? ['orders', 'takeaway-detail', takeawayOrderId] : ['order-by-table', numericTableId]
  const mounted = useRef(false)
  useEffect(() => {
    mounted.current = true
    return () => { mounted.current = false }
  }, [])

  const [activeCategory, setActiveCategory] = useState(null)
  const [searchQuery, setSearchQuery] = useState('')
  const [customerName, setCustomerName] = useState('')
  const [error, setError] = useState('')
  const [paymentMethod, setPaymentMethod] = useState('CASH')
  const [payTiming, setPayTiming] = useState('AFTER')
  const [selectedProduct, setSelectedProduct] = useState(null)
  const [confirmNewBilliardSession, setConfirmNewBilliardSession] = useState(false)
  const [lastStoppedBilliardSessionId, setLastStoppedBilliardSessionId] = useState(null)
  const [isCartOpen, setIsCartOpen] = useState(false)
  const [isDesktopCartVisible, setIsDesktopCartVisible] = useState(true)
  const [cancelItemTarget, setCancelItemTarget] = useState(null)
  const [quantityTarget, setQuantityTarget] = useState(null)
  const [editedQuantity, setEditedQuantity] = useState(1)
  const [checkoutOrderId, setCheckoutOrderId] = useState(null)
  const [showCancelOrderModal, setShowCancelOrderModal] = useState(false)
  const [showCartOptions, setShowCartOptions] = useState(false)

  const [cartStore] = useState(createOrderCartStore)
  const { items: cart, addItem, changeQty, removeItem, clearCart } = useStore(cartStore)

  const { data: categories = [] } = useQuery(categoriesQuery)
  const { data: allProducts = [] } = useQuery(productsQuery)
  const { data: toppings = [] } = useQuery(toppingsQuery)

  const filteredProducts = useMemo(() => {
    return allProducts.filter(p => {
      const matchesCat = !activeCategory || activeCategory === 'ALL' || (p.category?.id ?? p.categoryId) === activeCategory
      const matchesSearch = !searchQuery || p.name.toLowerCase().includes(searchQuery.toLowerCase())
      return matchesCat && matchesSearch
    })
  }, [allProducts, activeCategory, searchQuery])

  const { data: queriedOrder, isLoading: orderLoading, error: orderError } = useQuery({
    queryKey: orderKey,
    queryFn: () => takeawayOrderId ? orderApi.get(takeawayOrderId) : orderApi.getByTable(numericTableId),
    enabled: !takeaway || Boolean(takeawayOrderId),
    refetchInterval: 10000,
    refetchOnReconnect: 'always',
    refetchOnWindowFocus: true,
  })
  const order = takeaway
    ? (takeawayOrderId && queriedOrder?.table?.id === numericTableId && ['OPEN', 'COMPLETED', 'PAID'].includes(queriedOrder.status) ? queriedOrder : undefined)
    : queriedOrder
  const paidTakeaway = takeaway && order && order.status !== 'OPEN'
  const missingTakeawayName = takeaway && !customerName.trim()

  const { data: qrSessions = [] } = useQuery({
    queryKey: ['qr-active-sessions'],
    queryFn: qrApi.activeSessions,
    enabled: Boolean(order?.id),
    refetchInterval: 10000,
  })
  const hasQrVisit = qrSessions.some(session => session.order_id === order?.id)

  const { data: billiard, refetch: refetchBilliard } = useQuery({
    queryKey: ['billiard-current', numericTableId],
    queryFn: () => billiardApi.current(numericTableId),
    enabled: table?.type === 'BILLIARD',
    refetchOnWindowFocus: true,
  })

  const [now, setNow] = useState(Date.now())

  useEffect(() => {
    if (table?.type !== 'BILLIARD') return undefined
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [table?.type])

  useEffect(() => {
    if (order?.customerName) {
      setCustomerName(order.customerName)
    }
  }, [order?.id, order?.customerName])

  const sendOrder = useMutation({
    mutationFn: async (payNow) => {
      if (missingTakeawayName) throw new Error('Vui lòng nhập tên khách cho đơn mang về.')
      const items = cart.map(item => {
        return {
          productId: item.product.id,
          quantity: item.quantity,
          note: item.options?.extraNote || undefined,
          icePercent: item.options?.ice ?? 100,
          sugarPercent: item.options?.sugar ?? 100,
          toppingIds: item.options?.toppingIds || [],
          optionId: item.options?.optionId,
          size: item.options?.size?.trim() || undefined,
          temperature: item.options?.temperature || undefined,
        }
      })
      await orderApi.submit({
        tableId: numericTableId,
        ...(takeawayOrderId ? { orderId: takeawayOrderId } : {}),
        items,
        payNow,
        method: payNow ? paymentMethod : undefined,
        customerName: customerName.trim() || undefined,
      })
      return { payNow }
    },
    onSuccess: async ({ payNow }) => {
      clearCart()
      setError('')
      await queryClient.invalidateQueries({ queryKey: orderKey })
      if (takeaway) await queryClient.invalidateQueries({ queryKey: ['orders', 'takeaway', numericTableId] })
      await queryClient.invalidateQueries({ queryKey: ['billiard-current', numericTableId] })
      await queryClient.invalidateQueries({ queryKey: ['tables'] })
      if (mounted.current && (payNow || (takeaway && !takeawayOrderId))) {
        navigate(backPath, { replace: takeaway })
      }
    },
    onError: (err) => {
      setError(err.message)
      if (err.code === 'INVALID_PRODUCT_OPTION') void queryClient.invalidateQueries({ queryKey: ['products'] })
      if (err.code === 'TOPPING_UNAVAILABLE') void queryClient.invalidateQueries({ queryKey: ['toppings'] })
    },
  })

  const checkout = useMutation({
    mutationFn: () => {
      if (!order?.id) {
        throw new Error('Không tìm thấy đơn hàng để thanh toán')
      }
      if (missingTakeawayName) throw new Error('Vui lòng nhập tên khách cho đơn mang về.')
      return orderApi.checkout(order.id, {
        discountAmount: 0,
        customerName: customerName.trim() || undefined,
        payments: [{
          method: paymentMethod,
          amount: checkoutTotal
        }]
      })
    },
    onSuccess: async () => {
      setError('')
      await queryClient.invalidateQueries({ queryKey: ['tables'] })
      await queryClient.invalidateQueries({ queryKey: ['billiard-current', numericTableId] })
      await queryClient.invalidateQueries({ queryKey: ['billiard-sessions'] })
      await queryClient.invalidateQueries({ queryKey: ['kds-queue'] })
      await queryClient.invalidateQueries({ queryKey: ['kds-history'] })
      await refreshAfterReturningTable()
      if (mounted.current) navigate(backPath, { replace: takeaway })
    },
    onError: (err) => setError(err.message),
  })

  const refreshTableOrder = async () => {
    await refetchBilliard()
    await queryClient.invalidateQueries({ queryKey: ['order-by-table', numericTableId] })
    await queryClient.invalidateQueries({ queryKey: ['tables'] })
  }

  const refreshAfterReturningTable = () => Promise.all(
    [orderKey, ['orders', 'takeaway', numericTableId], ['qr-requests'], ['qr-help'], ['qr-active-sessions'], ['qr-history']]
      .map(queryKey => queryClient.invalidateQueries({ queryKey })),
  )

  const startBilliard = useMutation({
    mutationFn: () => billiardApi.start(numericTableId),
    onSuccess: async () => {
      setLastStoppedBilliardSessionId(null)
      setConfirmNewBilliardSession(false)
      setError('')
      await refreshTableOrder()
    },
    onError: (err) => setError(err.message),
  })

  const stopBilliard = useMutation({
    mutationFn: (sessionId) => billiardApi.stop(numericTableId, sessionId),
    onSuccess: async saved => {
      setError('')
      setLastStoppedBilliardSessionId(saved.id)
      // The current endpoint is authoritative. A stale order snapshot must not revive a stopped timer.
      await queryClient.cancelQueries({ queryKey: ['billiard-current', numericTableId] })
      queryClient.setQueryData(['billiard-current', numericTableId], null)
      await refreshTableOrder()
    },
    onError: async (err) => {
      setError(err.message)
      await refreshTableOrder()
    },
  })

  const lineMutationKey = ['order-line-action', order?.id]
  const lineMutation = useMutation({
    mutationKey: lineMutationKey,
    // Changes to separate lines can still recalculate the same order total.
    scope: { id: `order-line-action-${order?.id}` },
    mutationFn: ({ action, orderId, items, quantity }) => {
      const [item] = items
      if (action === 'cancel') return orderApi.cancelItem(orderId, item.id, item.version)
      if (action === 'quantity') return orderApi.updateQuantity(orderId, item.id, quantity, item.version)
      const total = items.reduce((sum, line) => sum + availableFor(line, 'SERVE'), 0)
      return kdsApi.prepare('SERVE', allocateOldest(items, 'SERVE', total))
    },
    onSuccess: (_data, { action, items }) => {
      if (action === 'quantity') setQuantityTarget(current => current?.id === items[0].id ? null : current)
    },
    onError: err => setError(err.message),
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ['orders', 'takeaway', numericTableId] })
      void queryClient.invalidateQueries({ queryKey: ['kds-queue'] })
      return queryClient.invalidateQueries({ queryKey: orderKey })
    },
  })
  const pendingLines = useMutationState({
    filters: { mutationKey: lineMutationKey, status: 'pending' },
    select: entry => entry.state.variables.items,
  })
  const pendingItemIds = new Set(pendingLines.flat().map(item => item.id))

  const cancelWholeOrder = useMutation({
    mutationFn: () => orderApi.cancelOrder(order.id),
    onSuccess: async () => {
      setShowCancelOrderModal(false)
      setError('')
      clearCart()
      await queryClient.invalidateQueries({ queryKey: ['tables'] })
      await queryClient.invalidateQueries({ queryKey: ['kds-queue'] })
      await queryClient.invalidateQueries({ queryKey: ['billiard-current', numericTableId] })
      await refreshAfterReturningTable()
      if (mounted.current) navigate(backPath, { replace: takeaway })
    },
    onError: (err) => setError(err.message),
  })
  const lineActionsDisabled = checkout.isPending || cancelWholeOrder.isPending || sendOrder.isPending
  const orderWritePending = lineActionsDisabled || pendingItemIds.size > 0
  const runLineAction = (action, items, quantity) => {
    if (!order || lineActionsDisabled || items.length === 0) return false
    if (paidTakeaway && action !== 'serve') return false
    const pending = queryClient.getMutationCache().findAll({ mutationKey: lineMutationKey, status: 'pending' })
    const busyIds = new Set(pending.flatMap(entry => entry.state.variables.items.map(item => item.id)))
    const availableItems = items.filter(item => !busyIds.has(item.id))
    if (availableItems.length === 0) return false
    setError('')
    lineMutation.mutate({ action, orderId: order.id, items: availableItems, quantity })
    return true
  }
  const editingQuantity = pendingItemIds.has(quantityTarget?.id)

  const activeOrderItems = useMemo(
    () => (order?.items || []).filter(i => i.status !== 'CANCELLED'),
    [order]
  )
  const cancelledOrderItems = useMemo(
    () => (order?.items || []).filter(i => i.status === 'CANCELLED'),
    [order]
  )
  const isBilliard = table?.type === 'BILLIARD'
  const finishedSessions = useMemo(
    () => (order?.billiardSessions || []).filter(s => {
      if (s.status !== 'FINISHED') return false
      if (!order?.createdAt || !s.startTime) return true
      return new Date(s.startTime).getTime() >= new Date(order.createdAt).getTime() - 2 * 60 * 1000
    }),
    [order]
  )
  const liveBilliard = billiard?.status === 'PLAYING' && billiard?.sessionId ? billiard : null
  const playingElapsed = liveElapsedSeconds(liveBilliard?.startTime, now, liveBilliard?.elapsedSeconds)
  const itemsTotalAmount = cart.reduce((sum, item) => sum + (Number(item.unitPrice ?? item.product.basePrice) * item.quantity), 0)
  const orderTotal = Number(order?.finalAmount ?? order?.totalAmount ?? 0)
  const billiardAmount = Number(liveBilliard?.currentAmount || 0)
  const totalAmount = itemsTotalAmount + orderTotal + (liveBilliard ? billiardAmount : 0)
  const checkoutCancellation = (order?.items || []).reduce((summary, item) => {
    const quantity = availableFor(item, 'SERVE')
    return { quantity: summary.quantity + quantity, amount: summary.amount + quantity * Number(item.unitPrice || 0) }
  }, { quantity: 0, amount: 0 })
  const checkoutTotal = Math.max(0, orderTotal + (liveBilliard ? billiardAmount : 0) - checkoutCancellation.amount)
  const checkoutBlocked = !order || orderWritePending || missingTakeawayName
  const requestCheckout = () => {
    if (checkoutBlocked) return
    if (checkoutCancellation.quantity > 0) {
      checkout.reset()
      setCheckoutOrderId(order.id)
      return
    }
    checkout.mutate()
  }
  const closeCheckout = () => {
    if (!checkout.isPending) setCheckoutOrderId(null)
  }

  if (takeawayOrderId && orderLoading) return <LoadingPage text="Đang tải đơn mang về..." />
  if (takeawayOrderId && !order) {
    return (
      <div className="space-y-3 text-brand-900 dark:text-brand-50">
        <p role="alert">{orderError?.message || 'Đơn mang về đã đóng hoặc không thuộc quầy này.'}</p>
        <Link className="text-sm font-semibold underline" to={backPath}>Quay lại danh sách đơn mang về</Link>
      </div>
    )
  }
  if (paidTakeaway) return <TakeawayPickup order={order} path={backPath} error={error}
    pendingItemIds={pendingItemIds} onServeItems={items => runLineAction('serve', items)} />

  return (
    <>
      <div className="h-full min-h-0 flex overflow-hidden relative print-hidden">
        <div className="flex-1 flex flex-col h-full overflow-hidden w-full">
          {/* Top Title Bar */}
          <OrderHeader
            table={table}
            backPath={backPath}
            takeaway={takeaway}
            customerName={customerName}
            cartItemCount={cart.length}
            isDesktopCartVisible={isDesktopCartVisible}
            setIsDesktopCartVisible={setIsDesktopCartVisible}
          />

          <ProductList
            categories={categories}
            activeCategory={activeCategory}
            setActiveCategory={setActiveCategory}
            allProducts={allProducts}
            searchQuery={searchQuery}
            setSearchQuery={setSearchQuery}
            filteredProducts={filteredProducts}
            setSelectedProduct={setSelectedProduct}
          />

          {/* Mobile View Cart Button */}
          <div className="lg:hidden p-4 bg-brand-50 dark:bg-brand-900 border-t border-brand-200 dark:border-brand-800 shrink-0 pb-6">
            <Button
              className="w-full h-14 flex justify-between items-center px-4 rounded-xl shadow-lg"
              onClick={() => setIsCartOpen(true)}
            >
              <div className="flex items-center gap-2">
                <ShoppingBag size={24} />
                <span className="font-semibold text-lg">{cart.length} món</span>
              </div>
              <span className="font-bold text-lg">{formatCurrency(totalAmount)}</span>
            </Button>
          </div>
        </div>

        <OrderCart
          isCartOpen={isCartOpen}
          setIsCartOpen={setIsCartOpen}
          isDesktopCartVisible={isDesktopCartVisible}
          setIsDesktopCartVisible={setIsDesktopCartVisible}
          cart={cart}
          table={table}
          takeaway={takeaway}
          missingTakeawayName={missingTakeawayName}
          customerName={customerName}
          setCustomerName={setCustomerName}
          order={order}
          showCartOptions={showCartOptions}
          setShowCartOptions={setShowCartOptions}
          setShowCancelOrderModal={setShowCancelOrderModal}
          isBilliard={isBilliard}
          finishedSessions={finishedSessions}
          liveBilliard={liveBilliard}
          startBilliard={startBilliard}
          stopBilliard={stopBilliard}
          onRequestStartBilliard={() => setConfirmNewBilliardSession(true)}
          lastStoppedBilliardSessionId={lastStoppedBilliardSessionId}
          playingElapsed={playingElapsed}
          now={now}
          activeOrderItems={activeOrderItems}
          cancelledOrderItems={cancelledOrderItems}
          pendingItemIds={pendingItemIds}
          lineActionsDisabled={lineActionsDisabled}
          orderWritePending={orderWritePending}
          onServeItems={items => runLineAction('serve', items)}
          setCancelItemTarget={setCancelItemTarget}
          onEditQuantity={item => { setQuantityTarget(item); setEditedQuantity(item.quantity) }}
          itemStatusLabel={itemStatusLabel}
          removeItem={removeItem}
          changeQty={changeQty}
          error={error}
          totalAmount={totalAmount}
          payTiming={hasQrVisit ? 'AFTER' : payTiming}
          hasQrVisit={hasQrVisit}
          setPayTiming={setPayTiming}
          paymentMethod={paymentMethod}
          setPaymentMethod={setPaymentMethod}
          PAYMENT_METHODS={PAYMENT_METHODS}
          sendOrder={sendOrder}
          isCheckingOut={checkout.isPending}
          onRequestCheckout={requestCheckout}
          numericTableId={numericTableId}
        />

        {selectedProduct && (
          <DrinkOptionModal
            product={selectedProduct}
            toppings={toppings}
            onClose={() => setSelectedProduct(null)}
            onAdd={(options) => {
              addItem(selectedProduct, 1, options, toppings)
              setSelectedProduct(null)
            }}
          />
        )}
      </div>

      <Modal
        isOpen={checkoutOrderId !== null && order?.id === checkoutOrderId}
        onClose={closeCheckout}
        title={takeaway ? 'Xác nhận thanh toán đơn' : 'Xác nhận trả bàn'}
        footer={
          <div className="flex flex-wrap justify-end gap-2">
            <Button variant="outline" disabled={checkout.isPending} onClick={closeCheckout}>Quay lại</Button>
            <Button disabled={checkoutBlocked} onClick={() => { if (!checkoutBlocked) checkout.mutate() }}>
              {checkout.isPending ? 'Đang xử lý...' : 'Xác nhận'}
            </Button>
          </div>
        }
      >
        <div className="rounded-xl border border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-950/30 p-3 text-sm leading-relaxed text-brand-800 dark:text-brand-200 space-y-2">
          {checkoutCancellation.quantity > 0 && (
            <p>{takeaway ? 'Đóng đơn' : 'Trả bàn'} sẽ hủy {checkoutCancellation.quantity} món chưa giao, trừ {formatCurrency(checkoutCancellation.amount)}.</p>
          )}
          <p className="font-bold">Cần thanh toán khi {takeaway ? 'đóng đơn' : 'trả bàn'}: {formatCurrency(checkoutTotal)}</p>
          {checkoutCancellation.quantity > 0 && (
            <p>Hãy xác nhận đúng các món đã {takeaway ? 'giao cho khách' : 'ra bàn'} trước khi thanh toán.{!hasQrVisit && ' Gửi & thanh toán trả trước vẫn giữ món để pha.'}</p>
          )}
        </div>
        {checkout.error && <p role="alert" className="mt-3 text-sm text-red-600 dark:text-red-400">{checkout.error.message}</p>}
      </Modal>

      <ConfirmModal isOpen={confirmNewBilliardSession} title="Bắt đầu phiên Bi-a mới?"
        message="Phiên trước đã chốt tiền. Xác nhận nếu khách tiếp tục chơi và cần mở phiên tính giờ mới."
        confirmText="Bắt đầu phiên mới" isLoading={startBilliard.isPending}
        onClose={() => { if (!startBilliard.isPending) setConfirmNewBilliardSession(false) }}
        onConfirm={() => { if (!startBilliard.isPending) startBilliard.mutate() }} />

      <Modal isOpen={!!quantityTarget} title="Sửa số lượng món đang chờ" onClose={() => !editingQuantity && setQuantityTarget(null)}>
        <div className="space-y-4">
          <p>{nameWithOption(quantityTarget?.product?.name, quantityTarget?.optionLabel)} · Đơn #{order?.id}</p>
          <label className="flex items-center justify-between">Số lượng
            <input type="number" min="1" step="1" value={editedQuantity} aria-label="Số lượng mới"
              disabled={editingQuantity} onChange={e => setEditedQuantity(e.target.value === '' ? '' : Number(e.target.value))}
              className="w-24 min-h-11 border rounded-lg px-3 bg-transparent" />
          </label>
          <p className="text-sm text-brand-500">Nếu cần đổi công thức hoặc món đã được pha chế nhận, hãy báo pha chế và dùng Hủy món rồi gọi lại.</p>
          <Button disabled={editingQuantity || lineActionsDisabled || !Number.isInteger(editedQuantity) || editedQuantity < 1}
            onClick={() => runLineAction('quantity', [quantityTarget], editedQuantity)} className="w-full min-h-11">Lưu số lượng</Button>
        </div>
      </Modal>

      <Modal
        isOpen={!!cancelItemTarget}
        onClose={() => setCancelItemTarget(null)}
        title="Hủy món đã gửi bếp?"
        subtitle="Dùng khi hết hàng hoặc khách muốn đổi món khác"
        footer={
          <div className="flex gap-2 justify-end">
            <Button variant="outline" onClick={() => setCancelItemTarget(null)}>
              Không
            </Button>
            <Button
              className="bg-red-600 hover:bg-red-700 text-white border-red-600"
              disabled={lineActionsDisabled || pendingItemIds.has(cancelItemTarget?.id)}
              onClick={() => { if (runLineAction('cancel', [cancelItemTarget])) setCancelItemTarget(null) }}
            >
              Xác nhận hủy món
            </Button>
          </div>
        }
      >
        {cancelItemTarget && (
          <p className="text-sm text-brand-700 dark:text-brand-200">
            Hủy <span className="font-bold">{cancelItemTarget.quantity}x {nameWithOption(cancelItemTarget.product?.name, cancelItemTarget.optionLabel)}</span>.
            {cancelItemTarget.startedQuantity > 0 || cancelItemTarget.status !== 'PENDING'
              ? ' CẢNH BÁO: Món đang pha, đã xong hoặc đã phục vụ. Cần báo pha chế trước khi hủy.' : ''}
            {' '}Món sẽ chuyển sang Đã hủy trên KDS, tiền sẽ được trừ khỏi hóa đơn. Khách có thể order món khác ngay sau đó.
          </p>
        )}
      </Modal>

      <Modal
        isOpen={showCancelOrderModal}
        onClose={() => setShowCancelOrderModal(false)}
        title="Hủy cả đơn hàng?"
        subtitle={takeaway ? 'Khách không lấy đơn mang về này' : 'Khách muốn về / không dùng bàn nữa'}
        footer={
          <div className="flex gap-2 justify-end">
            <Button variant="outline" onClick={() => setShowCancelOrderModal(false)}>
              Giữ đơn
            </Button>
            <Button
              className="bg-red-600 hover:bg-red-700 text-white border-red-600"
              disabled={orderWritePending}
              onClick={() => cancelWholeOrder.mutate()}
            >
              {cancelWholeOrder.isPending ? 'Đang hủy...' : takeaway ? 'Hủy đơn mang về' : 'Hủy đơn & trả bàn'}
            </Button>
          </div>
        }
      >
        <div className="space-y-2 text-sm text-brand-700 dark:text-brand-200">
          {takeaway
            ? <p>Món trong đơn mang về #{order?.id} sẽ bị hủy.</p>
            : <p>Món trong đơn và yêu cầu QR còn chờ sẽ bị hủy. Phiên QR sẽ đóng và bàn <span className="font-bold">{table?.name}</span> sẽ trống lại.</p>}
          {isBilliard && (
            <p className="text-amber-700 dark:text-amber-300 font-medium">
              Phiên bi-a đang chơi (nếu có) sẽ kết thúc và không tính tiền.
            </p>
          )}
          <p className="text-xs text-brand-500">Đơn hủy vẫn lưu trong lịch sử với trạng thái &quot;Đã hủy&quot;.</p>
        </div>
      </Modal>

      <InvoicePrint
        table={table}
        customerName={customerName}
        cartItems={cart}
        orderItems={order?.items || []}
        billiardSessions={order?.billiardSessions || []}
        liveBilliard={liveBilliard}
        totalAmount={totalAmount}
      />
    </>
  )
}
