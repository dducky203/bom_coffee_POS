import axios from 'axios'
import toast from 'react-hot-toast'

const TOKEN_KEY = 'bom_token'
const USER_KEY = 'bom_user'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY)
}

export function setToken(token) {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token)
  } else {
    localStorage.removeItem(TOKEN_KEY)
  }
}

function parseJwtPayload(token) {
  try {
    const parts = String(token).split('.')
    if (parts.length !== 3) return null
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
    const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), '=')
    return JSON.parse(atob(padded))
  } catch {
    return null
  }
}

/** Token còn hạn và đúng format JWT (không verify chữ ký phía FE). */
export function isTokenValid(token = getToken()) {
  if (!token || typeof token !== 'string') return false
  const payload = parseJwtPayload(token)
  if (!payload || typeof payload.exp !== 'number') return false
  return payload.exp * 1000 > Date.now()
}

export function clearAuthStorage() {
  setToken(null)
  localStorage.removeItem(USER_KEY)
}

/** Xóa session và đưa về login nếu đang ở trang khác. */
export function redirectToLogin() {
  clearAuthStorage()
  if (window.location.pathname !== '/login') {
    window.location.assign('/login')
  }
}

/** Trả token hợp lệ; nếu hết hạn / sai format thì xóa storage và trả null. */
export function getValidToken() {
  const token = getToken()
  if (!token) return null
  if (!isTokenValid(token)) {
    clearAuthStorage()
    return null
  }
  return token
}


const API_BASE_URL = (import.meta.env.VITE_API_URL || 'https://bom-coffee-pos.onrender.com/api/v1').replace(/\/$/, '')
// const API_BASE_URL = 'http://localhost:8080/api/v1'

export const api = axios.create({ baseURL: API_BASE_URL })

export const qrPublicApi = axios.create({ baseURL: API_BASE_URL, timeout: 15000 })
qrPublicApi.interceptors.response.use(response => {
  if (response.data?.success === false) throw new Error(response.data.message || 'Yêu cầu không thành công')
  return response.data?.data
}, error => {
  const qrMessage = error.response?.data?.message
    || (error.code === 'ECONNABORTED' ? 'Máy chủ gọi món phản hồi quá lâu. Vui lòng thử lại.' : 'Không kết nối được máy chủ')
  const qrError = new Error(qrMessage)
  qrError.status = error.response?.status
  qrError.code = error.response?.data?.errorCode
  return Promise.reject(qrError)
})

export const qrApi = {
  resolveTable: token => qrPublicApi.get(`/tables/public/qr/${encodeURIComponent(token)}`),
  resolveTableSlug: tableId => qrPublicApi.get(`/tables/public/table/${encodeURIComponent(tableId)}`),
  join: token => qrPublicApi.post(`/public/qr/${encodeURIComponent(token)}/join`),
  joinTable: (tableId, expectedSessionId) => qrPublicApi.post(
    `/public/qr/tables/${encodeURIComponent(tableId)}/join`,
    null,
    { params: { expectedSessionId } },
  ),
  menu: sessionToken => qrPublicApi.get('/public/qr/menu', { headers: { 'X-QR-Session': sessionToken } }),
  session: sessionToken => qrPublicApi.get('/public/qr/session', { headers: { 'X-QR-Session': sessionToken } }),
  eventsUrl: () => `${qrPublicApi.defaults.baseURL.replace(/\/$/, '')}/public/qr/events`,
  submit: (sessionToken, payload) => qrPublicApi.post('/public/qr/order-requests', payload, { headers: { 'X-QR-Session': sessionToken } }),
  help: (sessionToken, type, note) => qrPublicApi.post('/public/qr/help', { type, note }, { headers: { 'X-QR-Session': sessionToken } }),
  open: tableId => api.post(`/qr/tables/${tableId}/sessions`),
  close: tableId => api.post(`/qr/tables/${tableId}/sessions/close`),
  activeSessions: () => api.get('/qr/sessions/active'),
    settings: () => api.get('/qr/settings'),
    updateSettings: settings => api.put('/qr/settings', settings),
  requests: () => api.get('/qr/requests'),
  announcements: () => api.get('/qr/requests/announcements', { skipErrorToast: true }),
    history: params => api.get('/qr/requests/history', { params }),
    confirm: (id, lineIndexes, rejectionReason) => api.post(`/qr/requests/${id}/confirm`, { lineIndexes, rejectionReason }),
  reject: (id, reason) => api.post(`/qr/requests/${id}/reject`, { reason }),
  pendingHelp: () => api.get('/qr/help'),
    acknowledgeHelp: id => api.post(`/qr/help/${id}/acknowledge`),
  completeHelp: id => api.post(`/qr/help/${id}/complete`),
}

