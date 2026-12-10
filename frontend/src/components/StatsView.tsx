import { CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { Stats } from '../types'
import { when } from '../types'

const COLORS = ['#4f46e5', '#059669', '#d97706', '#dc2626', '#0891b2', '#7c3aed']

/** Évolution des relevés : graphique, moyennes annuelles, meilleur relevé annuel et maximums (distincts). */
export default function StatsView({ stats }: { stats: Stats }) {
  if (!stats.snapshots.length) return <p className="text-stone-500">Aucun relevé.</p>
  const data = stats.snapshots.map((s) => ({ name: when(s.date), ...s.values, Moyenne: s.average ?? undefined }))
  return (
    <div className="space-y-6">
      <div className="card h-80">
        <ResponsiveContainer width="100%" height="100%">
          <LineChart data={data} margin={{ left: 0, right: 16, top: 8, bottom: 8 }}>
            <CartesianGrid strokeDasharray="3 3" opacity={0.3} />
            <XAxis dataKey="name" tick={{ fontSize: 10 }} interval={0} angle={-20} textAnchor="end" height={90} />
            <YAxis domain={[0, 'auto']} />
            <Tooltip />
            <Legend verticalAlign="top" height={30} />
            {stats.indicators.map((k, i) => <Line key={k} type="monotone" dataKey={k} stroke={COLORS[i % COLORS.length]} connectNulls={false} dot />)}
            <Line type="monotone" dataKey="Moyenne" stroke="#78716c" strokeDasharray="5 5" dot={false} />
          </LineChart>
        </ResponsiveContainer>
      </div>
      <div className="grid gap-4 md:grid-cols-2">
        <div className="card">
          <h3 className="mb-2 font-semibold">Moyennes annuelles et meilleur relevé de l’année</h3>
          <table className="w-full text-sm">
            <thead className="text-left text-stone-500"><tr><th>Année</th>{stats.indicators.map((k) => <th key={k}>{k}</th>)}<th>Meilleur relevé</th></tr></thead>
            <tbody>{stats.annual.map((a) => (
              <tr key={a.year} className="border-t border-stone-200 dark:border-stone-800">
                <td className="py-1">{a.year}</td>
                {stats.indicators.map((k) => <td key={k}>{a.annualAverages[k] ?? '—'}</td>)}
                <td className="text-xs">{a.bestSnapshot ? `${a.bestSnapshot.date.label ?? a.year} (${a.bestSnapshot.average})` : '—'}</td>
              </tr>))}</tbody>
          </table>
        </div>
        <div className="card">
          <h3 className="mb-2 font-semibold">Maximums par caractéristique</h3>
          <ul className="text-sm">{stats.indicators.map((k) => (
            <li key={k}><b>{k}</b> : {stats.maxima[k] ? `${stats.maxima[k]!.value} (${when(stats.maxima[k]!.date)})` : 'inconnu'}</li>))}</ul>
          {stats.latest && <p className="mt-3 text-sm text-stone-500">Dernière valeur connue : {when(stats.latest.date)}{stats.latest.average != null ? `, moyenne ${stats.latest.average}` : ''}</p>}
          <p className="mt-2 text-xs text-stone-400">Une valeur absente est inconnue et n’entre pas dans les moyennes ; la moyenne d’un relevé n’est calculée que si les cinq valeurs sont connues.</p>
        </div>
      </div>
    </div>
  )
}
