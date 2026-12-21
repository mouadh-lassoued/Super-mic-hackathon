import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { participantApi } from '../api/participant'
import type { ControllablePhase, LinksPayload, ParticipantMeResponse, SubmissionResponse } from '../api/types'

const INSTRUCTIONS: Record<ControllablePhase, { title: string; deliverables: string[] }> = {
  PROBLEM: {
    title: 'PROBLÉMATIQUE',
    deliverables: [
      'Un document PDF répondant aux questions suivantes :',
      '1. Quel est le problème que vous essayez de résoudre ?',
      '2. Reformulez le problème sous forme de question.',
      '3. Quel est l’impact optimal que vous espérez produire ?',
      '4. Quelles sont les solutions possibles à ce problème ?',
      '5. Notez le contexte et les contraintes auxquels vous êtes confrontés.',
      '6. Pitchez votre problématique en un paragraphe (4 lignes maximum).',
    ],
  },
  IDEATE_BUILD: {
    title: 'IDÉATION, MVP ET IMPLÉMENTATION',
    deliverables: [
      'Un document PDF répondant aux questions suivantes :',
      '1. Quelle solution minimale (MVP) pourriez-vous livrer en 24 h et sans budget ?',
      '2. À l’intersection de quels 3 ODD (Objectifs de Développement Durable) se situe votre projet, et pourquoi ?',
      '3. Présentez votre solution sous forme de pitch écrit (problème, solution, valeur ajoutée).',
      '4. Votre idée est-elle réaliste selon vous ? Quel délai moyen faut-il pour la transformer en startup ?',
      'Et les cinq liens obligatoires ci-dessous.',
    ],
  },
  PITCH: {
    title: 'PITCH',
    deliverables: ['Votre Pitch Deck (fichier PDF).'],
  },
}

const LINK_LABELS: Record<Exclude<keyof LinksPayload, 'IMPLEMENTATION'>, string> = {
  BMC_CANVA: 'Business Model Canvas (Canva, lecture seule)',
  GRAPHIC_CHARTER: 'Charte graphique (logo, typographie, cibles…)',
  MARKETING_PLAN: 'Plan marketing sur trois mois',
  INSTAGRAM: 'Instagram (avec une vidéo déjà publiée)',
}

type Props = {
  phase: ControllablePhase
  me: ParticipantMeResponse
  onChanged: () => void
}

