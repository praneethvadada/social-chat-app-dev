import { useCallback, useEffect, useState } from 'react'
import { toApiError, type ApiError } from '@/services/api/client'

export type QueryState<T> = { status: 'loading' } | { status: 'error'; error: ApiError } | { status: 'success'; data: T }

/** Minimal data-loading hook giving every screen explicit loading / error / success states. */
export function useApiQuery<T>(fn: () => Promise<T>, deps: unknown[]) {
  const [state, setState] = useState<QueryState<T>>({ status: 'loading' })
  const [tick, setTick] = useState(0)
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const run = useCallback(fn, deps)
  useEffect(() => {
    let cancelled = false
    setState({ status: 'loading' })
    run().then((data) => !cancelled && setState({ status: 'success', data }))
      .catch((e) => !cancelled && setState({ status: 'error', error: toApiError(e) }))
    return () => { cancelled = true }
  }, [run, tick])
  return { state, refetch: () => setTick((t) => t + 1) }
}
