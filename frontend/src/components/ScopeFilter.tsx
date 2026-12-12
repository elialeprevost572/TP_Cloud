import { IMPORTANCE_LABELS } from '../types'
import MomentSelect from './MomentSelect'
import type { useScope } from '../scope'

type S = ReturnType<typeof useScope>

/** Filtres hiérarchiques et facultatifs : série, tome, partie, chapitre, organisation, date. Vide = pas de filtre. */
export default function ScopeFilter({ s, show = {} }: { s: S; show?: { organization?: boolean; date?: boolean; reader?: boolean; importance?: boolean } }) {
  const { scope, change } = s
  const { organization = true, date = true, reader = false, importance = true } = show
  const active = scope.universeId || scope.seriesId || scope.bookId || scope.partId || scope.chapterId || scope.organizationId || scope.year || scope.minImportance || scope.maxImportance
  return (
    <div className="card grid gap-3 md:grid-cols-4">
      <div><label className="label">Univers</label>
        <select className="input" value={scope.universeId} onChange={(e) => change({ universeId: e.target.value })}>
          <option value="">Tous</option>{s.universes.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select></div>
      <div><label className="label">Série</label>
        <select className="input" value={scope.seriesId} onChange={(e) => change({ seriesId: e.target.value })}>
          <option value="">Toutes</option>{s.series.map((x) => <option key={x.id} value={x.id}>{x.title}</option>)}</select></div>
      <div><label className="label">Tome</label>
        <select className="input" value={scope.bookId} onChange={(e) => change({ bookId: e.target.value })}>
          <option value="">Tous</option>{s.books.map((b) => <option key={b.id} value={b.id}>{b.volumeNumber ? `${b.volumeNumber}. ` : ''}{b.title}</option>)}</select></div>
      <div><label className="label">Partie</label>
        <select className="input" value={scope.partId} disabled={!scope.bookId} onChange={(e) => change({ partId: e.target.value })}>
          <option value="">{scope.bookId ? 'Toutes' : 'Choisir un tome'}</option>{s.parts.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}</select></div>
      <div><label className="label">Chapitre</label>
        <select className="input" value={scope.chapterId} disabled={!scope.bookId} onChange={(e) => change({ chapterId: e.target.value })}>
          <option value="">{scope.bookId ? 'Tous' : 'Choisir un tome'}</option>{s.chapters.map((c) => <option key={c.id} value={c.id}>{c.displayNumber ? `${c.displayNumber}. ` : ''}{c.title}</option>)}</select></div>
      {organization && (
        <div><label className="label">Organisation</label>
          <select className="input" value={scope.organizationId} onChange={(e) => change({ organizationId: e.target.value })}>
            <option value="">Toutes</option>{s.organizations.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}</select></div>
      )}
      {importance && (
        <>
          <div><label className="label">Importance : de</label>
            <select className="input" value={scope.minImportance} onChange={(e) => change({ minImportance: e.target.value })}>
              <option value="">Aucun minimum</option>{IMPORTANCE_LABELS.map((l, i) => <option key={i} value={i}>{i} — {l}</option>)}</select></div>
          <div><label className="label">Importance : jusqu’à</label>
            <select className="input" value={scope.maxImportance} onChange={(e) => change({ maxImportance: e.target.value })}>
              <option value="">Aucun maximum</option>{IMPORTANCE_LABELS.map((l, i) => <option key={i} value={i}>{i} — {l}</option>)}</select></div>
        </>
      )}
      {date && (
        <>
          <div><label className="label">Année</label><input className="input" type="number" placeholder="toutes" value={scope.year} onChange={(e) => change({ year: e.target.value })} /></div>
          <div><label className="label">Moment</label>
            <MomentSelect year={scope.year} value={scope.moment} disabled={!scope.year} onChange={(v) => change({ moment: v })} /></div>
        </>
      )}
      <div className="flex items-end gap-3">
        {reader && scope.year && <label className="flex items-center gap-1 text-sm"><input type="checkbox" checked={scope.reader} onChange={(e) => change({ reader: e.target.checked })} /> Mode lecteur</label>}
        {active && <button className="btn-ghost" onClick={s.reset}>Réinitialiser</button>}
      </div>
    </div>
  )
}
