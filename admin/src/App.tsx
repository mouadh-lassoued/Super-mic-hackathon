import { appConfig } from './config/env'
import './App.css'

function App() {
  return (
    <main className="app">
      <p className="eyebrow">Super Mario Hackathon</p>
      <h1>Admin Platform</h1>
      <p className="description">
        Organizer tools for managing teams, phases, submissions, reviews, and scores.
      </p>
      <p className="config">API: {appConfig.apiBaseUrl}</p>
    </main>
  )
}

export default App
