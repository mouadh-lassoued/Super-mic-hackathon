import { useCallback, useEffect, useRef, useState } from 'react'
import { fetchDashboard } from '../api/admin'
import type { Dashboard } from '../api/types'

const POLL_INTERVAL_MS = 5_000

export default function DashboardPage() {
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState<string | null>(null)
  const etagRef = useRef<string | null>(null)

  const load = useCallback(async () => {
    try {
      const result = await fetchDashboard(etagRef.current)
      if (!result.notModified) {
        etagRef.current = result.etag
        setData(result.data)
      }
      setError(null)
    } catch {
      setError('Unable to refresh the dashboard.')
    }
  }, [])

  useEffect(() => {
    void load()
    const interval = setInterval(() => void load(), POLL_INTERVAL_MS)
    const onFocus = () => void load()
    window.addEventListener('focus', onFocus)
    return () => {
      clearInterval(interval)
      window.removeEventListener('focus', onFocus)
    }
  }, [load])

  if (!data) {
    return <p className="hint">{error ?? 'Loading dashboard…'}</p>
  }

  return (
    <section>
      <h2>Dashboard</h2>
      {error && <p className="banner error" role="alert">{error}</p>}
      <div className="stat-grid">
        <div className="stat card">
          <span className="stat-value">{data.teams.totalTeams}</span>
          <span className="stat-label">Teams registered</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.teams.totalMembers}</span>
          <span className="stat-label">Participants</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.submissions.pendingReview}</span>
          <span className="stat-label">Awaiting review</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.submissions.approved}</span>
          <span className="stat-label">Approved</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.submissions.rejected}</span>
          <span className="stat-label">Rejected</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.submissions.resubmissionAllowed}</span>
          <span className="stat-label">Resubmission open</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.scores.fullyScoredTeams}</span>
          <span className="stat-label">Fully scored teams</span>
        </div>
        <div className="stat card">
          <span className="stat-value">
            {data.scores.averageTotal === null ? '—' : data.scores.averageTotal}
          </span>
          <span className="stat-label">Average total (complete teams)</span>
        </div>
        <div className="stat card">
          <span className="stat-value">{data.sessions.activeParticipantSessions}</span>
          <span className="stat-label">Active devices</span>
        </div>
      </div>

      <h3>Phase access</h3>
      <div className="stat-grid">
        {(Object.keys(data.phaseAccessUnlocked) as Array<keyof typeof data.phaseAccessUnlocked>).map(
          (phase) => (
            <div className="stat card" key={phase}>
              <span className="stat-value">{data.phaseAccessUnlocked[phase]}</span>
              <span className="stat-label">{phase} unlocked</span>
            </div>
          ),
        )}
      </div>
      <p className="hint">Refreshes automatically every 5 seconds and when the window regains focus.</p>
    </section>
  )
}
