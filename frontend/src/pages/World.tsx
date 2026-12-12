import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { when, type CharacterSummary, type NarrativeDate } from '../types'
import CustomFieldsForm from '../components/CustomFieldsForm'
import UniversesPanel from '../components/UniversesPanel'
import SuggestInput from '../components/SuggestInput'
import DateInput, { emptyDate, valueToDate, type DateValue } from '../components/DateInput'

type Place = { id: string; name: string; type?: string; description?: string; parentId?: string; parentName?: string; characterCount: number }
type Plot = {
  id: string; title: string; type: string; status: string; description?: string; start?: NarrativeDate | null; end?: NarrativeDate | null
  members: { characterId: string; name: string; role?: string }[]
}
const PLOT_TYPES: Record<string, string> = { PRINCIPALE: 'Principale', SECONDAIRE: 'Secondaire', PERSONNELLE: 'Personnelle' }
const PLOT_STATUS: Record<string, string> = { EN_COURS: 'En cours', RESOLUE: 'Résolue', ABANDONNEE: 'Abandonnée', SUSPENDUE: 'Suspendue' }

/** Registres des lieux (hiérarchiques) et des intrigues. */
export default function World() {
  return (
    <div className="space-y-8">
      <h1 className="text-2xl font-bold">Lieux et intrigues</h1>
      <Places />
      <Plots />
    </div>
  )
}

