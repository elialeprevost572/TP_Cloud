import { useState } from 'react'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import type { Me } from '../types'

type Member = { id: string; email: string; displayName: string; role: string }
const ROLES: Record<string, string> = { OWNER: 'Propriétaire', ADMIN: 'Administrateur', AUTHOR: 'Auteur', EDITOR: 'Éditeur', READER: 'Lecteur' }

/** Profil, mot de passe, espaces de travail et membres. */
export default function Account() {
  const me = useApi<Me>('/api/catalog/auth/me')
  const members = useApi<Member[]>('/api/catalog/members')
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const run = async (f: () => Promise<unknown>, ok: string, after?: () => void) => {
    setError(null)
    setMessage(null)
    try { await f(); setMessage(ok); after?.() } catch (e) { setError((e as Error).message) }
  }
  const [name, setName] = useState('')
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [wsName, setWsName] = useState('')
  const [newWs, setNewWs] = useState('')
  const [email, setEmail] = useState('')
  const [role, setRole] = useState('AUTHOR')
  if (!me.data) return <p>Chargement…</p>
  const mine = me.data.workspaces.find((w) => w.id === localStorage.getItem('lum.workspace'))
  const canManage = mine?.role === 'OWNER' || mine?.role === 'ADMIN'

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold">Compte et équipe</h1>
      {message && <p className="rounded bg-green-50 p-2 text-sm text-green-800 dark:bg-green-950 dark:text-green-200">{message}</p>}
      {error && <p className="rounded bg-red-50 p-2 text-sm text-red-700 dark:bg-red-950 dark:text-red-300">{error}</p>}

      <section className="card grid gap-4 md:grid-cols-2">
        <form className="space-y-2" onSubmit={(e) => { e.preventDefault(); void run(() => patch('/api/catalog/auth/profile', { displayName: name }), 'Profil mis à jour', () => { void me.reload() }) }}>
          <h2 className="font-semibold">Profil</h2>
          <p className="text-sm text-stone-500">{me.data.email}</p>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder={me.data.displayName} required />
          <button className="btn">Enregistrer</button>
        </form>
        <form className="space-y-2" onSubmit={(e) => { e.preventDefault(); void run(() => post('/api/catalog/auth/password', { currentPassword: current, newPassword: next }), 'Mot de passe modifié', () => { setCurrent(''); setNext('') }) }}>
          <h2 className="font-semibold">Mot de passe</h2>
          <input className="input" type="password" value={current} onChange={(e) => setCurrent(e.target.value)} placeholder="Mot de passe actuel" required autoComplete="current-password" />
          <input className="input" type="password" value={next} onChange={(e) => setNext(e.target.value)} placeholder="Nouveau (8 caractères minimum)" required minLength={8} autoComplete="new-password" />
          <button className="btn">Changer</button>
        </form>
      </section>

      <section className="card space-y-3">
        <h2 className="font-semibold">Espace de travail : {mine?.name}</h2>
        <p className="text-xs text-stone-500">Votre rôle : {ROLES[mine?.role ?? ''] ?? mine?.role}. Un changement de rôle s’applique à la prochaine connexion de la personne concernée.</p>
        {canManage && (
          <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => patch('/api/catalog/workspaces/current', { name: wsName }), 'Espace renommé', () => { void me.reload(); setWsName('') }) }}>
            <input className="input" value={wsName} onChange={(e) => setWsName(e.target.value)} placeholder="Nouveau nom de l’espace" required /><button className="btn">Renommer</button>
          </form>
        )}
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => post('/api/catalog/workspaces', { name: newWs }), 'Espace créé : choisissez-le dans le menu de gauche', () => { void me.reload(); setNewWs('') }) }}>
          <input className="input" value={newWs} onChange={(e) => setNewWs(e.target.value)} placeholder="Créer un autre espace de travail" required /><button className="btn-ghost">Créer</button>
        </form>
      </section>

      <section className="card space-y-3">
        <h2 className="font-semibold">Membres</h2>
        <ul className="divide-y divide-stone-200 text-sm dark:divide-stone-800">
          {(members.data ?? []).map((m) => (
            <li key={m.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <div><b>{m.displayName}</b> <span className="text-stone-500">{m.email}</span></div>
              <div className="flex items-center gap-2">
                {canManage ? (
                  <select className="input w-40" value={m.role} onChange={(e) => void run(() => patch(`/api/catalog/members/${m.id}`, { role: e.target.value }), 'Rôle modifié', () => { void members.reload() })}>
                    {Object.entries(ROLES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
                ) : <span className="tag">{ROLES[m.role]}</span>}
                {canManage && <button className="text-xs text-stone-600 underline" onClick={() => { if (window.confirm(`Générer un mot de passe provisoire pour ${m.displayName} ?`)) void run(async () => { const r = await post<{ temporaryPassword: string }>(`/api/catalog/members/${m.id}/reset-password`); setMessage(`Mot de passe provisoire de ${m.displayName} (affiché une seule fois) : ${r.temporaryPassword}`) }, '') }}>Réinitialiser le mot de passe</button>}
                {(canManage || m.id === me.data?.id) && <button className="text-xs text-red-600 underline" onClick={() => { if (window.confirm('Retirer ce membre de l’espace ?')) void run(() => del(`/api/catalog/members/${m.id}`), 'Membre retiré', () => { void members.reload() }) }}>Retirer</button>}
              </div>
            </li>
          ))}
        </ul>
        {canManage && (
          <form className="flex flex-wrap gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => post('/api/catalog/members', { email, role }), 'Membre ajouté', () => { setEmail(''); void members.reload() }) }}>
            <input className="input min-w-[min(16rem,100%)] flex-1" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="E-mail d’un compte existant" required />
            <select className="input w-40" value={role} onChange={(e) => setRole(e.target.value)}>{Object.entries(ROLES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
            <button className="btn">Ajouter</button>
          </form>
        )}
        <p className="text-xs text-stone-500">Sans service de messagerie, la personne doit d’abord créer son compte ; vous l’ajoutez ensuite par son e-mail.</p>
      </section>
    </div>
  )
}
