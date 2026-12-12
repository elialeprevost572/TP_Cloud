import { useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useApi } from '../hooks'
import { INDICATORS, kindColor, kindLabel, type Graph, type IndicatorKey, type Relation, type RelationKinds } from '../relations'
import type { CharacterSummary } from '../types'
import RelationCard from '../components/RelationCard'
import ScopeFilter from '../components/ScopeFilter'
import { useScope } from '../scope'

const W = 900
const H = 600

type Pos = Record<string, { x: number; y: number }>

/** Disposition par forces, déterministe : départ en cercle, répulsion entre nœuds, ressort le long des liens. */
function layout(ids: string[], edges: [string, string][]): Pos {
  const pos: Pos = {}
  ids.forEach((id, i) => {
    const a = (2 * Math.PI * i) / Math.max(ids.length, 1)
    pos[id] = { x: W / 2 + (W / 3) * Math.cos(a), y: H / 2 + (H / 3) * Math.sin(a) }
  })
  const k = Math.sqrt((W * H) / Math.max(ids.length, 1)) * 0.7
  for (let it = 0; it < 250; it++) {
    const f: Record<string, { x: number; y: number }> = Object.fromEntries(ids.map((i) => [i, { x: 0, y: 0 }]))
    for (let i = 0; i < ids.length; i++) for (let j = i + 1; j < ids.length; j++) {
      const a = pos[ids[i]], b = pos[ids[j]]
      let dx = a.x - b.x, dy = a.y - b.y
      const d = Math.max(Math.hypot(dx, dy), 1)
      const rep = (k * k) / d
      dx /= d; dy /= d
      f[ids[i]].x += dx * rep; f[ids[i]].y += dy * rep; f[ids[j]].x -= dx * rep; f[ids[j]].y -= dy * rep
    }
    for (const [s, t] of edges) {
      const a = pos[s], b = pos[t]
      const dx = a.x - b.x, dy = a.y - b.y
      const d = Math.max(Math.hypot(dx, dy), 1)
      const att = (d * d) / k
      f[s].x -= (dx / d) * att; f[s].y -= (dy / d) * att; f[t].x += (dx / d) * att; f[t].y += (dy / d) * att
    }
    const temp = 40 * (1 - it / 250) + 1
    for (const id of ids) {
      const m = Math.max(Math.hypot(f[id].x, f[id].y), 1)
      pos[id].x = Math.min(W - 40, Math.max(40, pos[id].x + (f[id].x / m) * Math.min(m, temp)))
      pos[id].y = Math.min(H - 30, Math.max(30, pos[id].y + (f[id].y / m) * Math.min(m, temp)))
    }
  }
  return pos
}

