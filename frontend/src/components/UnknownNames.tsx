import { useState } from 'react'
import { post } from '../api'
import { useApi } from '../hooks'
import type { CharacterSummary } from '../types'

type Unknown = { name: string; count: number; sample: string }

/**
 * Noms propres du chapitre absents du dictionnaire. Pour chacun : créer la fiche, l'ajouter comme alias d'un personnage
 * existant, l'ignorer, ou ne rien faire (décision reportée). Rien n'est créé sans votre action.
 */
export default function UnknownNames({ chapterId, bookId, characters, readonly, onChanged }: {
  chapterId: string; bookId: string; characters: CharacterSummary[]; readonly: boolean; onChanged: () => void
}) {
  const list = useApi<Unknown[]>(`/api/analysis/chapters/${chapterId}/unknown-names`)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const [aliasFor, setAliasFor] = useState<string | null>(null)
  const items = list.data ?? []

  const run = async (name: string, f: () => Promise<unknown>, reanalyze: boolean) => {
    setError(null)
    setBusy(name)
    try {
      await f()
      if (reanalyze) {
        await post('/api/analysis/dictionary/sync')
        await post(`/api/analysis/chapters/${chapterId}/analyze`)
      }
      setAliasFor(null)
      await list.reload()
      onChanged()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  if (items.length === 0 && !list.error) return null
  return (
    <div className="card space-y-2 text-sm">
      <h2 className="font-semibold">Noms inconnus ({items.length})</h2>
      <p className="text-xs text-stone-500">Ces noms propres ne correspondent à aucun personnage enregistré.</p>
      {error && <p className="text-red-600">{error}</p>}
      <ul className="space-y-2">
        {items.map((u) => (
          <li key={u.name} className="space-y-1">
            <div><b>{u.name}</b> <span className="text-xs text-stone-500">× {u.count}</span></div>
            <div className="truncate text-xs text-stone-500" title={u.sample}>… {u.sample} …</div>
            {!readonly && (
              <div className="flex flex-wrap gap-2 text-xs">
                <button className="text-indigo-600 underline" disabled={busy === u.name}
                  onClick={() => void run(u.name, () => post('/api/characters', { displayName: u.name, books: [{ bookId, linkType: 'MEMBER' }] }), true)}>Créer la fiche</button>
                <button className="text-indigo-600 underline" onClick={() => setAliasFor(aliasFor === u.name ? null : u.name)}>Alias de…</button>
                <button className="text-stone-500 underline" disabled={busy === u.name} onClick={() => void run(u.name, () => post('/api/analysis/unknown-names/ignore', { name: u.name }), false)}>Ignorer</button>
              </div>
            )}
            {aliasFor === u.name && (
              <select className="input" defaultValue="" onChange={(e) => { if (e.target.value) void run(u.name, () => post(`/api/characters/${e.target.value}/aliases`, { value: u.name, category: 'SURNOM' }), true) }}>
                <option value="">Choisir le personnage…</option>{characters.map((c) => <option key={c.id} value={c.id}>{c.displayName}</option>)}
              </select>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}
