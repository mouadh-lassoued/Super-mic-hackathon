import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import CodeEntry from './components/CodeEntry'
import { ApiError } from './api/client'
import { participantApi } from './api/participant'
import type { ParticipantMeResponse } from './api/types'

vi.mock('./api/participant', () => ({
  participantApi: { verify: vi.fn() },
}))

const mockedVerify = vi.mocked(participantApi.verify)

const me: ParticipantMeResponse = {
  team: { id: 'team-1', name: 'Team Mushroom' },
  phases: { PROBLEM: { unlocked: false }, IDEATE_BUILD: { unlocked: false }, PITCH: { unlocked: false } },
  submissions: { PROBLEM: null, IDEATE_BUILD: null, PITCH: null },
}

function enterCode(value: string) {
  fireEvent.change(screen.getByLabelText('Six-digit team code'), { target: { value } })
}

describe('CodeEntry', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('only accepts digits and enables submit at six digits', () => {
    render(<CodeEntry onVerified={vi.fn()} />)
    const input = screen.getByLabelText('Six-digit team code')
    fireEvent.change(input, { target: { value: 'ab12cd34ef56' } })
    expect(input).toHaveValue('123456')
    expect(screen.getByRole('button', { name: 'Enter the event' })).toBeEnabled()
  })

  it('verifies the code and reports success', async () => {
    mockedVerify.mockResolvedValue(me)
    const onVerified = vi.fn()
    render(<CodeEntry onVerified={onVerified} />)
    enterCode('042817')
    fireEvent.click(screen.getByRole('button', { name: 'Enter the event' }))
    await waitFor(() => expect(mockedVerify).toHaveBeenCalledWith('042817'))
    await waitFor(() => expect(onVerified).toHaveBeenCalledWith(me))
  })

  it('shows a generic message for invalid codes', async () => {
    mockedVerify.mockRejectedValue(new ApiError(401, 'INVALID_TEAM_CODE', 'Invalid team code'))
    render(<CodeEntry onVerified={vi.fn()} />)
    enterCode('999999')
    fireEvent.click(screen.getByRole('button', { name: 'Enter the event' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid team code')
  })

  it('shows a wait message when rate limited', async () => {
    mockedVerify.mockRejectedValue(new ApiError(429, 'RATE_LIMITED', 'Too many verification attempts'))
    render(<CodeEntry onVerified={vi.fn()} />)
    enterCode('999999')
    fireEvent.click(screen.getByRole('button', { name: 'Enter the event' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Too many attempts')
  })
})
