import { useQuery } from '@tanstack/react-query'
import { reportApi } from '../../../shared/lib/api'
import { formatCurrency } from '../../../shared/lib/utils'

export function QrOrderingStats({ from, to }) {
  const { data, isLoading, error } = useQuery({ queryKey: ['report-qr', from, to], queryFn: () => reportApi.qr(from, to) })
  if (isLoading) return <section className="rounded-2xl bg-white p-5 text-brand-600">Đang tải báo cáo QR...</section>
  if (error) return <section className="rounded-2xl bg-white p-5 text-red-600">Không tải được báo cáo QR: {error.message}</section>
  const counts = Object.fromEntries((data?.requests || []).map(row => [row.status, Number(row.count)]))
  const revenue = Object.fromEntries((data?.revenue || []).map(row => [row.source, Number(row.amount)]))
  const reviewed = (counts.CONFIRMED || 0) + (counts.PARTIAL || 0) + (counts.REJECTED || 0)
  return <section className="space-y-3 rounded-2xl border border-brand-200 bg-white p-4 sm:p-5 dark:bg-brand-800 dark:border-brand-700">
    <div><h2 className="text-lg font-bold">Khách tự gọi qua QR</h2><p className="text-sm text-brand-500">Yêu cầu theo ngày gửi; doanh thu từ hóa đơn đã thanh toán trong kỳ.</p></div>
    <div className="grid grid-cols-2 gap-3 lg:grid-cols-3">
      <div className="rounded-xl bg-brand-50 p-3 dark:bg-brand-900"><p className="text-sm">Lượt mở phiên</p><b className="text-xl">{data?.sessions || 0}</b></div>
      <div className="rounded-xl bg-brand-50 p-3 dark:bg-brand-900"><p className="text-sm">Yêu cầu QR</p><b className="text-xl">{Object.values(counts).reduce((a, b) => a + b, 0)}</b></div>
      <div className="rounded-xl bg-brand-50 p-3 dark:bg-brand-900"><p className="text-sm">Đã nhận / từ chối</p><b className="text-xl">{(counts.CONFIRMED || 0) + (counts.PARTIAL || 0)} / {counts.REJECTED || 0}</b></div>
      <div className="rounded-xl bg-brand-50 p-3 dark:bg-brand-900"><p className="text-sm">Duyệt trung bình</p><b className="text-xl">{reviewed ? Math.round(Number(data?.averageReviewSeconds || 0) / 60) : 0} phút</b></div>
      <div className="rounded-xl bg-brand-50 p-3 dark:bg-brand-900"><p className="text-sm">Tỷ lệ đơn dùng QR</p><b className="text-xl">{data?.allOrderCount ? Math.round(100 * Number(data.qrOrderCount || 0) / Number(data.allOrderCount)) : 0}%</b></div>
      <div className="rounded-xl bg-brand-50 p-3 dark:bg-brand-900"><p className="text-sm">Pha chế QR trung bình</p><b className="text-xl">{Math.round(Number(data?.averagePreparationSeconds || 0) / 60)} phút</b></div>
    </div>
    <div className="grid gap-3 sm:grid-cols-2"><p className="rounded-xl border border-brand-200 p-3">Doanh thu món QR: <b>{formatCurrency(revenue.CUSTOMER_QR || 0)}</b></p><p className="rounded-xl border border-brand-200 p-3">Doanh thu món nhân viên: <b>{formatCurrency(revenue.STAFF || 0)}</b></p></div>
    {!!data?.topProducts?.length && <div><h3 className="font-semibold mb-2">Món QR bán nhiều</h3><div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">{data.topProducts.map(item => <div key={item.name} className="flex justify-between gap-2 rounded-lg bg-brand-50 p-2 text-sm dark:bg-brand-900"><span>{item.name}</span><b>{item.quantity}</b></div>)}</div></div>}
  </section>
}
