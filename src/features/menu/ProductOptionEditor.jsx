import { useRef } from 'react'
import { ChevronDown, ChevronUp, Plus, Trash2 } from 'lucide-react'
import { Button } from '../../shared/components/Button'

export function ProductOptionEditor({ group, onChange, inputClass }) {
  const draftId = useRef(0)
  const newChoice = () => ({ draftId: draftId.current++, label: '' })

  if (!group) {
    return (
      <Button type="button" variant="outline" onClick={() => onChange({ label: '', choices: [newChoice()] })}>
        <Plus size={16} className="mr-2" /> Thêm nhóm lựa chọn
      </Button>
    )
  }

  const moveChoice = (index, direction) => {
    const choices = [...group.choices]
    const [choice] = choices.splice(index, 1)
    choices.splice(index + direction, 0, choice)
    onChange({ ...group, choices })
  }

  return (
    <fieldset className="min-w-0 space-y-3 rounded-xl border border-brand-200 dark:border-brand-700 p-3">
      <legend className="px-1 text-sm font-semibold">Nhóm lựa chọn</legend>
      <p className="text-xs text-brand-600 dark:text-brand-300">Khách chọn một mục. Mọi lựa chọn dùng chung giá của món.</p>
      <label className="block space-y-1 text-sm">
        Tên nhóm
        <input className={inputClass} value={group.label} maxLength={100} required onChange={event => onChange({ ...group, label: event.target.value })} />
      </label>
      {group.choices.map((choice, index) => (
        <div key={choice.id ?? choice.draftId} className="flex items-center gap-1">
          <input
            className={`${inputClass} min-w-0 flex-1`}
            aria-label={`Lựa chọn ${index + 1}`}
            value={choice.label}
            maxLength={100}
            required
            onChange={event => onChange({ ...group, choices: group.choices.map((entry, row) => row === index ? { ...entry, label: event.target.value } : entry) })}
          />
          <button type="button" className="p-1.5 disabled:opacity-35" aria-label={`Đưa lựa chọn ${index + 1} lên`} disabled={index === 0} onClick={() => moveChoice(index, -1)}><ChevronUp size={16} /></button>
          <button type="button" className="p-1.5 disabled:opacity-35" aria-label={`Đưa lựa chọn ${index + 1} xuống`} disabled={index === group.choices.length - 1} onClick={() => moveChoice(index, 1)}><ChevronDown size={16} /></button>
          <button type="button" className="p-1.5 text-red-600 disabled:opacity-35" aria-label={`Xóa lựa chọn ${index + 1}`} disabled={group.choices.length === 1} onClick={() => onChange({ ...group, choices: group.choices.filter((_, row) => row !== index) })}><Trash2 size={16} /></button>
        </div>
      ))}
      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="outline" disabled={group.choices.length >= 20} onClick={() => onChange({ ...group, choices: [...group.choices, newChoice()] })}>Thêm lựa chọn</Button>
        <Button type="button" variant="outline" onClick={() => onChange(null)}>Xóa nhóm</Button>
      </div>
    </fieldset>
  )
}
