import { useState } from 'react'
import CodeEntry from './components/CodeEntry'
import PhaseRoom from './components/PhaseRoom'
import RoomNav from './components/RoomNav'
import ThemeToggle from './components/ThemeToggle'
import type { Room } from './components/rooms'
import { useParticipantState } from './hooks/useParticipantState'
import { useTheme } from './hooks/useTheme'
import './App.css'

function App() {
  const { state, refresh, logout } = useParticipantState()
  const { theme, toggleTheme } = useTheme()
  const [room, setRoom] = useState<Room>('REGISTER')

  if (state.status === 'loading') {
    return (
      <main className="app centered">
        <p className="eyebrow">Super Mario Hackathon</p>
        <p className="hint">Loading your session…</p>
      </main>
    )
  }

  if (state.status === 'unauthenticated') {
    return (
      <main className="app centered">
        <div className="topbar">
          <ThemeToggle theme={theme} onToggle={toggleTheme} />
        </div>
        <header className="header">
          <p className="eyebrow">Super Mario Hackathon</p>
          <h1>Participant Platform</h1>
        </header>
        <CodeEntry onVerified={() => void refresh()} />
      </main>
    )
  }

  const me = state.me
  return (
    <main className="app">
      <header className="session-header">
        <div>
          <p className="eyebrow">Super Mario Hackathon</p>
          <h1>{me.team.name}</h1>
        </div>
        <div className="controls">
          <ThemeToggle theme={theme} onToggle={toggleTheme} />
          <button type="button" className="secondary" onClick={() => void logout()}>
            Log out
          </button>
        </div>
      </header>

      <RoomNav me={me} selected={room} onSelect={setRoom} />

      {room === 'REGISTER' ? (
        <section className="card">
          <h2>REGISTER</h2>
          <p className="hint">
            Your team is registered and this device is signed in. The other rooms open when the
            organizers unlock them for your team — this page refreshes automatically.
          </p>
          <ul className="phase-summary">
            {(['PROBLEM', 'IDEATE_BUILD', 'PITCH'] as const).map((phase) => (
              <li key={phase}>
                <strong>{phase}</strong>:{' '}
                {me.phases[phase].unlocked ? 'unlocked' : 'locked'}
                {me.submissions[phase] && (
                  <span className="muted">
                    {' '}
                    — latest submission: {me.submissions[phase]?.status.replace('_', ' ')}
                  </span>
                )}
              </li>
            ))}
          </ul>
        </section>
      ) : (
        <PhaseRoom key={room} phase={room} me={me} onChanged={() => void refresh()} />
      )}
    </main>
  )
}

export default App
