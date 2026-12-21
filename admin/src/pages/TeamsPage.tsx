import { useCallback, useEffect, useState } from 'react'
import { adminApi, fetchDashboard } from '../api/admin'
import type { BulkUnlockPayload } from '../api/admin'
import { ApiError } from '../api/client'
import type { ControllablePhase, PageResponse, TeamSummary } from '../api/types'
import { CONTROLLABLE_PHASES, PHASE_LABELS, countLockedAmong } from '../phases'

const PAGE_SIZE = 20

type Props = {
  onOpenTeam: (teamId: string) => void
}

type BulkDialog = {
  phase: ControllablePhase
  scope: 'selected' | 'all'
  expectedCount: number
}

export default function TeamsPage({ onOpenTeam }: Props) {
  const [q, setQ] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<PageResponse<TeamSummary> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [dialog, setDialog] = useState<BulkDialog | null>(null)
  const [dialogError, setDialogError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setData(await adminApi.teams(search, page, PAGE_SIZE))
      setError(null)
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Unable to load teams.')
    }
  }, [search, page])

  useEffect(() => {
    void load()
  }, [load])

  function toggleSelected(teamId: string) {
    setSelected((current) => {
      const next = new Set(current)
      if (next.has(teamId)) next.delete(teamId)
      else next.add(teamId)
      return next
    })
  }

  async function openDialog(phase: ControllablePhase, scope: 'selected' | 'all') {
    setDialogError(null)
    if (scope === 'selected') {
      const teams = data?.items.filter((team) => selected.has(team.id)) ?? []
      setDialog({ phase, scope, expectedCount: countLockedAmong(teams, phase) })
      return
    }
    try {
      const result = await fetchDashboard(null)
      if (result.notModified) return
      const expected =
        result.data.teams.totalTeams - result.data.phaseAccessUnlocked[phase]
      setDialog({ phase, scope, expectedCount: expected })
    } catch {
      setDialogError('Unable to compute the affected team count.')
    }
  }

  async function confirmBulkUnlock() {
    if (!dialog) return
    setBusy(true)
    setDialogError(null)
    const payload: BulkUnlockPayload =
      dialog.scope === 'all'
        ? { allTeams: true, expectedAffectedCount: dialog.expectedCount }
        : { teamIds: [...selected], expectedAffectedCount: dialog.expectedCount }
    try {
      await adminApi.bulkUnlock(dialog.phase, payload)
      setDialog(null)
      setSelected(new Set())
      await load()
    } catch (caught) {
      if (caught instanceof ApiError && caught.code === 'BULK_COUNT_MISMATCH') {
        const current = caught.properties.currentAffectedCount
        setDialogError(
          `The locked-team count changed: ${current} team(s) are currently locked for ${PHASE_LABELS[dialog.phase]}. ` +
            'Review the updated count and confirm again.',
        )
        if (typeof current === 'number') {
          setDialog({ ...dialog, expectedCount: current })
        }
      } else {
        setDialogError(caught instanceof ApiError ? caught.message : 'Bulk unlock failed.')
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <section>
      <h2>Teams</h2>
      <form
        className="toolbar"
        onSubmit={(event) => {
          event.preventDefault()
          setPage(0)
          setSearch(q.trim())
        }}
      >
        <input
          value={q}
          placeholder="Search team, member name, or email…"
          aria-label="Search teams"
          onChange={(event) => setQ(event.target.value)}
        />
        <button type="submit" className="secondary">Search</button>
      </form>

      <div className="toolbar">
        <span className="hint">Bulk unlock:</span>
        {CONTROLLABLE_PHASES.map((phase) => (
          <span key={phase} className="bulk-group">
            <button
              type="button"
              className="secondary"
              disabled={selected.size === 0}
              onClick={() => void openDialog(phase, 'selected')}
            >
              {PHASE_LABELS[phase]} · selected ({selected.size})
            </button>
            <button type="button" className="secondary" onClick={() => void openDialog(phase, 'all')}>
              {PHASE_LABELS[phase]} · all teams
            </button>
          </span>
        ))}
      </div>

      {error && <p className="banner error" role="alert">{error}</p>}
      {!data ? (
        <p className="hint">Loading…</p>
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th aria-label="Select" />
                  <th>Team</th>
                  <th>Members</th>
                  <th>Phases unlocked</th>
                  <th>Active devices</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((team) => (
                  <tr key={team.id}>
                    <td>
                      <input
                        type="checkbox"
                        aria-label={`Select ${team.name}`}
                        checked={selected.has(team.id)}
                        onChange={() => toggleSelected(team.id)}
                      />
                    </td>
                    <td>
                      <button type="button" className="link" onClick={() => onOpenTeam(team.id)}>
                        {team.name}
                      </button>
                    </td>
                    <td>{team.memberCount}</td>
                    <td>
                      {CONTROLLABLE_PHASES.filter((phase) => team.phases[phase])
                        .map((phase) => PHASE_LABELS[phase])
                        .join(', ') || 'none'}
                    </td>
                    <td>{team.activeParticipantSessionCount}</td>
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

      {dialog && (
        <div className="dialog-backdrop" role="dialog" aria-modal="true" aria-label="Confirm bulk unlock">
          <div className="card dialog">
            <h3>Confirm bulk unlock</h3>
            <p>
              Unlock <strong>{PHASE_LABELS[dialog.phase]}</strong> for{' '}
              <strong>{dialog.expectedCount}</strong>{' '}
              {dialog.scope === 'all' ? 'team(s) — all currently locked teams' : 'selected locked team(s)'}.
            </p>
            <p className="hint">
              Teams already unlocked are not affected. This action is recorded in the audit log.
            </p>
            {dialogError && <p className="banner error" role="alert">{dialogError}</p>}
            <div className="actions">
              <button type="button" className="secondary" onClick={() => setDialog(null)} disabled={busy}>
                Cancel
              </button>
              <button type="button" className="primary" onClick={() => void confirmBulkUnlock()} disabled={busy}>
                {busy ? 'Unlocking…' : `Unlock ${dialog.expectedCount} team(s)`}
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}
