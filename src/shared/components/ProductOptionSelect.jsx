import { Select } from './Select'

export function ProductOptionSelect({ group, value, onChange }) {
  if (!group) return null

  return (
    <label className="block space-y-1 text-sm font-semibold">
      <span>{group.label}</span>
      <Select
        aria-label={group.label}
        value={value || ''}
        placeholder={`Chọn ${group.label}`}
        options={group.choices.map(choice => ({ value: choice.id, label: choice.label }))}
        onChange={onChange}
      />
    </label>
  )
}
