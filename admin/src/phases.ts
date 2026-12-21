import type { ControllablePhase, TeamSummary } from './api/types'

export const CONTROLLABLE_PHASES: ControllablePhase[] = ['PROBLEM', 'IDEATE_BUILD', 'PITCH']

export const PHASE_LABELS: Record<ControllablePhase, string> = {
  PROBLEM: 'PROBLEM?',
  IDEATE_BUILD: 'IDEATE + BUILD',
  PITCH: 'PITCH',
}

export function countLockedAmong(teams: TeamSummary[], phase: ControllablePhase): number {
  return teams.filter((team) => !team.phases[phase]).length
}
