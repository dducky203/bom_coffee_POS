import React, { useMemo, useState } from 'react'
import { Navigate } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Coffee, Copy, LayoutGrid, Pencil, Plus, Printer, QrCode, RefreshCw, Search, Trash2 } from 'lucide-react'
import QRCode from 'react-qr-code'
import { renderToStaticMarkup } from 'react-dom/server'
import { useAuthStore } from '../../app/store'
import { tableApi } from '../../shared/lib/api'
import { Button } from '../../shared/components/Button'
import { Modal } from '../../shared/components/Modal'
import { ConfirmModal } from '../../shared/components/ConfirmModal'
import { Badge } from '../../shared/components/Badge'
import { Toggle } from '../../shared/components/Toggle'
import { Select } from '../../shared/components/Select'
import { isTakeawayTable } from '../order/takeaway'

const inputClass = 'w-full h-11 px-4 rounded-xl border border-brand-200 dark:border-brand-700 focus:border-brand-500 focus:ring-2 focus:ring-brand-500/20 outline-none bg-white dark:bg-brand-800 text-brand-900 dark:text-brand-50 text-sm transition-all'

const qrPrintStyles = `
  /* A zero page margin hides the browser's print headers and footers. */
  @page { margin: 0; }
  p { font-size: 18px; font-weight: bold; }
`

const TYPE_OPTIONS = [
  { value: 'DRINK', label: 'Bàn nước' },
  { value: 'BILLIARD', label: 'Bàn bi-a' },
]

const TYPE_LABEL = {
  DRINK: 'Bàn nước',
  BILLIARD: 'Bàn bi-a',
}

const STATUS_LABEL = {
  EMPTY: 'Trống',
  SERVING: 'Đang phục vụ',
  RESERVED: 'Đặt trước',
}

const emptyForm = {
  name: '',
  type: 'DRINK',
  zoneId: '',
  capacity: 4,
  active: true,
}

