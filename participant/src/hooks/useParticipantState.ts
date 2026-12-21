import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { participantApi } from '../api/participant'
import type { ParticipantMeResponse } from '../api/types'

export type ParticipantSessionState =
  | { status: 'loading' }
  | { status: 'unauthenticated' }
  | { status: 'authenticated'; me: ParticipantMeResponse }

const POLL_INTERVAL_MS = 10_000

export function useParticipantState() {
  const [state, setState] = useState<ParticipantSessionState>({ status: 'loading' })

  const refresh = useCallback(async () => {
    try {
      const me = await participantApi.me()
      setState({ status: 'authenticated', me })
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        setState({ status: 'unauthenticated' })
      }
    }
  }, [])

  useEffect(() => {
    void refresh()
  }, [refresh])

  useEffect(() => {
    if (state.status !== 'authenticated') return
    const interval = setInterval(() => void refresh(), POLL_INTERVAL_MS)
    const onFocus = () => void refresh()
    window.addEventListener('focus', onFocus)
    return () => {
      clearInterval(interval)
      window.removeEventListener('focus', onFocus)
    }
  }, [state.status, refresh])

  const logout = useCallback(async () => {
    try {
      await participantApi.logout()
    } catch {
      // the local session is cleared regardless of the server response
    }
    setState({ status: 'unauthenticated' })
  }, [])

  return { state, refresh, logout }
}
