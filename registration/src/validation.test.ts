import { describe, expect, it } from 'vitest'
import { toRequest, validateRegistration } from './validation'
import type { RegistrationDraft } from './validation'

function validDraft(): RegistrationDraft {
  return {
    name: 'Team Mushroom',
    members: [
      { fullName: 'Mario Rossi', email: 'mario@example.com', university: '' },
      { fullName: 'Luigi Bianchi', email: 'luigi@example.com', university: '' },
      { fullName: 'Peach Moreau', email: 'peach@example.com', university: 'Uni' },
    ],
  }
}

describe('validateRegistration', () => {
  it('accepts a valid draft', () => {
    expect(validateRegistration(validDraft())).toEqual({})
  })

  it('requires a team name of at most 120 characters', () => {
    const draft = validDraft()
    draft.name = '   '
    expect(validateRegistration(draft).name).toBeDefined()
    draft.name = 'x'.repeat(121)
    expect(validateRegistration(draft).name).toBeDefined()
  })

  it('enforces 3 to 5 members', () => {
    const draft = validDraft()
    draft.members = draft.members.slice(0, 2)
    expect(validateRegistration(draft).members).toBeDefined()
    draft.members = [...validDraft().members, validDraft().members[0], validDraft().members[1], validDraft().members[2]]
    expect(validateRegistration(draft).members).toBeDefined()
  })

  it('rejects invalid and duplicate emails', () => {
    const draft = validDraft()
    draft.members[0].email = 'not-an-email'
    expect(validateRegistration(draft)['member.0.email']).toBeDefined()
    draft.members[0].email = 'mario@example.com'
    draft.members[1].email = 'MARIO@example.com'
    expect(validateRegistration(draft)['member.1.email']).toContain('unique')
  })

  it('requires full names', () => {
    const draft = validDraft()
    draft.members[1].fullName = '  '
    expect(validateRegistration(draft)['member.1.fullName']).toBeDefined()
  })
})

describe('toRequest', () => {
  it('trims names, lowercases emails, and normalizes blank university to null', () => {
    const draft = validDraft()
    draft.name = '  Team Mushroom  '
    draft.members[0].fullName = '  Mario Rossi  '
    draft.members[0].email = ' MARIO@Example.com '
    const request = toRequest(draft)
    expect(request.name).toBe('Team Mushroom')
    expect(request.members[0].fullName).toBe('Mario Rossi')
    expect(request.members[0].email).toBe('mario@example.com')
    expect(request.members[0].university).toBeNull()
    expect(request.members[2].university).toBe('Uni')
  })
})
