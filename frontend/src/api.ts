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

type RefreshResult = 'ok' | 'rejected' | 'unavailable'
let refreshing: Promise<RefreshResult> | null = null
const wait = (ms: number) => new Promise((r) => setTimeout(r, ms))

/**
 * Renouvelle la session. Plusieurs requêtes qui expirent ensemble partagent un seul renouvellement.
 * « rejected » : le serveur refuse le jeton (expiré pour de bon, compte supprimé) → il faut se reconnecter.
 * « unavailable » : coupure passagère (veille de l'ordinateur, service qui redémarre) → on réessaie, et on garde la session.
 */
function refresh(): Promise<RefreshResult> {
  if (!refreshing) refreshing = doRefresh().finally(() => { refreshing = null })
  return refreshing
}

async function doRefresh(): Promise<RefreshResult> {
  const token = localStorage.getItem(REFRESH)
  if (!token) return 'rejected'
  for (let attempt = 0; attempt < 4; attempt++) {
    try {
      const r = await fetch('/api/catalog/auth/refresh', {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ refreshToken: token }),
      })
      if (r.ok) {
        const t = await r.json()
        session.setTokens(t.accessToken, t.refreshToken)
        return 'ok'
      }
      if (r.status === 401 || r.status === 403) return 'rejected'
    } catch { /* réseau indisponible : on réessaie */ }
    await wait(700 * (attempt + 1))
  }
  return 'unavailable'
}

export async function api<T = unknown>(path: string, init: RequestInit & { json?: unknown } = {}, retry = true): Promise<T> {
  const headers = new Headers(init.headers)
  if (init.json !== undefined) headers.set('Content-Type', 'application/json')
  if (session.access) headers.set('Authorization', `Bearer ${session.access}`)
  if (session.workspace) headers.set('X-Workspace-Id', session.workspace)
  const used = session.access
  const r = await fetch(path, { ...init, headers, body: init.json !== undefined ? JSON.stringify(init.json) : init.body })
  if (r.status === 401 && retry) {
    // Une autre requête a déjà renouvelé la session pendant que celle-ci était en vol : on réessaie avec le nouveau jeton.
    if (session.access && session.access !== used) return api<T>(path, init, false)
    const result = await refresh()
    if (result === 'ok') return api<T>(path, init, false)
    if (result === 'unavailable') throw new ApiError(503, 'Le serveur ne répond pas pour le moment. Réessayez dans un instant : votre session est conservée.')
  }
  if (r.status === 401 && !retry) {
    // Session renouvelée mais refusée par un service : problème côté serveur, pas une session perdue. On ne déconnecte pas.
    throw new ApiError(401, 'Un service a refusé la session. Rechargez la page ; si cela persiste, redémarrez l’application.')
  }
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