api.interceptors.request.use((config) => {
  const isLogin = config.url?.includes('/auth/login')
  if (!isLogin) {
    const token = getToken()
    if (token && !isTokenValid(token)) {
      redirectToLogin()
      return Promise.reject(new Error('Phiên đăng nhập đã hết hạn'))
    }
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
  }
  return config
})

api.interceptors.response.use(
  (res) => {
    const body = res.data
    if (body && typeof body.success === 'boolean') {
      if (!body.success) {
        const err = new Error(body.message || 'Request failed')
        err.code = body.errorCode
        err.status = res.status
        toast.error(err.message)
        throw err
      }

      // Auto show success toast for non-GET requests if backend provides a message
      if (res.config.method !== 'get' && body.message) {
        toast.success(body.message)
      }

      return body.data
    }
    return body
  },
  (error) => {
    const body = error.response?.data
    const message = body?.message
      || (error.code === 'ERR_NETWORK' || !error.response
        ? 'Không kết nối được máy chủ. Hãy chạy backend ở cổng 8080.'
        : error.message)
      || 'Lỗi kết nối máy chủ'
    const err = new Error(message)
    err.code = body?.errorCode
    err.status = error.response?.status

    const isLoginRequest = error.config?.url?.includes('/auth/login')
    const isUnauthorized = err.status === 401
    const suppressToast = isUnauthorized && !isLoginRequest

    if (!error.config?.skipErrorToast && !suppressToast) {
      toast.error(message)
    }

    if (isUnauthorized && !isLoginRequest) {
      redirectToLogin()
    }
    throw err
  }
)

export const authApi = {
  login: (username, password) => api.post('/auth/login', { username, password }),
  me: () => api.get('/auth/me'),
}

const tableNameCollator = new Intl.Collator('vi', { numeric: true })

export const tableApi = {
  list: async (includeInactive = false) => {
    const tables = await api.get('/tables', { params: { includeInactive } })
    return [...tables].sort((first, second) => tableNameCollator.compare(first.name, second.name))
  },
  get: (id) => api.get(`/tables/${id}`),
  zones: () => api.get('/tables/zones'),
  create: (payload) => api.post('/tables', payload),
  update: (id, payload) => api.put(`/tables/${id}`, payload),
  remove: (id) => api.delete(`/tables/${id}`),
  regenerateQr: (id) => api.post(`/tables/${id}/qr/regenerate`),
  setQrEnabled: (id, enabled) => api.patch(`/tables/${id}/qr`, { enabled }),
  resolveQr: (token) => api.get(`/tables/public/qr/${encodeURIComponent(token)}`),
  updateStatus: (id, status) => api.patch(`/tables/${id}/status`, { status }),
}

export const categoryApi = {
  list: (includeInactive = false) => api.get('/categories', { params: { includeInactive } }),
  create: (payload) => api.post('/categories', payload),
  update: (id, payload) => api.put(`/categories/${id}`, payload),
  remove: (id) => api.delete(`/categories/${id}`),
}

export const toppingApi = {
  list: async (includeInactive = false) => {
    const data = await api.get('/toppings', { params: { includeInactive } })
    if (Array.isArray(data)) {
      return [...data].sort((a, b) => (Number(a.sortOrder ?? 0) - Number(b.sortOrder ?? 0)) || (Number(a.id) - Number(b.id)))
    }
    return data
  },
  create: (payload) => api.post('/toppings', payload),
  update: (id, payload) => api.put(`/toppings/${id}`, payload),
  remove: (id) => api.delete(`/toppings/${id}`),
}

export const uploadApi = {
  image: (file) => {
    const form = new FormData()
    form.append('file', file)
    return api.post('/uploads/image', form)
  },
  delete: (url) => api.delete('/uploads/image', { params: { url } }),
}

