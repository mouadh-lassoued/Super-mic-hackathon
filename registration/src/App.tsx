import { appConfig } from './config/env'
import './App.css'

function App() {
  return (
    <main className="app">
      <p className="eyebrow">Super Mario Hackathon</p>
      <h1>Registration Platform</h1>
      <p className="description">
        Team registration for the 24-hour hackathon will be available here.
      </p>
      <p className="config">API: {appConfig.apiBaseUrl}</p>
    </main>
  )
}

export default App
