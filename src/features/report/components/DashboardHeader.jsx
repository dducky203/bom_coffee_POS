import React from 'react'
import { TrendingUp, RefreshCw } from 'lucide-react'

export function DashboardHeader({
  from, to, preset, setPreset, setCustomFrom, setCustomTo, refetchRevenue, isLoadingAll
}) {
  return (
    <>
      {/* Wrapper for DashboardHeader */}
      {/* 1. Header & Filter Controls Bar */}
      <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4 bg-white dark:bg-brand-800 p-3 sm:p-4 rounded-xl border border-brand-200 dark:border-brand-700 shadow-sm">
        <div>
          <h1 className="text-xl sm:text-2xl font-black text-brand-900 dark:text-brand-50 tracking-tight flex items-center gap-2.5">
            <div className="p-2 bg-brand-600 rounded-lg text-white">
              <TrendingUp size={22} />
            </div>
            <span>Báo cáo Doanh thu & Thống kê</span>
          </h1>
          <p className="text-xs sm:text-sm text-brand-500 dark:text-brand-400 mt-1.5 flex items-center gap-2">
            <span>Thời gian:</span>
            <span className="font-semibold text-brand-800 dark:text-brand-200 bg-brand-100/70 dark:bg-brand-800 px-2 py-0.5 rounded-md">
              {from}
            </span>
            <span>đến</span>
            <span className="font-semibold text-brand-800 dark:text-brand-200 bg-brand-100/70 dark:bg-brand-800 px-2 py-0.5 rounded-md">
              {to}
            </span>
          </p>
        </div>

        {/* Date Filter Controls */}
        <div className="flex flex-wrap items-center gap-2 min-w-0">
          <div className="flex flex-wrap bg-brand-100/70 dark:bg-brand-900 p-1 rounded-xl border border-brand-200/50 dark:border-brand-700">
            <button
              onClick={() => setPreset('TODAY')}
              aria-pressed={preset === 'TODAY'}
              className={`min-h-11 px-3 py-1.5 rounded-lg text-xs font-bold transition-colors ${
                preset === 'TODAY'
                  ? 'bg-white dark:bg-brand-900 text-brand-900 dark:text-brand-50 shadow-sm'
                  : 'text-brand-600 dark:text-brand-400 hover:text-brand-900'
              }`}
            >
              Hôm nay
            </button>
            <button
              onClick={() => setPreset('LAST_7_DAYS')}
              aria-pressed={preset === 'LAST_7_DAYS'}
              className={`min-h-11 px-3 py-1.5 rounded-lg text-xs font-bold transition-colors ${
                preset === 'LAST_7_DAYS'
                  ? 'bg-white dark:bg-brand-900 text-brand-900 dark:text-brand-50 shadow-sm'
                  : 'text-brand-600 dark:text-brand-400 hover:text-brand-900'
              }`}
            >
              7 ngày qua
            </button>
            <button
              onClick={() => setPreset('LAST_30_DAYS')}
              aria-pressed={preset === 'LAST_30_DAYS'}
              className={`min-h-11 px-3 py-1.5 rounded-lg text-xs font-bold transition-colors ${
                preset === 'LAST_30_DAYS'
                  ? 'bg-white dark:bg-brand-900 text-brand-900 dark:text-brand-50 shadow-sm'
                  : 'text-brand-600 dark:text-brand-400 hover:text-brand-900'
              }`}
            >
              30 ngày qua
            </button>
            <button
              onClick={() => setPreset('THIS_MONTH')}
              aria-pressed={preset === 'THIS_MONTH'}
              className={`min-h-11 px-3 py-1.5 rounded-lg text-xs font-bold transition-colors ${
                preset === 'THIS_MONTH'
                  ? 'bg-white dark:bg-brand-900 text-brand-900 dark:text-brand-50 shadow-sm'
                  : 'text-brand-600 dark:text-brand-400 hover:text-brand-900'
              }`}
            >
              Tháng này
            </button>
          </div>

          {/* Custom Date Picker Inputs */}
          <div className="flex items-center gap-1.5 max-w-full bg-brand-50 dark:bg-brand-900 p-1 rounded-xl border border-brand-200/60 dark:border-brand-700">
            <input
              type="date"
              aria-label="Từ ngày"
              value={from}
              onChange={(e) => {
                setPreset('CUSTOM')
                setCustomFrom(e.target.value)
              }}
              className="min-w-0 w-[8.5rem] sm:w-auto min-h-11 bg-white dark:bg-brand-800 text-xs px-2 py-1 rounded-lg border border-brand-200 dark:border-brand-700 outline-none text-brand-900 dark:text-brand-50 font-medium"
            />
            <span className="text-xs text-brand-400 font-bold">→</span>
            <input
              type="date"
              aria-label="Đến ngày"
              value={to}
              onChange={(e) => {
                setPreset('CUSTOM')
                setCustomTo(e.target.value)
              }}
              className="min-w-0 w-[8.5rem] sm:w-auto min-h-11 bg-white dark:bg-brand-800 text-xs px-2 py-1 rounded-lg border border-brand-200 dark:border-brand-700 outline-none text-brand-900 dark:text-brand-50 font-medium"
            />
          </div>

          <button
            onClick={() => refetchRevenue()}
            aria-label="Tải lại dữ liệu"
            className="pos-touch flex items-center justify-center rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-900 text-brand-600 dark:text-brand-300 hover:bg-brand-50 dark:hover:bg-brand-800 transition-colors"
            title="Tải lại dữ liệu"
          >
            <RefreshCw size={16} className={isLoadingAll ? 'animate-spin' : ''} />
          </button>
        </div>
      </div>
    </>
  )
}