export default function PhaseRoom({ phase, me, onChanged }: Props) {
  const [submissions, setSubmissions] = useState<SubmissionResponse[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [file, setFile] = useState<File | null>(null)
  const [links, setLinks] = useState({
    BMC_CANVA: '',
    GRAPHIC_CHARTER: '',
    MARKETING_PLAN: '',
    INSTAGRAM: '',
  })
  const [implementationKind, setImplementationKind] = useState<'GITHUB' | 'VIDEO'>('GITHUB')
  const [implementationUrl, setImplementationUrl] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const unlocked = me.phases[phase].unlocked

  const load = useCallback(async () => {
    try {
      setSubmissions(await participantApi.submissions(phase))
      setLoadError(null)
    } catch (caught) {
      setLoadError(caught instanceof ApiError ? caught.message : 'Unable to load submissions.')
    }
  }, [phase])

  useEffect(() => {
    void load()
  }, [load])

  const latest = submissions && submissions.length > 0 ? submissions[0] : null
  const canSubmit =
    unlocked &&
    (!latest || (latest.status === 'REJECTED' && latest.review?.resubmissionAllowed === true))

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setSubmitError(null)
    setSuccess(null)
    if (!file) {
      setSubmitError('Choose a PDF file to submit.')
      return
    }
    let payload: LinksPayload | undefined
    if (phase === 'IDEATE_BUILD') {
      if (Object.values(links).some((value) => !value.trim()) || !implementationUrl.trim()) {
        setSubmitError('All five links are required.')
        return
      }
      payload = {
        BMC_CANVA: links.BMC_CANVA.trim(),
        IMPLEMENTATION: { kind: implementationKind, url: implementationUrl.trim() },
        GRAPHIC_CHARTER: links.GRAPHIC_CHARTER.trim(),
        MARKETING_PLAN: links.MARKETING_PLAN.trim(),
        INSTAGRAM: links.INSTAGRAM.trim(),
      }
    }
    setSubmitting(true)
    try {
      const created = await participantApi.submit(phase, file, payload)
      setSuccess(`Version ${created.versionNumber} submitted — pending review.`)
      setFile(null)
      await load()
      onChanged()
    } catch (caught) {
      if (caught instanceof ApiError) {
        if (caught.code === 'PHASE_LOCKED') {
          setSubmitError('This phase is locked for your team. Ask an organizer to unlock it.')
        } else if (caught.code === 'RESUBMISSION_NOT_ALLOWED') {
          setSubmitError('A new version is only allowed after a rejection that permits resubmission.')
        } else {
          const fieldMessages = caught.fieldErrors.map((fieldError) => fieldError.message).join(' ')
          setSubmitError(fieldMessages ? `${caught.message}: ${fieldMessages}` : caught.message)
        }
      } else {
        setSubmitError('Network error — please try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  const instructions = INSTRUCTIONS[phase]

  return (
    <section className="card phase-room">
      <h2>{instructions.title}</h2>
      {!unlocked ? (
        <p className="banner locked" role="status">
          🔒 This room is locked by the organizers. It will open here as soon as they unlock it for
          your team.
        </p>
      ) : (
        <>
          <div className="instructions">
            {instructions.deliverables.map((line) => (
              <p key={line}>{line}</p>
            ))}
          </div>

          {success && <p className="banner success" role="status">{success}</p>}
          {submitError && <p className="banner error" role="alert">{submitError}</p>}

          {canSubmit ? (
            <form className="submit-form" onSubmit={handleSubmit}>
              <label className="field">
                <span>PDF file</span>
                <input
                  type="file"
                  accept=".pdf,application/pdf"
                  onChange={(event) => setFile(event.target.files?.[0] ?? null)}
                />
              </label>

              {phase === 'IDEATE_BUILD' && (
                <div className="links">
                  {(Object.keys(LINK_LABELS) as Array<keyof typeof LINK_LABELS>).map((key) => (
                    <label className="field" key={key}>
                      <span>{LINK_LABELS[key]}</span>
                      <input
                        type="url"
                        value={links[key]}
                        placeholder="https://…"
                        onChange={(event) =>
                          setLinks((current) => ({ ...current, [key]: event.target.value }))
                        }
                      />
                    </label>
                  ))}
                  <label className="field">
                    <span>Implémentation du projet (dépôt GitHub ou vidéo explicative)</span>
                    <select
                      value={implementationKind}
                      onChange={(event) => setImplementationKind(event.target.value as 'GITHUB' | 'VIDEO')}
                    >
                      <option value="GITHUB">GitHub repository</option>
                      <option value="VIDEO">Explanatory video</option>
                    </select>
                    <input
                      type="url"
                      aria-label="Implementation link URL"
                      value={implementationUrl}
                      placeholder="https://…"
                      onChange={(event) => setImplementationUrl(event.target.value)}
                    />
                  </label>
                </div>
              )}

              <button type="submit" className="primary" disabled={submitting}>
                {submitting ? 'Submitting…' : latest ? 'Submit new version' : 'Submit'}
              </button>
            </form>
          ) : (
            latest && (
              <p className="hint">
                {latest.status === 'PENDING_REVIEW'
                  ? 'Your submission is awaiting review by the organizers.'
                  : latest.status === 'APPROVED'
                    ? 'Your submission is approved. 🎉'
                    : 'Resubmission is not allowed for the latest rejection.'}
              </p>
            )
          )}
        </>
      )}

      <h3>Submission history</h3>
      {loadError && <p className="banner error" role="alert">{loadError}</p>}
      {submissions === null ? (
        <p className="hint">Loading…</p>
      ) : submissions.length === 0 ? (
        <p className="hint">No submissions yet.</p>
      ) : (
        <ul className="history">
          {submissions.map((submission) => (
            <li key={submission.id} className={`history-item status-${submission.status}`}>
              <div className="history-head">
                <strong>Version {submission.versionNumber}</strong>
                <span className={`badge badge-${submission.status}`}>
                  {submission.status.replace('_', ' ')}
                </span>
                <span className="muted">{new Date(submission.submittedAt).toLocaleString()}</span>
              </div>
              {submission.files.map((submissionFile) => (
                <p key={submissionFile.id} className="muted">
                  {submissionFile.originalFilename} ({Math.ceil(submissionFile.sizeBytes / 1024)} KB)
                </p>
              ))}
              {submission.review?.decision === 'REJECTED' && (
                <p className="rejection-note">
                  Organizer note: {submission.review.rejectionNote ?? '—'}
                  {submission.review.resubmissionAllowed
                    ? ' You may submit a new version.'
                    : ' Resubmission is not allowed.'}
                </p>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
