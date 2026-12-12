import { useState } from 'react'
import { IMPORTANCE_LABELS } from '../types'
import MomentSelect from './MomentSelect'
import type { useScope } from '../scope'

type S = ReturnType<typeof useScope>

/**
 * Filtres hiérarchiques et facultatifs : univers, série, tome, partie, chapitre, organisation, importance, date. Vide = pas de filtre.
 * Le cadre se réduit en une ligne qui résume les filtres actifs ; ce choix est retenu d'une page à l'autre.
 */
export default function ScopeFilter({ s, show = {}, title = 'Filtres' }: {
  s: S; show?: { organization?: boolean; date?: boolean; reader?: boolean; importance?: boolean; partChapter?: boolean }; title?: string
}) {
  const { scope, change } = s
  const { organization = true, date = true, reader = false, importance = true, partChapter = true } = show
  const key = `lum.filters.open.${title}`
  const [open, setOpen] = useState(() => localStorage.getItem(key) !== '0')
  const toggle = () => { localStorage.setItem(key, open ? '0' : '1'); setOpen(!open) }

  const chips: string[] = []
  const name = (list: { id: string }[], id: string, label: (x: never) => string) => { const x = list.find((y) => y.id === id); return x ? label(x as never) : '…' }
  if (scope.universeId) chips.push(`Univers : ${name(s.universes, scope.universeId, (x: { name: string }) => x.name)}`)
  if (scope.seriesId) chips.push(`Série : ${name(s.series, scope.seriesId, (x: { title: string }) => x.title)}`)
  if (scope.bookId) chips.push(`Tome : ${name(s.books, scope.bookId, (x: { title: string }) => x.title)}`)
  if (partChapter && scope.partId) chips.push(`Partie : ${name(s.parts, scope.partId, (x: { title: string }) => x.title)}`)
  if (partChapter && scope.chapterId) chips.push(`Chapitre : ${name(s.chapters, scope.chapterId, (x: { title: string }) => x.title)}`)
  if (organization && scope.organizationId) chips.push(`Organisation : ${name(s.organizations, scope.organizationId, (x: { name: string }) => x.name)}`)
  if (importance && scope.minImportance) chips.push(`Importance ≥ ${scope.minImportance}`)
  if (importance && scope.maxImportance) chips.push(`Importance ≤ ${scope.maxImportance}`)
  if (date && scope.year) chips.push(`En ${scope.year}`)

  return (
    <div className="card space-y-3">
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" className="flex cursor-pointer items-center gap-2 text-sm font-semibold text-indigo-800 dark:text-indigo-200" aria-expanded={open} onClick={toggle}>
          <span aria-hidden className={`inline-block transition-transform ${open ? 'rotate-90' : ''}`}>▶</span>{title}
          {chips.length > 0 && <span className="tag">{chips.length} actif{chips.length > 1 ? 's' : ''}</span>}
        </button>
        {!open && chips.map((c) => <span key={c} className="tag max-w-full truncate" title={c}>{c}</span>)}
        {!open && chips.length === 0 && <span className="text-xs text-stone-500">aucun filtre</span>}
        {chips.length > 0 && <button type="button" className="ml-auto text-xs text-stone-500 underline" onClick={s.reset}>Réinitialiser</button>}
      </div>
      {open && (
        <div className="grid grid-cols-[repeat(auto-fill,minmax(11.5rem,1fr))] gap-3">
          <div><label className="label">Univers</label>
            <select className="input" value={scope.universeId} onChange={(e) => change({ universeId: e.target.value })}>
              <option value="">Tous</option>{s.universes.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select></div>
          <div><label className="label">Série</label>
            <select className="input" value={scope.seriesId} onChange={(e) => change({ seriesId: e.target.value })}>
              <option value="">Toutes</option>{s.series.map((x) => <option key={x.id} value={x.id}>{x.title}</option>)}</select></div>
          <div><label className="label">Tome</label>
            <select className="input" value={scope.bookId} onChange={(e) => change({ bookId: e.target.value })}>
              <option value="">Tous</option>{s.books.map((b) => <option key={b.id} value={b.id}>{b.volumeNumber ? `${b.volumeNumber}. ` : ''}{b.title}</option>)}</select></div>
          {partChapter && (<>
          <div><label className="label">Partie</label>
            <select className="input" value={scope.partId} disabled={!scope.bookId} onChange={(e) => change({ partId: e.target.value })}>
              <option value="">{scope.bookId ? 'Toutes' : 'Choisir un tome'}</option>{s.parts.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}</select></div>
          <div><label className="label">Chapitre</label>
            <select className="input" value={scope.chapterId} disabled={!scope.bookId} onChange={(e) => change({ chapterId: e.target.value })}>
              <option value="">{scope.bookId ? 'Tous' : 'Choisir un tome'}</option>{s.chapters.map((c) => <option key={c.id} value={c.id}>{c.displayNumber ? `${c.displayNumber}. ` : ''}{c.title}</option>)}</select></div>
          </>)}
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
                <MomentSelect year={scope.year} bookId={scope.bookId} value={scope.moment} disabled={!scope.year} onChange={(v) => change({ moment: v })} /></div>
            </>
          )}
          {reader && scope.year && <label className="flex items-end gap-1 pb-2 text-sm"><input type="checkbox" checked={scope.reader} onChange={(e) => change({ reader: e.target.checked })} /> Mode lecteur</label>}
        </div>
      )}
    </div>
  )
}
