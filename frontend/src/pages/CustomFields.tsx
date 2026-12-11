import { useState } from 'react'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import type { CustomField } from '../components/CustomFieldsForm'

const ENTITIES: Record<string, string> = {
  CHARACTER: 'Personnages', WEAPON: 'Armes et objets', POWER: 'Pouvoirs', TECHNIQUE: 'Techniques', SPECIALTY: 'Spécialités',
  ORGANIZATION: 'Organisations', PLACE: 'Lieux', PLOTLINE: 'Intrigues',
}
const TYPES: Record<string, string> = { TEXT: 'Texte court', LONG_TEXT: 'Texte long', NUMBER: 'Nombre', CHOICE: 'Choix dans une liste', BOOLEAN: 'Oui / non' }

/** Gestion des champs personnalisés : communs à tous les univers ou propres à l'un d'eux. */
export default function CustomFields() {
  const fields = useApi<CustomField[]>('/api/characters/custom-fields?all=true')
  const universes = useApi<{ id: string; name: string }[]>('/api/catalog/universes')
  const [entity, setEntity] = useState('WEAPON')
  const [label, setLabel] = useState('')
  const [type, setType] = useState('TEXT')
  const [universeId, setUniverseId] = useState('')
  const [options, setOptions] = useState('')
  const [error, setError] = useState<string | null>(null)
  const universeName = (id?: string | null) => (id ? (universes.data ?? []).find((u) => u.id === id)?.name ?? 'Univers supprimé' : 'Tous les univers')
  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); void fields.reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold">Champs personnalisés</h1>
      <p className="text-sm text-stone-500">Ajoutez vos propres champs aux fiches : ils apparaissent dans un encadré « Champs personnalisés » sur chaque personnage, arme, pouvoir, technique, spécialité, organisation, lieu ou intrigue. Un champ peut être commun à tous les univers ou propre à l’un d’eux. Les valeurs d’un champ à choix sont reproposées à chaque nouvelle saisie.</p>
      <form className="card grid gap-3 md:grid-cols-4" onSubmit={(e) => {
        e.preventDefault()
        void run(async () => {
          await post('/api/characters/custom-fields', {
            entity, label, fieldType: type, universeId: universeId || null,
            options: type === 'CHOICE' ? options.split(',').map((o) => o.trim()).filter(Boolean) : [],
          })
          setLabel(''); setOptions('')
        })
      }}>
        <div><label className="label">S’applique à</label>
          <select className="input" value={entity} onChange={(e) => setEntity(e.target.value)}>{Object.entries(ENTITIES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        <div><label className="label">Nom du champ *</label><input className="input" value={label} onChange={(e) => setLabel(e.target.value)} placeholder="Matériau, Poids (kg)…" required /></div>
        <div><label className="label">Type</label>
          <select className="input" value={type} onChange={(e) => setType(e.target.value)}>{Object.entries(TYPES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        <div><label className="label">Univers</label>
          <select className="input" value={universeId} onChange={(e) => setUniverseId(e.target.value)}><option value="">Tous les univers</option>{(universes.data ?? []).map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}</select></div>
        {type === 'CHOICE' && <div className="md:col-span-3"><label className="label">Valeurs proposées (séparées par des virgules, modifiables ensuite à la saisie)</label>
          <input className="input" value={options} onChange={(e) => setOptions(e.target.value)} placeholder="Bronze céleste, Fer Stygien, Or impérial" /></div>}
        <div className="flex items-end"><button className="btn">Créer le champ</button></div>
      </form>
      {error && <p className="text-sm text-red-600">{error}</p>}
      {Object.entries(ENTITIES).map(([k, l]) => {
        const list = (fields.data ?? []).filter((f) => f.entity === k)
        if (list.length === 0) return null
        return (
          <section key={k} className="card">
            <h2 className="mb-2 font-semibold">{l}</h2>
            <ul className="divide-y divide-stone-200 text-sm dark:divide-stone-800">
              {list.map((f) => (
                <li key={f.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                  <div><b>{f.label}</b> <span className="tag">{TYPES[f.fieldType]}</span> <span className="text-stone-500">{universeName(f.universeId)}</span>
                    {f.fieldType === 'CHOICE' && (
                      <div className="mt-1 flex flex-wrap gap-1">{f.options.map((o) => (
                        <span key={o} className="tag">{o} <button className="text-stone-400 hover:text-red-600" title="Retirer de la liste" onClick={() => void run(() => del(`/api/characters/custom-fields/${f.id}/options?value=${encodeURIComponent(o)}`))}>×</button></span>))}
                        <button className="text-xs text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouvelle valeur'); if (v?.trim()) void run(() => post(`/api/characters/custom-fields/${f.id}/options`, { value: v })) }}>+ valeur</button></div>
                    )}</div>
                  <span className="flex gap-3 text-xs">
                    <button className="text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau nom du champ', f.label); if (v?.trim()) void run(() => patch(`/api/characters/custom-fields/${f.id}`, { label: v })) }}>Renommer</button>
                    <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer le champ « ${f.label} » et toutes ses valeurs ?`)) void run(() => del(`/api/characters/custom-fields/${f.id}`)) }}>Supprimer</button>
                  </span>
                </li>
              ))}
            </ul>
          </section>
        )
      })}
      {fields.data && fields.data.length === 0 && <p className="text-stone-500">Aucun champ personnalisé pour l’instant.</p>}
    </div>
  )
}
