export const PERCENT_OPTIONS = [0, 30, 50, 70, 100]
export const DRINK_SIZE_OPTIONS = [
  { value: '', label: 'Không chọn' },
  ...['S', 'M', 'L'].map(value => ({ value, label: value })),
]
export const DRINK_TEMPERATURE_OPTIONS = [
  { value: '', label: 'Không chọn' },
  { value: 'HOT', label: 'Nóng' },
  { value: 'COLD', label: 'Lạnh' },
]

export function defaultDrinkOptions(toppings = []) {
  return {
    ice: 100,
    sugar: 100,
    size: 'L',
    temperature: '',
    toppingIds: toppings.filter(t => t.defaultTopping).map(t => t.id),
    extraNote: '',
  }
}

export function selectedToppings(allToppings, toppingIds) {
  return allToppings.filter(t => toppingIds.includes(t.id))
}

export function extraPriceOf(toppings) {
  return toppings.reduce((sum, t) => sum + Number(t.extraPrice || 0), 0)
}

export function buildDrinkNote({ hasDrinkOptions, ice, sugar, toppings, extraNote, size, temperature }) {
  const parts = []
  if (size) parts.push(`Size ${size}`)
  if (temperature) parts.push(temperature === 'HOT' ? 'Nóng' : 'Lạnh')
  if (hasDrinkOptions) {
    parts.push(`Đá ${ice}%`)
    parts.push(`Đường ${sugar}%`)
  }
  if (toppings.length) {
    parts.push(`Topping: ${toppings.map(t => t.name).join(', ')}`)
  }
  if (extraNote?.trim()) {
    parts.push(extraNote.trim())
  }
  return parts.join(' | ')
}

export function optionsKey(options) {
  const ids = [...(options.toppingIds || [])].sort().join(',')
  return JSON.stringify([options.ice ?? null, options.sugar ?? null, ids, options.size || '', options.temperature || '', options.extraNote || '', options.optionId ?? null])
}

export function productOption(product, id) {
  return product?.optionGroup?.choices.find(choice => choice.id === id)
}

export function nameWithOption(name, optionLabel) {
  return optionLabel ? `${name} · ${optionLabel}` : name
}
