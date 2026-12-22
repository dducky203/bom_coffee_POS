import { Badge } from '../../shared/components/Badge'

const statusStyles = {
  PENDING: { label: 'Chờ xác nhận', variant: 'warning' },
  CONFIRMED: { label: 'Đã xác nhận', variant: 'success' },
  PARTIAL: { label: 'Đã xác nhận một phần', variant: 'info' },
  REJECTED: { label: 'Đã từ chối', variant: 'danger' },
  NOT_ACCEPTED: { label: 'Không nhận', variant: 'danger' },
  ACKNOWLEDGED: { label: 'Đã tiếp nhận', variant: 'info' },
  COMPLETED: { label: 'Đã xử lý', variant: 'success' },
  IN_PROGRESS: { label: 'Đang pha chế', variant: 'info' },
  DONE: { label: 'Đã xong', variant: 'success' },
  SERVED: { label: 'Đã phục vụ', variant: 'success' },
  CANCELLED: { label: 'Đã hủy', variant: 'danger' },
}

export function QrStatusBadge({ status, label }) {
  const style = statusStyles[status]
  return <Badge variant={style?.variant} className="rounded">{label || style?.label || status}</Badge>
}
