import { useState } from 'react'
import { adminApi } from '../api/admin'
import { ApiError } from '../api/client'
import type { AdminIdentity } from '../api/types'
import { useTheme } from '../hooks/useTheme'
import ThemeToggle from './ThemeToggle'

type Props = {
  onLoggedIn: (admin: AdminIdentity) => void
}

export default function LoginPage({ onLoggedIn }: Props) {
  const { theme, toggleTheme } = useTheme()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    if (!email.trim() || !password) {
      setError('Email and password are required.')
      return
    }
    setSubmitting(true)
    try {
      const admin = await adminApi.login(email.trim(), password)
      onLoggedIn(admin)
    } catch (caught) {
      if (caught instanceof ApiError) {
        if (caught.code === 'RATE_LIMITED') {
          setError('Too many failed attempts. Please wait a few minutes and try again.')
        } else if (caught.code === 'INVALID_CREDENTIALS') {
          setError('Invalid email or password.')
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
    <main className="app centered">
      <div className="topbar">
        <ThemeToggle theme={theme} onToggle={toggleTheme} />
      </div>
      <header className="header">
        <p className="eyebrow">Super Mario Hackathon</p>
        <h1>Admin Platform</h1>
      </header>
      <form className="card login" onSubmit={handleSubmit} noValidate>
        <h2>Organizer login</h2>
        {error && <p className="banner error" role="alert">{error}</p>}
        <label className="field">
          <span>Email</span>
          <input
            type="email"
            value={email}
            autoComplete="username"
            onChange={(event) => setEmail(event.target.value)}
          />
        </label>
        <label className="field">
          <span>Password</span>
          <input
            type="password"
            value={password}
            autoComplete="current-password"
            onChange={(event) => setPassword(event.target.value)}
          />
        </label>
        <button type="submit" className="primary" disabled={submitting}>
          {submitting ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </main>
  )
}
