import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useApi } from '../hooks'
import { indicatorText, kindLabel, STATE_LABEL, type Relation } from '../relations'
import { useScope } from '../scope'
import RelationCard, { NewRelation } from './RelationCard'
import ScopeFilter from './ScopeFilter'

/**
 * Onglet « Relations » de la fiche d'un personnage : ses relations, filtrables par série, tome, partie, année ou organisation, chacune sur une
 * ligne qui se déplie pour la consulter et la modifier (état, relevés dans chaque sens, événements). Le graphe en donne la vue d'ensemble.
 */
export default function RelationshipsTab({ characterId, readonly, onChange }: { characterId: string; readonly: boolean; onChange: () => void }) {
  const sc = useScope()
  const p = sc.params()
  p.set('characterId', characterId)
  const rels = useApi<Relation[]>(`/api/characters/relationships?${p}`, [p.toString()])
  const [adding, setAdding] = useState(false)
  const list = rels.data ?? []
  const changed = () => { void rels.reload(); onChange() }
  return (
    <div className="space-y-4">
      <div className="card flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-stone-500">Chaque relation n’existe qu’une fois ; les sentiments de chacun envers l’autre sont des relevés séparés. Un indicateur vide est « inconnu », jamais zéro.</p>
        <div className="flex flex-wrap gap-2">
          <Link className="btn-ghost" to={`/relations?center=${characterId}`}>Voir dans le graphe</Link>
          {!readonly && <button className="btn" onClick={() => setAdding(!adding)}>{adding ? 'Fermer' : 'Nouvelle relation'}</button>}
        </div>
      </div>
      {adding && <NewRelation characterId={characterId} onDone={() => { setAdding(false); changed() }} />}
      <ScopeFilter s={sc} show={{ organization: false, importance: false, reader: true }} title="Filtrer ses relations" />
      {rels.error && <p className="text-red-600">{rels.error}</p>}
      <p className="text-sm text-stone-500">{list.length} relation{list.length > 1 ? 's' : ''}{sc.scope.bookId || sc.scope.seriesId || sc.scope.year ? ' avec ces filtres' : ''}.</p>
      <ul className="space-y-2">
        {list.map((r) => {
          const meIsA = r.characterAId === characterId
          const other = meIsA ? r.characterBName : r.characterAName
          return (
            <li key={r.id}>
              <details className="group card p-0">
                <summary className="flex cursor-pointer flex-wrap items-center gap-2 p-3 text-sm">
                  <b>{other}</b> <span className="tag">{kindLabel(r.kind)}</span> <span className="tag">{STATE_LABEL[r.state] ?? r.state}</span>
                  {r.visibility === 'SECRETE' && <span className="tag bg-amber-100 dark:bg-amber-900">secrète</span>}
                  <span className="truncate text-xs text-stone-500">{indicatorText(meIsA ? r.latest.aToB : r.latest.bToA)}</span>
                </summary>
                <div className="border-t border-stone-200 p-3 dark:border-stone-800"><RelationCard relation={r} readonly={readonly} onChanged={changed} /></div>
              </details>
            </li>
          )
        })}
        {rels.data && list.length === 0 && <li className="card text-sm text-stone-500">Aucune relation avec ces filtres.</li>}
      </ul>
    </div>
  )
}
