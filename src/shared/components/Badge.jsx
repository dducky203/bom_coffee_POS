import * as React from "react"
import { cn } from "../lib/utils"

const Badge = React.forwardRef(({ className, variant = "default", ...props }, ref) => {
  const variants = {
    default: "bg-brand-100 text-brand-800 dark:bg-brand-700 dark:text-brand-100",
    info: "bg-blue-100 text-blue-900 dark:bg-blue-950 dark:text-blue-200",
    success: "bg-emerald-100 text-emerald-900 dark:bg-emerald-950 dark:text-emerald-200",
    warning: "bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-200",
    danger: "bg-red-100 text-red-900 dark:bg-red-950 dark:text-red-200",
    outline: "text-brand-900 border border-brand-200 dark:text-brand-100 dark:border-brand-700",
  }

  return (
    <div
      ref={ref}
      className={cn(
        "inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold transition-colors focus:outline-none focus:ring-2 focus:ring-brand-400 focus:ring-offset-2",
        variants[variant],
        className
      )}
      {...props}
    />
  )
})
Badge.displayName = "Badge"

export { Badge }
