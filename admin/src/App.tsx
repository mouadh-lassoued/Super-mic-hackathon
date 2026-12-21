import { useEffect, useState } from 'react'
import { adminApi } from './api/admin'
import { ApiError, resetCsrf } from './api/client'
import type { AdminIdentity } from './api/types'
import LoginPage from './components/LoginPage'
import ThemeToggle from './components/ThemeToggle'
import { useTheme } from './hooks/useTheme'
import AuditLogsPage from './pages/AuditLogsPage'
import DashboardPage from './pages/DashboardPage'
import ScoresPage from './pages/ScoresPage'
import SubmissionDetailPage from './pages/SubmissionDetailPage'
import SubmissionsPage from './pages/SubmissionsPage'
import TeamDetailPage from './pages/TeamDetailPage'
import TeamsPage from './pages/TeamsPage'
import './App.css'

type View =
  | { name: 'dashboard' }
  | { name: 'teams' }
  | { name: 'team'; teamId: string }
  | { name: 'submissions' }
  | { name: 'submission'; submissionId: string }
  | { name: 'scores' }
  | { name: 'audit' }

type AuthState =
  | { status: 'loading' }
  | { status: 'anonymous' }
  | { status: 'authenticated'; admin: AdminIdentity }

const NAV: Array<{ view: View; label: string }> = [
  { view: { name: 'dashboard' }, label: 'Dashboard' },
  { view: { name: 'teams' }, label: 'Teams' },
  { view: { name: 'submissions' }, label: 'Submissions' },
  { view: { name: 'scores' }, label: 'Scores' },
  { view: { name: 'audit' }, label: 'Audit logs' },
]

function App() {
  const [auth, setAuth] = useState<AuthState>({ status: 'loading' })
  const [view, setView] = useState<View>({ name: 'dashboard' })
  const { theme, toggleTheme } = useTheme()

  useEffect(() => {
    adminApi
      .me()
      .then((admin) => setAuth({ status: 'authenticated', admin }))
      .catch((caught: unknown) => {
        if (caught instanceof ApiError && caught.status === 401) {
          setAuth({ status: 'anonymous' })
        } else {
          setAuth({ status: 'anonymous' })
        }
      })
  }, [])

  async function handleLogout() {
    try {
      await adminApi.logout()
    } catch {
      // the local session is cleared regardless of the server response
    }
    resetCsrf()
    setAuth({ status: 'anonymous' })
    setView({ name: 'dashboard' })
  }

  if (auth.status === 'loading') {
    return (
      <main className="app centered">
        <p className="eyebrow">Super Mario Hackathon</p>
        <p className="hint">Loading session…</p>
      </main>
    )
  }

  if (auth.status === 'anonymous') {
    return <LoginPage onLoggedIn={(admin) => setAuth({ status: 'authenticated', admin })} />
  }

  return (
    <main className="app">
      <header className="session-header">
        <div>
          <p className="eyebrow">Super Mario Hackathon</p>
          <h1>Admin Platform</h1>
        </div>
        <div className="identity">
          <span className="muted">{auth.admin.displayName ?? auth.admin.email}</span>
          <ThemeToggle theme={theme} onToggle={toggleTheme} />
          <button type="button" className="secondary" onClick={() => void handleLogout()}>
            Log out
          </button>
        </div>
      </header>

      <nav className="nav" aria-label="Admin sections">
        {NAV.map((item) => (
          <button
            key={item.label}
            type="button"
            className={`nav-pill${view.name === item.view.name ? ' selected' : ''}`}
            onClick={() => setView(item.view)}
            aria-current={view.name === item.view.name ? 'page' : undefined}
          >
            {item.label}
          </button>
        ))}
      </nav>

      <div className="content">
        {view.name === 'dashboard' && <DashboardPage />}
        {view.name === 'teams' && (
          <TeamsPage onOpenTeam={(teamId) => setView({ name: 'team', teamId })} />
        )}
        {view.name === 'team' && (
          <TeamDetailPage teamId={view.teamId} onBack={() => setView({ name: 'teams' })} />
        )}
        {view.name === 'submissions' && (
          <SubmissionsPage
            onOpenSubmission={(submissionId) => setView({ name: 'submission', submissionId })}
          />
        )}
        {view.name === 'submission' && (
          <SubmissionDetailPage
            key={view.submissionId}
            submissionId={view.submissionId}
            onBack={() => setView({ name: 'submissions' })}
            onOpenSubmission={(submissionId) => setView({ name: 'submission', submissionId })}
          />
        )}
        {view.name === 'scores' && <ScoresPage />}
        {view.name === 'audit' && <AuditLogsPage />}
      </div>
    </main>
  )
}

export default App
