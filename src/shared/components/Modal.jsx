import * as React from "react"
import { useEffect, useId } from "react"
import { cn } from "../lib/utils"
import { X } from "lucide-react"

export function Modal({ isOpen, onClose, title, children, className, subtitle, footer, mobileSheet = false }) {
  const titleId = useId()
  useEffect(() => {
    const handleKeyDown = (e) => {
      if (e.key === "Escape" && isOpen) {
        onClose?.()
      }
    }
    if (isOpen) {
      document.body.style.overflow = "hidden"
      window.addEventListener("keydown", handleKeyDown)
    }
    return () => {
      document.body.style.overflow = "unset"
      window.removeEventListener("keydown", handleKeyDown)
    }
  }, [isOpen, onClose])

  if (!isOpen) return null

  return (
    <div className={cn("fixed inset-0 z-[100] flex justify-center overflow-y-auto", mobileSheet ? "items-end sm:items-center p-0 sm:p-6" : "items-center p-4 sm:p-6")}>
      {/* Backdrop with animation & blur */}
      <div 
        className="fixed inset-0 bg-black/60 backdrop-blur-md transition-opacity animate-backdrop"
        onClick={onClose}
        aria-hidden="true"
      />
      
      {/* Modal Content Card */}
      <div role="dialog" aria-modal="true" aria-labelledby={titleId} className={cn(
        "relative z-50 w-full min-w-0 max-w-lg flex flex-col bg-white/95 dark:bg-brand-900/95 border border-brand-200/60 dark:border-brand-700/60 shadow-2xl shadow-brand-950/20 backdrop-blur-xl animate-modal-pop overflow-hidden",
        mobileSheet ? "rounded-t-2xl sm:rounded-2xl max-h-[calc(100dvh-1rem)] sm:max-h-[calc(100dvh-3rem)]" : "rounded-2xl max-h-[90dvh]",
        className
      )}>
        {/* Header */}
        <div className="flex items-center justify-between gap-2 px-4 sm:px-6 py-3 border-b border-brand-100 dark:border-brand-800/80 bg-brand-50/50 dark:bg-brand-850/60 shrink-0">
          <div className="min-w-0 break-words">
            <h2 id={titleId} className="text-lg font-bold tracking-tight text-brand-900 dark:text-brand-50">
              {title}
            </h2>
            {subtitle && (
              <p className="text-xs text-brand-500 dark:text-brand-400 mt-0.5">{subtitle}</p>
            )}
          </div>
          <button
            onClick={onClose}
            type="button"
            className="rounded-full h-11 w-11 shrink-0 flex items-center justify-center touch-manipulation text-brand-400 hover:text-brand-800 dark:hover:text-brand-100 hover:bg-brand-200/50 dark:hover:bg-brand-800 transition-all duration-200 hover:rotate-90 active:scale-95"
            aria-label="Close modal"
          >
            <X size={18} />
          </button>
        </div>

        {/* Scrollable Body */}
        <div className="p-4 sm:p-6 min-h-0 min-w-0 overflow-y-auto overscroll-contain custom-scrollbar flex-1">
          {children}
        </div>

        {/* Sticky/Fixed Footer */}
        {footer && (
          <div className="px-4 sm:px-6 pt-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] border-t border-brand-100 dark:border-brand-800/80 bg-brand-50/70 dark:bg-brand-850/80 shrink-0">
            {footer}
          </div>
        )}
      </div>
    </div>
  )
}

