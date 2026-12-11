import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { post } from '../api'
import { useApi } from '../hooks'
import NamesEditor, { displayOf, type NameRow } from '../components/NamesEditor'
import { IMPORTANCE_LABELS, type Book, type CharacterDetail, type Series } from '../types'

const ALIAS_CATEGORIES = [['SURNOM', 'Surnom'], ['NOM_DE_CODE', 'Nom de code'], ['TITRE', 'Titre'], ['ALIAS', 'Autre alias']]

/** Création complète d'un personnage : noms, surnoms, identité et rattachement à plusieurs livres en une seule fois. */
export default function CharacterNew() {
  const nav = useNavigate()
  const books = useApi<Book[]>('/api/catalog/books')
  const series = useApi<Series[]>('/api/catalog/series')
  const [names, setNames] = useState<NameRow[]>([{ kind: 'PRENOM', value: '' }, { kind: 'NOM', value: '' }])
  const [aliases, setAliases] = useState<{ value: string; category: string }[]>([])
  const [form, setForm] = useState({ gender: '', species: '', origin: '', birthYear: '', importance: '0', description: '', familyNote: '' })
  const [linked, setLinked] = useState<Set<string>>(new Set())
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const field = (k: keyof typeof form) => ({ value: form[k], onChange: (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) => setForm({ ...form, [k]: e.target.value }) })
  const emptyToNull = (v: string) => (v.trim() === '' ? null : v.trim())

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const created = await post<CharacterDetail>('/api/characters', {
        names: names.filter((n) => n.value.trim()),
        aliases: aliases.filter((a) => a.value.trim()),
        gender: emptyToNull(form.gender), species: emptyToNull(form.species), origin: emptyToNull(form.origin),
        birthYear: form.birthYear.trim() ? Number(form.birthYear) : null, importance: Number(form.importance),
        description: emptyToNull(form.description), familyNote: emptyToNull(form.familyNote),
        books: (books.data ?? []).filter((b) => linked.has(b.id)).map((b) => ({ bookId: b.id, seriesId: b.seriesId ?? null })),
      })
      nav(`/characters/${created.id}`)
    } catch (err) {
      setError((err as Error).message)
      setBusy(false)
    }
  }

  const seriesTitle = (id?: string) => series.data?.find((s) => s.id === id)?.title ?? 'Livres indépendants'
  const groups = new Map<string, Book[]>()
  for (const b of books.data ?? []) groups.set(seriesTitle(b.seriesId), [...(groups.get(seriesTitle(b.seriesId)) ?? []), b])

  return (
    <form onSubmit={submit} className="max-w-3xl space-y-6">
      <nav className="text-sm text-stone-500"><Link to="/characters" className="underline">Personnages</Link> › Nouveau personnage</nav>
      <h1 className="text-2xl font-bold">Nouveau personnage</h1>

      <section className="card space-y-3">
        <h2 className="font-semibold">Noms</h2>
        <NamesEditor rows={names} onChange={setNames} />
        <p className="text-xs text-stone-500">Chaque prénom et chaque nom devient un alias : le texte des chapitres sera analysé avec eux.</p>
      </section>

      <section className="card space-y-3">
        <h2 className="font-semibold">Surnoms, noms de code, titres</h2>
        {aliases.map((a, i) => (
          <div key={i} className="flex gap-2">
            <select className="input w-44" value={a.category} onChange={(e) => setAliases(aliases.map((x, j) => (j === i ? { ...x, category: e.target.value } : x)))}>
              {ALIAS_CATEGORIES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
            </select>
            <input className="input" value={a.value} onChange={(e) => setAliases(aliases.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))} />
            <button type="button" className="btn-ghost" onClick={() => setAliases(aliases.filter((_, j) => j !== i))}>✕</button>
          </div>
        ))}
        <button type="button" className="btn-ghost" onClick={() => setAliases([...aliases, { value: '', category: 'SURNOM' }])}>+ Ajouter un alias</button>
      </section>

      <section className="card grid gap-3 md:grid-cols-2">
        <h2 className="font-semibold md:col-span-2">Identité</h2>
        <div><label className="label">Genre</label><input className="input" {...field('gender')} /></div>
        <div><label className="label">Espèce ou nature</label><input className="input" {...field('species')} /></div>
        <div><label className="label">Nationalité ou origine</label><input className="input" {...field('origin')} /></div>
        <div><label className="label">Année de naissance</label><input className="input" type="number" {...field('birthYear')} /></div>
        <div><label className="label">Importance</label>
          <select className="input" {...field('importance')}>{IMPORTANCE_LABELS.map((l, i) => <option key={i} value={i}>{i} — {l}</option>)}</select></div>
        <div className="md:col-span-2"><label className="label">Description générale</label><textarea className="input h-24" {...field('description')} /></div>
        <div className="md:col-span-2"><label className="label">Famille mortelle et fratrie</label><textarea className="input h-16" {...field('familyNote')} /></div>
      </section>

      <section className="card space-y-3">
        <h2 className="font-semibold">Livres où le personnage apparaît</h2>
        <p className="text-xs text-stone-500">Un même personnage peut être rattaché à plusieurs tomes sans jamais être dupliqué. Vous pourrez modifier ces rattachements plus tard.</p>
        {(books.data ?? []).length === 0 && <p className="text-sm text-stone-500">Aucun livre pour l’instant : créez-en d’abord dans la bibliothèque, ou rattachez le personnage plus tard.</p>}
        {[...groups.entries()].map(([title, list]) => (
          <div key={title}>
            <div className="text-xs font-semibold text-stone-500 uppercase">{title}</div>
            <div className="grid grid-cols-2 gap-1 md:grid-cols-3">
              {list.map((b) => (
                <label key={b.id} className="flex items-center gap-2 text-sm">
                  <input type="checkbox" checked={linked.has(b.id)} onChange={(e) => { const n = new Set(linked); if (e.target.checked) n.add(b.id); else n.delete(b.id); setLinked(n) }} />
                  {b.volumeNumber != null ? `T${b.volumeNumber} — ` : ''}{b.title}
                </label>
              ))}
            </div>
          </div>
        ))}
      </section>

      <div className="flex items-center gap-3">
        <button className="btn" disabled={busy || !displayOf(names)}>Créer le personnage</button>
        <Link to="/characters" className="btn-ghost">Annuler</Link>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </form>
  )
}
