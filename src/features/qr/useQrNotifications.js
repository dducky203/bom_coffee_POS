import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import toast from 'react-hot-toast'
import { audioService } from '../../shared/lib/audioService'
import { QR_INBOX_PATH, QR_SUPPORT_PATH } from './qrStaff'

const preferenceKey = 'pos-qr-desktop-notifications'

export function useQrNotifications(requests, help, announcements, soundEnabled) {
  const navigate = useNavigate()
  const seen = useRef({})
  const spoken = useRef(null)
  const desktopSupported = window.isSecureContext && typeof window.Notification === 'function'
  const [enabled, setEnabled] = useState(() => localStorage.getItem(preferenceKey) === 'true')
  const desktopEnabled = desktopSupported && enabled && Notification.permission === 'granted'

  useEffect(() => {
    if (!soundEnabled) return
    const unlock = () => audioService.unlockQrAnnouncements()
    if (navigator.userActivation?.hasBeenActive) unlock()
    window.addEventListener('click', unlock, { once: true })
    window.addEventListener('keydown', unlock, { once: true })
    return () => {
      window.removeEventListener('click', unlock)
      window.removeEventListener('keydown', unlock)
      audioService.stopQrAnnouncements()
      spoken.current = null
    }
  }, [soundEnabled])

  useEffect(() => {
    if (!soundEnabled || !announcements) return
    if (!spoken.current) {
      spoken.current = new Set(announcements.map(row => row.id))
      return
    }
    const tables = new Set()
    for (const row of [...announcements].reverse()) {
      if (spoken.current.has(row.id)) continue
      spoken.current.add(row.id)
      if (row.tableName) tables.add(row.tableName)
    }
    for (const tableName of tables) audioService.announceQrOrder(tableName)
  }, [announcements, soundEnabled])

  const toggleDesktop = async () => {
    if (!desktopSupported) return
    if (desktopEnabled) {
      localStorage.removeItem(preferenceKey)
      setEnabled(false)
      return
    }
    try {
      const permission = Notification.permission === 'default'
        ? await Notification.requestPermission()
        : Notification.permission
      if (permission === 'granted') {
        localStorage.setItem(preferenceKey, 'true')
        setEnabled(true)
      } else if (permission === 'denied') {
        toast.error('Thông báo đang bị chặn. Hãy cho phép trong cài đặt trang web.')
      }
    } catch {
      toast.error('Trình duyệt không thể bật thông báo máy.')
    }
  }

  useEffect(() => {
    const groups = [
      { key: 'orders', rows: requests, title: 'Yêu cầu gọi món mới', path: QR_INBOX_PATH },
      { key: 'help', rows: help, title: 'Yêu cầu hỗ trợ mới', path: QR_SUPPORT_PATH },
    ]
    for (const { key, rows, title, path } of groups) {
      if (!rows) continue
      const isOrder = key === 'orders'
      const entries = new Map(rows.map(row => [isOrder ? row.table_id : row.id, row]))
      const known = seen.current[key]
      seen.current[key] = isOrder || !known ? new Set(entries.keys()) : new Set([...known, ...entries.keys()])
      if (!known) continue
      const incoming = [...entries].filter(([id, row]) => !known.has(id) && (isOrder || row.status === 'PENDING'))
        .map(([, row]) => row)
      if (!incoming.length) continue
      const tableNames = [...new Set(incoming.map(row => row.table_name).filter(Boolean))]
      const body = tableNames.length && tableNames.length <= 3 ? tableNames.join(', ') : `${incoming.length} ${isOrder ? 'bàn' : 'yêu cầu'}`
      if (desktopEnabled && Notification.permission === 'granted' && (document.hidden || !document.hasFocus())) {
        try {
          const notification = new Notification(title, { body, icon: '/images/logo.png', tag: `pos-qr-${key}` })
          notification.onclick = () => {
            window.focus()
            navigate(path)
            notification.close()
          }
          continue
        } catch {
          // Some mobile browsers need an installed app for system notifications.
        }
      }
      toast(`${title} · ${body}`, { icon: '🔔' })
    }
  }, [requests, help, desktopEnabled, navigate])

  return { desktopSupported, desktopEnabled, toggleDesktop }
}
