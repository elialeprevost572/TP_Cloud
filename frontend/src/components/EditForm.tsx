import { useState } from 'react'
import SuggestInput from './SuggestInput'

export type Field = {
  key: string
  label: string
  type?: 'text' | 'textarea' | 'number' | 'select'
  options?: { value: string; label: string }[]
  required?: boolean
  placeholder?: string
  /** Clé de suggestions (« weapons.material ») : propose les valeurs déjà saisies. */
  suggest?: string
}

/**
 * Formulaire d'édition générique. Seuls les champs modifiés sont envoyés ; un champ vidé est envoyé à null
 * (le service remet alors la valeur à vide). Les erreurs du service (409, 400…) s'affichent sous le formulaire.
 */
export default function EditForm({ fields, initial, onSave, onCancel, submitLabel = 'Enregistrer' }: {
  fields: Field[]
  initial: Record<string, string | number | null | undefined>
  onSave: (changes: Record<string, string | number | null>) => Promise<void>
  onCancel: () => void
  submitLabel?: string
}) {
  const start = Object.fromEntries(fields.map((f) => [f.key, initial[f.key] == null ? '' : String(initial[f.key])]))
  const [values, setValues] = useState<Record<string, string>>(start)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    const changes: Record<string, string | number | null> = {}
    for (const f of fields) {
      if (values[f.key] === start[f.key]) continue
      const v = values[f.key].trim()
      changes[f.key] = v === '' ? null : f.type === 'number' ? Number(v) : v
    }
    if (Object.keys(changes).length === 0) { onCancel(); return }
    setBusy(true)
    try {
      await onSave(changes)
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="card grid gap-3 md:grid-cols-2">
      {fields.map((f) => (
        <div key={f.key} className={f.type === 'textarea' ? 'md:col-span-2' : ''}>
          <label className="label">{f.label}{f.required ? ' *' : ''}</label>
          {f.type === 'textarea' ? (
            <textarea className="input h-24" value={values[f.key]} placeholder={f.placeholder} required={f.required}
              onChange={(e) => setValues({ ...values, [f.key]: e.target.value })} />
          ) : f.type === 'select' ? (
            <select className="input" value={values[f.key]} required={f.required} onChange={(e) => setValues({ ...values, [f.key]: e.target.value })}>
              {!f.required && <option value="">—</option>}
              {(f.options ?? []).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          ) : f.suggest && f.type !== 'number' ? (
            <SuggestInput suggest={f.suggest} value={values[f.key]} placeholder={f.placeholder} required={f.required} onChange={(v) => setValues({ ...values, [f.key]: v })} />
          ) : (
            <input className="input" type={f.type === 'number' ? 'number' : 'text'} value={values[f.key]} placeholder={f.placeholder}
              required={f.required} onChange={(e) => setValues({ ...values, [f.key]: e.target.value })} />
          )}
        </div>
      ))}
      <div className="flex items-center gap-2 md:col-span-2">
        <button className="btn" disabled={busy}>{submitLabel}</button>
        <button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </form>
  )
}