function Places() {
  const list = useApi<Place[]>('/api/characters/places')
  const [name, setName] = useState('')
  const [type, setType] = useState('')
  const [parent, setParent] = useState('')
  const [description, setDescription] = useState('')
  const [fieldsFor, setFieldsFor] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); void list.reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <section className="card space-y-3">
      <h2 className="text-lg font-semibold">Lieux</h2>
      <form className="grid gap-3 md:grid-cols-4" onSubmit={(e) => {
        e.preventDefault()
        void run(async () => {
          await post('/api/characters/places', { name, type: type || null, parentId: parent || null, description: description || null })
          setName(''); setType(''); setParent(''); setDescription('')
        })
      }}>
        <div><label className="label">Nom *</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} required /></div>
        <div><label className="label">Type</label><SuggestInput suggest="places.type" value={type} onChange={setType} placeholder="Ville, camp, bâtiment…" /></div>
        <div><label className="label">Situé dans</label>
          <select className="input" value={parent} onChange={(e) => setParent(e.target.value)}><option value="">—</option>{(list.data ?? []).map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}</select></div>
        <div className="flex items-end"><button className="btn">Ajouter</button></div>
        <div className="md:col-span-4"><label className="label">Description</label><input className="input" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      </form>
      {error && <p className="text-sm text-red-600">{error}</p>}
      <ul className="divide-y divide-stone-200 text-sm dark:divide-stone-800">
        {(list.data ?? []).map((p) => (
          <li key={p.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
            <div><b>{p.name}</b> {p.type && <span className="tag">{p.type}</span>}{p.parentName && <span className="text-stone-500"> · dans {p.parentName}</span>}
              <span className="text-stone-500"> · {p.characterCount} personnage(s)</span>{p.description && <span className="block text-stone-500">{p.description}</span>}</div>
            <span className="flex gap-3 text-xs">
              <button className="text-indigo-600 underline" onClick={() => setFieldsFor(fieldsFor === p.id ? null : p.id)}>Univers et champs</button>
              <button className="text-indigo-600 underline" onClick={() => { const n = window.prompt('Nouveau nom', p.name); if (n && n.trim()) void run(() => patch(`/api/characters/places/${p.id}`, { name: n })) }}>Renommer</button>
              <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer « ${p.name} » ?`)) void run(() => del(`/api/characters/places/${p.id}`)) }}>Supprimer</button>
            </span>
            {fieldsFor === p.id && <div className="basis-full space-y-2"><UniversesPanel entity="PLACE" entityId={p.id} /><CustomFieldsForm entity="PLACE" entityId={p.id} /></div>}
          </li>
        ))}
        {(list.data ?? []).length === 0 && <li className="py-2 text-stone-500">Aucun lieu.</li>}
      </ul>
    </section>
  )
}

function Plots() {
  const list = useApi<Plot[]>('/api/characters/plotlines')
  const people = useApi<CharacterSummary[]>('/api/characters')
  const [title, setTitle] = useState('')
  const [type, setType] = useState('SECONDAIRE')
  const [description, setDescription] = useState('')
  const [start, setStart] = useState<DateValue>(emptyDate)
  const [members, setMembers] = useState<string[]>([])
  const [fieldsFor, setFieldsFor] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); void list.reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <section className="card space-y-3">
      <h2 className="text-lg font-semibold">Intrigues</h2>
      <form className="grid gap-3 md:grid-cols-2" onSubmit={(e) => {
        e.preventDefault()
        void run(async () => {
          await post('/api/characters/plotlines', { title, type, description: description || null, start: valueToDate(start), members: members.map((characterId) => ({ characterId })) })
          setTitle(''); setDescription(''); setMembers([]); setStart(emptyDate)
        })
      }}>
        <div><label className="label">Titre *</label><input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required /></div>
        <div><label className="label">Type</label>
          <select className="input" value={type} onChange={(e) => setType(e.target.value)}>{Object.entries(PLOT_TYPES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        <div className="md:col-span-2"><DateInput value={start} onChange={setStart} label="Début (année)" /></div>
        <div className="md:col-span-2"><label className="label">Personnages concernés</label>
          <select className="input h-24" multiple value={members} onChange={(e) => setMembers([...e.target.selectedOptions].map((o) => o.value))}>
            {(people.data ?? []).map((p) => <option key={p.id} value={p.id}>{p.displayName}</option>)}</select></div>
        <div className="md:col-span-2"><label className="label">Description</label><textarea className="input h-16" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
        <div><button className="btn">Ajouter</button></div>
      </form>
      {error && <p className="text-sm text-red-600">{error}</p>}
      <ul className="divide-y divide-stone-200 text-sm dark:divide-stone-800">
        {(list.data ?? []).map((p) => (
          <li key={p.id} className="space-y-1 py-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div><b>{p.title}</b> <span className="tag">{PLOT_TYPES[p.type]}</span>
                <span className="text-stone-500"> {p.start ? `depuis ${when(p.start)}` : ''}{p.end ? ` jusqu’à ${when(p.end)}` : ''}</span></div>
              <span className="flex items-center gap-3 text-xs">
                <select className="input w-32" value={p.status} onChange={(e) => void run(() => patch(`/api/characters/plotlines/${p.id}`, { status: e.target.value }))}>
                  {Object.entries(PLOT_STATUS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
                <button className="text-indigo-600 underline" onClick={() => setFieldsFor(fieldsFor === p.id ? null : p.id)}>Univers et champs</button>
                <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer « ${p.title} » ?`)) void run(() => del(`/api/characters/plotlines/${p.id}`)) }}>Supprimer</button>
              </span>
            </div>
            {p.description && <p className="text-stone-500">{p.description}</p>}
            {fieldsFor === p.id && <div className="space-y-2"><UniversesPanel entity="PLOTLINE" entityId={p.id} /><CustomFieldsForm entity="PLOTLINE" entityId={p.id} /></div>}
            <div className="flex flex-wrap gap-1">{p.members.map((m) => <Link key={m.characterId} className="tag text-indigo-600 underline" to={`/characters/${m.characterId}?tab=bio`}>{m.name}{m.role ? ` (${m.role})` : ''}</Link>)}</div>
          </li>
        ))}
        {(list.data ?? []).length === 0 && <li className="py-2 text-stone-500">Aucune intrigue.</li>}
      </ul>
    </section>
  )
}
