import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { session } from '../api'
import { useApi } from '../hooks'
import type { Me } from '../types'

const link = ({ isActive }: { isActive: boolean }) =>
  `block rounded px-3 py-2 text-sm ${isActive ? 'bg-indigo-50 font-semibold text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300' : 'hover:bg-stone-100 dark:hover:bg-stone-800'}`

export default function Layout() {
  const nav = useNavigate()
  const { data: me } = useApi<Me>('/api/catalog/auth/me')
  const toggleTheme = () => {
    const dark = document.documentElement.classList.toggle('dark')
    localStorage.setItem('lum.theme', dark ? 'dark' : 'light')
  }
  const logout = () => {
    session.clear()
    nav('/login')
  }
  return (
    <div className="flex min-h-screen">
      <aside className="w-56 shrink-0 border-r border-stone-200 p-4 dark:border-stone-800">
        <div className="mb-6">
          <div className="text-lg font-bold">LUM</div>
          <div className="text-xs text-stone-500">Literary Universe Manager</div>
        </div>
        {me && (
          <div className="mb-6">
            <label className="label">Espace de travail</label>
            <select className="input" value={session.workspace ?? ''} onChange={(e) => { session.setWorkspace(e.target.value); window.location.href = '/' }}>
              {me.workspaces.map((w) => <option key={w.id} value={w.id}>{w.name}{w.demo ? ' (démo)' : ''}</option>)}
            </select>
          </div>
        )}
        <nav className="space-y-1">
          <NavLink to="/" end className={link}>Bibliothèque</NavLink>
          <NavLink to="/characters" className={link}>Personnages</NavLink>
          <NavLink to="/settings" className={link}>Rangs et statistiques</NavLink>
        </nav>
        <div className="mt-8 space-y-2 text-sm">
          <button className="btn-ghost w-full justify-center" onClick={toggleTheme}>Mode clair / sombre</button>
          {me && <div className="text-xs text-stone-500">{me.displayName} · {me.email}</div>}
          <button className="text-xs text-stone-500 underline" onClick={logout}>Se déconnecter</button>
        </div>
      </aside>
      <main className="min-w-0 flex-1 p-6"><Outlet /></main>
    </div>
  )
}
