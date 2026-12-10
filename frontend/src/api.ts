// Client HTTP : jeton d'accès + espace de travail sur chaque requête, rafraîchissement automatique sur 401.

const ACCESS = 'lum.access'
const REFRESH = 'lum.refresh'
const WORKSPACE = 'lum.workspace'

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message)
  }
}

export const session = {
  get access() { return localStorage.getItem(ACCESS) },
  get workspace() { return localStorage.getItem(WORKSPACE) },
  setTokens(access: string, refresh: string) {
    localStorage.setItem(ACCESS, access)
    localStorage.setItem(REFRESH, refresh)
  },
  setWorkspace(id: string) { localStorage.setItem(WORKSPACE, id) },
  clear() {
    localStorage.removeItem(ACCESS)
    localStorage.removeItem(REFRESH)
    localStorage.removeItem(WORKSPACE)
  },
}

async function refresh(): Promise<boolean> {
  const token = localStorage.getItem(REFRESH)
  if (!token) return false
  const r = await fetch('/api/catalog/auth/refresh', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ refreshToken: token }),
  })
  if (!r.ok) return false
  const t = await r.json()
  session.setTokens(t.accessToken, t.refreshToken)
  return true
}

export async function api<T = unknown>(path: string, init: RequestInit & { json?: unknown } = {}, retry = true): Promise<T> {
  const headers = new Headers(init.headers)
  if (init.json !== undefined) headers.set('Content-Type', 'application/json')
  if (session.access) headers.set('Authorization', `Bearer ${session.access}`)
  if (session.workspace) headers.set('X-Workspace-Id', session.workspace)
  const r = await fetch(path, { ...init, headers, body: init.json !== undefined ? JSON.stringify(init.json) : init.body })
  if (r.status === 401 && retry && (await refresh())) return api<T>(path, init, false)
  if (r.status === 401) {
    session.clear()
    window.location.href = '/login'
    throw new ApiError(401, 'Session expirée')
  }
  if (!r.ok) {
    let msg = `Erreur ${r.status}`
    try {
      const p = await r.json()
      msg = p.detail || p.title || msg
    } catch { /* corps vide */ }
    throw new ApiError(r.status, msg)
  }
  if (r.status === 204) return undefined as T
  const type = r.headers.get('Content-Type') || ''
  return (type.includes('json') ? r.json() : r.text()) as Promise<T>
}

export const get = <T,>(p: string) => api<T>(p)
export const post = <T,>(p: string, json?: unknown) => api<T>(p, { method: 'POST', json: json ?? {} })
export const put = <T,>(p: string, json?: unknown) => api<T>(p, { method: 'PUT', json: json ?? {} })
export const patch = <T,>(p: string, json?: unknown) => api<T>(p, { method: 'PATCH', json: json ?? {} })
export const del = <T,>(p: string) => api<T>(p, { method: 'DELETE' })
