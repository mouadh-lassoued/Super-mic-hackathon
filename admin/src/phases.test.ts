import { describe, expect, it } from 'vitest'
import { countLockedAmong } from './phases'
import type { TeamSummary } from './api/types'

function team(id: string, phases: Record<'PROBLEM' | 'IDEATE_BUILD' | 'PITCH', boolean>): TeamSummary {
  return {
    id,
    name: `Team ${id}`,
    memberCount: 3,
    phases,
    activeParticipantSessionCount: 0,
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
  }
}

describe('countLockedAmong', () => {
  const teams = [
    team('a', { PROBLEM: false, IDEATE_BUILD: true, PITCH: false }),
    team('b', { PROBLEM: true, IDEATE_BUILD: false, PITCH: false }),
    team('c', { PROBLEM: false, IDEATE_BUILD: false, PITCH: true }),
  ]

  it('counts only teams currently locked for the phase', () => {
    expect(countLockedAmong(teams, 'PROBLEM')).toBe(2)
    expect(countLockedAmong(teams, 'IDEATE_BUILD')).toBe(2)
    expect(countLockedAmong(teams, 'PITCH')).toBe(2)
  })

  it('returns zero for an empty selection', () => {
    expect(countLockedAmong([], 'PROBLEM')).toBe(0)
  })
})
