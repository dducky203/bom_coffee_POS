import React, { Suspense, useEffect, useState } from 'react'
import { Outlet, Navigate, Link, useLocation } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useAuthStore } from './store'
import { getValidToken, qrApi } from '../shared/lib/api'
import { prefetchCatalog } from '../shared/lib/queries'
import { useOrderRealtime } from '../shared/lib/useOrderRealtime'
import { LoadingPage } from '../shared/components/Loading'
import { qrHelpQuery, QR_INBOX_PATH, QR_STAFF_ROLES, QR_SUPPORT_PATH } from '../features/qr/qrStaff'
import { useQrNotifications } from '../features/qr/useQrNotifications'
import { 
  LogOut, LayoutGrid, Coffee, Clock, PieChart, CupSoda, 
  CircleDollarSign, FileText, Users, Sun, Moon, Sparkles, Shield,
  MoreHorizontal, X, Table2, PanelLeftClose, PanelLeftOpen, QrCode, Bell
} from 'lucide-react'

const ROLE_DISPLAY = {
  ADMIN: 'Quản trị viên',
  BARTENDER: 'Pha chế (KDS)',
  CASHIER: 'Thu ngân',
  WAITER: 'Phục vụ bàn'
}

function NavCount({ count, floating = false }) {
  if (!count) return null
  return <span aria-hidden="true" className={`${floating ? 'absolute -right-1 -top-1' : 'ml-auto'} inline-flex min-h-4 min-w-4 shrink-0 items-center justify-center rounded px-1 text-[10px] font-bold leading-none bg-red-600 text-white`}>
    {count > 99 ? '99+' : count}
  </span>
}

function navLabel(item) {
  return item.count ? `${item.label} (${item.count})` : item.label
}

function navActive(path, pathname) {
  return pathname === path || (path !== '/dashboard' && pathname.startsWith(`${path}/`))
}

