import { useApi } from '../hooks'

export type TimelineRow = { kind: string; title: string; year?: number | null; label?: string | null; sort_key?: number | null; detail?: string | null; event?: string | null }

const KIND: Record<string, { icon: string; label: string; tone: string }> = {
  RANG: { icon: '🎖️', label: 'Rang', tone: 'bg-amber-50 border-amber-200 dark:bg-amber-950/40 dark:border-amber-900' },
  RELEVE: { icon: '📊', label: 'Relevé', tone: 'bg-indigo-50 border-indigo-200 dark:bg-indigo-950/40 dark:border-indigo-900' },
  SAUVETAGE: { icon: '🛟', label: 'Sauvetage', tone: 'bg-emerald-50 border-emerald-200 dark:bg-emerald-950/40 dark:border-emerald-900' },
  DECES: { icon: '🕯️', label: 'Décès', tone: 'bg-stone-100 border-stone-300 dark:bg-stone-800 dark:border-stone-700' },
  BATAILLE: { icon: '⚔️', label: 'Bataille', tone: 'bg-rose-50 border-rose-200 dark:bg-rose-950/40 dark:border-rose-900' },
}
const FALLBACK = { icon: '📌', label: '', tone: 'bg-violet-50 border-violet-200 dark:bg-violet-950/40 dark:border-violet-900' }
const kindLabel = (k: string) => KIND[k]?.label || (k.charAt(0) + k.slice(1).toLowerCase().replace(/_/g, ' '))

/**
 * Chronologie d'un personnage : une section par année, un bloc par moment de l'année, et dans chaque bloc tout ce qui s'y passe
 * (rang, relevé, événement, sauvetage) réuni au même endroit plutôt qu'en lignes séparées.
 */
export default function TimelineView({ characterId, period }: { characterId: string; period: string }) {
  const rows = useApi<TimelineRow[]>(`/api/characters/${characterId}/timeline${period ? `?${period.slice(1)}` : ''}`, [period])
  if (rows.error) return <p className="text-red-600">{rows.error}</p>
  if (!rows.data) return <p>Chargement…</p>
  if (rows.data.length === 0) return <p className="card text-sm text-stone-500">Rien à afficher{period ? ' pour cette période' : ''}.</p>

  // année → moment → éléments, dans l'ordre reçu (déjà chronologique)
  const years = new Map<string, Map<string, TimelineRow[]>>()
  for (const r of rows.data) {
    const y = r.year != null ? String(r.year) : 'Date inconnue'
    const m = r.label ?? ''
    if (!years.has(y)) years.set(y, new Map())
    const moments = years.get(y)!
    if (!moments.has(m)) moments.set(m, [])
    moments.get(m)!.push(r)
  }

  return (
    <div className="space-y-6">
      {[...years.entries()].map(([year, moments]) => (
        <section key={year} className="card">
          <h3 className="mb-3 text-xl font-bold text-indigo-700 dark:text-indigo-300">{year}</h3>
          <ol className="relative space-y-4 border-l-2 border-indigo-200 pl-5 dark:border-indigo-900">
            {[...moments.entries()].map(([moment, items]) => (
              <li key={moment} className="relative">
                <span className="absolute -left-[1.65rem] top-1.5 h-3 w-3 rounded-full border-2 border-white bg-indigo-500 dark:border-stone-900" />
                <div className="mb-1 text-sm font-semibold text-stone-700 dark:text-stone-200">{moment || 'Dans l’année (moment non précisé)'}</div>
                <ul className="grid gap-2 md:grid-cols-2">
                  {items.map((r, i) => {
                    const k = KIND[r.kind] ?? FALLBACK
                    return (
                      <li key={i} className={`rounded-lg border px-3 py-2 text-sm ${k.tone}`}>
                        <div className="flex items-center gap-2"><span aria-hidden>{k.icon}</span><span className="text-xs font-semibold uppercase tracking-wide text-stone-500">{kindLabel(r.kind)}</span></div>
                        <div className="font-medium">{r.kind === 'RANG' ? `Rang ${r.title}` : r.title}</div>
                        {r.event && <div className="text-xs text-stone-600 dark:text-stone-300">Événement : {r.event}</div>}
                        {r.detail && <div className="text-xs text-stone-600 dark:text-stone-300">{r.detail}</div>}
                      </li>
                    )
                  })}
                </ul>
              </li>
            ))}
          </ol>
        </section>
      ))}
    </div>
  )
}
