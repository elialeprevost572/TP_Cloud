import { useContext, useState } from 'react'
import { CharacterBooks, createMomentName, lastBook, rememberBook, useAllBooks, useMoments, useYearMoments } from '../moments'
import type { NarrativeDate } from '../types'

/**
 * Date narrative partielle : d'abord le tome, puis l'année et, si on le souhaite, un moment de l'année de ce tome.
 * `book` : identifiant du tome (vide = sans tome ; absent = dernier tome utilisé). `moment` est le nom du moment (vide = toute l'année).
 * `placeAfter` / `atStart` ne servent que quand le moment n'a pas encore de place dans cette année du tome : il se place alors après
 * un autre moment de la même année, au début, ou à la fin par défaut.
 */
export type DateValue = { year: string; moment: string; book?: string; placeAfter?: string; atStart?: boolean }
export const emptyDate: DateValue = { year: '', moment: '' }
const NEW = '__new__'
const END = ''
const START = '__start__'

/** Tome effectif d'une valeur de formulaire. */
export const bookOf = (v: DateValue) => v.book ?? lastBook()

/** Date reçue de l'API → valeur de formulaire (le tome d'origine est conservé tel quel). */
export function dateToValue(d?: (NarrativeDate & { bookId?: string | null }) | null): DateValue {
  if (!d) return emptyDate
  return { year: String(d.year), moment: d.label ?? '', book: d.bookId ?? '' }
}

/** Valeur de formulaire → date pour l'API (null tant que l'année manque). */
export function valueToDate(v: DateValue): { year: number; label: string | null; ordinal: null; bookId?: string; placeAfter?: string; atStart?: boolean } | null {
  if (v.year.trim() === '') return null
  const label = v.moment.trim() || null
  const book = bookOf(v)
  return { year: Number(v.year), label, ordinal: null, ...(book ? { bookId: book } : {}), ...(label && v.atStart ? { atStart: true } : {}), ...(label && v.placeAfter ? { placeAfter: v.placeAfter } : {}) }
}

export default function DateInput({ value, onChange, required = false, label = 'Année narrative', fixedBook }: {
  value: DateValue; onChange: (v: DateValue) => void; required?: boolean; label?: string
  /** Tome imposé (date d'un chapitre) : le choix du tome est masqué. */
  fixedBook?: string
}) {
  const allBooks = useAllBooks()
  const wanted = fixedBook ?? bookOf(value)
  // Un tome mémorisé qui n'existe plus n'est pas proposé
  const book = wanted && allBooks.length > 0 && !allBooks.some((b) => b.id === wanted) ? '' : wanted
  const mine = useContext(CharacterBooks)
  const moments = useMoments(book || undefined)
  const yearRows = useYearMoments(value.year, book || undefined)
  const [creating, setCreating] = useState(false)
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const placedHere = yearRows.some((r) => r.label.toLowerCase() === value.moment.toLowerCase())
  const known = moments.some((m) => m.label === value.moment)
  const placement = value.atStart ? START : value.placeAfter ?? END
  const myBooks = allBooks.filter((b) => mine.includes(b.id))
  const otherBooks = allBooks.filter((b) => !mine.includes(b.id))
  const title = (b: { title: string; volumeNumber?: number }) => `${b.volumeNumber ? `${b.volumeNumber}. ` : ''}${b.title}`

  const create = async () => {
    setError(null)
    try {
      const m = await createMomentName(name.trim(), book || undefined)
      onChange({ ...value, book, moment: m.label, placeAfter: undefined, atStart: false })
      setCreating(false)
      setName('')
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap gap-2">
        {fixedBook === undefined && (
          <div className="min-w-44 flex-1"><label className="label">Tome *</label>
            <select className="input" value={book} onChange={(e) => {
              rememberBook(e.target.value)
              setCreating(false)
              onChange({ ...value, book: e.target.value, moment: '', placeAfter: undefined, atStart: false })
            }}>
              <option value="">Sans tome (échelle globale)</option>
              {myBooks.length > 0 && <optgroup label="Tomes du personnage">{myBooks.map((b) => <option key={b.id} value={b.id}>{title(b)}</option>)}</optgroup>}
              {otherBooks.length > 0 && <optgroup label={myBooks.length > 0 ? 'Autres tomes' : 'Tomes'}>{otherBooks.map((b) => <option key={b.id} value={b.id}>{title(b)}</option>)}</optgroup>}
            </select></div>
        )}
        <div className="w-28"><label className="label">{label}{required ? ' *' : ''}</label>
          <input className="input" type="number" value={value.year} onChange={(e) => onChange({ ...value, book, year: e.target.value, placeAfter: undefined, atStart: false })} required={required} /></div>
        <div className="min-w-48 flex-1"><label className="label">Moment de l’année</label>
          <select className="input" value={creating ? NEW : value.moment} onChange={(e) => {
            if (e.target.value === NEW) { setCreating(true); return }
            setCreating(false)
            onChange({ ...value, book, moment: e.target.value, placeAfter: undefined, atStart: false })
          }}>
            <option value="">Toute l’année</option>
            {moments.map((m) => <option key={m.id} value={m.label}>{m.label}</option>)}
            {value.moment && !known && <option value={value.moment}>{value.moment}</option>}
            <option value={NEW}>+ Nouveau moment…</option>
          </select></div>
      </div>
      {creating && (
        <div className="grid gap-2 rounded-md border border-indigo-200 bg-indigo-50/60 p-3 md:grid-cols-[1fr_auto] dark:border-indigo-900 dark:bg-indigo-950/40">
          <div><label className="label">Nom du moment (propre à ce tome)</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Arrivée au camp" /></div>
          <div className="flex items-end gap-2">
            <button type="button" className="btn" disabled={!name.trim()} onClick={() => void create()}>Créer</button>
            <button type="button" className="btn-ghost" onClick={() => { setCreating(false); setError(null) }}>Annuler</button>
          </div>
          {error && <p className="text-sm text-red-600 md:col-span-2">{error}</p>}
          <p className="text-xs text-stone-500 md:col-span-2">Le nom n’existe que dans ce tome. Sa place dans l’année se choisit juste après, pour l’année concernée.</p>
        </div>
      )}
      {value.moment && value.year && !placedHere && (
        <div className="flex flex-wrap items-center gap-2 rounded-md border border-amber-200 bg-amber-50/70 p-2 text-sm dark:border-amber-900 dark:bg-amber-950/40">
          <span>« {value.moment} » n’a pas encore de place en {value.year}{book ? ' dans ce tome' : ''}. Le placer :</span>
          <select className="input w-full sm:w-72" value={placement} onChange={(e) => {
            const v = e.target.value
            onChange({ ...value, book, atStart: v === START, placeAfter: v === START || v === END ? undefined : v })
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
