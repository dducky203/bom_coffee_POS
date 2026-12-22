import { lazy } from 'react'
import { createBrowserRouter, Navigate, useParams } from 'react-router-dom'
import { Layout } from './Layout'
import { LoginPage } from '../features/auth/LoginPage'
import { ForbiddenPage } from '../features/auth/ForbiddenPage'
import { ProtectedRoute } from '../features/auth/ProtectedRoute'
import { QR_STAFF_ROLES } from '../features/qr/qrStaff'
const lazyPage = (load, name) => lazy(() => load().then(module => ({ default: module[name] })))
const TableMapPage = lazyPage(() => import('../features/order/TableMapPage'), 'TableMapPage')
const OrderPage = lazyPage(() => import('../features/order/OrderPage'), 'OrderPage')
const KdsPage = lazyPage(() => import('../features/kds/KdsPage'), 'KdsPage')
const KdsHistoryPage = lazyPage(() => import('../features/kds/KdsHistoryPage'), 'KdsHistoryPage')
const BilliardPage = lazyPage(() => import('../features/billiard/BilliardPage'), 'BilliardPage')
const DashboardPage = lazyPage(() => import('../features/report/DashboardPage'), 'DashboardPage')
const MenuPage = lazyPage(() => import('../features/menu/MenuPage'), 'MenuPage')
const BilliardPricingPage = lazyPage(() => import('../features/billiard/BilliardPricingPage'), 'BilliardPricingPage')
const HistoryPage = lazyPage(() => import('../features/history/HistoryPage'), 'HistoryPage')
const OrderDetailPage = lazyPage(() => import('../features/history/OrderDetailPage'), 'OrderDetailPage')
const StaffPage = lazyPage(() => import('../features/staff/StaffPage'), 'StaffPage')
const TablesAdminPage = lazyPage(() => import('../features/table/TablesAdminPage'), 'TablesAdminPage')
const QrCustomerPage = lazyPage(() => import('../features/qr/QrCustomerPage'), 'QrCustomerPage')
const QrInboxPage = lazyPage(() => import('../features/qr/QrInboxPage'), 'QrInboxPage')
const QrSupportPage = lazyPage(() => import('../features/qr/QrSupportPage'), 'QrSupportPage')
function OrderEntry() {
  const { qrToken } = useParams()
  return /^\d+$/.test(qrToken) ? <Navigate to={`/dashboard/staff/order/${qrToken}`} replace /> : <QrCustomerPage />
}
function LegacyOrderRedirect() {
  const { tableId } = useParams()
  return <Navigate to={`/dashboard/staff/order/${tableId}`} replace />
}
function LegacyHistoryRedirect() {
  const { id } = useParams()
  return <Navigate to={`/dashboard/history/${id}`} replace />
}

export const router = createBrowserRouter([
  { path: '/:tableSlug', element: <QrCustomerPage /> },
  { path: '/qr/:qrToken', element: <QrCustomerPage /> },
  { path: '/order/:qrToken', element: <OrderEntry /> },
  {
    path: '/login',
    element: <LoginPage />
  },
  { path: '/403', element: <ProtectedRoute><ForbiddenPage /></ProtectedRoute> },
  { path: '/', element: <Navigate to="/dashboard" replace /> },
  { path: '/staff/order/:tableId', element: <LegacyOrderRedirect /> },
  { path: '/kds', element: <Navigate to="/dashboard/kds" replace /> },
  { path: '/kds/history', element: <Navigate to="/dashboard/kds/history" replace /> },
  { path: '/billiard', element: <Navigate to="/dashboard/billiard" replace /> },
  { path: '/history', element: <Navigate to="/dashboard/history" replace /> },
  { path: '/history/:id', element: <LegacyHistoryRedirect /> },
  { path: '/menu', element: <Navigate to="/dashboard/menu" replace /> },
  { path: '/pricing', element: <Navigate to="/dashboard/pricing" replace /> },
  { path: '/tables', element: <Navigate to="/dashboard/tables" replace /> },
  { path: '/staff', element: <Navigate to="/dashboard/staff" replace /> },
  { path: '/qr-inbox', element: <Navigate to="/dashboard/qr-inbox" replace /> },
  {
    path: '/dashboard',
    element: (
      <ProtectedRoute>
        <Layout />
      </ProtectedRoute>
    ),
    children: [
      {
        path: '403',
        element: <ForbiddenPage />
      },
      {
        index: true,
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'WAITER', 'CASHIER']}>
            <TableMapPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'staff/order/:tableId',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'WAITER', 'CASHIER']}>
            <OrderPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'kds',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'BARTENDER', 'WAITER', 'CASHIER']}>
            <KdsPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'kds/history',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'BARTENDER', 'WAITER', 'CASHIER']}>
            <KdsHistoryPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'billiard',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'WAITER', 'CASHIER']}>
            <BilliardPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'reports',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN']}>
            <DashboardPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'menu',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN']}>
            <MenuPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'pricing',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN']}>
            <BilliardPricingPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'history',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'CASHIER']}>
            <HistoryPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'history/:id',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN', 'CASHIER']}>
            <OrderDetailPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'staff',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN']}>
            <StaffPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'tables',
        element: (
          <ProtectedRoute allowedRoles={['ADMIN']}>
            <TablesAdminPage />
          </ProtectedRoute>
        )
      },
      {
        path: 'qr-inbox',
        element: <ProtectedRoute allowedRoles={QR_STAFF_ROLES}><QrInboxPage /></ProtectedRoute>
      },
      {
        path: 'qr-support',
        element: <ProtectedRoute allowedRoles={QR_STAFF_ROLES}><QrSupportPage /></ProtectedRoute>
      },
      {
        path: '*',
        element: <Navigate to="/403" replace />
      }
    ]
  }
])
