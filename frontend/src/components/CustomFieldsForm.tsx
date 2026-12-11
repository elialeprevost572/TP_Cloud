import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { put } from '../api'
import { useApi } from '../hooks'
import SuggestInput from './SuggestInput'

export type CustomField = { id: string; universeId?: string | null; entity: string; key: string; label: string; fieldType: 'TEXT' | 'LONG_TEXT' | 'NUMBER' | 'CHOICE' | 'BOOLEAN'; options: string[] }
const NEW_VALUE = '__new__'

/**
 * Champs personnalisés d'un élément (personnage, arme, pouvoir…). Les champs communs sont toujours proposés ; ceux d'un univers
 * s'ajoutent quand on choisit cet univers. Les valeurs d'un champ à choix s'enrichissent à la saisie et sont reproposées ensuite.
 */
export default function CustomFieldsForm({ entity, entityId, onSaved }: { entity: string; entityId: string; onSaved?: () => void }) {
  const [universeId, setUniverseId] = useState(() => localStorage.getItem('lum.cf.universe') ?? '')
  const universes = useApi<{ id: string; name: string }[]>('/api/catalog/universes')
  const defs = useApi<CustomField[]>(`/api/characters/custom-fields?entity=${entity}${universeId ? `&universeId=${universeId}` : ''}`, [entity, universeId])
  const saved = useApi<Record<string, string>>(`/api/characters/custom-fields/values?entity=${entity}&entityId=${entityId}`, [entity, entityId])
  const [values, setValues] = useState<Record<string, string>>({})
  const [extraOptions, setExtraOptions] = useState<Record<string, string[]>>({})
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => { setValues(saved.data ?? {}); setExtraOptions({}) }, [saved.data])

  const fields = defs.data ?? []
  const set = (id: string, v: string) => { setValues((x) => ({ ...x, [id]: v })); setMessage(null) }
  const save = async () => {
    setError(null)
    setMessage(null)
    try {
      const body: Record<string, string> = {}
      for (const f of fields) body[f.id] = values[f.id] ?? ''
      await put('/api/characters/custom-fields/values', { entity, entityId, values: body })
      setMessage('Enregistré')
      void saved.reload()
      void defs.reload()
      onSaved?.()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return (
    <section className="card space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-semibold">Champs personnalisés</h3>
        <div className="flex items-center gap-2 text-xs">
          <label className="text-stone-500" htmlFor={`cf-universe-${entity}`}>Univers</label>
          <select id={`cf-universe-${entity}`} className="input w-48" value={universeId} onChange={(e) => { setUniverseId(e.target.value); localStorage.setItem('lum.cf.universe', e.target.value) }}>
            <option value="">Champs communs seulement</option>
            {(universes.data ?? []).map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}
          </select>
        </div>
      </div>
      {fields.length === 0 && <p className="text-sm text-stone-500">Aucun champ défini. <Link className="text-indigo-600 underline" to="/custom-fields">Créer des champs personnalisés</Link></p>}
      <div className="grid gap-3 md:grid-cols-2">
        {fields.map((f) => {
          const v = values[f.id] ?? ''
          const options = [...new Set([...f.options, ...(extraOptions[f.id] ?? []), ...(v && f.fieldType === 'CHOICE' ? [v] : [])])]
          return (
            <div key={f.id} className={f.fieldType === 'LONG_TEXT' ? 'md:col-span-2' : ''}>
              <label className="label">{f.label}{f.universeId ? ' · univers' : ''}</label>
              {f.fieldType === 'LONG_TEXT' ? <textarea className="input h-20" value={v} onChange={(e) => set(f.id, e.target.value)} />
                : f.fieldType === 'NUMBER' ? <input className="input" type="number" step="any" value={v} onChange={(e) => set(f.id, e.target.value)} />
                : f.fieldType === 'BOOLEAN' ? (
                  <select className="input" value={v} onChange={(e) => set(f.id, e.target.value)}><option value="">—</option><option value="true">Oui</option><option value="false">Non</option></select>
                ) : f.fieldType === 'CHOICE' ? (
                  <select className="input" value={v} onChange={(e) => {
                    if (e.target.value !== NEW_VALUE) { set(f.id, e.target.value); return }
                    const n = window.prompt(`Nouvelle valeur pour « ${f.label} »`)?.trim()
                    if (n) { setExtraOptions((x) => ({ ...x, [f.id]: [...(x[f.id] ?? []), n] })); set(f.id, n) }
                  }}>
                    <option value="">—</option>{options.map((o) => <option key={o} value={o}>{o}</option>)}<option value={NEW_VALUE}>+ Nouvelle valeur…</option>
                  </select>
                ) : <SuggestInput suggest={`custom:${f.id}`} value={v} onChange={(x) => set(f.id, x)} />}
            </div>
          )
        })}
      </div>
      {fields.length > 0 && (
        <div className="flex items-center gap-3"><button className="btn" onClick={() => void save()}>Enregistrer les champs</button>
          {message && <span className="text-sm text-green-700">{message}</span>}{error && <span className="text-sm text-red-600">{error}</span>}</div>
      )}
    </section>
  )
}
