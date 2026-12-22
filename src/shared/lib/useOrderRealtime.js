import { useEffect, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Client } from '@stomp/stompjs'
import { api, getValidToken } from './api'

export function useOrderRealtime(enabled = true) {
  const queryClient = useQueryClient()
  const [connected, setConnected] = useState(false)
  useEffect(() => {
    if (!enabled) return undefined
    let disposed = false
    let refreshTimer
    const refresh = () => {
      clearTimeout(refreshTimer)
      refreshTimer = setTimeout(() => {
        for (const key of ['kds-queue', 'kds-history', 'order-by-table', 'tables', 'order-detail', 'orders', 'qr-requests', 'qr-help', 'qr-active-sessions']) {
          queryClient.invalidateQueries({ queryKey: [key] })
        }
      }, 100)
    }
    const url = new URL(api.defaults.baseURL, window.location.origin)
    url.pathname = url.pathname.replace(/\/api\/v1\/?$/, '') + '/ws/websocket'
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    const client = new Client({
      brokerURL: import.meta.env.VITE_WS_URL || url.toString(),
      beforeConnect: async () => { client.connectHeaders = { Authorization: `Bearer ${getValidToken() || ''}` } },
      reconnectDelay: 3000, connectionTimeout: 10000,
      heartbeatIncoming: 10000, heartbeatOutgoing: 10000,
      onConnect: () => {
        if (disposed) return
        setConnected(true)
        client.subscribe('/topic/kds', message => {
          try { window.dispatchEvent(new CustomEvent('kds-item-update', { detail: JSON.parse(message.body) })) } catch { /* Always reload the server snapshot. */ }
          refresh()
        })
        client.subscribe('/topic/tables', refresh)
        client.subscribe('/topic/qr-requests', refresh)
        // Full snapshot after reconnect also repairs events missed while offline.
        refresh()
      },
      onWebSocketClose: () => { if (!disposed) setConnected(false) },
      onStompError: () => { if (!disposed) setConnected(false) },
    })
    client.activate()
    window.addEventListener('online', refresh)
    return () => {
      disposed = true
      clearTimeout(refreshTimer)
      window.removeEventListener('online', refresh)
      void client.deactivate()
    }
  }, [enabled, queryClient])
  return connected
}
