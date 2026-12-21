import { useCallback, useEffect, useState } from 'react'
import { adminApi } from '../api/admin'
import type { SubmissionFilters } from '../api/admin'
import { ApiError } from '../api/client'
import type { PageResponse, SubmissionSummary } from '../api/types'
import { CONTROLLABLE_PHASES, PHASE_LABELS } from '../phases'

const PAGE_SIZE = 20

type Props = {
  onOpenSubmission: (submissionId: string) => void
}

export default function SubmissionsPage({ onOpenSubmission }: Props) {
  const [filters, setFilters] = useState<SubmissionFilters>({})
  const [teamId, setTeamId] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<PageResponse<SubmissionSummary> | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setData(await adminApi.submissions({ ...filters, teamId: teamId.trim() || undefined }, page, PAGE_SIZE))
      setError(null)
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Unable to load submissions.')
    }
  }, [filters, teamId, page])

  useEffect(() => {
    void load()
  }, [load])

  function updateFilters(next: SubmissionFilters) {
    setPage(0)
    setFilters(next)
  }

  return (
    <section>
      <h2>Submissions</h2>
      <div className="toolbar">
        <select
          aria-label="Filter by phase"
          value={filters.phase ?? ''}
          onChange={(event) =>
            updateFilters({ ...filters, phase: event.target.value as SubmissionFilters['phase'] })
          }
        >
          <option value="">All phases</option>
          {CONTROLLABLE_PHASES.map((phase) => (
            <option key={phase} value={phase}>{PHASE_LABELS[phase]}</option>
          ))}
        </select>
        <select
          aria-label="Filter by status"
          value={filters.status ?? ''}
          onChange={(event) =>
            updateFilters({ ...filters, status: event.target.value as SubmissionFilters['status'] })
          }
        >
          <option value="">All statuses</option>
          <option value="PENDING_REVIEW">Pending review</option>
          <option value="APPROVED">Approved</option>
          <option value="REJECTED">Rejected</option>
        </select>
        <select
          aria-label="Filter by resubmission"
          value={filters.resubmissionAllowed === undefined ? '' : String(filters.resubmissionAllowed)}
          onChange={(event) =>
            updateFilters({
              ...filters,
              resubmissionAllowed:
                event.target.value === '' ? undefined : event.target.value === 'true',
            })
          }
        >
          <option value="">Any resubmission state</option>
          <option value="true">Resubmission allowed</option>
          <option value="false">Resubmission not allowed</option>
        </select>
        <input
          aria-label="Filter by team ID"
          placeholder="Team ID (UUID)"
          value={teamId}
          onChange={(event) => {
            setPage(0)
            setTeamId(event.target.value)
          }}
        />
        <button type="button" className="secondary" onClick={() => void load()}>Refresh</button>
      </div>

      {error && <p className="banner error" role="alert">{error}</p>}
      {!data ? (
        <p className="hint">Loading…</p>
      ) : data.items.length === 0 ? (
        <p className="hint">No submissions match the filters.</p>
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Team</th><th>Phase</th><th>Version</th><th>Status</th>
                  <th>Submitted</th><th>Resubmission</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((submission) => (
                  <tr key={submission.id}>
                    <td>
                      <button type="button" className="link" onClick={() => onOpenSubmission(submission.id)}>
                        {submission.teamName ?? submission.teamId}
                      </button>
                    </td>
                    <td>{PHASE_LABELS[submission.phaseCode]}</td>
                    <td>v{submission.versionNumber}</td>
                    <td>
                      <span className={`badge badge-${submission.status}`}>
                        {submission.status.replace('_', ' ')}
                      </span>
                    </td>
                    <td>{new Date(submission.submittedAt).toLocaleString()}</td>
                    <td>
                      {submission.resubmissionAllowed === null
                        ? '—'
                        : submission.resubmissionAllowed
                          ? 'allowed'
                          : 'not allowed'}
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
              Page {data.page + 1} of {Math.max(1, data.totalPages)} · {data.totalElements} submissions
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
    </section>
  )
}