export function TablesAdminPage() {
  const currentUser = useAuthStore(state => state.user)
  const queryClient = useQueryClient()
  const [keyword, setKeyword] = useState('')
  const [typeFilter, setTypeFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [form, setForm] = useState(null)
  const [confirmHide, setConfirmHide] = useState(null)
  const [qrTable, setQrTable] = useState(null)
  const [error, setError] = useState('')

  const { data: tables = [], isLoading } = useQuery({
    queryKey: ['tables-admin'],
    queryFn: () => tableApi.list(true),
  })

  const { data: zones = [] } = useQuery({
    queryKey: ['zones'],
    queryFn: tableApi.zones,
  })

  const filtered = useMemo(() => {
    const q = keyword.trim().toLowerCase()
    return tables.filter(table => {
      const matchKeyword = !q
        || table.name?.toLowerCase().includes(q)
        || table.zone?.name?.toLowerCase().includes(q)
      const matchType = !typeFilter || table.type === typeFilter
      const matchStatus = statusFilter === 'active' ? table.active !== false
        : statusFilter === 'inactive' ? table.active === false
        : true
      return matchKeyword && matchType && matchStatus
    })
  }, [tables, keyword, typeFilter, statusFilter])

  const stats = useMemo(() => ({
    total: tables.length,
    active: tables.filter(t => t.active !== false).length,
    hidden: tables.filter(t => t.active === false).length,
    serving: tables.filter(t => t.status === 'SERVING').length,
  }), [tables])

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['tables-admin'] })
    queryClient.invalidateQueries({ queryKey: ['tables'] })
  }

  const saveTable = useMutation({
    mutationFn: (payload) => form.id
      ? tableApi.update(form.id, payload)
      : tableApi.create(payload),
    onSuccess: () => { setForm(null); setError(''); invalidate() },
    onError: (err) => setError(err.message),
  })

  const hideTable = useMutation({
    mutationFn: (id) => tableApi.remove(id),
    onSuccess: () => { setConfirmHide(null); invalidate() },
    onError: (err) => setError(err.message),
  })

  const updateQr = useMutation({
    mutationFn: ({ id, enabled }) => tableApi.setQrEnabled(id, enabled),
    onSuccess: (updated) => {
      setQrTable(updated)
      queryClient.invalidateQueries({ queryKey: ['tables-admin'] })
      queryClient.invalidateQueries({ queryKey: ['tables'] })
    },
  })
  const regenerateQr = useMutation({
    mutationFn: (id) => tableApi.regenerateQr(id),
    onSuccess: (updated) => {
      setQrTable(updated)
      queryClient.invalidateQueries({ queryKey: ['tables-admin'] })
      queryClient.invalidateQueries({ queryKey: ['tables'] })
    },
  })
  const configuredOrderUrl = import.meta.env.VITE_PUBLIC_ORDER_URL?.trim()
  const hostedOrderOrigin = window.location.protocol === 'https:' ? window.location.origin : ''
  const publicOrderUrl = (configuredOrderUrl || hostedOrderOrigin).replace(/\/+$/, '')
  const qrUrl = table => publicOrderUrl && table?.id ? `${publicOrderUrl}/table-${table.id}` : null
  const svgFor = table => { const svg = renderToStaticMarkup(<QRCode value={qrUrl(table)} size={256} />); return svg.includes('xmlns=') ? svg : svg.replace('<svg ', '<svg xmlns="http://www.w3.org/2000/svg" ') }
  const downloadQr = (table, format) => {
    if (!qrUrl(table)) return
    const svg = svgFor(table)
    const url = URL.createObjectURL(new Blob([svg], { type: 'image/svg+xml' }))
    const save = (href, extension) => { const a = document.createElement('a'); a.href = href; a.download = `QR-${table.name}.${extension}`; a.click() }
    if (format === 'svg') { save(url, 'svg'); setTimeout(() => URL.revokeObjectURL(url), 1000); return }
    const image = new Image()
    image.onload = () => { const canvas = document.createElement('canvas'); canvas.width = 512; canvas.height = 512; const ctx = canvas.getContext('2d'); ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, 512, 512); ctx.drawImage(image, 0, 0, 512, 512); save(canvas.toDataURL('image/png'), 'png'); URL.revokeObjectURL(url) }
    image.src = url
  }
  const printAllQr = () => {
    if (!publicOrderUrl) return
    const popup = window.open('', '_blank', 'width=900,height=700')
    if (!popup) return
    popup.document.write(`<html><head><title>QR các bàn</title><style>${qrPrintStyles}body{font:16px Arial;color:#563d2e}section{display:inline-block;width:45%;text-align:center;padding:20px;box-sizing:border-box;page-break-inside:avoid}svg{width:220px;height:220px}h2{margin:8px}img{width:64px}</style></head><body></body></html>`)
    for (const table of tables.filter(t => t.type === 'DRINK' && !isTakeawayTable(t) && t.active !== false && t.qrEnabled !== false && t.qrToken)) { const section = popup.document.createElement('section'); const logo = popup.document.createElement('img'); logo.src = `${window.location.origin}/images/logo.png`; logo.alt = 'Bom Coffee'; section.appendChild(logo); const brand = popup.document.createElement('h2'); brand.textContent = 'Bom Coffee'; section.appendChild(brand); const heading = popup.document.createElement('h2'); heading.textContent = table.name; section.appendChild(heading); const graphic = popup.document.createElement('div'); graphic.innerHTML = svgFor(table); section.appendChild(graphic); const note = popup.document.createElement('p'); note.textContent = 'Quét mã QR để gọi món'; section.appendChild(note); popup.document.body.appendChild(section) }
    popup.document.close(); popup.focus(); popup.print()
  }
  const printQr = table => {
    if (!qrUrl(table)) return
    const popup = window.open('', '_blank', 'width=480,height=620')
    if (!popup) return
    popup.document.write(`<html><head><title>QR gọi món</title><style>${qrPrintStyles}body{font:16px Arial;text-align:center;padding:36px;color:#563d2e}svg{width:260px;height:260px}h1{font-size:28px}img{width:72px}</style></head><body><img id="logo" alt="Bom Coffee"><h2>Bom Coffee</h2><h1 id="table-name"></h1><p>Quét mã QR để gọi món</p><div id="qr"></div></body></html>`)
    popup.document.getElementById('logo').src = `${window.location.origin}/images/logo.png`
    const svg = document.querySelector('[data-qr-preview]')?.outerHTML
    popup.document.getElementById('table-name').textContent = table.name
    if (svg) popup.document.getElementById('qr').innerHTML = svg
    popup.document.close()
    popup.focus()
    popup.print()
  }

  if (currentUser?.role !== 'ADMIN') {
    return <Navigate to="/" replace />
  }

  const openCreate = () => {
    setError('')
    setForm({
      ...emptyForm,
      zoneId: zones[0]?.id ? String(zones[0].id) : '',
    })
  }

  const openEdit = (table) => {
    setError('')
    setForm({
      id: table.id,
      name: table.name || '',
      type: table.type || 'DRINK',
      zoneId: table.zone?.id ? String(table.zone.id) : '',
      capacity: table.capacity ?? 0,
      active: table.active !== false,
    })
  }

  const submit = (e) => {
    e.preventDefault()
    setError('')
    if (!form.name.trim()) {
      setError('Tên bàn không được để trống')
      return
    }
    saveTable.mutate({
      name: form.name.trim(),
      type: form.type,
      zoneId: form.zoneId ? Number(form.zoneId) : null,
      capacity: Number(form.capacity) || 0,
      active: form.active,
    })
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-brand-900 dark:text-brand-50">Quản lý bàn</h1>
          <p className="text-brand-500">Thêm, sửa, ẩn bàn nước / bi-a và bàn mang về</p>
        </div>
        <div className="flex flex-wrap gap-2"><Button variant="outline" disabled={!publicOrderUrl} onClick={printAllQr}><Printer size={16} className="mr-2" />In QR các bàn</Button><Button onClick={openCreate}>
          <Plus size={16} className="mr-2" /> Thêm bàn
        </Button></div>
      </div>

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <StatCard title="Tổng bàn" value={stats.total} />
        <StatCard title="Đang hiện" value={stats.active} accent="text-green-700" />
        <StatCard title="Đã ẩn" value={stats.hidden} accent="text-brand-500" />
        <StatCard title="Đang phục vụ" value={stats.serving} accent="text-amber-700" />
      </div>

      {error && !form && !confirmHide && <p className="text-red-600 text-sm">{error}</p>}

      <div className="bg-white dark:bg-brand-800 rounded-xl border border-brand-200 dark:border-brand-700 p-4 flex flex-col lg:flex-row gap-3">
        <div className="relative flex-1">
          <Search size={16} className="absolute left-3 top-1/2 -translate-y-1/2 text-brand-400" />
          <input
            className={`${inputClass} pl-9`}
            aria-label="Tìm theo tên bàn, khu vực"
            placeholder="Tìm theo tên bàn, khu vực..."
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
          />
        </div>
        <select aria-label="Lọc loại bàn" className={`${inputClass} lg:w-44`} value={typeFilter} onChange={(e) => setTypeFilter(e.target.value)}>
          <option value="">Tất cả loại</option>
          {TYPE_OPTIONS.map(opt => (
            <option key={opt.value} value={opt.value}>{opt.label}</option>
          ))}
        </select>
        <select aria-label="Lọc trạng thái bàn" className={`${inputClass} lg:w-44`} value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">Tất cả trạng thái</option>
          <option value="active">Đang hiện</option>
          <option value="inactive">Đã ẩn</option>
        </select>
      </div>

      <div className="bg-white dark:bg-brand-800 rounded-xl border border-brand-200 dark:border-brand-700 overflow-hidden">
        {isLoading && <p className="p-4 text-brand-500 text-sm">Đang tải...</p>}
        <div className="max-h-[65dvh] overflow-auto custom-scrollbar">
          <table className="w-full min-w-[760px] text-sm">
            <thead className="bg-brand-50 text-brand-600">
              <tr>
                <th className="text-left font-medium px-4 py-3">Tên bàn</th>
                <th className="text-left font-medium px-4 py-3">Loại</th>
                <th className="text-left font-medium px-4 py-3">Khu vực</th>
                <th className="text-right font-medium px-4 py-3">Sức chứa</th>
                <th className="text-left font-medium px-4 py-3">Trạng thái sàn</th>
                <th className="text-left font-medium px-4 py-3">Hiển thị</th>
                <th className="text-left font-medium px-4 py-3">QR gọi món</th>
                <th className="px-4 py-3" />
              </tr>
            </thead>
            <tbody>
              {filtered.map(table => (
                <tr key={table.id} className="border-t border-brand-100">
                  <td className="px-4 py-3">
                    <p className="font-medium text-brand-900">{table.name}</p>
                    {table.name?.trim().toLowerCase() === 'mang về' && (
                      <p className="text-xs text-emerald-600">Order mang về</p>
                    )}
                  </td>
                  <td className="px-4 py-3">
                    {table.type === 'DRINK' && !isTakeawayTable(table) && <Button variant="outline" className="min-h-10 gap-2" onClick={() => setQrTable(table)}><QrCode size={16} />{table.qrEnabled === false ? 'Đang tắt' : 'Mã QR'}</Button>}
                  </td>
                  <td className="px-4 py-3">
                    <span className="inline-flex items-center gap-1.5 text-brand-700">
                      {table.type === 'BILLIARD' ? (
                        <span className="w-4 h-4 rounded-full bg-zinc-800 text-white text-[10px] font-bold text-center leading-4">8</span>
                      ) : (
                        <Coffee size={14} className="text-brand-500" />
                      )}
                      {TYPE_LABEL[table.type] || table.type}
                    </span>
                  </td>
                  <td className="px-4 py-3 text-brand-600">{table.zone?.name || '—'}</td>
                  <td className="px-4 py-3 text-right tabular-nums text-brand-600">{table.capacity ?? 0}</td>
                  <td className="px-4 py-3">
                    <Badge variant={table.status === 'SERVING' ? 'warning' : table.status === 'RESERVED' ? 'warning' : 'default'}>
                      {STATUS_LABEL[table.status] || table.status}
                    </Badge>
                  </td>
                  <td className="px-4 py-3">
                    <Badge variant={table.active !== false ? 'success' : 'danger'}>
                      {table.active !== false ? 'Đang hiện' : 'Đã ẩn'}
                    </Badge>
                  </td>
                  <td className="px-4 py-3 text-right whitespace-nowrap">
                    <button
                      aria-label={`Sửa bàn ${table.name}`}
                      className="pos-touch inline-flex items-center justify-center text-brand-600 dark:text-brand-300 hover:bg-brand-50 dark:hover:bg-brand-700 rounded-lg"
                      title="Sửa"
                      onClick={() => openEdit(table)}
                    >
                      <Pencil size={16} />
                    </button>
                    <button
                      aria-label={`Ẩn bàn ${table.name}`}
                      className="pos-touch inline-flex items-center justify-center text-red-600 dark:text-red-300 hover:bg-red-50 dark:hover:bg-red-950 rounded-lg disabled:opacity-40"
                      title="Ẩn bàn"
                      disabled={table.active === false || table.status === 'SERVING'}
                      onClick={() => {
                        setError('')
                        setConfirmHide(table)
                      }}
                    >
                      <Trash2 size={16} />
                    </button>
                  </td>
                </tr>
              ))}
              {!isLoading && filtered.length === 0 && (
                <tr>
                  <td colSpan={8} className="px-4 py-10 text-center text-brand-400">
                    Không tìm thấy bàn phù hợp
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      <Modal isOpen={Boolean(qrTable)} onClose={() => setQrTable(null)} title={`QR gọi món · ${qrTable?.name || ''}`}>
        {qrTable && <div className="space-y-4 text-center">
          {qrUrl(qrTable) ? <div className="mx-auto w-fit rounded-2xl bg-white p-4 border border-brand-200"><QRCode data-qr-preview value={qrUrl(qrTable)} size={220} /></div> : <p role="alert" className="rounded-xl bg-amber-50 p-3 text-amber-900">Cần cấu hình VITE_PUBLIC_ORDER_URL là địa chỉ HTTPS của trang gọi món trước khi in QR.</p>}
          <p className="text-sm text-brand-500">Quét mã QR để gọi món · Không cần tải ứng dụng</p>
          {qrUrl(qrTable) && <div className="break-all rounded-xl bg-brand-50 p-3 text-left text-xs">{qrUrl(qrTable)}</div>}
          <div className="grid grid-cols-2 gap-2">
            <Button variant="outline" disabled={!qrUrl(qrTable)} className="gap-2" onClick={() => navigator.clipboard.writeText(qrUrl(qrTable))}><Copy size={16} />Sao chép link</Button>
            <Button variant="outline" disabled={!qrUrl(qrTable)} className="gap-2" onClick={() => printQr(qrTable)}><Printer size={16} />In QR</Button>
            <Button variant="outline" disabled={!qrUrl(qrTable)} onClick={() => downloadQr(qrTable, 'png')}>Tải PNG</Button>
            <Button variant="outline" disabled={!qrUrl(qrTable)} onClick={() => downloadQr(qrTable, 'svg')}>Tải SVG</Button>
            <Button variant="outline" className="gap-2" disabled={regenerateQr.isPending} onClick={() => { if (window.confirm('Tạo mã mới sẽ vô hiệu hóa mã QR cũ. Tiếp tục?')) regenerateQr.mutate(qrTable.id) }}><RefreshCw size={16} />Tạo lại mã</Button>
            <Button variant={qrTable.qrEnabled === false ? 'default' : 'outline'} onClick={() => updateQr.mutate({ id: qrTable.id, enabled: qrTable.qrEnabled === false })}>{qrTable.qrEnabled === false ? 'Bật QR' : 'Tắt QR'}</Button>
          </div>
        </div>}
      </Modal>

      <Modal isOpen={Boolean(form)} onClose={() => { setForm(null); setError('') }} title={form?.id ? 'Sửa bàn' : 'Thêm bàn'}>
        {form && (
          <form onSubmit={submit} className="space-y-3">
            {error && <p className="text-red-600 text-sm">{error}</p>}
            <div>
              <label className="text-sm font-medium">Tên bàn</label>
              <input
                className={inputClass}
                required
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="Ví dụ: Bàn 8, Mang về, Bida 4"
              />
              <p className="text-xs text-brand-400 mt-1">Đặt tên đúng <strong>Mang về</strong> để dùng thẻ order mang về trên sơ đồ.</p>
            </div>
            <div>
              <label className="text-sm font-medium">Loại bàn</label>
              <Select
                value={form.type}
                onChange={(val) => setForm({ ...form, type: val })}
                options={TYPE_OPTIONS}
              />
            </div>
            <div>
              <label className="text-sm font-medium">Khu vực</label>
              <select
                className={inputClass}
                value={form.zoneId}
                onChange={(e) => setForm({ ...form, zoneId: e.target.value })}
              >
                <option value="">Không chọn</option>
                {zones.map(zone => (
                  <option key={zone.id} value={zone.id}>{zone.name}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="text-sm font-medium">Sức chứa (số chỗ)</label>
              <input
                type="number"
                min={0}
                className={inputClass}
                value={form.capacity}
                onChange={(e) => setForm({ ...form, capacity: e.target.value })}
              />
            </div>
            {form.id && (
              <div className="pt-1">
                <Toggle
                  checked={form.active}
                  onChange={(checked) => setForm({ ...form, active: checked })}
                  label="Hiển thị trên sơ đồ bàn"
                  description="Tắt để ẩn bàn khỏi sơ đồ / order (không xóa dữ liệu lịch sử)"
                />
              </div>
            )}
            <div className="flex justify-end gap-2 pt-2">
              <Button type="button" variant="outline" onClick={() => { setForm(null); setError('') }}>Hủy</Button>
              <Button type="submit" disabled={saveTable.isPending}>
                {saveTable.isPending ? 'Đang lưu...' : 'Lưu'}
              </Button>
            </div>
          </form>
        )}
      </Modal>

      <ConfirmModal
        isOpen={Boolean(confirmHide)}
        onClose={() => setConfirmHide(null)}
        onConfirm={() => confirmHide && hideTable.mutate(confirmHide.id)}
        title="Ẩn bàn"
        message={`Ẩn bàn "${confirmHide?.name}" khỏi sơ đồ? Lịch sử đơn cũ vẫn giữ nguyên.`}
        confirmText="Ẩn bàn"
        isDestructive
        isLoading={hideTable.isPending}
      />
    </div>
  )
}

function StatCard({ title, value, accent }) {
  return (
    <div className="bg-white rounded-xl border border-brand-200 p-4 flex items-center justify-between">
      <div>
        <p className="text-sm text-brand-500">{title}</p>
        <p className={`text-2xl font-bold ${accent || 'text-brand-900'}`}>{value}</p>
      </div>
      <div className="p-3 bg-brand-100 rounded-lg text-brand-600">
        <LayoutGrid size={20} />
      </div>
    </div>
  )
}
