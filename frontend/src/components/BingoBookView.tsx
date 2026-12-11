import { Link } from 'react-router-dom'
import type { BingoBook, Dated, NarrativeDate } from '../types'
import { SEVERITY_LABEL, STATUS_LABEL, when } from '../types'

function Status({ s }: { s?: string }) {
  if (!s || s === 'CONFIRME') return null
  return <span className="tag ml-1 bg-amber-100 text-amber-800 dark:bg-amber-900 dark:text-amber-200">{STATUS_LABEL[s] ?? s}</span>
}

function Period({ from, to }: { from?: NarrativeDate | null; to?: NarrativeDate | null }) {
  if (!from && !to) return null
  return <span className="text-xs text-stone-500"> ({from ? `depuis ${when(from)}` : 'début inconnu'}{to ? `, jusqu’à ${when(to)}` : ''})</span>
}

/** Fiche Bingo Book : 14 rubriques dans un ordre fixe ; les rubriques vides sont masquées (option). */
export default function BingoBookView({ b, showEmpty }: { b: BingoBook; showEmpty: boolean }) {
  const s = b.sections
  const render: Record<string, React.ReactNode> = {
    name: <p className="text-lg font-semibold">{s.name}{b.aliases.length > 1 && <span className="ml-2 text-sm font-normal text-stone-500">alias : {b.aliases.filter((a) => a.value !== s.name).map((a) => a.value).join(', ')}</span>}</p>,
    organization: s.organization.length ? <ul>{s.organization.map((o, i) => <li key={i}>{String(o.organization)}{o.comment ? <span className="text-stone-500">, {String(o.comment)}</span> : null}<Period from={o.from} to={o.to} /><Status s={o.validationStatus} /></li>)}</ul> : null,
    parent: s.parent.length ? <ul>{s.parent.map((o, i) => <li key={i}>{String(o.organization)}{o.comment ? <span className="text-stone-500">, {String(o.comment)}</span> : null}<Status s={o.validationStatus} /></li>)}</ul> : null,
    command: s.command.length ? <ul>{s.command.map((c, i) => <li key={i}>{String(c.function)}{c.organization ? ` — ${c.organization}` : ''}<Period from={c.from} to={c.to} /><Status s={c.validationStatus} />{c.comment ? <div className="text-xs text-stone-500">{String(c.comment)}</div> : null}</li>)}</ul> : null,
    ranks: s.ranks.history.length ? (
      <div>
        <p className="font-mono">{s.ranks.chain}</p>
        {s.ranks.history.some((r) => r.validationStatus !== 'CONFIRME') && (
          <ul className="mt-1 text-xs text-stone-500">{s.ranks.history.filter((r) => r.validationStatus !== 'CONFIRME').map((r, i) => <li key={i}>{r.code} ({when(r.date)}) <Status s={r.validationStatus} /> {r.comment}</li>)}</ul>
        )}
      </div>) : null,
    weapons: s.weapons.length ? <ItemList items={s.weapons} /> : null,
    specialties: s.specialties.length ? <p>{s.specialties.join(', ')}</p> : null,
    powers: s.powers.length ? <ItemList items={s.powers} /> : null,
    techniques: s.techniques.length ? <Techniques items={s.techniques} /> : null,
    timeline: s.timeline.snapshots.length ? (
      <div className="space-y-2">
        {s.timeline.snapshots.map((sn) => (
          <p key={sn.id}>
            <b>{when(sn.date)}{sn.ageStated != null ? `, ${sn.ageStated} ans` : ''}.</b>{' '}
            {Object.entries(sn.values).filter(([, v]) => v != null).map(([k, v]) => `${k} ${v}`).join(' · ')}
            {sn.average != null && <span className="text-stone-500"> · moyenne {sn.average}</span>}
            {sn.rank && <> · <b>Rang : {sn.rank}</b></>}
            {sn.role && <span className="text-stone-600 dark:text-stone-400"> · Rôle : {sn.role}</span>}
            <Status s={sn.validationStatus} />
          </p>
        ))}
      </div>) : null,
    injuries: s.injuries.length ? <ul>{s.injuries.map((i, k) => (
      <li key={k}><b>{when(i.date)}</b> : {i.state}{i.severity ? ` (${SEVERITY_LABEL[i.severity] ?? i.severity})` : ''}
        {i.healedDate ? ` — guéri en ${when(i.healedDate)}` : ''}{i.healer ? `, soigné par ${i.healer}` : ''}<Status s={i.validationStatus ?? 'CONFIRME'} />
        {(i.consequences || i.treatment || i.permanentEffects) && <p className="text-sm text-stone-500">{[i.consequences && `Conséquences : ${i.consequences}`, i.treatment && `Soins : ${i.treatment}`, i.permanentEffects && `Séquelles : ${i.permanentEffects}`].filter(Boolean).join(' · ')}</p>}</li>))}</ul> : null,
    events: s.events.length ? <ul>{s.events.map((e, k) => <li key={k}><b>{e.name}</b> ({when(e.date)}){e.role ? ` — ${e.role}` : ''}</li>)}</ul> : null,
    rescues: s.rescues.length ? <ul>{s.rescues.map((r, k) => <li key={k}>{r.direction === 'SAUVE_PAR' ? 'Sauvé(e) par ' : 'A sauvé '}<Link className="text-indigo-600 underline" to={`/characters/${r.otherId}`}>{r.otherName}</Link> ({when(r.date)}){r.danger ? ` — ${r.danger}` : ''}<Status s={r.validationStatus} /></li>)}</ul> : null,
    departure: s.departure.length ? <ul>{s.departure.map((d, k) => <li key={k}><b>{d.name}</b> ({when(d.date)})<Status s={d.validationStatus} />{d.description && <p className="text-sm text-stone-500">{d.description}</p>}</li>)}</ul> : null,
  }
  return (
    <ol className="space-y-4">
      {b.sectionOrder.map((sec, i) => {
        const content = render[sec.key]
        if (!content && !showEmpty) return null
        return (
          <li key={sec.key}>
            <h3 className="text-sm font-semibold text-stone-500 uppercase">{i + 1}. {sec.title}</h3>
            <div className="mt-1">{content ?? <span className="text-sm text-stone-400">Non renseigné</span>}</div>
          </li>
        )
      })}
    </ol>
  )
}

function ItemList({ items }: { items: Dated[] }) {
  return (
    <ul className="space-y-1">
      {items.map((w, i) => (
        <li key={i}><b>{String(w.name)}</b><Period from={w.from} /><Status s={w.validationStatus} />
          {w.description ? <div className="text-sm text-stone-600 dark:text-stone-400">{String(w.description)}</div> : null}</li>
      ))}
    </ul>
  )
}

function Techniques({ items }: { items: Dated[] }) {
  let category: unknown = undefined
  return (
    <div className="space-y-2">
      {items.map((t, i) => {
        const head = t.category !== category && t.category ? <h4 className="mt-2 text-sm font-semibold">{String(t.category)}</h4> : null
        category = t.category
        return (
          <div key={i}>
            {head}
            <p><b>{String(t.name)}{t.isUltimate ? ' — Technique ultime' : ''}.</b>{t.from ? <span className="text-xs text-stone-500"> ({when(t.from)})</span> : null}<Status s={t.validationStatus} /> {t.description ? String(t.description) : ''}</p>
          </div>
        )
      })}
    </div>
  )
}