export function Layout() {
  const user = useAuthStore(state => state.user)
  const logout = useAuthStore(state => state.logout)
  const location = useLocation()
  const queryClient = useQueryClient()
  const realtimeConnected = useOrderRealtime(Boolean(user))
  const canManageQr = QR_STAFF_ROLES.includes(user?.role)
  const qrPolling = { enabled: canManageQr, refetchInterval: realtimeConnected ? 20000 : 5000, refetchIntervalInBackground: true }
  const { data: qrRequests } = useQuery({ queryKey: ['qr-requests'], queryFn: qrApi.requests, ...qrPolling })
  const { data: qrHelp } = useQuery({ ...qrHelpQuery, ...qrPolling })
  const { data: qrSettings } = useQuery({ queryKey: ['qr-settings'], queryFn: qrApi.settings, enabled: canManageQr })
  const qrSoundEnabled = canManageQr && Boolean(qrSettings?.sound_enabled)
  const announcements = useQuery({
    queryKey: ['qr-order-announcements'], queryFn: qrApi.announcements, ...qrPolling, enabled: qrSoundEnabled,
  })
  const qrNotifications = useQrNotifications(
    canManageQr ? qrRequests : undefined,
    canManageQr ? qrHelp : undefined,
    announcements.isFetching ? undefined : announcements.data,
    qrSoundEnabled,
  )
  const qrPendingTableCount = new Set(qrRequests?.map(request => request.table_id)).size
  const helpCount = qrHelp?.filter(help => help.status === 'PENDING').length || 0
  const [isMoreMenuOpen, setIsMoreMenuOpen] = useState(false)

  useEffect(() => {
    if (user) prefetchCatalog(queryClient)
  }, [user, queryClient])

  // Dark mode state sync
  const [isDark, setIsDark] = useState(() => {
    if (typeof window !== 'undefined') {
      return document.documentElement.classList.contains('dark') || localStorage.getItem('theme') === 'dark'
    }
    return false
  })
  const [sidebarExpanded, setSidebarExpanded] = useState(() => localStorage.getItem('pos-sidebar-expanded') !== 'false')
  const toggleSidebar = () => setSidebarExpanded(value => {
    localStorage.setItem('pos-sidebar-expanded', String(!value))
    return !value
  })

  useEffect(() => {
    if (isDark) {
      document.documentElement.classList.add('dark')
      localStorage.setItem('theme', 'dark')
    } else {
      document.documentElement.classList.remove('dark')
      localStorage.setItem('theme', 'light')
    }
  }, [isDark])

  if (!user || !getValidToken()) {
    return <Navigate to="/login" replace />
  }

  const navCategories = [
    {
      title: 'BÁN HÀNG & PHỤC VỤ',
      items: [
        { path: '/dashboard', label: 'Sơ đồ bàn', icon: LayoutGrid, roles: ['ADMIN', 'WAITER', 'CASHIER'] },
        { path: '/dashboard/kds', label: 'Pha chế (KDS)', icon: Coffee, roles: ['ADMIN', 'BARTENDER', 'WAITER', 'CASHIER'] },
        { path: QR_INBOX_PATH, label: 'Đơn khách tự gọi', count: qrPendingTableCount, icon: QrCode, roles: QR_STAFF_ROLES },
        { path: QR_SUPPORT_PATH, label: 'Hỗ trợ QR', count: helpCount, icon: Bell, roles: QR_STAFF_ROLES },
        { path: '/dashboard/billiard', label: 'Giờ Bi-a', icon: Clock, roles: ['ADMIN', 'WAITER', 'CASHIER'] },
        { path: '/dashboard/history', label: 'Lịch sử đơn', icon: FileText, roles: ['ADMIN', 'CASHIER'] },
      ]
    },
    {
      title: 'QUẢN LÝ & BÁO CÁO',
      items: [
        { path: '/dashboard/reports', label: 'Báo cáo doanh thu', icon: PieChart, roles: ['ADMIN'] },
        { path: '/dashboard/menu', label: 'Món & giá bán', icon: CupSoda, roles: ['ADMIN'] },
        { path: '/dashboard/tables', label: 'Quản lý bàn', icon: Table2, roles: ['ADMIN'] },
        { path: '/dashboard/pricing', label: 'Giá bàn Bi-a', icon: CircleDollarSign, roles: ['ADMIN'] },
        { path: '/dashboard/staff', label: 'Quản lý nhân viên', icon: Users, roles: ['ADMIN'] },
      ]
    }
  ]

  // Filter items visible for user role
  const filteredCategories = navCategories.map(cat => ({
    ...cat,
    items: cat.items.filter(item => item.roles.includes(user.role))
  })).filter(cat => cat.items.length > 0)

  const allVisibleNavs = filteredCategories.flatMap(cat => cat.items)
  const primaryPaths = ['/dashboard', '/dashboard/kds', QR_SUPPORT_PATH, '/dashboard/history']
  const primaryNavItems = allVisibleNavs.filter(item => primaryPaths.includes(item.path))
  const secondaryNavItems = allVisibleNavs.filter(item => !primaryPaths.includes(item.path))
  const isSecondaryActive = secondaryNavItems.some(item => location.pathname.startsWith(item.path))
  const secondaryCount = secondaryNavItems.reduce((sum, item) => sum + (item.count || 0), 0)

  return (
    <div className="app-shell flex flex-col md:flex-row h-[100dvh] bg-brand-50/70 dark:bg-brand-900 transition-colors selection:bg-accent selection:text-white">
      {/* Mobile Top Header */}
      <header className="md:hidden h-14 bg-white/90 dark:bg-brand-900/90 backdrop-blur-md border-b border-brand-200/60 dark:border-brand-800 flex items-center justify-between px-4 shrink-0 z-40 shadow-sm print-hidden">
        <div className="flex items-center gap-2.5">
          <img
            src="/images/logo.png"
            alt="Bom Coffee"
            className="w-9 h-9 rounded-xl object-cover shadow-md"
          />
          <div>
            <span className="font-extrabold text-base text-brand-900 dark:text-brand-50 tracking-tight block leading-none">Bom Coffee</span>
            <span className="text-[10px] font-bold text-brand-500 uppercase tracking-widest">POS System</span>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {/* Mobile Theme Toggle */}
          <button 
            onClick={() => setIsDark(v => !v)}
            className="p-2 rounded-xl text-brand-600 dark:text-brand-300 hover:bg-brand-100/60 dark:hover:bg-brand-800 transition-colors"
            title="Đổi giao diện"
          >
            {isDark ? <Sun size={18} className="text-amber-400" /> : <Moon size={18} />}
          </button>
          
          <div className="h-4 w-px bg-brand-200 dark:bg-brand-700" />

          <button 
            onClick={logout} 
            className="p-2 text-red-500 hover:bg-red-50 dark:hover:bg-red-950/30 rounded-xl transition-colors"
            title="Đăng xuất"
          >
            <LogOut size={18} />
          </button>
        </div>
      </header>

      {/* Sidebar (Desktop) & Bottom Navigation Bar (Mobile) */}
      <aside data-expanded={sidebarExpanded} className="app-navigation order-last md:order-first h-[68px] md:h-auto bg-white dark:bg-brand-900 border-t md:border-t-0 md:border-r border-brand-200/60 dark:border-brand-800/80 flex md:flex-col items-center md:items-stretch justify-between py-1 md:py-4 px-2 md:px-3 lg:transition-[width] lg:duration-200 shrink-0 z-50 shadow-lg md:shadow-none print-hidden">
        
        {/* Desktop Brand Logo Header */}
        <div className={`hidden md:flex items-center justify-center ${sidebarExpanded ? 'lg:justify-start lg:px-2' : 'lg:flex-col lg:justify-center'} mb-4 shrink-0 min-h-11`}>
          <img
            src="/images/logo.png"
            alt="Bom Coffee"
            className="w-11 h-11 rounded-2xl object-cover shadow-lg ring-2 ring-brand-400/20 shrink-0"
          />
          <div className={`ml-3 hidden ${sidebarExpanded ? 'lg:block' : ''}`}>
            <h1 className="font-black text-lg text-brand-900 dark:text-brand-50 tracking-tight leading-snug">
              Bom Coffee
            </h1>
            <p className="text-[10px] font-bold uppercase tracking-wider text-brand-500 dark:text-brand-400 flex items-center gap-1">
              <Sparkles size={10} className="text-amber-500" />
              <span>POS & Quản Lý</span>
            </p>
          </div>
          <button type="button" onClick={toggleSidebar} aria-label={sidebarExpanded ? 'Thu gọn thanh điều hướng' : 'Mở rộng thanh điều hướng'}
            title={sidebarExpanded ? 'Thu gọn thanh điều hướng' : 'Mở rộng thanh điều hướng'}
            className={`hidden lg:flex pos-touch items-center justify-center rounded-lg text-brand-600 dark:text-brand-300 hover:bg-brand-100 dark:hover:bg-brand-800 ${sidebarExpanded ? 'ml-auto' : ''}`}>
            {sidebarExpanded ? <PanelLeftClose size={20} /> : <PanelLeftOpen size={20} />}
          </button>
        </div>

        {/* Desktop Theme Toggle Shortcut */}
        <div className={`${sidebarExpanded ? 'hidden lg:flex' : 'hidden'} items-center justify-between px-3 py-2 mb-4 rounded-xl bg-brand-50 dark:bg-brand-800/40 border border-brand-100 dark:border-brand-800`}>
          <span className="text-xs font-semibold text-brand-600 dark:text-brand-400 flex items-center gap-1.5">
            {isDark ? <Moon size={14} className="text-amber-400" /> : <Sun size={14} className="text-amber-500" />}
            Giao diện {isDark ? 'Tối' : 'Sáng'}
          </span>
          <button
            type="button"
            onClick={() => setIsDark(v => !v)}
            className={`w-9 h-5 rounded-full transition-colors p-0.5 relative flex items-center ${isDark ? 'bg-brand-600' : 'bg-brand-200'}`}
          >
            <div className={`w-4 h-4 rounded-full bg-white shadow-sm transition-transform ${isDark ? 'translate-x-4' : 'translate-x-0'}`} />
          </button>
        </div>

        {/* Navigation Categories & Links */}
        <nav className="flex-1 flex flex-row md:flex-col gap-1 md:gap-4 px-0 w-full overflow-x-auto hide-scrollbar md:overflow-y-auto custom-scrollbar">
          {/* Desktop Categorized View */}
          <div className={`${sidebarExpanded ? 'hidden lg:block' : 'hidden'} space-y-4 w-full`}>
            {filteredCategories.map((cat, catIdx) => (
              <div key={catIdx} className="space-y-1">
                <p className="px-3 text-[10px] font-bold text-brand-400 uppercase tracking-widest mb-1.5">
                  {cat.title}
                </p>
                <div className="space-y-1">
                  {cat.items.map(item => {
                    const isActive = navActive(item.path, location.pathname)
                    
                    return (
                      <Link
                        key={item.path}
                        to={item.path}
                        aria-label={navLabel(item)}
                        aria-current={isActive ? 'page' : undefined}
                        className={`flex items-center min-h-11 px-3.5 py-2 rounded-xl font-medium text-sm transition-colors duration-200 group ${
                          isActive 
                            ? 'bg-brand-600 text-white font-bold'
                            : 'text-brand-700 dark:text-brand-300 hover:bg-brand-100/70 dark:hover:bg-brand-800/80 hover:text-brand-900 dark:hover:text-white'
                        }`}
                      >
                        <item.icon size={19} className="shrink-0" />
                        <span className="ml-3 mr-1.5 truncate">{item.label}</span>
                        <NavCount count={item.count} />
                      </Link>
                    )
                  })}
                </div>
              </div>
            ))}
          </div>

          {/* Tablet (md) Portrait Icon-Only View */}
          <div className={`hidden md:flex ${sidebarExpanded ? 'lg:hidden' : 'lg:flex'} flex-col gap-2 w-full items-center`}>
            {allVisibleNavs.map(item => {
              const isActive = navActive(item.path, location.pathname)
              return (
                <Link
                  key={item.path}
                  to={item.path}
                  title={navLabel(item)}
                  aria-label={navLabel(item)}
                  aria-current={isActive ? 'page' : undefined}
                  className={`relative pos-touch rounded-xl transition-colors duration-200 flex items-center justify-center ${
                    isActive 
                      ? 'bg-brand-600 text-white'
                      : 'text-brand-600 dark:text-brand-400 hover:bg-brand-100 dark:hover:bg-brand-800'
                  }`}
                >
                  <item.icon size={22} />
                  <NavCount count={item.count} floating />
                </Link>
              )
            })}
          </div>

          {/* Mobile Bottom Row Nav Links */}
          <div className="flex md:hidden flex-row gap-1 w-full justify-around items-center h-full px-1">
            {primaryNavItems.map(item => {
              const isActive = navActive(item.path, location.pathname)
              return (
                <Link
                  key={item.path}
                  to={item.path}
                  aria-label={navLabel(item)}
                  aria-current={isActive ? 'page' : undefined}
                  onClick={() => setIsMoreMenuOpen(false)}
                  className={`flex min-w-0 flex-1 flex-col items-center justify-center rounded-xl p-1 transition-all ${
                    isActive 
                      ? 'text-brand-600 dark:text-brand-300 font-bold scale-105' 
                      : 'text-brand-400 hover:text-brand-700 dark:hover:text-brand-200'
                  }`}
                >
                  <div className={`relative p-1.5 rounded-xl ${isActive ? 'bg-brand-100 dark:bg-brand-800 shadow-sm' : ''}`}>
                    <item.icon size={20} />
                    <NavCount count={item.count} floating />
                  </div>
                  <span className="mt-0.5 max-w-full truncate text-center text-[10px]">{item.label}</span>
                </Link>
              )
            })}

            {/* "Khác" / Sub-Menu Toggle Button */}
            {secondaryNavItems.length > 0 && (
              <button
                type="button"
                aria-label={secondaryCount ? `Khác (${secondaryCount})` : 'Khác'}
                onClick={() => setIsMoreMenuOpen(v => !v)}
                className={`flex flex-col items-center justify-center p-1 rounded-xl transition-all flex-1 ${
                  isSecondaryActive || isMoreMenuOpen
                    ? 'text-brand-600 dark:text-brand-300 font-bold scale-105' 
                    : 'text-brand-400 hover:text-brand-700 dark:hover:text-brand-200'
                }`}
              >
                <div className={`relative p-1.5 rounded-xl ${isSecondaryActive || isMoreMenuOpen ? 'bg-brand-100 dark:bg-brand-800 shadow-sm' : ''}`}>
                  <MoreHorizontal size={20} />
                  <NavCount count={secondaryCount} floating />
                </div>
                <span className="text-[10px] mt-0.5 truncate max-w-[70px] text-center">Khác</span>
              </button>
            )}
          </div>
        </nav>

        {/* User Profile Card & Logout (Desktop Sidebar Footer) */}
        <div className="hidden md:flex flex-col items-stretch pt-4 border-t border-brand-100 dark:border-brand-800 shrink-0">
          {!sidebarExpanded && <button type="button" onClick={() => setIsDark(v => !v)} aria-label={isDark ? 'Giao diện sáng' : 'Giao diện tối'}
            className="hidden lg:flex pos-touch items-center justify-center rounded-lg text-brand-600 dark:text-brand-300 hover:bg-brand-100 dark:hover:bg-brand-800">
            {isDark ? <Sun size={19} /> : <Moon size={19} />}
          </button>}
          <div className={`mb-3 px-3 ${sidebarExpanded ? 'hidden lg:flex' : 'hidden'} items-center gap-3 p-2.5 rounded-xl bg-brand-50/80 dark:bg-brand-800/50 border border-brand-100 dark:border-brand-800`}>
            <div className="w-9 h-9 rounded-xl bg-brand-200 dark:bg-brand-700 text-brand-800 dark:text-brand-100 font-bold flex items-center justify-center text-sm shrink-0 border border-white/50">
              {user.fullName ? user.fullName.charAt(0).toUpperCase() : 'U'}
            </div>
            <div className="min-w-0 flex-1">
              <p className="text-xs font-bold text-brand-900 dark:text-brand-50 truncate">{user.fullName}</p>
              <span className="inline-block text-[9px] font-bold uppercase px-1.5 py-0.2 rounded bg-brand-200/60 dark:bg-brand-700 text-brand-700 dark:text-brand-300 mt-0.5">
                {ROLE_DISPLAY[user.role] || user.role}
              </span>
            </div>
          </div>

          <button 
            onClick={logout}
            className="flex items-center justify-center lg:justify-start px-3.5 py-2.5 rounded-xl text-red-600 dark:text-red-400 hover:bg-red-50 dark:hover:bg-red-950/40 transition-all w-full font-medium text-sm group active:scale-95"
            title="Đăng xuất"
          >
            <LogOut size={19} className="shrink-0 transition-transform group-hover:-translate-x-0.5" />
            <span className={`ml-3 hidden ${sidebarExpanded ? 'lg:block' : ''}`}>Đăng xuất</span>
          </button>
        </div>

      </aside>

      {/* Main Content Viewport */}
      <main className="flex-1 min-w-0 min-h-0 overflow-hidden flex flex-col relative">
        <div className={`flex-1 ${location.pathname.startsWith('/dashboard/kds') ? 'p-2 sm:p-3 md:p-4 overflow-hidden flex flex-col min-h-0' : location.pathname.startsWith('/dashboard/staff/order/') ? 'p-3 sm:p-4 overflow-hidden flex flex-col min-h-0' : 'p-3 sm:p-4 lg:p-6 overflow-y-auto custom-scrollbar'}`}>
          <Suspense fallback={<LoadingPage text="Đang mở màn hình..." />}>
            <Outlet context={{ realtimeConnected, qrNotifications }} />
          </Suspense>
        </div>
      </main>

      {/* Mobile Sub-Menu Popup Drawer */}
      {isMoreMenuOpen && (
        <div className="md:hidden fixed inset-0 z-[100] flex flex-col justify-end">
          {/* Backdrop Overlay */}
          <div 
            className="fixed inset-0 bg-black/60 backdrop-blur-sm transition-opacity"
            onClick={() => setIsMoreMenuOpen(false)}
          />

          {/* Bottom Sheet Drawer Content */}
          <div className="relative z-50 bg-white dark:bg-brand-900 border-t border-brand-200/80 dark:border-brand-700 rounded-t-3xl shadow-2xl p-5 space-y-4 max-h-[80vh] overflow-y-auto animate-modal-pop">
            <div className="flex items-center justify-between border-b border-brand-100 dark:border-brand-800 pb-3">
              <div className="flex items-center gap-2.5">
                <div className="w-8 h-8 rounded-xl bg-brand-100 dark:bg-brand-800 text-brand-600 dark:text-brand-300 flex items-center justify-center font-bold">
                  <Sparkles size={18} />
                </div>
                <div>
                  <h3 className="font-extrabold text-base text-brand-900 dark:text-brand-50">Danh mục mở rộng</h3>
                  <p className="text-[11px] text-brand-500 dark:text-brand-400">Các tính năng quản lý & báo cáo</p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setIsMoreMenuOpen(false)}
                className="p-1.5 rounded-full bg-brand-100 dark:bg-brand-800 text-brand-600 dark:text-brand-300 hover:bg-brand-200"
              >
                <X size={18} />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-2.5 pt-1">
              {secondaryNavItems.map(item => {
                const isActive = location.pathname.startsWith(item.path)
                return (
                  <Link
                    key={item.path}
                    to={item.path}
                    aria-label={navLabel(item)}
                    onClick={() => setIsMoreMenuOpen(false)}
                    className={`flex items-center gap-3 p-3.5 rounded-2xl border transition-all ${
                      isActive
                        ? 'bg-gradient-to-r from-brand-600 to-brand-700 text-white border-brand-600 shadow-md scale-[1.02]'
                        : 'bg-brand-50/70 dark:bg-brand-800/60 border-brand-200/70 dark:border-brand-700/80 text-brand-800 dark:text-brand-100 hover:bg-brand-100'
                    }`}
                  >
                    <div className={`relative p-2 rounded-xl shrink-0 ${isActive ? 'bg-white/20 text-white' : 'bg-white dark:bg-brand-700 text-brand-600 dark:text-brand-300 shadow-sm'}`}>
                      <item.icon size={20} />
                      <NavCount count={item.count} floating />
                    </div>
                    <span className="font-bold text-xs leading-tight line-clamp-2">{item.label}</span>
                  </Link>
                )
              })}
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

