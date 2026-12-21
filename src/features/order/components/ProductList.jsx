import { Coffee, Plus, Search, X } from 'lucide-react'
import { formatCurrency } from '../../../shared/lib/utils'

export function ProductList({
  categories,
  activeCategory,
  setActiveCategory,
  allProducts,
  searchQuery,
  setSearchQuery,
  filteredProducts,
  setSelectedProduct,
}) {
  return (
    <>
      {/* Search & Category Filter Header Bar */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 mb-4 shrink-0">
        <div className="min-w-0 flex-1 flex items-center gap-2 overflow-x-auto pb-1 pt-0.5 custom-scrollbar">
          <button
            type="button"
            onClick={() => setActiveCategory('ALL')}
            aria-pressed={!activeCategory || activeCategory === 'ALL'}
            className={`min-h-11 px-4 py-2 rounded-xl text-xs font-bold whitespace-nowrap shrink-0 transition-colors ${!activeCategory || activeCategory === 'ALL'
                ? 'bg-brand-600 text-white'
                : 'bg-white dark:bg-brand-800 text-brand-700 dark:text-brand-300 hover:bg-brand-100/60 dark:hover:bg-brand-700 border border-brand-200/80 dark:border-brand-700'
              }`}
          >
            Tất cả ({allProducts.length})
          </button>
          {categories.map(cat => {
            const isActive = activeCategory === cat.id
            const count = allProducts.filter(p => (p.category?.id ?? p.categoryId) === cat.id).length
            return (
              <button
                key={cat.id}
                type="button"
                aria-pressed={isActive}
                onClick={() => setActiveCategory(cat.id)}
                className={`min-h-11 px-4 py-2 rounded-xl text-xs font-bold whitespace-nowrap shrink-0 transition-colors ${isActive
                    ? 'bg-brand-600 text-white'
                    : 'bg-white dark:bg-brand-800 text-brand-700 dark:text-brand-300 hover:bg-brand-100/60 dark:hover:bg-brand-700 border border-brand-200/80 dark:border-brand-700'
                  }`}
              >
                {cat.name} ({count})
              </button>
            )
          })}
        </div>

        {/* Search Box Input */}
        <div className="relative shrink-0 w-full sm:w-64">
          <Search size={16} className="absolute left-3 top-1/2 -translate-y-1/2 text-brand-400" />
          <input
            type="text"
            aria-label="Tìm tên món"
            placeholder="Tìm tên món..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full min-h-11 pl-9 pr-12 rounded-xl border border-brand-200/80 dark:border-brand-700 bg-white dark:bg-brand-800 text-sm font-medium text-brand-900 dark:text-brand-50 outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500 transition-colors placeholder:text-brand-400"
          />
          {searchQuery && (
            <button
              type="button"
              aria-label="Xóa tìm kiếm"
              onClick={() => setSearchQuery('')}
              className="absolute right-0 top-1/2 -translate-y-1/2 pos-touch flex items-center justify-center text-brand-400 hover:text-brand-700 dark:hover:text-brand-200"
            >
              <X size={14} />
            </button>
          )}
        </div>
      </div>

      {/* Product Cards Grid */}
      <div className="flex-1 overflow-y-auto pb-10 custom-scrollbar pr-1">
        {filteredProducts.length === 0 ? (
          <div className="flex flex-col items-center justify-center h-64 text-brand-400 space-y-2">
            <Coffee size={40} strokeWidth={1.5} />
            <p className="text-sm font-medium">Không tìm thấy món nước nào phù hợp</p>
          </div>
        ) : (
          <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,9.5rem),1fr))] gap-3 sm:gap-4">
            {filteredProducts.map(product => {
              return (
                <button
                  key={product.id}
                  type="button"
                  onClick={() => setSelectedProduct(product)}
                  title={product.name}
                  aria-label={`${product.name}, ${formatCurrency(product.basePrice)}. Thêm món`}
                  className="group min-w-0 text-left cursor-pointer rounded-xl border border-brand-200 dark:border-brand-700 bg-white dark:bg-brand-800 shadow-sm hover:shadow-md hover:border-brand-500 transition-colors duration-200 overflow-hidden flex flex-col justify-between touch-manipulation"
                >
                  {/* Image Container */}
                  <div className="h-28 sm:h-32 bg-brand-100 dark:bg-brand-850 relative overflow-hidden flex items-center justify-center">
                    {product.imageUrl ? (
                      <img
                        src={product.imageUrl}
                        alt={product.name}
                        loading="lazy" decoding="async"
                        className="w-full h-full object-cover"
                      />
                    ) : (
                      <div className="flex flex-col items-center text-brand-400 dark:text-brand-600">
                        <Coffee size={36} strokeWidth={1.5} />
                      </div>
                    )}

                  </div>

                  {/* Card Content Area */}
                  <div className="p-3.5 flex flex-col flex-1 justify-between space-y-2">
                    <div>
                      <h3 className="font-bold text-sm text-brand-900 dark:text-brand-50 line-clamp-1 group-hover:text-brand-600 dark:group-hover:text-brand-300 transition-colors">
                        {product.name}
                      </h3>
                      {product.description && (
                        <p className="text-[11px] text-brand-500 dark:text-brand-400 line-clamp-1 mt-0.5">
                          {product.description}
                        </p>
                      )}
                    </div>

                    <div className="flex items-center justify-between pt-2 border-t border-brand-100 dark:border-brand-700/80">
                      <span className="text-sm font-black text-brand-900 dark:text-brand-50">
                        {formatCurrency(product.basePrice)}
                      </span>
                      <div className="w-11 h-11 rounded-lg bg-brand-100 dark:bg-brand-700 text-brand-600 dark:text-brand-200 group-hover:bg-brand-600 group-hover:text-white flex items-center justify-center transition-colors duration-200">
                        <Plus size={16} strokeWidth={2.5} />
                      </div>
                    </div>
                  </div>
                </button>
              )
            })}
          </div>
        )}
      </div>
    </>
  )
}
