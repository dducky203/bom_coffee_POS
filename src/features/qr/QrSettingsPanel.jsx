import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { qrApi } from '../../shared/lib/api'
import { Button } from '../../shared/components/Button'

const checks = [
  ['enabled', 'Bật gọi món QR'], ['auto_confirm', 'Tự động xác nhận'],
  ['sound_enabled', 'Âm báo đơn mới'], ['allow_reorder', 'Cho phép gọi thêm'],
  ['show_total', 'Hiển thị tổng hóa đơn'], ['allow_staff_call', 'Cho phép gọi nhân viên'],
  ['allow_payment_request', 'Cho phép yêu cầu thanh toán'],
]
const numbers = [
  ['max_lines', 'Số dòng món tối đa', 1, 100],
  ['max_quantity', 'Số lượng tối đa mỗi dòng', 1, 100],
  ['max_request_amount', 'Giá trị tối đa mỗi yêu cầu (đ)', 1, 100000000],
  ['min_seconds_between_requests', 'Giãn cách gửi yêu cầu (giây)', 0, 300],
  ['session_token_hours', 'Thời hạn mã phiên (giờ)', 1, 168],
]
const fields = {
  enabled: 'enabled', auto_confirm: 'autoConfirm', sound_enabled: 'soundEnabled',
  allow_reorder: 'allowReorder', show_total: 'showTotal', allow_staff_call: 'allowStaffCall',
  allow_payment_request: 'allowPaymentRequest', max_lines: 'maxLines', max_quantity: 'maxQuantity',
  max_request_amount: 'maxRequestAmount', min_seconds_between_requests: 'minSecondsBetweenRequests',
  session_token_hours: 'sessionTokenHours',
}

export function QrSettingsPanel() {
  const client = useQueryClient()
  const { data, error } = useQuery({ queryKey: ['qr-settings'], queryFn: qrApi.settings })
  const [draft, setDraft] = useState(null)
  useEffect(() => { if (data) setDraft(data) }, [data])
  const save = useMutation({ mutationFn: qrApi.updateSettings, onSuccess: () => client.invalidateQueries({ queryKey: ['qr-settings'] }) })
  const set = (key, value) => setDraft(current => ({ ...current, [key]: value }))
  const submit = event => {
    event.preventDefault()
    if (!draft) return
    save.mutate(Object.fromEntries(Object.entries(fields).map(([key, camel]) => [camel, draft[key]])))
  }
  return <section className="rounded-2xl bg-white dark:bg-brand-800 border border-brand-200 p-4">
    <h2 className="font-bold">Cấu hình QR Ordering</h2>
    <p className="text-sm text-brand-500">Mặc định nhân viên duyệt món. Các giới hạn được kiểm tra tại máy chủ.</p>
    {(error || save.error) && <p role="alert" className="text-sm text-red-600">{error?.message || save.error?.message}</p>}
    {draft && <form onSubmit={submit} className="mt-3 space-y-4">
      <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">{checks.map(([key, label]) => <label key={key} className="flex min-h-11 items-center gap-2 rounded-xl border border-brand-200 px-3 text-sm"><input type="checkbox" checked={Boolean(draft[key])} onChange={event => set(key, event.target.checked)} />{label}</label>)}</div>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">{numbers.map(([key, label, min, max]) => <label key={key} className="text-sm font-medium">{label}<input type="number" min={min} max={max} required value={draft[key] ?? ''} onChange={event => set(key, Number(event.target.value))} className="mt-1 min-h-11 w-full rounded-xl border border-brand-200 bg-white px-3 text-brand-900" /></label>)}</div>
      <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Đang lưu...' : 'Lưu cấu hình'}</Button>
    </form>}
  </section>
}
