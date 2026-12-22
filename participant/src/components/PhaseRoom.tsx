import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { participantApi } from '../api/participant'
import type {
  ControllablePhase,
  GenericLink,
  LinksPayload,
  ParticipantMeResponse,
  SubmissionPayload,
  SubmissionResponse,
} from '../api/types'

type TextBlockDef = { key: string; label: string }

const TEXT_BLOCKS: Record<ControllablePhase, TextBlockDef[]> = {
  PROBLEM: [
    { key: 'PROBLEM', label: '1. Quel est le problème que vous essayez de résoudre ?' },
    { key: 'REFRAMED_QUESTION', label: '2. Reformulez le problème sous forme de question.' },
    { key: 'OPTIMAL_IMPACT', label: '3. Quel est l’impact optimal que vous espérez produire ?' },
    { key: 'POSSIBLE_SOLUTIONS', label: '4. Quelles sont les solutions possibles à ce problème ?' },
    {
      key: 'CONTEXT_CONSTRAINTS',
      label: '5. Notez le contexte et les contraintes auxquels vous êtes confrontés.',
    },
    { key: 'PITCH', label: '6. Pitchez votre problématique en un paragraphe (4 lignes maximum).' },
  ],
  IDEATE_BUILD: [
    {
      key: 'MVP',
      label: '1. Quelle solution minimale (MVP) pourriez-vous livrer en 24 h et sans budget ?',
    },
    {
      key: 'SDG_INTERSECTION',
      label: '2. À l’intersection de quels 3 ODD (Objectifs de Développement Durable) se situe votre projet, et pourquoi ?',
    },
    {
      key: 'WRITTEN_PITCH',
      label: '3. Présentez votre solution sous forme de pitch écrit (problème, solution, valeur ajoutée).',
    },
    {
      key: 'FEASIBILITY_TIMELINE',
      label: '4. Votre idée est-elle réaliste selon vous ? Quel délai moyen faut-il pour la transformer en startup ?',
    },
  ],
  PITCH: [{ key: 'PITCH', label: 'Votre pitch (texte).' }],
}

const INSTRUCTIONS: Record<ControllablePhase, { title: string; deliverables: string[] }> = {
  PROBLEM: {
    title: 'PROBLÉMATIQUE',
    deliverables: ['Répondez aux six questions ci-dessous dans les blocs de texte.'],
  },
  IDEATE_BUILD: {
    title: 'IDÉATION, MVP ET IMPLÉMENTATION',
    deliverables: [
      'Répondez aux quatre questions ci-dessous dans les blocs de texte,',
      'et fournissez les cinq liens obligatoires.',
    ],
  },
  PITCH: {
    title: 'PITCH',
    deliverables: [
      'Rédigez votre pitch dans le bloc de texte.',
      'Vous pouvez ajouter des liens (deck, vidéo, page du projet…).',
    ],
  },
}

const LINK_LABELS: Record<Exclude<keyof LinksPayload, 'IMPLEMENTATION'>, string> = {
  BMC_CANVA: 'Business Model Canvas (Canva, lecture seule)',
  GRAPHIC_CHARTER: 'Charte graphique (logo, typographie, cibles…)',
  MARKETING_PLAN: 'Plan marketing sur trois mois',
  INSTAGRAM: 'Instagram (avec une vidéo déjà publiée)',
}

const MAX_GENERIC_LINKS = 10

type Props = {
  phase: ControllablePhase
  me: ParticipantMeResponse
  onChanged: () => void
}

