import { X } from "lucide-react"
import { Button } from "./Button"
import { cn } from "../lib/utils"

export function CloseButton({ onClick, label = "Đóng", className }) {
  return (
    <Button
      variant="destructive"
      size="icon"
      onClick={onClick}
      aria-label={label}
      className={cn(
        "h-9 w-9 shrink-0 rounded border border-red-600 bg-red-600 hover:border-red-700 hover:bg-red-700",
        "dark:border-red-400 dark:hover:border-red-300",
        className
      )}
    >
      <X size={18} strokeWidth={2.5} aria-hidden="true" />
    </Button>
  )
}
