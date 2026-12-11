import { useState } from 'react'
import { createMomentName, useMoments, useYearMoments } from '../moments'
import type { NarrativeDate } from '../types'

/**
 * Date narrative partielle saisie par l'utilisateur : une année et, si on le souhaite, un moment de l'année.
 * `moment` est le nom du moment (vide = toute l'année). `placeAfter` / `atStart` ne servent que quand le moment n'a pas encore
 * de place dans cette année : il se place alors après un autre moment de la même année, au début, ou à la fin par défaut.
 */
export type DateValue = { year: string; moment: string; placeAfter?: string; atStart?: boolean }
export const emptyDate: DateValue = { year: '', moment: '' }
const NEW = '__new__'
const END = ''
const START = '__start__'

/** Date reçue de l'API → valeur de formulaire. */
export function dateToValue(d?: NarrativeDate | null): DateValue {
  if (!d) return emptyDate
  return { year: String(d.year), moment: d.label ?? '' }
}

/** Valeur de formulaire → date pour l'API (null tant que l'année manque). */
export function valueToDate(v: DateValue): { year: number; label: string | null; ordinal: null; placeAfter?: string; atStart?: boolean } | null {
  if (v.year.trim() === '') return null
  const label = v.moment.trim() || null
  return { year: Number(v.year), label, ordinal: null, ...(label && v.atStart ? { atStart: true } : {}), ...(label && v.placeAfter ? { placeAfter: v.placeAfter } : {}) }
}

export default function DateInput({ value, onChange, required = false, label = 'Année narrative' }: {
  value: DateValue; onChange: (v: DateValue) => void; required?: boolean; label?: string
}) {
  const moments = useMoments()
  const yearRows = useYearMoments(value.year)
  const [creating, setCreating] = useState(false)
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const placedHere = yearRows.some((r) => r.label.toLowerCase() === value.moment.toLowerCase())
  const known = moments.some((m) => m.label === value.moment)
  // Choix de la place : « à la fin » par défaut, ou au début, ou juste après un moment déjà placé cette année-là
  const placement = value.atStart ? START : value.placeAfter ?? END
  const create = async () => {
    setError(null)
    try {
      const m = await createMomentName(name.trim())
      onChange({ ...value, moment: m.label, placeAfter: undefined, atStart: false })
      setCreating(false)
      setName('')
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap gap-2">
        <div className="w-28"><label className="label">{label}{required ? ' *' : ''}</label>
          <input className="input" type="number" value={value.year} onChange={(e) => onChange({ ...value, year: e.target.value, placeAfter: undefined, atStart: false })} required={required} /></div>
        <div className="min-w-48 flex-1"><label className="label">Moment de l’année</label>
          <select className="input" value={creating ? NEW : value.moment} onChange={(e) => {
            if (e.target.value === NEW) { setCreating(true); return }
            setCreating(false)
            onChange({ ...value, moment: e.target.value, placeAfter: undefined, atStart: false })
          }}>
            <option value="">Toute l’année</option>
            {moments.map((m) => <option key={m.id} value={m.label}>{m.label}</option>)}
            {value.moment && !known && <option value={value.moment}>{value.moment}</option>}
            <option value={NEW}>+ Nouveau moment…</option>
          </select></div>
      </div>
      {creating && (
        <div className="grid gap-2 rounded-md border border-indigo-200 bg-indigo-50/60 p-3 md:grid-cols-[1fr_auto] dark:border-indigo-900 dark:bg-indigo-950/40">
          <div><label className="label">Nom du moment</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Arrivée au camp" /></div>
          <div className="flex items-end gap-2">
            <button type="button" className="btn" disabled={!name.trim()} onClick={() => void create()}>Créer</button>
            <button type="button" className="btn-ghost" onClick={() => { setCreating(false); setError(null) }}>Annuler</button>
          </div>
          {error && <p className="text-sm text-red-600 md:col-span-2">{error}</p>}
          <p className="text-xs text-stone-500 md:col-span-2">Le nom est ensuite proposé partout. Sa place dans l’année se choisit juste après, pour l’année concernée : le même moment peut venir à des moments différents d’une année à l’autre.</p>
        </div>
      )}
      {value.moment && value.year && !placedHere && (
        <div className="flex flex-wrap items-center gap-2 rounded-md border border-amber-200 bg-amber-50/70 p-2 text-sm dark:border-amber-900 dark:bg-amber-950/40">
          <span>« {value.moment} » n’a pas encore de place en {value.year}. Le placer :</span>
          <select className="input w-72" value={placement} onChange={(e) => {
            const v = e.target.value
            onChange({ ...value, atStart: v === START, placeAfter: v === START || v === END ? undefined : v })
          }}>
            <option value={END}>à la fin de {value.year}</option>
            <option value={START}>au tout début de {value.year}</option>
            {yearRows.map((r) => <option key={r.id} value={r.label}>juste après « {r.label} »</option>)}
          </select>
        </div>
      )}
    </div>
  )
}
