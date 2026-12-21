import { useState } from 'react'
import RegistrationForm from './components/RegistrationForm'
import ThemeToggle from './components/ThemeToggle'
import { useTheme } from './hooks/useTheme'
import type { RegistrationResponse } from './api/types'
import './App.css'

function App() {
  const [registration, setRegistration] = useState<RegistrationResponse | null>(null)
  const { theme, toggleTheme } = useTheme()

  return (
    <main className="app">
      <div className="topbar">
        <ThemeToggle theme={theme} onToggle={toggleTheme} />
      </div>
      <header className="header">
        <p className="eyebrow">Super Mario Hackathon</p>
        <h1>Team Registration</h1>
      </header>

      {registration ? (
        <section className="card success" role="status">
          <h2>Registration received 🎉</h2>
          <p>{registration.message}</p>
          <p className="hint">
            {registration.memberCount} members registered. The six-digit team code is on its way to every
            member's inbox — keep it safe, you will need it on event day.
          </p>
          <button type="button" className="primary" onClick={() => setRegistration(null)}>
            Register another team
          </button>
        </section>
      ) : (
        <RegistrationForm onSuccess={setRegistration} />
      )}
    </main>
  )
}

export default App
