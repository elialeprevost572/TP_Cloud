import { useCallback, useEffect, useRef, useState } from 'react'
import { get } from './api'

/**
 * Charge une ressource ; `reload` relance la requête. `path` null = ne rien charger.
 * Seule la réponse de la dernière requête est retenue : une réponse plus ancienne qui arrive
 * en retard (saisie rapide d'une année, par exemple) est ignorée.
 */
export function useApi<T>(path: string | null, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const latest = useRef(0)
  const load = useCallback(async () => {
    if (!path) return
    const id = ++latest.current
    setLoading(true)
    try {
      const d = await get<T>(path)
      if (id !== latest.current) return
      setData(d)
      setError(null)
    } catch (e) {
      if (id !== latest.current) return
      setError((e as Error).message)
    } finally {
      if (id === latest.current) setLoading(false)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [path, ...deps])
  useEffect(() => { void load() }, [load])
  return { data, error, loading, reload: load, setData }
}
