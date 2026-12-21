import { useState } from 'react'
import { ApiError, registerTeam } from '../api/client'
import type { RegistrationResponse } from '../api/types'
import { MAX_MEMBERS, MIN_MEMBERS, toRequest, validateRegistration } from '../validation'
import type { MemberDraft, RegistrationDraft } from '../validation'

const emptyMember = (): MemberDraft => ({ fullName: '', email: '', university: '' })

type Props = {
  onSuccess: (response: RegistrationResponse) => void
}

export default function RegistrationForm({ onSuccess }: Props) {
  const [draft, setDraft] = useState<RegistrationDraft>({
    name: '',
    members: [emptyMember(), emptyMember(), emptyMember()],
  })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [banner, setBanner] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  function clearError(key: string) {
    setErrors((current) => {
      if (!(key in current)) return current
      const next = { ...current }
      delete next[key]
      return next
    })
  }

  function updateMember(index: number, field: keyof MemberDraft, value: string) {
    setDraft((current) => ({
      ...current,
      members: current.members.map((member, i) => (i === index ? { ...member, [field]: value } : member)),
    }))
    clearError(`member.${index}.${field}`)
  }

  function addMember() {
    setDraft((current) =>
      current.members.length >= MAX_MEMBERS
        ? current
        : { ...current, members: [...current.members, emptyMember()] },
    )
    clearError('members')
  }

  function removeMember(index: number) {
    setDraft((current) =>
      current.members.length <= MIN_MEMBERS
        ? current
        : { ...current, members: current.members.filter((_, i) => i !== index) },
    )
    clearError('members')
  }

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setBanner(null)
    const validation = validateRegistration(draft)
    setErrors(validation)
    if (Object.keys(validation).length > 0) return

    setSubmitting(true)
    try {
      const response = await registerTeam(toRequest(draft))
      onSuccess(response)
    } catch (error) {
      if (error instanceof ApiError) {
        const mapped: Record<string, string> = {}
        for (const fieldError of error.fieldErrors) {
          mapped[fieldError.field.replace(/members\[(\d+)\]/, 'member.$1')] = fieldError.message
        }
        if (error.code === 'TEAM_NAME_TAKEN') {
          mapped.name = 'This team name is already registered'
        }
        if (error.code === 'EMAIL_ALREADY_REGISTERED') {
          mapped.members = 'One of these email addresses is already registered to another team'
        }
        setErrors(mapped)
        setBanner(error.message)
      } else {
        setBanner('Network error — please check your connection and try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <form className="card form" onSubmit={handleSubmit} noValidate>
      <h2>Register your team</h2>
      <p className="hint">
        One member registers the whole team ({MIN_MEMBERS}–{MAX_MEMBERS} members). After submitting, only
        organizers can change team details. Every member receives the same six-digit team code by email.
      </p>

      {banner && <p className="banner error" role="alert">{banner}</p>}

      <label className="field">
        <span>Team name</span>
        <input
          value={draft.name}
          maxLength={120}
          onChange={(event) => {
            setDraft((current) => ({ ...current, name: event.target.value }))
            clearError('name')
          }}
          placeholder="Team Mushroom"
        />
        {errors.name && <span className="field-error">{errors.name}</span>}
      </label>

      {errors.members && <p className="field-error" role="alert">{errors.members}</p>}

      {draft.members.map((member, index) => (
        <fieldset className="member" key={index}>
          <legend>Member {index + 1}</legend>
          <label className="field">
            <span>Full name</span>
            <input
              value={member.fullName}
              maxLength={200}
              onChange={(event) => updateMember(index, 'fullName', event.target.value)}
              placeholder="Mario Rossi"
            />
            {errors[`member.${index}.fullName`] && (
              <span className="field-error">{errors[`member.${index}.fullName`]}</span>
            )}
          </label>
          <label className="field">
            <span>Email</span>
            <input
              type="email"
              value={member.email}
              maxLength={320}
              onChange={(event) => updateMember(index, 'email', event.target.value)}
              placeholder="mario@example.com"
            />
            {errors[`member.${index}.email`] && (
              <span className="field-error">{errors[`member.${index}.email`]}</span>
            )}
          </label>
          <label className="field">
            <span>University (optional)</span>
            <input
              value={member.university}
              maxLength={200}
              onChange={(event) => updateMember(index, 'university', event.target.value)}
              placeholder="University name"
            />
            {errors[`member.${index}.university`] && (
              <span className="field-error">{errors[`member.${index}.university`]}</span>
            )}
          </label>
          <button
            type="button"
            className="secondary"
            onClick={() => removeMember(index)}
            disabled={draft.members.length <= MIN_MEMBERS}
          >
            Remove member
          </button>
        </fieldset>
      ))}

      <div className="actions">
        <button
          type="button"
          className="secondary"
          onClick={addMember}
          disabled={draft.members.length >= MAX_MEMBERS}
        >
          Add member ({draft.members.length}/{MAX_MEMBERS})
        </button>
        <button type="submit" className="primary" disabled={submitting}>
          {submitting ? 'Registering…' : 'Register team'}
        </button>
      </div>
    </form>
  )
}