export default function PhaseRoom({ phase, me, onChanged }: Props) {
  const [submissions, setSubmissions] = useState<SubmissionResponse[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [texts, setTexts] = useState<Record<string, string>>({})
  const [links, setLinks] = useState({
    BMC_CANVA: '',
    GRAPHIC_CHARTER: '',
    MARKETING_PLAN: '',
    INSTAGRAM: '',
  })
  const [implementationKind, setImplementationKind] = useState<'GITHUB' | 'VIDEO'>('GITHUB')
  const [implementationUrl, setImplementationUrl] = useState('')
  const [genericLinks, setGenericLinks] = useState<Array<{ label: string; url: string }>>([])
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const unlocked = me.phases[phase].unlocked
  const blocks = TEXT_BLOCKS[phase]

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
    const trimmedTexts: Record<string, string> = {}
    for (const block of blocks) {
      const value = (texts[block.key] ?? '').trim()
      if (!value) {
        setSubmitError('All text blocks are required.')
        return
      }
      trimmedTexts[block.key] = value
    }
    const payload: SubmissionPayload = { texts: trimmedTexts }
    if (phase === 'IDEATE_BUILD') {
      if (Object.values(links).some((value) => !value.trim()) || !implementationUrl.trim()) {
        setSubmitError('All five links are required.')
        return
      }
      payload.links = {
        BMC_CANVA: links.BMC_CANVA.trim(),
        IMPLEMENTATION: { kind: implementationKind, url: implementationUrl.trim() },
        GRAPHIC_CHARTER: links.GRAPHIC_CHARTER.trim(),
        MARKETING_PLAN: links.MARKETING_PLAN.trim(),
        INSTAGRAM: links.INSTAGRAM.trim(),
      }
    } else {
      const cleaned: GenericLink[] = []
      for (const row of genericLinks) {
        const url = row.url.trim()
        const label = row.label.trim()
        if (!url && !label) continue
        if (!url) {
          setSubmitError('Every link needs a URL.')
          return
        }
        cleaned.push({ label: label || null, url })
      }
      if (cleaned.length > 0) payload.genericLinks = cleaned
    }
    setSubmitting(true)
    try {
      const created = await participantApi.submit(phase, payload)
      setSuccess(`Version ${created.versionNumber} submitted — pending review.`)
      setTexts({})
      setGenericLinks([])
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
              {blocks.map((block) => (
                <label className="field" key={block.key}>
                  <span>{block.label}</span>
                  <textarea
                    rows={4}
                    maxLength={10000}
                    value={texts[block.key] ?? ''}
                    onChange={(event) =>
                      setTexts((current) => ({ ...current, [block.key]: event.target.value }))
                    }
                  />
                </label>
              ))}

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

              {phase !== 'IDEATE_BUILD' && (
                <div className="links">
                  {genericLinks.map((row, index) => (
                    <div className="field" key={index}>
                      <input
                        type="text"
                        aria-label={`Generic link ${index + 1} label`}
                        value={row.label}
                        maxLength={100}
                        placeholder="Label (optional)"
                        onChange={(event) =>
                          setGenericLinks((current) =>
                            current.map((item, itemIndex) =>
                              itemIndex === index ? { ...item, label: event.target.value } : item))
                        }
                      />
                      <input
                        type="url"
                        aria-label={`Generic link ${index + 1} URL`}
                        value={row.url}
                        placeholder="https://…"
                        onChange={(event) =>
                          setGenericLinks((current) =>
                            current.map((item, itemIndex) =>
                              itemIndex === index ? { ...item, url: event.target.value } : item))
                        }
                      />
                      <button
                        type="button"
                        className="secondary"
                        onClick={() =>
                          setGenericLinks((current) => current.filter((_, itemIndex) => itemIndex !== index))
                        }
                      >
                        Remove
                      </button>
                    </div>
                  ))}
                  {genericLinks.length < MAX_GENERIC_LINKS && (
                    <button
                      type="button"
                      className="secondary"
                      onClick={() => setGenericLinks((current) => [...current, { label: '', url: '' }])}
                    >
                      Add a link
                    </button>
                  )}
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
              {TEXT_BLOCKS[submission.phaseCode].map((block) =>
                submission.texts[block.key] ? (
                  <p key={block.key} className="submission-text">
                    <strong>{block.label}</strong>
                    <br />
                    {submission.texts[block.key]}
                  </p>
                ) : null,
              )}
              {submission.genericLinks.length > 0 && (
                <ul className="plain-list">
                  {submission.genericLinks.map((link) => (
                    <li key={link.url}>
                      {link.label ? `${link.label}: ` : ''}
                      <a href={link.url} target="_blank" rel="noopener noreferrer">{link.url}</a>
                    </li>
                  ))}
                </ul>
              )}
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
