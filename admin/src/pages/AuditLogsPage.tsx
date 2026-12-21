import { useCallback, useEffect, useState } from 'react'
import { adminApi } from '../api/admin'
import type { AuditFilters } from '../api/admin'
import { ApiError } from '../api/client'
import type { AuditLogEntry, PageResponse } from '../api/types'

const PAGE_SIZE = 20

function preview(value: Record<string, unknown> | null): string {
  if (!value) return '—'
  const json = JSON.stringify(value)
  return json.length > 120 ? `${json.slice(0, 120)}…` : json
}

export default function AuditLogsPage() {
  const [filters, setFilters] = useState<AuditFilters>({})
  const [page, setPage] = useState(0)
  const [data, setData] = useState<PageResponse<AuditLogEntry> | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setData(await adminApi.auditLogs(filters, page, PAGE_SIZE))
      setError(null)
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Unable to load audit logs.')
    }
  }, [filters, page])

  useEffect(() => {
    void load()
  }, [load])

  function updateFilters(next: AuditFilters) {
    setPage(0)
    setFilters(next)
  }

  return (
    <section>
      <h2>Audit logs</h2>
      <div className="toolbar">
        <input
          aria-label="Filter by action"
          placeholder="Action (e.g. SCORE_ENTERED)"
          value={filters.action ?? ''}
          onChange={(event) => updateFilters({ ...filters, action: event.target.value || undefined })}
        />
        <input
          aria-label="Filter by entity type"
          placeholder="Entity type (e.g. TEAM)"
          value={filters.entityType ?? ''}
          onChange={(event) => updateFilters({ ...filters, entityType: event.target.value || undefined })}
        />
        <input
          aria-label="Filter by actor admin ID"
          placeholder="Actor admin ID (UUID)"
          value={filters.actorAdminId ?? ''}
          onChange={(event) => updateFilters({ ...filters, actorAdminId: event.target.value || undefined })}
        />
        <button type="button" className="secondary" onClick={() => void load()}>Refresh</button>
      </div>

      {error && <p className="banner error" role="alert">{error}</p>}
      {!data ? (
        <p className="hint">Loading…</p>
      ) : data.items.length === 0 ? (
        <p className="hint">No audit records match the filters.</p>
      ) : (
        <>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>When</th><th>Action</th><th>Entity</th><th>Actor</th>
                  <th>Old value</th><th>New value</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((entry) => (
                  <tr key={entry.id}>
                    <td>{new Date(entry.createdAt).toLocaleString()}</td>
                    <td><strong>{entry.action}</strong></td>
                    <td className="muted">{entry.entityType}:{entry.entityId}</td>
                    <td className="muted">{entry.actorAdminId ?? 'system'}</td>
                    <td className="json-preview">{preview(entry.oldValue)}</td>
                    <td className="json-preview">{preview(entry.newValue)}</td>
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
              Page {data.page + 1} of {Math.max(1, data.totalPages)} · {data.totalElements} records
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
