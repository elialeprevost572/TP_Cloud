import { useState, type ReactNode } from 'react'
import { del, patch, post } from '../api'
import { STATUS_LABEL, VALIDATION_STATUSES, type DatedRow } from '../types'
import SuggestInput from './SuggestInput'
import DateInput, { dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

export type CField = {
  key: string; label: string; type?: 'text' | 'textarea' | 'number' | 'select' | 'date'
  options?: { value: string; label: string }[]; required?: boolean; placeholder?: string; wide?: boolean; suggest?: string
}

/**
 * Liste de lignes datées d'un personnage (traits, apparence, évolution, citations…) avec ajout, correction et suppression.
 * `base` est l'adresse de la ressource ; les cases vides sont envoyées à null (donc effacées à la correction).
 */
export default function ChildList({ title, hint, base, items, fields, describe, defaults, noun, onChange, readonly }: {
  title: string; hint?: string; base: string; items: DatedRow[]; fields: CField[]; describe: (row: DatedRow) => ReactNode
  defaults?: Record<string, unknown>; noun: string; onChange: () => void; readonly?: boolean
}) {
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); setEditing(null); onChange() } catch (e) { setError((e as Error).message) }
  }
  return (
    <section className="card space-y-3">
      <div className="flex items-baseline justify-between">
        <h3 className="font-semibold">{title}</h3>
        {!readonly && <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter</button>}
      </div>
      {hint && <p className="text-xs text-stone-500">{hint}</p>}
      {error && <p className="text-sm text-red-600">{error}</p>}
      {editing === 'new' && <ChildForm fields={fields} onCancel={() => setEditing(null)} onSave={(b) => run(() => post(base, { ...defaults, ...b }))} />}
      <ul className="space-y-2 text-sm">
        {items.map((row) => (
          <li key={row.id}>
            {editing === row.id ? (
              <ChildForm fields={fields} initial={row} onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`${base}/${row.id}`, b))} />
            ) : (
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>{describe(row)}{row.validationStatus && row.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[row.validationStatus]}</span>}</div>
                {!readonly && (
                  <span className="flex gap-3 text-xs">
                    <button className="text-indigo-600 underline" onClick={() => setEditing(row.id)}>Modifier</button>
                    <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer ${noun} ?`)) void run(() => del(`${base}/${row.id}`)) }}>Supprimer</button>
                  </span>
                )}
              </div>
            )}
          </li>
        ))}
        {items.length === 0 && <li className="text-stone-500">Aucun élément.</li>}
      </ul>
    </section>
  )
}

function ChildForm({ fields, initial, onSave, onCancel }: {
  fields: CField[]; initial?: DatedRow; onSave: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void
}) {
  const [values, setValues] = useState<Record<string, string | DateValue>>(() => Object.fromEntries(fields.map((f) => [
    f.key, f.type === 'date' ? (initial?.[f.key] ? dateToValue(initial[f.key] as never) : emptyDate) : String(initial?.[f.key] ?? ''),
  ])))
  const [status, setStatus] = useState(initial?.validationStatus ?? 'CONFIRME')
  const set = (k: string, v: string | DateValue) => setValues({ ...values, [k]: v })
  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      const body: Record<string, unknown> = { status }
      for (const f of fields) {
        const v = values[f.key]
        if (f.type === 'date') body[f.key] = valueToDate(v as DateValue)
        else if (f.type === 'number') body[f.key] = (v as string).trim() === '' ? null : Number(v)
        else body[f.key] = (v as string).trim() === '' ? null : (v as string).trim()
      }
      void onSave(body)
    }}>
      {fields.map((f) => f.type === 'date' ? (
        <div key={f.key} className="md:col-span-2"><DateInput label={f.label} value={values[f.key] as DateValue} onChange={(v) => set(f.key, v)} required={f.required} /></div>
      ) : (
        <div key={f.key} className={f.type === 'textarea' || f.wide ? 'md:col-span-2' : ''}>
          <label className="label">{f.label}{f.required ? ' *' : ''}</label>
          {f.type === 'textarea' ? <textarea className="input h-20" value={values[f.key] as string} required={f.required} onChange={(e) => set(f.key, e.target.value)} placeholder={f.placeholder} />
            : f.type === 'select' ? (
              <select className="input" value={values[f.key] as string} required={f.required} onChange={(e) => set(f.key, e.target.value)}>
                {!f.required && <option value="">—</option>}{f.options?.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}</select>
            ) : f.suggest && f.type !== 'number' ? <SuggestInput suggest={f.suggest} value={values[f.key] as string} required={f.required} onChange={(v) => set(f.key, v)} placeholder={f.placeholder} />
            : <input className="input" type={f.type === 'number' ? 'number' : 'text'} value={values[f.key] as string} required={f.required} onChange={(e) => set(f.key, e.target.value)} placeholder={f.placeholder} />}
        </div>
      ))}
      <div><label className="label">Validation</label>
        <select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
      <div className="flex items-end gap-2 md:col-span-2"><button className="btn">Enregistrer</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}
