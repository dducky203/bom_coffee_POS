import { qrApi } from '../../shared/lib/api'
import { parseServerDate } from '../../shared/lib/utils'

export const QR_INBOX_PATH = '/dashboard/qr-inbox'
export const QR_SUPPORT_PATH = '/dashboard/qr-support'
export const QR_STAFF_ROLES = ['ADMIN', 'WAITER', 'CASHIER']

export const qrHelpQuery = { queryKey: ['qr-help'], queryFn: qrApi.pendingHelp }

export function qrWaitMinutes(request, now) {
  if (request.wait_seconds != null) return Math.max(0, Math.floor(request.wait_seconds / 60))
  const time = parseServerDate(request.created_at, 'Z')?.getTime()
  return time == null ? 0 : Math.max(0, Math.floor((now - time) / 60000))
}
