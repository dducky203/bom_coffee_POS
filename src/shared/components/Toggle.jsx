import * as React from "react"
import { cn } from "../lib/utils"

export function Toggle({ checked, onChange, label, description, disabled, className, 'aria-label': ariaLabel, title }) {
  const hasText = Boolean(label || description)

  return (
    <label
      title={title}
      className={cn(
        "relative items-center cursor-pointer select-none",
        hasText
          ? "flex justify-between gap-3 p-3 rounded-xl border border-brand-200/80 dark:border-brand-700/80 bg-brand-50/50 dark:bg-brand-800/40 hover:bg-brand-100/50 dark:hover:bg-brand-800 transition-all duration-200 shadow-sm"
          : "pos-touch inline-flex justify-center rounded-lg align-middle",
        disabled && "opacity-50 cursor-not-allowed",
        className
      )}
    >
      {hasText && (
        <div className="flex-1 min-w-0">
          {label && <span className="text-xs font-bold text-brand-900 dark:text-brand-50 block truncate">{label}</span>}
          {description && (
            <span className="text-[11px] text-brand-500 dark:text-brand-400 block mt-0.5">{description}</span>
          )}
        </div>
      )}

      <input
        type="checkbox"
        role="switch"
        aria-label={ariaLabel}
        checked={Boolean(checked)}
        onChange={(e) => !disabled && onChange?.(e.target.checked)}
        disabled={disabled}
        className={hasText ? "sr-only peer" : "peer absolute inset-0 h-full w-full opacity-0 cursor-inherit"}
      />
      <div className={cn(
        "pointer-events-none relative shrink-0 rounded-full bg-brand-200 shadow-inner dark:bg-brand-700",
        "peer-focus:ring-2 peer-focus:ring-brand-500/30 peer-checked:bg-gradient-to-r peer-checked:from-brand-600 peer-checked:to-brand-700",
        "after:absolute after:left-0.5 after:top-0.5 after:rounded-full after:border after:border-brand-300 after:bg-white after:transition-all after:content-['']",
        "peer-checked:after:translate-x-full peer-checked:after:border-white",
        hasText ? "h-6 w-11 after:h-5 after:w-5" : "h-[18px] w-8 after:h-3.5 after:w-3.5"
      )} />
    </label>
  )
}