export const productApi = {
  list: (categoryId, includeInactive = false) =>
    api.get('/products', { params: { ...(categoryId ? { categoryId } : {}), includeInactive } }),
  create: (payload) => api.post('/products', payload),
  update: (id, payload) => api.put(`/products/${id}`, payload),
  remove: (id) => api.delete(`/products/${id}`),
}

export const orderApi = {
  updateQuantity: (orderId, itemId, quantity, expectedVersion) => api.patch(`/orders/${orderId}/items/${itemId}/quantity`, { quantity, expectedVersion }),
  listOpen: () => api.get('/orders'),
  get: (id) => api.get(`/orders/${id}`),
  getByTable: (tableId) => api.get(`/orders/table/${tableId}`),
  listTakeaway: (tableId) => api.get(`/orders/table/${tableId}/takeaway`),
  create: (tableId) => api.post('/orders', { tableId }),
  submit: (payload) => api.post('/orders/submit', payload),
  addItem: (orderId, payload) => api.post(`/orders/${orderId}/items`, payload),
  /** Hủy 1 món đã gửi bếp (hết hàng / đổi món) */
  cancelItem: (orderId, itemId, expectedVersion) => api.post(`/orders/${orderId}/items/${itemId}/cancel`, null, { params: { expectedVersion } }),
  removeItem: (orderId, itemId) => api.post(`/orders/${orderId}/items/${itemId}/cancel`),
  /** Hủy cả đơn OPEN (khách về) */
  cancelOrder: (orderId) => api.post(`/orders/${orderId}/cancel`),
  checkout: (orderId, payload) => api.post(`/orders/${orderId}/checkout`, payload),
}

export const kdsApi = {
  prepare: (action, items) => api.patch('/kds/preparation', { action, items }),
  queue: () => api.get('/kds/queue'),
  history: params => api.get('/kds/history', { params }),
  updateStatus: (itemId, status) => api.patch(`/kds/items/${itemId}/status`, { status }),
  updateStatuses: (itemIds, status) =>
    api.patch('/kds/items/status', { itemIds, status }),
}

export const billiardApi = {
  current: (tableId) => api.get(`/billiard/${tableId}/current`),
  start: (tableId) => api.post(`/billiard/${tableId}/start`),
  stop: (tableId, sessionId) => api.post(`/billiard/${tableId}/stop`, sessionId ? { sessionId } : {}),
}

export const billiardPricingApi = {
  list: () => api.get('/billiard-pricing'),
  create: (payload) => api.post('/billiard-pricing', payload),
  update: (id, payload) => api.put(`/billiard-pricing/${id}`, payload),
  remove: (id) => api.delete(`/billiard-pricing/${id}`),
}

export const reportApi = {
  qr: (from, to) => api.get('/reports/qr', { params: { from, to } }),
  revenue: (from, to) => api.get('/reports/revenue', { params: { from, to } }),
  topProducts: (from, to) => api.get('/reports/top-products', { params: { from, to } }),
  revenueByStaff: (from, to) => api.get('/reports/revenue-by-staff', { params: { from, to } }),
  revenueByPaymentMethod: (from, to) => api.get('/reports/revenue-by-payment-method', { params: { from, to } }),
  revenueByTableType: (from, to) => api.get('/reports/revenue-by-table-type', { params: { from, to } }),
  revenueByService: (from, to) => api.get('/reports/revenue-by-service', { params: { from, to } }),
}

export const historyApi = {
  getOrders: (params) => api.get('/history/orders', { params }),
  getOrderDetail: (id) => api.get(`/history/orders/${id}`),
  staffs: () => api.get('/history/staffs'),
}

export const userApi = {
  list: (params) => api.get('/users', { params }),
  stats: () => api.get('/users/stats'),
  get: (id) => api.get(`/users/${id}`),
  roles: () => api.get('/users/roles'),
  create: (payload) => api.post('/users', payload),
  update: (id, payload) => api.put(`/users/${id}`, payload),
  toggleActive: (id) => api.patch(`/users/${id}/active`),
  resetPassword: (id, newPassword) => api.patch(`/users/${id}/password`, { newPassword }),
}
