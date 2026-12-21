import type { ControllablePhase } from '../api/types'

export type Room = 'REGISTER' | ControllablePhase

export const ROOM_LABELS: Record<Room, string> = {
  REGISTER: 'REGISTER',
  PROBLEM: 'PROBLEM?',
  IDEATE_BUILD: 'IDEATE + BUILD',
  PITCH: 'PITCH',
}
