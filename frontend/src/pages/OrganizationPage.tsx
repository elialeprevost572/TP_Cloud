import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { del, patch } from '../api'
import OrganizationForm from '../components/OrganizationForm'
import CustomFieldsForm from '../components/CustomFieldsForm'
import UniversesPanel from '../components/UniversesPanel'
import { useApi } from '../hooks'
import { ORG_TYPE_LABEL, STATUS_LABEL, when, type Organization, type OrganizationDetail } from '../types'

export default function OrganizationPage() {
  const { organizationId } = useParams()
  const nav = useNavigate()
  const org = useApi<OrganizationDetail>(`/api/characters/organizations/${organizationId}`)
  const all = useApi<Organization[]>('/api/characters/organizations')
  const [editing, setEditing] = useState(false)
  const [error, setError] = useState<string | null>(null)
  if (org.error) return <p className="text-red-600">{org.error}</p>
  if (!org.data) return <p>Chargement…</p>
  const o = org.data
  const period = (f?: { year: number; label?: string | null } | null, t?: { year: number; label?: string | null } | null) =>
    `${f ? when(f) : 'début inconnu'} → ${t ? when(t) : 'aujourd’hui'}`

  return (
    <div className="space-y-6">
      <nav className="text-sm text-stone-500"><Link to="/organizations" className="underline">Organisations</Link> › {o.name}</nav>
      <header className="space-y-1">
        <div className="flex flex-wrap items-baseline gap-3">
          <h1 className="text-2xl font-bold">{o.symbol ? `${o.symbol} ` : ''}{o.name}</h1>
          <span className="tag">{ORG_TYPE_LABEL[o.orgType] ?? o.orgType}</span>
          <button className="text-xs text-indigo-600 underline" onClick={() => setEditing(!editing)}>Modifier</button>
          <button className="text-xs text-red-600 underline" onClick={async () => {
            if (!window.confirm(`Supprimer l’organisation « ${o.name} » ?`)) return
            setError(null)
            try { await del(`/api/characters/organizations/${o.id}`); nav('/organizations') } catch (e) { setError((e as Error).message) }
          }}>Supprimer</button>
        </div>
        {o.parentName && <p className="text-sm text-stone-500">Dépend de <Link className="underline" to={`/organizations/${o.parentId}`}>{o.parentName}</Link></p>}
        <p className="text-sm text-stone-500">Création : {o.founded ? when(o.founded) : 'non renseignée'}{o.dissolved ? ` · dissolution : ${when(o.dissolved)}` : ''}</p>
        {o.description && <p className="text-sm whitespace-pre-line">{o.description}</p>}
        {error && <p className="text-sm text-red-600">{error}</p>}
      </header>
      {editing && <OrganizationForm initial={o} organizations={all.data ?? []} onCancel={() => setEditing(false)}
        onSave={async (b) => { await patch(`/api/characters/organizations/${o.id}`, b); setEditing(false); void org.reload(); void all.reload() }} />}

      <UniversesPanel entity="ORGANIZATION" entityId={o.id} />
      <CustomFieldsForm entity="ORGANIZATION" entityId={o.id} />
      <section className="card">
        <h2 className="mb-2 font-semibold">Membres ({o.members.length})</h2>
        <ul className="space-y-1 text-sm">
          {o.members.map((m) => (
            <li key={m.id}><Link className="text-indigo-600 underline" to={`/characters/${m.characterId}`}>{m.characterName}</Link>
              {m.relationKind === 'PARENT' ? ' (parent divin)' : ''}{m.role ? ` — ${m.role}` : ''} <span className="text-stone-500">{period(m.from, m.to)}</span>
              {m.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[m.validationStatus]}</span>}</li>
          ))}
          {o.members.length === 0 && <li className="text-stone-500">Aucun membre. Rattachez un personnage depuis l’onglet « Organisations » de sa fiche.</li>}
        </ul>
      </section>
      <section className="card">
        <h2 className="mb-2 font-semibold">Commandement ({o.commands.length})</h2>
        <ul className="space-y-1 text-sm">
          {o.commands.map((c) => (
            <li key={c.id}><Link className="text-indigo-600 underline" to={`/characters/${c.characterId}`}>{c.characterName}</Link> — {c.function} <span className="text-stone-500">{period(c.from, c.to)}</span>
              {c.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[c.validationStatus]}</span>}</li>
          ))}
          {o.commands.length === 0 && <li className="text-stone-500">Aucun commandement.</li>}
        </ul>
        <p className="mt-2 text-xs text-stone-400">Plusieurs chefs simultanés sont possibles.</p>
      </section>
      {o.children.length > 0 && (
        <section className="card"><h2 className="mb-2 font-semibold">Sous-organisations</h2>
          <ul className="text-sm">{o.children.map((c) => <li key={c.id}><Link className="text-indigo-600 underline" to={`/organizations/${c.id}`}>{c.name}</Link></li>)}</ul></section>
      )}
    </div>
  )
}