/** Graphe relationnel : liens colorés par type, épaisseur selon un indicateur, flèches selon les relevés dirigés. */
export default function RelationGraph() {
  const nav = useNavigate()
  const sc = useScope()
  const [kind, setKind] = useState('')
  const [search] = useSearchParams()
  // Depuis une fiche personnage : « Voir ses relations dans le graphe » centre le graphe sur lui
  const [center, setCenter] = useState(search.get('center') ?? '')
  const [depth, setDepth] = useState('1')
  const [metric, setMetric] = useState<IndicatorKey>('att')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  // Le visuel est replié par défaut (il devient illisible quand les relations s'accumulent) ; un clic l'affiche
  const [showGraph, setShowGraph] = useState(!!search.get('center'))

  const params = sc.params()
  if (kind) params.set('kind', kind)
  if (center) { params.set('characterId', center); params.set('depth', depth) }
  const graph = useApi<Graph>(`/api/characters/relationships/graph?${params}`, [params.toString()])
  const kinds = useApi<RelationKinds>('/api/characters/relationships/kinds')
  const people = useApi<CharacterSummary[]>('/api/characters')

  const g = graph.data
  const selected = g?.edges.find((e) => e.id === selectedId) ?? null
  const pos = useMemo(() => {
    if (!g) return {}
    const ids = g.nodes.map((n) => n.id)
    return layout(ids, g.edges.map((e) => [e.characterAId, e.characterBId] as [string, string]))
  }, [g])

  // Plusieurs liens entre les mêmes personnages : courbes décalées
  const slots = new Map<string, number>()
  const edgeShape = (e: Relation) => {
    const key = [e.characterAId, e.characterBId].sort().join('|')
    const n = slots.get(key) ?? 0
    slots.set(key, n + 1)
    const a = pos[e.characterAId], b = pos[e.characterBId]
    if (!a || !b) return null
    const mx = (a.x + b.x) / 2, my = (a.y + b.y) / 2
    const dx = b.x - a.x, dy = b.y - a.y
    const d = Math.max(Math.hypot(dx, dy), 1)
    const off = n === 0 ? 0 : (n % 2 ? 1 : -1) * Math.ceil(n / 2) * 28
    return { a, b, cx: mx - (dy / d) * off, cy: my + (dx / d) * off }
  }

  const usedKinds = [...new Set((g?.edges ?? []).map((e) => e.kind))]

  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Graphe relationnel</h1>
      <ScopeFilter s={sc} show={{ reader: true }} />
      <div className="card grid gap-3 md:grid-cols-4">
        <div><label className="label">Type de relation</label>
          <select className="input" value={kind} onChange={(e) => setKind(e.target.value)}><option value="">Tous</option>{(kinds.data?.relationKinds ?? []).map((k) => <option key={k} value={k}>{kindLabel(k)}</option>)}</select></div>
        <div><label className="label">Personnage central</label>
          <select className="input" value={center} onChange={(e) => setCenter(e.target.value)}><option value="">Tous</option>{(people.data ?? []).map((p) => <option key={p.id} value={p.id}>{p.displayName}</option>)}</select></div>
        <div><label className="label">Profondeur</label>
          <select className="input" value={depth} onChange={(e) => setDepth(e.target.value)} disabled={!center}>{[1, 2, 3].map((d) => <option key={d}>{d}</option>)}</select></div>
        <div><label className="label">Épaisseur selon</label>
          <select className="input" value={metric} onChange={(e) => setMetric(e.target.value as IndicatorKey)}>{INDICATORS.map(([k, c, n]) => <option key={k} value={k}>{c} — {n}</option>)}</select></div>
      </div>
      {sc.scope.year && <p className="rounded bg-indigo-50 p-2 text-sm text-indigo-800 dark:bg-indigo-950 dark:text-indigo-200">Seules les relations et relevés connus à cette date sont affichés{sc.scope.reader ? ', sans les relations secrètes ni les faits non confirmés' : ''}.</p>}
      {graph.error && <p className="text-red-600">{graph.error}</p>}

      <div className="card flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm">{g ? `${g.nodes.length} personnage(s), ${g.edges.length} relation(s) avec ces filtres.` : 'Chargement…'}
          {!showGraph && <span className="text-stone-500"> Affinez avec les filtres puis affichez le graphe pour consulter et modifier les relations.</span>}</p>
        <button className="btn" onClick={() => setShowGraph(!showGraph)}>{showGraph ? 'Masquer le graphe' : 'Afficher le graphe'}</button>
      </div>
      {showGraph && (<div className="grid gap-4 lg:grid-cols-[1fr_18rem]">
        <div className="card overflow-hidden p-0">
          {g && g.nodes.length === 0 && <p className="p-6 text-sm text-stone-500">Aucune relation à afficher. Créez-en depuis l’onglet « Relations » d’une fiche personnage.</p>}
          <svg viewBox={`0 0 ${W} ${H}`} className="w-full">
            <defs>
              <marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M0 0L10 5L0 10z" fill="context-stroke" /></marker>
            </defs>
            {(g?.edges ?? []).map((e) => {
              const s = edgeShape(e)
              if (!s) return null
              const ab = e.latest.aToB, ba = e.latest.bToA
              const v = Math.max((ab?.[metric] as number | null | undefined) ?? -1, (ba?.[metric] as number | null | undefined) ?? -1)
              const width = v < 0 ? 1.5 : 1 + v / 12
              const d = `M${s.a.x},${s.a.y} Q${s.cx},${s.cy} ${s.b.x},${s.b.y}`
              return (
                <g key={e.id} onClick={() => setSelectedId(e.id)} className="cursor-pointer">
                  <path d={d} stroke="transparent" strokeWidth={14} fill="none" />
                  <path d={d} stroke={kindColor(e.kind)} strokeWidth={width} fill="none" opacity={selectedId && selectedId !== e.id ? 0.35 : 0.9}
                    strokeDasharray={e.visibility === 'SECRETE' ? '6 4' : undefined}
                    markerEnd={ab ? 'url(#arrow)' : undefined} markerStart={ba ? 'url(#arrow)' : undefined} />
                </g>
              )
            })}
            {(g?.nodes ?? []).map((n) => {
              const p = pos[n.id]
              if (!p) return null
              return (
                <g key={n.id} transform={`translate(${p.x},${p.y})`} className="cursor-pointer" onClick={() => nav(`/characters/${n.id}?tab=bio`)}>
                  <circle r={n.id === center ? 12 : 8} fill={n.id === center ? '#4f46e5' : '#fff'} stroke="#4f46e5" strokeWidth={2} />
                  <text y={-14} textAnchor="middle" className="fill-stone-800 text-[11px] dark:fill-stone-200">{n.name}</text>
                </g>
              )
            })}
          </svg>
        </div>
        <aside className="space-y-3">
          <div className="card space-y-1 text-sm">
            <h2 className="font-semibold">Légende</h2>
            {usedKinds.map((k) => <div key={k} className="flex items-center gap-2"><span className="inline-block h-1 w-6" style={{ background: kindColor(k) }} />{kindLabel(k)}</div>)}
            <p className="text-xs text-stone-500">Trait pointillé : relation secrète. Flèche : relevé du sentiment dans ce sens.</p>
          </div>
          {selected
            ? <RelationCard key={selected.id} relation={selected} readonly={!!sc.scope.year} onChanged={() => void graph.reload()} onDeleted={() => setSelectedId(null)} />
            : <p className="card text-sm text-stone-500">Cliquez sur un lien pour voir le détail de la relation, ajouter un relevé ou un événement. Un clic sur un personnage ouvre sa fiche.</p>}
        </aside>
      </div>)}
    </div>
  )
}
