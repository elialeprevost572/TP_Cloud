import { useState } from 'react'
import { Link } from 'react-router-dom'
import FormDesigner, { type ScopeKind } from '../components/FormDesigner'
import { useApi } from '../hooks'
import type { Book, Series } from '../types'

const KINDS: Record<ScopeKind, string> = { GLOBAL: 'Tout (global)', UNIVERSE: 'Un univers', SERIES: 'Une série', BOOK: 'Un tome' }

/**
 * Personnalisation des formulaires par périmètre : tout, un univers, une série ou un tome. C'est aussi le raccourci d'ajout d'un champ :
 * on choisit où il s'applique (formulaire, périmètre), puis s'il s'agit d'un nouveau champ ou d'une liste de propositions pour un champ existant.
 */
export default function CustomFields() {
  const universes = useApi<{ id: string; name: string }[]>('/api/catalog/universes')
  const series = useApi<Series[]>('/api/catalog/series')
  const books = useApi<Book[]>('/api/catalog/books')
  const [kind, setKind] = useState<ScopeKind>('GLOBAL')
  const [target, setTarget] = useState('')

  const options = kind === 'UNIVERSE' ? (universes.data ?? []).map((u) => ({ id: u.id, label: u.name }))
    : kind === 'SERIES' ? (series.data ?? []).map((s) => ({ id: s.id, label: s.title }))
    : kind === 'BOOK' ? (books.data ?? []).map((b) => ({ id: b.id, label: b.title })) : []
  const label = kind === 'GLOBAL' ? 'tous les univers, séries et tomes' : (options.find((o) => o.id === target)?.label ?? '')
  const ready = kind === 'GLOBAL' || !!target

  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Formulaires et champs personnalisés</h1>
      <p className="text-sm text-stone-500">
        Masquez, renommez ou dotez d’une liste de propositions n’importe quel champ par défaut, et ajoutez vos propres champs. Les réglages valent pour tout, un univers, une série ou un tome.
        Le mode complet est aussi dans la page d’un tome (onglet « Formulaires »). Par exemple : un champ « Matériau » avec une liste « Bronze céleste, Fer Stygien » pour l’univers A
        est proposé quand on saisit une arme de cet univers. Les formulaires déjà branchés sont ceux de la liste ci-dessous ; les autres écrans ne lisent pas encore ces réglages.
      </p>
      <div className="card flex flex-wrap items-end gap-3">
        <div><label className="label">Périmètre</label>
          <select className="input" value={kind} onChange={(e) => { setKind(e.target.value as ScopeKind); setTarget('') }}>{Object.entries(KINDS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        {kind !== 'GLOBAL' && (
          <div><label className="label">{KINDS[kind].replace('Un ', '').replace('Une ', '')}</label>
            <select className="input" value={target} onChange={(e) => setTarget(e.target.value)}><option value="">—</option>{options.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}</select></div>
        )}
        {kind === 'BOOK' && <p className="text-xs text-stone-500">La partie n’est pas un périmètre : le tome est le niveau le plus fin.</p>}
      </div>
      {ready ? <div className="card"><FormDesigner key={`${kind}-${target}`} scopeKind={kind} scopeId={kind === 'GLOBAL' ? undefined : target} scopeLabel={label} /></div>
        : <p className="text-sm text-stone-500">Choisissez {kind === 'UNIVERSE' ? 'un univers' : kind === 'SERIES' ? 'une série' : 'un tome'}. <Link className="underline" to="/">Bibliothèque</Link></p>}
    </div>
  )
}
