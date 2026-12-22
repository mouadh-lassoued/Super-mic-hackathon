import { useCallback, useEffect, useState } from 'react'
import { adminApi } from '../api/admin'
import { ApiError } from '../api/client'
import type { SubmissionDetail } from '../api/types'
import { PHASE_LABELS } from '../phases'

type Props = {
  submissionId: string
  onBack: () => void
  onOpenSubmission: (submissionId: string) => void
}

const LINK_LABELS: Record<string, string> = {
  BMC_CANVA: 'Business Model Canvas',
  IMPLEMENTATION: 'Implementation',
  GRAPHIC_CHARTER: 'Graphic charter',
  MARKETING_PLAN: 'Marketing plan',
  INSTAGRAM: 'Instagram',
}

const TEXT_BLOCK_LABELS: Record<string, string> = {
  PROBLEM: 'Problem',
  REFRAMED_QUESTION: 'Reframed question',
  OPTIMAL_IMPACT: 'Optimal impact',
  POSSIBLE_SOLUTIONS: 'Possible solutions',
  CONTEXT_CONSTRAINTS: 'Context & constraints',
  PITCH: 'Pitch',
  MVP: 'MVP (24 h, no budget)',
  SDG_INTERSECTION: '3-SDG intersection',
  WRITTEN_PITCH: 'Written pitch',
  FEASIBILITY_TIMELINE: 'Feasibility & timeline',
}

export default function SubmissionDetailPage({ submissionId, onBack, onOpenSubmission }: Props) {
  const [detail, setDetail] = useState<SubmissionDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [decision, setDecision] = useState<'APPROVED' | 'REJECTED'>('APPROVED')
  const [note, setNote] = useState('')
  const [resubmissionAllowed, setResubmissionAllowed] = useState(false)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setDetail(await adminApi.submission(submissionId))
      setError(null)
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Unable to load the submission.')
    }
  }, [submissionId])

  useEffect(() => {
    void load()
  }, [load])

  async function submitReview(event: React.FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await adminApi.review(submissionId, {
        decision,
        rejectionNote: decision === 'REJECTED' ? note.trim() || null : null,
        resubmissionAllowed: decision === 'REJECTED' ? resubmissionAllowed : false,
      })
      setNotice(decision === 'APPROVED' ? 'Submission approved.' : 'Submission rejected.')
      setNote('')
      setResubmissionAllowed(false)
      await load()
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'The review failed.')
    } finally {
      setBusy(false)
    }
  }

  if (!detail) {
    return (
      <section>
        <button type="button" className="secondary" onClick={onBack}>← Submissions</button>
        <p className="hint">{error ?? 'Loading…'}</p>
      </section>
    )
  }

  return (
    <section>
      <button type="button" className="secondary" onClick={onBack}>← Submissions</button>
      <h2>
        {detail.team.name} — {PHASE_LABELS[detail.phaseCode]} v{detail.versionNumber}
      </h2>
      <p>
        <span className={`badge badge-${detail.status}`}>{detail.status.replace('_', ' ')}</span>{' '}
        <span className="muted">submitted {new Date(detail.submittedAt).toLocaleString()}</span>
      </p>
      {error && <p className="banner error" role="alert">{error}</p>}
      {notice && <p className="banner success" role="status">{notice}</p>}

      <div className="card section">
        <h3>Text blocks</h3>
        {Object.keys(detail.texts).length === 0 ? (
          <p className="hint">No text blocks.</p>
        ) : (
          Object.entries(detail.texts).map(([block, content]) => (
            <div key={block} className="text-block">
              <h4>{TEXT_BLOCK_LABELS[block] ?? block}</h4>
              <p style={{ whiteSpace: 'pre-wrap' }}>{content}</p>
            </div>
          ))
        )}

        <h3>Links</h3>
        {detail.links.length === 0 && detail.genericLinks.length === 0 ? (
          <p className="hint">No links.</p>
        ) : (
          <ul className="plain-list">
            {detail.links.map((link) => (
              <li key={link.linkType}>
                <strong>{LINK_LABELS[link.linkType] ?? link.linkType}</strong>
                {link.implementationKind && <span className="muted"> ({link.implementationKind})</span>}:{' '}
                <a href={link.url} target="_blank" rel="noopener noreferrer">{link.url}</a>
              </li>
            ))}
            {detail.genericLinks.map((link) => (
              <li key={link.url}>
                <strong>{link.label ?? 'Link'}</strong>:{' '}
                <a href={link.url} target="_blank" rel="noopener noreferrer">{link.url}</a>
              </li>
            ))}
          </ul>
        )}
      </div>

      {detail.status === 'PENDING_REVIEW' && (
        <form className="card section" onSubmit={submitReview}>
          <h3>Review</h3>
          <div className="toolbar">
            <label>
              <input
                type="radio"
                name="decision"
                checked={decision === 'APPROVED'}
                onChange={() => setDecision('APPROVED')}
              />{' '}
              Approve
            </label>
            <label>
              <input
                type="radio"
                name="decision"
                checked={decision === 'REJECTED'}
                onChange={() => setDecision('REJECTED')}
              />{' '}
              Reject
            </label>
          </div>
          {decision === 'REJECTED' && (
            <>
              <label className="field">
                <span>Rejection note (optional)</span>
                <textarea
                  value={note}
                  rows={3}
                  onChange={(event) => setNote(event.target.value)}
                  placeholder="Explain what the team should fix…"
                />
              </label>
              <label>
                <input
                  type="checkbox"
                  checked={resubmissionAllowed}
                  onChange={(event) => setResubmissionAllowed(event.target.checked)}
                />{' '}
                Allow resubmission
              </label>
            </>
          )}
          <p className="hint">
            Approval does not unlock any phase. Unlocking is managed separately per team.
          </p>
          <button type="submit" className="primary" disabled={busy}>
            {busy ? 'Saving…' : 'Save review'}
          </button>
        </form>
      )}

      {detail.review && (
        <div className="card section">
          <h3>Review decision</h3>
          <p>
            <strong>{detail.review.decision}</strong> · {new Date(detail.review.reviewedAt).toLocaleString()}
          </p>
          {detail.review.rejectionNote && <p>Note: {detail.review.rejectionNote}</p>}
          {detail.review.decision === 'REJECTED' && (
            <p>Resubmission: {detail.review.resubmissionAllowed ? 'allowed' : 'not allowed'}</p>
          )}
        </div>
      )}

      <div className="card section">
        <h3>Version history</h3>
        <ul className="plain-list">
          {detail.versions.map((version) => (
            <li key={version.id}>
              <button
                type="button"
                className="link"
                onClick={() => onOpenSubmission(version.id)}
                disabled={version.id === detail.id}
              >
                v{version.versionNumber}
              </button>{' '}
              <span className={`badge badge-${version.status}`}>{version.status.replace('_', ' ')}</span>{' '}
              <span className="muted">{new Date(version.submittedAt).toLocaleString()}</span>
              {version.review?.decision === 'REJECTED' && version.review.rejectionNote && (
                <span className="muted"> — {version.review.rejectionNote}</span>
              )}
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}
