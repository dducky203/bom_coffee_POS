import { Fragment, useEffect } from 'react'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { Button } from './Button'

function pageNumbers(page, totalPages) {
  if (totalPages <= 7) return Array.from({ length: totalPages }, (_, index) => index)
  return [...new Set([0, page - 1, page, page + 1, totalPages - 1])].filter(number => number >= 0 && number < totalPages)
}

export function Pagination({ page, totalPages, totalItems, itemLabel, onPageChange, isFetching = false, showSinglePage = true }) {
  const hasPageData = Number.isInteger(totalPages)
  const lastPage = Math.max(0, (totalPages ?? 0) - 1)
  const currentPage = Math.min(page, lastPage)

  useEffect(() => {
    if (hasPageData && !isFetching && page > lastPage) onPageChange(lastPage)
  }, [hasPageData, isFetching, lastPage, onPageChange, page])

  if (!hasPageData || totalPages < 1 || (!showSinglePage && totalPages === 1)) return null

  const numbers = pageNumbers(currentPage, totalPages)
  return (
    <nav aria-label="Phân trang" aria-busy={isFetching} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 border-t border-brand-200 dark:border-brand-700 pt-3">
      <p className="text-sm text-brand-600 dark:text-brand-300">
        {totalItems != null && <>{totalItems} {itemLabel} <span aria-hidden="true">·</span> </>}
        Trang {currentPage + 1} / {totalPages}
      </p>
      <div className="flex items-center gap-1">
        <Button variant="outline" size="icon" aria-label="Trang trước" disabled={isFetching || currentPage === 0} onClick={() => onPageChange(currentPage - 1)}>
          <ChevronLeft size={18} aria-hidden="true" />
        </Button>
        <div className="hidden items-center gap-1 md:flex">
          {numbers.map((number, index) => (
            <Fragment key={number}>
              {index > 0 && number - numbers[index - 1] > 1 && <span aria-hidden="true" className="px-1 text-brand-500">…</span>}
              <Button
                variant={number === currentPage ? 'default' : 'outline'}
                size="sm"
                className="min-w-11"
                aria-label={`Trang ${number + 1}`}
                aria-current={number === currentPage ? 'page' : undefined}
                disabled={isFetching && number !== currentPage}
                onClick={() => { if (number !== currentPage) onPageChange(number) }}
              >
                {number + 1}
              </Button>
            </Fragment>
          ))}
        </div>
        <Button variant="outline" size="icon" aria-label="Trang sau" disabled={isFetching || currentPage === lastPage} onClick={() => onPageChange(currentPage + 1)}>
          <ChevronRight size={18} aria-hidden="true" />
        </Button>
      </div>
    </nav>
  )
}
