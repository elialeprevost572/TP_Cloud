import { useState } from 'react'
import { post, put } from '../api'
import { useApi } from '../hooks'
import { configure, extrasAsFields, useFormConfig, type FormCtx } from '../useFormConfig'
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
  /** Liste à laquelle on peut ajouter une valeur à la saisie (« + Nouvelle valeur… »). */
  addable?: boolean
  /** Champ supplémentaire à choix : identifiant du champ (la nouvelle valeur rejoint sa liste à l'enregistrement). */
  extraId?: string
}

/** Formulaire personnalisable : `entity` et le contexte permettent d'appliquer champs masqués, noms, listes et champs supplémentaires. */
export type FormBinding = { entity: string; ctx: FormCtx; /** false : les champs supplémentaires sont affichés ailleurs */ extras?: boolean }

type Values = Record<string, string | number | null | undefined>
type Props = {
  fields: Field[]
  initial: Values
  /** Retourne l'identifiant de l'élément créé (pour y attacher les champs supplémentaires). */
  onSave: (changes: Record<string, string | number | null>) => Promise<string | void>
  onCancel: () => void
  submitLabel?: string
  form?: FormBinding
}

const NEW_VALUE = '__new__'

/**
 * Formulaire d'édition générique. Seuls les champs modifiés sont envoyés ; un champ vidé est envoyé à null
 * (le service remet alors la valeur à vide). Les erreurs du service (409, 400…) s'affichent sous le formulaire.
 * Avec `form`, les réglages du formulaire (par univers, série ou tome) s'appliquent.
 */
export default function EditForm(props: Props) {
  const { form } = props
  const config = useFormConfig(form?.entity ?? null, form?.ctx ?? {})
  const withExtras = !!form && form.extras !== false
  const saved = useApiValues(withExtras && form?.ctx.entityId ? { entity: form.entity, entityId: form.ctx.entityId } : null)
  if (form && !config.cfg && !config.error) return <p className="card text-sm text-stone-500">Chargement du formulaire…</p>
  if (withExtras && saved.loading) return <p className="card text-sm text-stone-500">Chargement du formulaire…</p>
  const fields = [...configure(props.fields, config.cfg), ...(withExtras && config.cfg ? extrasAsFields(config.cfg.extras) : [])]
  const initial: Values = { ...props.initial }
  for (const [id, v] of Object.entries(saved.values)) initial[`cf:${id}`] = v
  return <FormBody {...props} fields={fields} initial={initial} />
}

/** Valeurs enregistrées des champs supplémentaires d'un élément. */
function useApiValues(target: { entity: string; entityId: string } | null) {
  const r = useApi<Record<string, string>>(target ? `/api/characters/custom-fields/values?entity=${target.entity}&entityId=${target.entityId}` : null)
  return { loading: !!target && !r.data && !r.error, values: r.data ?? {} }
}

function FormBody({ fields, initial, onSave, onCancel, submitLabel = 'Enregistrer', form }: Props) {
  const start = Object.fromEntries(fields.map((f) => [f.key, initial[f.key] == null ? '' : String(initial[f.key])]))
  const [values, setValues] = useState<Record<string, string>>(start)
  const [added, setAdded] = useState<Record<string, string[]>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const set = (key: string, v: string) => setValues((x) => ({ ...x, [key]: v }))

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    const changes: Record<string, string | number | null> = {}
    const extra: Record<string, string> = {}
    for (const f of fields) {
      if (values[f.key] === start[f.key]) continue
      const v = values[f.key].trim()
      if (f.key.startsWith('cf:')) extra[f.key.slice(3)] = v
      else changes[f.key] = v === '' ? null : f.type === 'number' ? Number(v) : v
    }
    const hasExtra = Object.keys(extra).length > 0
    if (Object.keys(changes).length === 0 && !hasExtra) { onCancel(); return }
    setBusy(true)
    try {
      const entityId = form?.ctx.entityId
      // Élément existant : valeurs supplémentaires d'abord (la sauvegarde principale ferme en général le formulaire)
      if (hasExtra && form && entityId) await put('/api/characters/custom-fields/values', { entity: form.entity, entityId, values: extra })
      let id: string | void = entityId
      if (Object.keys(changes).length > 0 || !entityId) id = await onSave(changes)
      else onCancel()
      if (hasExtra && form && !entityId) {
        if (!id) throw new Error('Élément créé, mais ses champs supplémentaires n’ont pas pu être enregistrés : rouvrez-le pour les remplir.')
        await put('/api/characters/custom-fields/values', { entity: form.entity, entityId: id, values: extra })
      }
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  const choose = async (f: Field, picked: string) => {
    if (picked !== NEW_VALUE) { set(f.key, picked); return }
    const n = window.prompt(`Nouvelle valeur pour « ${f.label} »`)?.trim()
    if (!n) return
    setAdded((a) => ({ ...a, [f.key]: [...(a[f.key] ?? []), n] }))
    set(f.key, n)
    // Un champ existant retient la valeur dans sa liste dès maintenant ; un champ supplémentaire la retient à l'enregistrement.
    if (form && !f.extraId && !f.key.startsWith('cf:')) {
      try { await post(`/api/characters/forms/${form.entity}/options`, { fieldKey: f.key, value: n, entityId: form.ctx.entityId, universeId: form.ctx.universeId, seriesId: form.ctx.seriesId, bookId: form.ctx.bookId }) }
      catch (err) { setError((err as Error).message) }
    }
  }

  return (
    <form onSubmit={submit} className="card grid gap-3 md:grid-cols-2">
      {fields.map((f) => (
        <div key={f.key} className={f.type === 'textarea' ? 'md:col-span-2' : ''}>
          <label className="label">{f.label}{f.required ? ' *' : ''}{f.key.startsWith('cf:') && <span className="ml-1 font-normal text-stone-400">(champ ajouté)</span>}</label>
          {f.type === 'textarea' ? (
            <textarea className="input h-24" value={values[f.key]} placeholder={f.placeholder} required={f.required} onChange={(e) => set(f.key, e.target.value)} />
          ) : f.type === 'select' ? (
            <select className="input" value={values[f.key]} required={f.required} onChange={(e) => void choose(f, e.target.value)}>
              {!f.required && <option value="">—</option>}
              {[...(f.options ?? []), ...(added[f.key] ?? []).map((v) => ({ value: v, label: v })),
                ...(values[f.key] && !(f.options ?? []).some((o) => o.value === values[f.key]) && !(added[f.key] ?? []).includes(values[f.key]) ? [{ value: values[f.key], label: values[f.key] }] : [])]
                .map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
              {f.addable && <option value={NEW_VALUE}>+ Nouvelle valeur…</option>}
            </select>
          ) : f.suggest && f.type !== 'number' ? (
            <SuggestInput suggest={f.suggest} value={values[f.key]} placeholder={f.placeholder} required={f.required} onChange={(v) => set(f.key, v)} />
          ) : (
            <input className="input" type={f.type === 'number' ? 'number' : 'text'} step={f.type === 'number' ? 'any' : undefined} value={values[f.key]} placeholder={f.placeholder}
              required={f.required} onChange={(e) => set(f.key, e.target.value)} />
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
