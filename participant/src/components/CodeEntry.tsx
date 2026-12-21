import { useState } from 'react'
import { ApiError } from '../api/client'
import { participantApi } from '../api/participant'
import type { ParticipantMeResponse } from '../api/types'

type Props = {
  onVerified: (me: ParticipantMeResponse) => void
}

export default function CodeEntry({ onVerified }: Props) {
  const [code, setCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    if (!/^\d{6}$/.test(code)) {
      setError('Enter the six-digit code sent to your team by email.')
      return
    }
    setSubmitting(true)
    try {
      const me = await participantApi.verify(code)
      onVerified(me)
    } catch (caught) {
      if (caught instanceof ApiError) {
        if (caught.code === 'RATE_LIMITED') {
          setError('Too many attempts. Please wait a few minutes and try again.')
        } else if (caught.code === 'INVALID_TEAM_CODE') {
          setError('Invalid team code. Check the email sent to all team members.')
        } else {
          setError(caught.message)
        }
      } else {
        setError('Network error — please check your connection and try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <form className="card code-entry" onSubmit={handleSubmit} noValidate>
      <h2>Enter your team code</h2>
      <p className="hint">
        The six-digit code was emailed to every team member at registration. This device will stay
        signed in until you log out.
      </p>
      {error && <p className="banner error" role="alert">{error}</p>}
      <input
        className="code-input"
        value={code}
        inputMode="numeric"
        autoComplete="one-time-code"
        maxLength={6}
        placeholder="000000"
        aria-label="Six-digit team code"
        onChange={(event) => setCode(event.target.value.replace(/\D/g, '').slice(0, 6))}
      />
      <button type="submit" className="primary" disabled={submitting || code.length !== 6}>
        {submitting ? 'Verifying…' : 'Enter the event'}
      </button>
    </form>
  )
}
