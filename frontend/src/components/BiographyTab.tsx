import { useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { patch } from '../api'
import { useApi } from '../hooks'
import { IMPORTANCE_LABELS, TRAIT_CATEGORY_LABEL, when, type Biography, type DatedRow, type NarrativeDate } from '../types'
import { indicatorText, kindLabel, type Relation } from '../relations'
import ChildList, { type CField } from './ChildList'

const D = (v: unknown) => v as NarrativeDate | null | undefined
const span = (r: DatedRow) => (D(r.from) || D(r.to) ? <span className="text-stone-500"> · {D(r.from) ? `depuis ${when(D(r.from))}` : ''}{D(r.to) ? ` jusqu’à ${when(D(r.to))}` : ''}</span> : null)

const TRAIT_FIELDS: CField[] = [
  { key: 'category', label: 'Rubrique', type: 'select', required: true, options: Object.entries(TRAIT_CATEGORY_LABEL).map(([value, label]) => ({ value, label })) },
  { key: 'label', label: 'Libellé', required: true, suggest: 'traits.label' }, { key: 'intensity', label: 'Intensité (0 à 100, facultative)', type: 'number' },
  { key: 'description', label: 'Description', type: 'textarea' }, { key: 'trigger', label: 'Événement déclencheur', wide: true },
  { key: 'from', label: 'Depuis (année)', type: 'date' }, { key: 'to', label: 'Jusqu’à (année)', type: 'date' },
]
const PHYSICAL_FIELDS: CField[] = [
  { key: 'from', label: 'À partir de (année)', type: 'date' }, { key: 'heightCm', label: 'Taille (cm)', type: 'number' }, { key: 'weightKg', label: 'Poids (kg)', type: 'number' },
  { key: 'eyeColor', label: 'Couleur des yeux', suggest: 'physical.eyeColor' }, { key: 'hairColor', label: 'Couleur des cheveux', suggest: 'physical.hairColor' }, { key: 'build', label: 'Morphologie', suggest: 'physical.build' },
  { key: 'distinguishingMarks', label: 'Signes distinctifs', suggest: 'physical.distinguishingMarks' }, { key: 'scars', label: 'Cicatrices', suggest: 'physical.scars' }, { key: 'clothingStyle', label: 'Style vestimentaire', suggest: 'physical.clothingStyle' },
  { key: 'accessories', label: 'Accessoires', suggest: 'physical.accessories' }, { key: 'notes', label: 'Notes', type: 'textarea' },
]
const DEV_FIELDS: CField[] = [
  { key: 'kind', label: 'Nature', type: 'select', required: true, options: [{ value: 'EVOLUTION', label: 'Évolution personnelle' }, { value: 'EVENEMENT_DETERMINANT', label: 'Événement déterminant' }] },
  { key: 'date', label: 'Date (année)', type: 'date' }, { key: 'description', label: 'Description', type: 'textarea', required: true },
  { key: 'trigger', label: 'Événement déclencheur' }, { key: 'consequences', label: 'Conséquences' }, { key: 'emotionalState', label: 'État émotionnel' },
  { key: 'goals', label: 'Objectifs actuels' }, { key: 'motivationChanges', label: 'Évolution des motivations', wide: true },
]
const SECRET_FIELDS: CField[] = [
  { key: 'title', label: 'Secret', required: true, wide: true }, { key: 'description', label: 'Description', type: 'textarea' },
  { key: 'knownBy', label: 'Qui le connaît', wide: true }, { key: 'revealed', label: 'Révélé au lecteur en (année)', type: 'date' },
]
const PLACE_RELATIONS = [['NAISSANCE', 'Naissance'], ['RESIDENCE', 'Résidence'], ['SEJOUR', 'Séjour'], ['VISITE', 'Visite'], ['DECES', 'Décès'], ['AUTRE', 'Autre']]
const QUOTE_FIELDS: CField[] = [
  { key: 'text', label: 'Citation', type: 'textarea', required: true }, { key: 'context', label: 'Contexte' }, { key: 'date', label: 'Date (année)', type: 'date' },
]

/** Onglet « Biographie » : la fiche en 20 rubriques (lecture, à la date choisie) et la saisie de chaque rubrique. */
export default function BiographyTab({ characterId, query, asOf, finalSituation, onChange }: {
  characterId: string; query: string; asOf: boolean; finalSituation?: string; onChange: () => void
}) {
  const bio = useApi<Biography>(`/api/characters/${characterId}/biography${query}`, [query])
  const [showEmpty, setShowEmpty] = useState(false)
  const [final, setFinal] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const reload = () => { void bio.reload(); onChange() }
  if (bio.error) return <p className="text-red-600">{bio.error}</p>
  if (!bio.data) return <p>Chargement…</p>
  const s = bio.data.sections as Record<string, never>
  const rows = (k: string) => (s[k] as unknown as DatedRow[]) ?? []
  const base = `/api/characters/${characterId}/bio`

  const content: Record<string, ReactNode> = {
    identity: (() => {
      const i = s.identity as unknown as Record<string, unknown>
      const aliases = (i.aliases as { value: string }[]).map((a) => a.value).join(' · ')
      return <div className="space-y-1"><div><b>{String(i.displayName)}</b>{aliases ? ` — ${aliases}` : ''}</div>
        <div className="text-stone-500">{[i.gender, i.species, i.birthYear ? `né(e) en ${i.birthYear}` : null, `importance ${i.importance} (${IMPORTANCE_LABELS[Number(i.importance)] ?? ''})`].filter(Boolean).join(' · ')}</div>
        {i.description ? <p className="whitespace-pre-line">{String(i.description)}</p> : null}</div>
    })(),
    origins: (() => {
      const o = s.origins as unknown as { origin?: string; familyNote?: string; parents: { organization: string; validationStatus: string }[]; places?: { name: string; relation: string; from?: NarrativeDate | null }[] }
      const parts = [o.origin && `Origine : ${o.origin}`, ...(o.places ?? []).map((p) => `${PLACE_RELATIONS.find(([k]) => k === p.relation)?.[1] ?? p.relation} : ${p.name}${p.from ? ` (${when(p.from)})` : ''}`), o.parents.length ? `Parent divin : ${o.parents.map((p) => p.organization).join(', ')}` : null, o.familyNote && `Famille : ${o.familyNote}`].filter(Boolean)
      return parts.length ? <ul>{parts.map((p, i) => <li key={i}>{p}</li>)}</ul> : null
    })(),
    physical: rows('physical').length ? <ul className="space-y-1">{rows('physical').map((r) => <li key={r.id}><b>{D(r.from) ? when(D(r.from)) : 'date inconnue'}</b> : {[r.heightCm && `${r.heightCm} cm`, r.weightKg && `${r.weightKg} kg`, r.eyeColor && `yeux ${r.eyeColor}`, r.hairColor && `cheveux ${r.hairColor}`, r.build, r.distinguishingMarks, r.scars, r.clothingStyle, r.accessories, r.notes].filter(Boolean).join(' · ')}</li>)}</ul> : null,
    evolution: rows('evolution').length ? <ul className="space-y-1">{rows('evolution').map((r) => <li key={r.id}><b>{D(r.date) ? when(D(r.date)) : 'date inconnue'}</b> — {String(r.description)}{[r.emotionalState, r.consequences, r.goals].filter(Boolean).length ? <span className="text-stone-500"> ({[r.emotionalState, r.consequences && `conséquences : ${r.consequences}`, r.goals && `objectifs : ${r.goals}`].filter(Boolean).join(' · ')})</span> : null}</li>)}</ul> : null,
    turningPoints: rows('turningPoints').length ? <ul className="space-y-1">{rows('turningPoints').map((r) => <li key={r.id}><b>{D(r.date) ? when(D(r.date)) : 'date inconnue'}</b> — {String(r.description)}{r.consequences ? <span className="text-stone-500"> (conséquences : {String(r.consequences)})</span> : null}</li>)}</ul> : null,
    appearances: rows('appearances').length ? <p>{rows('appearances').length} chapitre(s) · {rows('appearances').reduce((n, a) => n + Number(a.mentionCount ?? 0), 0)} mention(s) — <Link className="text-indigo-600 underline" to={`/characters/${characterId}?tab=appearances`}>voir le registre des apparitions</Link></p> : null,
    quotations: rows('quotations').length ? <ul className="space-y-1">{rows('quotations').map((r) => <li key={r.id}>« {String(r.text)} »{r.context ? <span className="text-stone-500"> — {String(r.context)}</span> : null}{D(r.date) ? <span className="text-stone-500"> ({when(D(r.date))})</span> : null}</li>)}</ul> : null,
    finalSituation: s.finalSituation ? <p className="whitespace-pre-line">{String(s.finalSituation)}</p> : null,
  }
  const traitView = (k: string) => rows(k).length ? <ul className="space-y-1">{rows(k).map((r) => <li key={r.id}><b>{String(r.label)}</b>{r.intensity != null ? ` (${r.intensity}/100)` : ''}{span(r)}{r.description ? <span className="block text-stone-500">{String(r.description)}</span> : null}{r.trigger ? <span className="block text-stone-500">Déclencheur : {String(r.trigger)}</span> : null}</li>)}</ul> : null
  for (const k of ['personality', 'qualities', 'flaws', 'habits', 'interests', 'fears', 'motivations', 'goals', 'weaknesses']) content[k] = traitView(k)
  const generic = (k: string) => rows(k).length ? <ul>{rows(k).map((r, i) => <li key={i}>{String(r.label ?? r.name ?? r.title ?? r.otherName ?? JSON.stringify(r))}</li>)}</ul> : null
  void generic
  content.secrets = rows('secrets').length ? <ul className="space-y-1">{rows('secrets').map((r) => <li key={r.id}><b>{String(r.title)}</b>{r.knownBy ? <span className="text-stone-500"> · connu de : {String(r.knownBy)}</span> : null}{D(r.revealed) ? <span className="text-stone-500"> · révélé en {when(D(r.revealed))}</span> : <span className="text-stone-500"> · non révélé</span>}{r.description ? <span className="block text-stone-500">{String(r.description)}</span> : null}</li>)}</ul> : null
  content.plotlines = rows('plotlines').length ? <ul className="space-y-1">{rows('plotlines').map((r) => <li key={r.id}><b>{String(r.title)}</b> <span className="tag">{String(r.type).toLowerCase()}</span> <span className="tag">{String(r.status).toLowerCase().replace('_', ' ')}</span>{r.role ? <span className="text-stone-500"> · {String(r.role)}</span> : null}{r.description ? <span className="block text-stone-500">{String(r.description)}</span> : null}</li>)}</ul> : null
  const relRows = (s.relations as unknown as Relation[]) ?? []
  content.relations = relRows.length ? (
    <ul className="space-y-1">{relRows.map((r) => {
      const meIsA = r.characterAId === characterId
      const other = meIsA ? r.characterBName : r.characterAName
      const otherId = meIsA ? r.characterBId : r.characterAId
      return <li key={r.id}><Link className="text-indigo-600 underline" to={`/characters/${otherId}?tab=relations`}>{other}</Link> <span className="tag">{kindLabel(r.kind)}</span>
        <span className="text-stone-500"> · lui/elle → {other} : {indicatorText(meIsA ? r.latest.aToB : r.latest.bToA)} · {other} → lui/elle : {indicatorText(meIsA ? r.latest.bToA : r.latest.aToB)}</span></li>
    })}</ul>) : null

  return (
    <div className="space-y-6">
      <div className="card">
        <label className="mb-4 flex items-center gap-2 text-sm text-stone-500"><input type="checkbox" checked={showEmpty} onChange={(e) => setShowEmpty(e.target.checked)} /> Afficher les rubriques vides</label>
        <div className="space-y-4">
          {bio.data.sectionOrder.map((sec, i) => (!content[sec.key] && !showEmpty ? null : (
            <section key={sec.key}>
              <h3 className="mb-1 border-b border-stone-200 font-semibold dark:border-stone-800">{i + 1}. {sec.title}</h3>
              <div className="text-sm">{content[sec.key] ?? <span className="text-stone-400">—</span>}</div>
            </section>
          )))}
        </div>
      </div>

      <h2 className="text-lg font-semibold">Saisie</h2>
      {asOf && <p className="card text-sm text-stone-500">La saisie est désactivée en mode chronologique. Revenez au mode auteur pour modifier.</p>}
      <Editors characterId={characterId} base={base} readonly={asOf} onChange={reload} />
      {!asOf && (
        <section className="card space-y-2">
          <h3 className="font-semibold">Situation finale</h3>
          <textarea className="input h-24" value={final ?? finalSituation ?? ''} onChange={(e) => setFinal(e.target.value)} placeholder="Où en est le personnage à la fin du récit ?" />
          <div className="flex items-center gap-3"><button className="btn" disabled={final === null} onClick={async () => {
            setError(null)
            try { await patch(`/api/characters/${characterId}`, { finalSituation: (final ?? '').trim() || null }); setFinal(null); reload() } catch (e) { setError((e as Error).message) }
          }}>Enregistrer</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
        </section>
      )}
    </div>
  )
}

/** Les éditeurs relisent leurs propres lignes (toutes les dates), indépendamment de la date consultée. */
function Editors({ characterId, base, readonly, onChange }: { characterId: string; base: string; readonly: boolean; onChange: () => void }) {
  void characterId
  const traits = useApi<DatedRow[]>(`${base}/traits`)
  const physical = useApi<DatedRow[]>(`${base}/physical`)
  const development = useApi<DatedRow[]>(`${base}/development`)
  const quotations = useApi<DatedRow[]>(`${base}/quotations`)
  const secrets = useApi<DatedRow[]>(`${base}/secrets`)
  const places = useApi<DatedRow[]>(`${base}/places`)
  const allPlaces = useApi<{ id: string; name: string }[]>('/api/characters/places')
  const placeName = (id: unknown) => allPlaces.data?.find((p) => p.id === id)?.name ?? '—'
  const PLACE_FIELDS: CField[] = [
    { key: 'placeId', label: 'Lieu (à créer dans « Lieux et intrigues »)', type: 'select', required: true, options: (allPlaces.data ?? []).map((p) => ({ value: p.id, label: p.name })) },
    { key: 'relation', label: 'Nature du lien', type: 'select', required: true, options: PLACE_RELATIONS.map(([value, label]) => ({ value, label })) },
    { key: 'from', label: 'Depuis (année)', type: 'date' }, { key: 'to', label: 'Jusqu’à (année)', type: 'date' },
  ]
  const changed = () => { void secrets.reload(); void places.reload(); void traits.reload(); void physical.reload(); void development.reload(); void quotations.reload(); onChange() }
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <ChildList title="Traits (personnalité, qualités, défauts, habitudes, intérêts, peurs, motivations, objectifs, faiblesses)" base={`${base}/traits`} items={traits.data ?? []} fields={TRAIT_FIELDS}
        defaults={{ category: 'PERSONNALITE' }} noun="ce trait" onChange={changed} readonly={readonly}
        hint="Chaque trait appartient à une rubrique, peut avoir une intensité facultative, une période et un événement déclencheur."
        describe={(r) => <span><span className="tag">{TRAIT_CATEGORY_LABEL[String(r.category)]}</span> <b>{String(r.label)}</b>{r.intensity != null ? ` (${r.intensity}/100)` : ''}{span(r)}</span>} />
      <ChildList title="Apparence physique" base={`${base}/physical`} items={physical.data ?? []} fields={PHYSICAL_FIELDS} noun="ce relevé d’apparence" onChange={changed} readonly={readonly}
        hint="L'apparence évolue : ajoutez un relevé à chaque changement notable."
        describe={(r) => <span><b>{D(r.from) ? when(D(r.from)) : 'date inconnue'}</b> : {[r.heightCm && `${r.heightCm} cm`, r.weightKg && `${r.weightKg} kg`, r.eyeColor && `yeux ${r.eyeColor}`, r.hairColor && `cheveux ${r.hairColor}`, r.build].filter(Boolean).join(' · ') || '—'}</span>} />
      <ChildList title="Évolution personnelle et événements déterminants" base={`${base}/development`} items={development.data ?? []} fields={DEV_FIELDS} defaults={{ kind: 'EVOLUTION' }}
        noun="cette entrée" onChange={changed} readonly={readonly}
        describe={(r) => <span><span className="tag">{r.kind === 'EVENEMENT_DETERMINANT' ? 'événement déterminant' : 'évolution'}</span> <b>{D(r.date) ? when(D(r.date)) : 'date inconnue'}</b> — {String(r.description)}</span>} />
      <ChildList title="Lieux" base={`${base}/places`} items={places.data ?? []} fields={PLACE_FIELDS} defaults={{ relation: 'SEJOUR' }} noun="ce lieu" onChange={changed} readonly={readonly}
        describe={(r) => <span><span className="tag">{PLACE_RELATIONS.find(([k]) => k === r.relation)?.[1]}</span> <b>{placeName(r.placeId)}</b>{span(r)}</span>} />
      <ChildList title="Secrets" base={`${base}/secrets`} items={secrets.data ?? []} fields={SECRET_FIELDS} noun="ce secret" onChange={changed} readonly={readonly}
        hint="En mode chronologique, un secret n'apparaît qu'après sa date de révélation."
        describe={(r) => <span><b>{String(r.title)}</b>{D(r.revealed) ? <span className="text-stone-500"> · révélé en {when(D(r.revealed))}</span> : <span className="text-stone-500"> · non révélé</span>}</span>} />
      <ChildList title="Citations" base={`${base}/quotations`} items={quotations.data ?? []} fields={QUOTE_FIELDS} noun="cette citation" onChange={changed} readonly={readonly}
        describe={(r) => <span>« {String(r.text)} »{r.context ? <span className="text-stone-500"> — {String(r.context)}</span> : null}{D(r.date) ? <span className="text-stone-500"> ({when(D(r.date))})</span> : null}</span>} />
    </div>
  )
}
