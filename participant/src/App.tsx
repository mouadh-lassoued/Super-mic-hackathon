import { appConfig } from './config/env'
import './App.css'

function App() {
  return (
    <main className="app">
      <p className="eyebrow">Super Mario Hackathon</p>
      <h1>Participant Platform</h1>
      <p className="description">
        The participant experience will connect the Mario-themed world to hackathon phases and
        submissions.
      </p>
      <p className="config">API: {appConfig.apiBaseUrl}</p>
    </main>
  )
}

export default App
