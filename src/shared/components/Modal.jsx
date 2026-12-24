import * as React from "react"
import { useEffect, useId } from "react"
import { createPortal } from "react-dom"
import { cn } from "../lib/utils"
import { CloseButton } from "./CloseButton"

export function Modal({ isOpen, onClose, title, children, className, subtitle, footer }) {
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

  return createPortal(
    <div className="print-hidden fixed inset-0 z-[100] flex items-center justify-center p-4 sm:p-6">
      {/* Backdrop with animation & blur */}
      <div 
        className="absolute inset-0 bg-black/60 backdrop-blur-md transition-opacity animate-backdrop"
        onClick={onClose}
        aria-hidden="true"
      />
      
      {/* Modal Content Card */}
      <div role="dialog" aria-modal="true" aria-labelledby={titleId} className={cn(
        "relative z-50 flex max-h-full w-full min-w-0 max-w-lg flex-col overflow-hidden rounded-2xl border border-brand-200/60 bg-white/95 shadow-2xl shadow-brand-950/20 backdrop-blur-xl animate-modal-pop dark:border-brand-700/60 dark:bg-brand-900/95",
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
          <CloseButton onClick={onClose} />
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
    </div>,
    document.body
  )
}

