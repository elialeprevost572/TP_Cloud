import { Link } from 'react-router-dom'
import type { BingoBook } from '../types'
import { STATUS_LABEL, when } from '../types'

export function ageText(b: BingoBook): string | null {
  const a = b.age
  if (!a || a.value == null) return null
  if (a.kind === 'APPROXIMATIF') return `≈ ${a.value} ans (estimé d’après ${a.basedOnYear})`
  if (a.kind === 'DECLARE') return `${a.value} ans (déclaré en ${a.year})`
  return `${a.value} ans`
}

const STATUS: Record<string, string> = { VIVANT: 'Vivant', DECEDE: 'Décédé', DESERTEUR: 'Déserteur', PARTI: 'Parti' }

/** Résumé d'un personnage à une date donnée : sert l'infobulle et le panneau latéral. */
export default function QuickSheet({ sheet, compact = false, onClose }: { sheet: BingoBook; compact?: boolean; onClose?: () => void }) {
  const s = sheet.sections
  const org = s.organization.filter((o) => !o.to).map((o) => String(o.organization)).join(', ') || s.organization.map((o) => String(o.organization)).slice(-1)[0]
  const parent = s.parent.map((p) => `${p.organization}${p.validationStatus !== 'CONFIRME' ? ` (${STATUS_LABEL[p.validationStatus ?? ''] ?? ''})` : ''}`).join(', ')
  const command = s.command.filter((c) => !c.to).map((c) => String(c.function)).join(', ')
  const latest = s.timeline.latest
  return (
    <div className="space-y-2 text-sm">
      <div className="flex items-start justify-between gap-2">
        <div>
          <div className="text-base font-bold">{sheet.displayName}</div>
          {sheet.asOf ? <div className="text-xs text-stone-500">État connu en {sheet.asOf.year}</div> : null}
        </div>
        {onClose && <button className="text-stone-400 hover:text-stone-700" onClick={onClose} aria-label="Fermer">✕</button>}
      </div>
      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
        {ageText(sheet) && <><dt className="text-stone-500">Âge</dt><dd>{ageText(sheet)}</dd></>}
        {org && <><dt className="text-stone-500">Organisation</dt><dd>{org}</dd></>}
        {parent && <><dt className="text-stone-500">Parent divin</dt><dd>{parent}</dd></>}
        {command && <><dt className="text-stone-500">Fonction</dt><dd>{command}</dd></>}
        <dt className="text-stone-500">Rang</dt><dd><b>{sheet.currentRank ?? '—'}</b></dd>
        <dt className="text-stone-500">Statut</dt><dd>{STATUS[sheet.narrativeStatus] ?? sheet.narrativeStatus}</dd>
      </dl>
      {!compact && latest && (
        <div className="rounded bg-stone-100 p-2 text-xs dark:bg-stone-800">
          Dernier relevé ({when(latest.date)}) : {Object.entries(latest.values).filter(([, v]) => v != null).map(([k, v]) => `${k} ${v}`).join(' · ')}
          {latest.average != null && <> · moyenne {latest.average}</>}
        </div>
      )}
      {!compact && s.weapons.length > 0 && <div><span className="text-stone-500">Armes : </span>{s.weapons.map((w) => String(w.name)).join(' · ')}</div>}
      {!compact && sheet.description && <p className="line-clamp-4 text-xs text-stone-500">{sheet.description}</p>}
      <div className="flex flex-wrap gap-2 pt-1 text-xs">
        <Link className="text-indigo-600 underline" to={`/characters/${sheet.id}`}>Bingo Book</Link>
        <Link className="text-indigo-600 underline" to={`/characters/${sheet.id}?tab=stats`}>Statistiques</Link>
        <Link className="text-indigo-600 underline" to={`/characters/${sheet.id}?tab=appearances`}>Apparitions</Link>
      </div>
    </div>
  )
}
