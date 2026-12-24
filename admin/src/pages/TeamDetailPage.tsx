import { useCallback, useEffect, useState } from 'react'
import { adminApi } from '../api/admin'
import type { MemberPayload } from '../api/admin'
import { ApiError } from '../api/client'
import type { ParticipantSessionInfo, TeamDetail } from '../api/types'
import { PHASE_LABELS } from '../phases'

type Props = {
  teamId: string
  onBack: () => void
}

type MemberForm = { fullName: string; email: string; university: string; phone: string }

const emptyMemberForm: MemberForm = { fullName: '', email: '', university: '', phone: '' }

function toPayload(form: MemberForm): MemberPayload {
  return {
    fullName: form.fullName.trim(),
    email: form.email.trim(),
    university: form.university.trim() || null,
    phone: form.phone.trim(),
  }
}

function errorMessage(caught: unknown, fallback: string): string {
  return caught instanceof ApiError ? caught.message : fallback
}

export default function TeamDetailPage({ teamId, onBack }: Props) {
  const [team, setTeam] = useState<TeamDetail | null>(null)
  const [sessions, setSessions] = useState<ParticipantSessionInfo[]>([])
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [name, setName] = useState('')
  const [newMember, setNewMember] = useState<MemberForm>(emptyMemberForm)
  const [editing, setEditing] = useState<{ memberId: string; form: MemberForm } | null>(null)
  const [busy, setBusy] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [confirmingResend, setConfirmingResend] = useState(false)
  const [resending, setResending] = useState(false)

  const load = useCallback(async () => {
    try {
      const detail = await adminApi.team(teamId)
      setTeam(detail)
      setName(detail.name)
      setSessions(await adminApi.sessions(teamId))
      setError(null)
    } catch (caught) {
      setError(errorMessage(caught, 'Unable to load the team.'))
    }
  }, [teamId])

  useEffect(() => {
    void load()
  }, [load])

  async function run(action: () => Promise<unknown>, successNotice: string) {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await action()
      setNotice(successNotice)
      await load()
    } catch (caught) {
      setError(errorMessage(caught, 'The operation failed.'))
    } finally {
      setBusy(false)
    }
  }

  async function confirmResendCode() {
    setResending(true)
    setError(null)
    setNotice(null)
    try {
      const result = await adminApi.resendCode(teamId)
      setNotice(
        result.regenerated
          ? `New code generated (generation ${result.codeGeneration}) — emailed to all ${result.queuedDeliveryCount} members. The old code no longer works.`
          : `Code resend queued for ${result.queuedDeliveryCount} member(s) (generation ${result.codeGeneration}).`,
      )
      setConfirmingResend(false)
      await load()
    } catch (caught) {
      setError(errorMessage(caught, 'Unable to resend the code.'))
      setConfirmingResend(false)
    } finally {
      setResending(false)
    }
  }

  async function confirmDeleteTeam() {
    setDeleting(true)
    setError(null)
    try {
      await adminApi.deleteTeam(teamId)
      setConfirmingDelete(false)
      onBack()
    } catch (caught) {
      setError(errorMessage(caught, 'Unable to delete the team.'))
      setConfirmingDelete(false)
    } finally {
      setDeleting(false)
    }
  }

  if (!team) {
    return (
      <section>
        <button type="button" className="secondary" onClick={onBack}>← Teams</button>
        <p className="hint">{error ?? 'Loading…'}</p>
      </section>
    )
  }

  return (
    <section>
      <button type="button" className="secondary" onClick={onBack}>← Teams</button>
      <h2>{team.name}</h2>
      {error && <p className="banner error" role="alert">{error}</p>}
      {notice && <p className="banner success" role="status">{notice}</p>}

      <div className="card section">
        <h3>Team name</h3>
        <form
          className="toolbar"
          onSubmit={(event) => {
            event.preventDefault()
            void run(() => adminApi.renameTeam(teamId, name.trim()), 'Team renamed.')
          }}
        >
          <input value={name} aria-label="Team name" onChange={(event) => setName(event.target.value)} />
          <button type="submit" className="primary" disabled={busy || !name.trim() || name.trim() === team.name}>
            Rename
          </button>
        </form>
      </div>

      <div className="card section">
        <h3>Phase access</h3>
        <div className="toolbar">
          {team.phases.map((access) => (
            <button
              key={access.phaseCode}
              type="button"
              className={access.unlocked ? 'primary' : 'secondary'}
              disabled={busy}
              onClick={() =>
                void run(
                  () => adminApi.setPhaseAccess(teamId, access.phaseCode, !access.unlocked),
                  `${PHASE_LABELS[access.phaseCode]} ${access.unlocked ? 'locked' : 'unlocked'}.`,
                )
              }
            >
              {PHASE_LABELS[access.phaseCode]}: {access.unlocked ? 'unlocked' : 'locked'}
            </button>
          ))}
        </div>
        <p className="hint">Phases can be unlocked in any order. REGISTER is always open.</p>
      </div>

      <div className="card section">
        <h3>Team code</h3>
        <p className="hint">
          Every member receives the six-digit team code by email. If a delivery failed or a member
          never received it, resend here. If the code was already delivered to everyone, a new code
          is generated and the old one stops working.
        </p>
        <button
          type="button"
          className="secondary"
          disabled={busy}
          onClick={() => setConfirmingResend(true)}
        >
          Resend code
        </button>
      </div>

      <div className="card section">
        <h3>Members ({team.memberCount}/5)</h3>
        <div className="table-wrap">
          <table>
            <thead>
              <tr><th>Name</th><th>Email</th><th>University</th><th>Phone</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {team.members.map((member) => (
                <tr key={member.id}>
                  {editing?.memberId === member.id ? (
                    <>
                      <td>
                        <input
                          aria-label="Edit full name"
                          value={editing.form.fullName}
                          onChange={(event) =>
                            setEditing({ ...editing, form: { ...editing.form, fullName: event.target.value } })
                          }
                        />
                      </td>
                      <td>
                        <input
                          aria-label="Edit email"
                          value={editing.form.email}
                          onChange={(event) =>
                            setEditing({ ...editing, form: { ...editing.form, email: event.target.value } })
                          }
                        />
                      </td>
                      <td>
                        <input
                          aria-label="Edit university"
                          value={editing.form.university}
                          onChange={(event) =>
                            setEditing({ ...editing, form: { ...editing.form, university: event.target.value } })
                          }
                        />
                      </td>
                      <td>
                        <input
                          aria-label="Edit phone"
                          value={editing.form.phone}
                          onChange={(event) =>
                            setEditing({ ...editing, form: { ...editing.form, phone: event.target.value } })
                          }
                        />
                      </td>
                      <td>
                        <button
                          type="button"
                          className="primary"
                          disabled={busy || !editing.form.phone.trim()}
                          onClick={() =>
                            void run(async () => {
                              await adminApi.updateMember(teamId, member.id, toPayload(editing.form))
                              setEditing(null)
                            }, 'Member updated.')
                          }
                        >
                          Save
                        </button>{' '}
                        <button type="button" className="secondary" onClick={() => setEditing(null)}>
                          Cancel
                        </button>
                      </td>
                    </>
                  ) : (
                    <>
                      <td>{member.fullName}</td>
                      <td>{member.email}</td>
                      <td>{member.university ?? '—'}</td>
                      <td>{member.phone ?? '—'}</td>
                      <td>
                        <button
                          type="button"
                          className="secondary"
                          onClick={() =>
                            setEditing({
                              memberId: member.id,
                              form: {
                                fullName: member.fullName,
                                email: member.email,
                                university: member.university ?? '',
                                phone: member.phone ?? '',
                              },
                            })
                          }
                        >
                          Edit
                        </button>{' '}
                        <button
                          type="button"
                          className="danger"
                          disabled={busy || team.memberCount <= 3}
                          onClick={() =>
                            void run(() => adminApi.removeMember(teamId, member.id), 'Member removed.')
                          }
                        >
                          Remove
                        </button>
                      </td>
                    </>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <h4>Add member</h4>
        <form
          className="member-form"
          onSubmit={(event) => {
            event.preventDefault()
            void run(async () => {
              await adminApi.addMember(teamId, toPayload(newMember))
              setNewMember(emptyMemberForm)
            }, 'Member added.')
          }}
        >
          <input
            aria-label="New member full name"
            placeholder="Full name"
            value={newMember.fullName}
            onChange={(event) => setNewMember({ ...newMember, fullName: event.target.value })}
          />
          <input
            aria-label="New member email"
            placeholder="Email"
            value={newMember.email}
            onChange={(event) => setNewMember({ ...newMember, email: event.target.value })}
          />
          <input
            aria-label="New member university"
            placeholder="University (optional)"
            value={newMember.university}
            onChange={(event) => setNewMember({ ...newMember, university: event.target.value })}
          />
          <input
            aria-label="New member phone"
            placeholder="Phone"
            value={newMember.phone}
            onChange={(event) => setNewMember({ ...newMember, phone: event.target.value })}
          />
          <button
            type="submit"
            className="primary"
            disabled={busy || team.memberCount >= 5 || !newMember.fullName.trim() || !newMember.email.trim() || !newMember.phone.trim()}
          >
            Add
          </button>
        </form>
        <p className="hint">
          Teams must keep 3–5 members. Added members do not automatically receive the team code.
        </p>
      </div>

      <div className="card section">
        <h3>Participant devices ({team.activeParticipantSessionCount} active)</h3>
        {sessions.length === 0 ? (
          <p className="hint">No participant sessions yet.</p>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr><th>Created</th><th>Last seen</th><th>Status</th><th>Actions</th></tr>
              </thead>
              <tbody>
                {sessions.map((session) => (
                  <tr key={session.id}>
                    <td>{new Date(session.createdAt).toLocaleString()}</td>
                    <td>{new Date(session.lastSeenAt).toLocaleString()}</td>
                    <td>
                      <span className={`badge ${session.active ? 'badge-APPROVED' : 'badge-REJECTED'}`}>
                        {session.active ? 'active' : session.revokedAt ? 'revoked' : 'expired'}
                      </span>
                    </td>
                    <td>
                      {session.active && (
                        <button
                          type="button"
                          className="danger"
                          disabled={busy}
                          onClick={() =>
                            void run(() => adminApi.revokeSession(teamId, session.id), 'Session revoked.')
                          }
                        >
                          Revoke
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="card section danger-zone">
        <h3>Danger zone</h3>
        <p className="hint">
          Deleting a team permanently removes its members, phase access, participant sessions,
          scores, and all submissions with their texts, links, and reviews. This cannot be undone.
        </p>
        <button type="button" className="danger" disabled={busy} onClick={() => setConfirmingDelete(true)}>
          Delete team
        </button>
      </div>

      {confirmingResend && (
        <div className="dialog-backdrop" role="dialog" aria-modal="true" aria-label="Confirm code resend">
          <div className="card dialog">
            <h3>Resend the team code?</h3>
            <p>
              Failed or pending deliveries are retried, and members added after registration receive
              the code. If the code was already delivered to everyone, a <strong>new code</strong>{' '}
              is generated, emailed to all members, and the old code stops working. Existing signed-in
              devices stay signed in.
            </p>
            <div className="actions">
              <button
                type="button"
                className="secondary"
                onClick={() => setConfirmingResend(false)}
                disabled={resending}
              >
                Cancel
              </button>
              <button
                type="button"
                className="primary"
                onClick={() => void confirmResendCode()}
                disabled={resending}
              >
                {resending ? 'Sending…' : 'Confirm resend'}
              </button>
            </div>
          </div>
        </div>
      )}

      {confirmingDelete && (
        <div className="dialog-backdrop" role="dialog" aria-modal="true" aria-label="Confirm team deletion">
          <div className="card dialog">
            <h3>Delete {team.name}?</h3>
            <p>
              This permanently deletes the team, its {team.memberCount} members, all submissions
              with their texts and links, scores, and participant sessions. The action is recorded
              in the audit log.
            </p>
            <div className="actions">
              <button
                type="button"
                className="secondary"
                onClick={() => setConfirmingDelete(false)}
                disabled={deleting}
              >
                Cancel
              </button>
              <button
                type="button"
                className="danger"
                onClick={() => void confirmDeleteTeam()}
                disabled={deleting}
              >
                {deleting ? 'Deleting…' : 'Permanently delete'}
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}
