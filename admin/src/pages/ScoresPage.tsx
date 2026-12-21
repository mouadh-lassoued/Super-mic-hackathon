import { useCallback, useEffect, useState } from 'react'
import { adminApi } from '../api/admin'
import { ApiError } from '../api/client'
import type { ControllablePhase, PageResponse, TeamScores } from '../api/types'
import { CONTROLLABLE_PHASES, PHASE_LABELS } from '../phases'

const PAGE_SIZE = 20

export default function ScoresPage() {
  const [page, setPage] = useState(0)
  const [data, setData] = useState<PageResponse<TeamScores> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [editing, setEditing] = useState<TeamScores | null>(null)
  const [drafts, setDrafts] = useState<Record<ControllablePhase, string>>({
    PROBLEM: '',
    IDEATE_BUILD: '',
    PITCH: '',
  })
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setData(await adminApi.scores(page, PAGE_SIZE))
      setError(null)
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Unable to load scores.')
    }
  }, [page])

  useEffect(() => {
    void load()
  }, [load])

  function openEditor(team: TeamScores) {
    setEditing(team)
    setNotice(null)
    setDrafts({
      PROBLEM: team.phases.PROBLEM.scored ? String(team.phases.PROBLEM.score) : '',
      IDEATE_BUILD: team.phases.IDEATE_BUILD.scored ? String(team.phases.IDEATE_BUILD.score) : '',
      PITCH: team.phases.PITCH.scored ? String(team.phases.PITCH.score) : '',
    })
  }

  async function saveScore(phase: ControllablePhase) {
    if (!editing) return
    const raw = drafts[phase].trim()
    const value = Number(raw)
    if (raw === '' || Number.isNaN(value)) {
      setError('Enter a numeric score.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const updated = await adminApi.setScore(editing.teamId, phase, value)
      setEditing(updated)
      setNotice(`${PHASE_LABELS[phase]} score saved.`)
      await load()
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Unable to save the score.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section>
      <h2>Scores</h2>
      {error && <p className="banner error" role="alert">{error}</p>}
      {notice && <p className="banner success" role="status">{notice}</p>}
      {!data ? (
        <p className="hint">Loading…</p>
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Team</th>
                  {CONTROLLABLE_PHASES.map((phase) => (
                    <th key={phase}>{PHASE_LABELS[phase]} / {phase === 'PITCH' ? 60 : 20}</th>
                  ))}
                  <th>Total / 100</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((team) => (
                  <tr key={team.teamId}>
                    <td>{team.teamName}</td>
                    {CONTROLLABLE_PHASES.map((phase) => (
                      <td key={phase}>
                        {team.phases[phase].scored ? team.phases[phase].score : <span className="muted">unscored</span>}
                      </td>
                    ))}
                    <td>
                      {team.total.score === null ? '—' : team.total.score}{' '}
                      {!team.total.complete && <span className="muted">(incomplete)</span>}
                    </td>
                    <td>
                      <button type="button" className="secondary" onClick={() => openEditor(team)}>
                        Enter scores
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="pagination">
            <button
              type="button"
              className="secondary"
              disabled={page === 0}
              onClick={() => setPage((current) => current - 1)}
            >
              Previous
            </button>
            <span className="hint">
              Page {data.page + 1} of {Math.max(1, data.totalPages)} · {data.totalElements} teams
            </span>
            <button
              type="button"
              className="secondary"
              disabled={page + 1 >= data.totalPages}
              onClick={() => setPage((current) => current + 1)}
            >
              Next
            </button>
          </div>
        </>
      )}

      {editing && (
        <div className="card section">
          <h3>Score entry — {editing.teamName}</h3>
          {CONTROLLABLE_PHASES.map((phase) => (
            <div className="toolbar score-row" key={phase}>
              <span className="score-label">
                {PHASE_LABELS[phase]} (max {editing.phases[phase].maxScore})
              </span>
              <input
                type="number"
                min={0}
                max={editing.phases[phase].maxScore}
                step="0.01"
                aria-label={`${PHASE_LABELS[phase]} score`}
                value={drafts[phase]}
                onChange={(event) => setDrafts({ ...drafts, [phase]: event.target.value })}
              />
              <button
                type="button"
                className="primary"
                disabled={busy || drafts[phase].trim() === ''}
                onClick={() => void saveScore(phase)}
              >
                Save
              </button>
              {editing.phases[phase].scored && (
                <span className="muted">
                  current: {editing.phases[phase].score} · updated{' '}
                  {editing.phases[phase].updatedAt
                    ? new Date(editing.phases[phase].updatedAt as string).toLocaleString()
                    : ''}
                </span>
              )}
            </div>
          ))}
          <p>
            Total:{' '}
            <strong>{editing.total.score === null ? '—' : editing.total.score}</strong> / 100{' '}
            {editing.total.complete ? (
              <span className="badge badge-APPROVED">complete</span>
            ) : (
              <span className="badge badge-PENDING_REVIEW">incomplete</span>
            )}
          </p>
          <button type="button" className="secondary" onClick={() => setEditing(null)}>Close</button>
        </div>
      )}
    </section>
  )
}
