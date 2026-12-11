import { MOMENTS, type NarrativeDate } from '../types'

/** Date narrative partielle saisie par l'utilisateur : une année, un moment connu ou libre. Jamais de jour inventé. */
export type DateValue = { year: string; moment: string; label: string; ordinal: string }
export const emptyDate: DateValue = { year: '', moment: '9999', label: '', ordinal: '' }
const CUSTOM = 'custom'

/** Date reçue de l'API → valeur de formulaire. L'ordre dans l'année se déduit de la clé de tri (année × 10 000 + ordre). */
export function dateToValue(d?: (NarrativeDate & { sortKey?: number }) | null): DateValue {
  if (!d) return emptyDate
  const label = d.label ?? ''
  if (!label) return { year: String(d.year), moment: '9999', label: '', ordinal: '' }
  const known = MOMENTS.find((m) => m.ordinal !== 9999 && m.label === label)
  if (known) return { year: String(d.year), moment: String(known.ordinal), label: '', ordinal: '' }
  return { year: String(d.year), moment: CUSTOM, label, ordinal: d.sortKey != null ? String(d.sortKey % 10000) : '' }
}

/** Valeur de formulaire → date pour l'API (null tant que l'année manque). */
export function valueToDate(v: DateValue): { year: number; label: string | null; ordinal: number | null } | null {
  if (v.year.trim() === '') return null
  const year = Number(v.year)
  if (v.moment === CUSTOM) return { year, label: v.label.trim() || null, ordinal: v.ordinal.trim() === '' ? null : Number(v.ordinal) }
  const m = MOMENTS.find((x) => String(x.ordinal) === v.moment)
  return !m || m.ordinal === 9999 ? { year, label: null, ordinal: null } : { year, label: m.label, ordinal: m.ordinal }
}

export default function DateInput({ value, onChange, required = false, label = 'Année narrative' }: {
  value: DateValue; onChange: (v: DateValue) => void; required?: boolean; label?: string
}) {
  const set = (patch: Partial<DateValue>) => onChange({ ...value, ...patch })
  return (
    <div className="flex flex-wrap gap-2">
      <div className="w-28"><label className="label">{label}{required ? ' *' : ''}</label>
        <input className="input" type="number" value={value.year} onChange={(e) => set({ year: e.target.value })} required={required} /></div>
      <div className="min-w-40 flex-1"><label className="label">Moment</label>
        <select className="input" value={value.moment} onChange={(e) => set({ moment: e.target.value })}>
          {MOMENTS.map((m) => <option key={m.ordinal} value={m.ordinal}>{m.label}</option>)}
          <option value={CUSTOM}>Autre moment…</option>
        </select></div>
      {value.moment === CUSTOM && (
        <>
          <div className="min-w-40 flex-1"><label className="label">Nom du moment</label>
            <input className="input" value={value.label} onChange={(e) => set({ label: e.target.value })} placeholder="Avant la bataille" /></div>
          <div className="w-32"><label className="label">Ordre (0–9998)</label>
            <input className="input" type="number" min={0} max={9998} value={value.ordinal} onChange={(e) => set({ ordinal: e.target.value })} placeholder="450" title="Place du moment dans l'année : plus petit = plus tôt" /></div>
        </>
      )}
    </div>
  )
}
