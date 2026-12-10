import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, session } from '../api'
import type { Me } from '../types'

type Tokens = { accessToken: string; refreshToken: string }

export default function Login() {
  const nav = useNavigate()
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [email, setEmail] = useState('demo@lum.local')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const path = mode === 'login' ? '/api/catalog/auth/login' : '/api/catalog/auth/register'
      const body = mode === 'login' ? { email, password } : { email, password, displayName }
      const r = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
      if (!r.ok) throw new Error((await r.json().catch(() => ({}))).detail || `Erreur ${r.status}`)
      const t: Tokens = await r.json()
      session.setTokens(t.accessToken, t.refreshToken)
      const me = await api<Me>('/api/catalog/auth/me')
      if (me.workspaces[0]) session.setWorkspace(me.workspaces[0].id)
      nav('/')
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center p-4">
      <form onSubmit={submit} className="card w-full max-w-sm space-y-3">
        <h1 className="text-xl font-bold">LUM</h1>
        <p className="text-sm text-stone-500">{mode === 'login' ? 'Connexion' : 'Créer un compte'}</p>
        {mode === 'register' && (
          <div><label className="label">Nom affiché</label><input className="input" value={displayName} onChange={(e) => setDisplayName(e.target.value)} required /></div>
        )}
        <div><label className="label">Adresse électronique</label><input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} required /></div>
        <div><label className="label">Mot de passe</label><input className="input" type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={8} required /></div>
        {error && <p className="text-sm text-red-600">{error}</p>}
        <button className="btn w-full justify-center" disabled={busy}>{mode === 'login' ? 'Se connecter' : 'Créer le compte'}</button>
        <button type="button" className="w-full text-center text-xs text-stone-500 underline" onClick={() => setMode(mode === 'login' ? 'register' : 'login')}>
          {mode === 'login' ? 'Pas encore de compte ? En créer un' : 'Déjà un compte ? Se connecter'}
        </button>
        <p className="text-xs text-stone-400">Démonstration : demo@lum.local (voir <code>tools/seed_demo.py</code>).</p>
      </form>
    </div>
  )
}
