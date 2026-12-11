import { useState } from 'react'
import { Link } from 'react-router-dom'
import { post } from '../api'
import OrganizationForm from '../components/OrganizationForm'
import { useApi } from '../hooks'
import ScopeFilter from '../components/ScopeFilter'
import { useScope } from '../scope'
import { ORG_TYPE_LABEL, when, type Organization } from '../types'

/** Registre des organisations : une organisation existe une seule fois et reçoit des membres dans le temps. */
export default function Organizations() {
  const sc = useScope()
  const p = sc.params()
  // Seules les organisations qui ont au moins un membre dans le périmètre (série, tome, partie, chapitre) sont listées
  for (const k of ['organizationId', 'view_mode', 'as_of', 'as_of_ordinal']) p.delete(k)
  const list = useApi<Organization[]>(`/api/characters/organizations?${p}`, [p.toString()])
  const [creating, setCreating] = useState(false)
  const items = list.data ?? []
  const byType = new Map<string, Organization[]>()
  for (const o of items) byType.set(o.orgType, [...(byType.get(o.orgType) ?? []), o])

  return (
    <div className="space-y-4">
      <header className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">Organisations</h1>
        <button className="btn" onClick={() => setCreating(!creating)}>Nouvelle organisation</button>
      </header>
      <ScopeFilter s={sc} show={{ organization: false, date: false }} />
      {list.error && <p className="text-red-600">{list.error}</p>}
      {creating && <OrganizationForm organizations={sc.organizations} onCancel={() => setCreating(false)} onSave={async (b) => { await post('/api/characters/organizations', b); setCreating(false); void list.reload() }} />}
      {[...byType.entries()].map(([type, orgs]) => (
        <section key={type} className="card">
          <h2 className="mb-2 font-semibold">{ORG_TYPE_LABEL[type] ?? type}</h2>
          <table className="w-full text-sm">
            <thead className="text-left text-stone-500"><tr><th>Nom</th><th>Parente</th><th>Création</th><th>Membres</th></tr></thead>
            <tbody>{orgs.map((o) => (
              <tr key={o.id} className="border-t border-stone-200 dark:border-stone-800">
                <td className="py-1"><Link className="text-indigo-600 underline" to={`/organizations/${o.id}`}>{o.symbol ? `${o.symbol} ` : ''}{o.name}</Link></td>
                <td>{o.parentName ?? '—'}</td><td>{o.founded ? when(o.founded) : '—'}</td><td>{o.memberCount}</td>
              </tr>))}</tbody>
          </table>
        </section>
      ))}
      {list.data && items.length === 0 && !creating && <p className="text-stone-500">Aucune organisation. Créez un bungalow, une faction ou une armée, puis rattachez-y des personnages depuis leur fiche.</p>}
    </div>
  )
}
