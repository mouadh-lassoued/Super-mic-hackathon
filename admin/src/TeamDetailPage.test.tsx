import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import TeamDetailPage from './pages/TeamDetailPage'
import { adminApi } from './api/admin'
import { ApiError } from './api/client'
import type { TeamDetail } from './api/types'

vi.mock('./api/admin', () => ({
  adminApi: {
    team: vi.fn(),
    sessions: vi.fn(),
    deleteTeam: vi.fn(),
    resendCode: vi.fn(),
    addMember: vi.fn(),
    updateMember: vi.fn(),
  },
}))

const mockedTeam = vi.mocked(adminApi.team)
const mockedSessions = vi.mocked(adminApi.sessions)
const mockedDeleteTeam = vi.mocked(adminApi.deleteTeam)
const mockedResendCode = vi.mocked(adminApi.resendCode)
const mockedAddMember = vi.mocked(adminApi.addMember)
const mockedUpdateMember = vi.mocked(adminApi.updateMember)

function detail(): TeamDetail {
  return {
    id: 'team-1',
    name: 'Team Mushroom',
    memberCount: 3,
    members: [
      {
        id: 'member-1',
        fullName: 'Mario Rossi',
        email: 'mario@example.com',
        university: null,
        phone: '+216 20 123 456',
        createdAt: '2026-01-01T00:00:00Z',
        updatedAt: '2026-01-01T00:00:00Z',
      },
    ],
    phases: [
      { phaseCode: 'PROBLEM', unlocked: false, unlockedAt: null, updatedByAdminId: null, updatedAt: '2026-01-01T00:00:00Z' },
    ],
    activeParticipantSessionCount: 0,
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
  }
}

describe('TeamDetailPage deletion', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockedTeam.mockResolvedValue(detail())
    mockedSessions.mockResolvedValue([])
    mockedDeleteTeam.mockResolvedValue(undefined)
  })

  it('requires explicit confirmation before deleting', async () => {
    const onBack = vi.fn()
    render(<TeamDetailPage teamId="team-1" onBack={onBack} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Delete team' }))
    expect(screen.getByRole('dialog', { name: 'Confirm team deletion' })).toBeInTheDocument()
    expect(mockedDeleteTeam).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(mockedDeleteTeam).not.toHaveBeenCalled()
  })

  it('deletes the team and returns to the list on confirmation', async () => {
    const onBack = vi.fn()
    render(<TeamDetailPage teamId="team-1" onBack={onBack} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Delete team' }))
    fireEvent.click(screen.getByRole('button', { name: 'Permanently delete' }))
    await waitFor(() => expect(mockedDeleteTeam).toHaveBeenCalledWith('team-1'))
    await waitFor(() => expect(onBack).toHaveBeenCalled())
  })

  it('shows an error and stays on the page when deletion fails', async () => {
    mockedDeleteTeam.mockRejectedValue(new ApiError(404, 'TEAM_NOT_FOUND', 'Team not found'))
    const onBack = vi.fn()
    render(<TeamDetailPage teamId="team-1" onBack={onBack} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Delete team' }))
    fireEvent.click(screen.getByRole('button', { name: 'Permanently delete' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Team not found')
    expect(onBack).not.toHaveBeenCalled()
  })

  it('disables member removal at the 3-member minimum', async () => {
    render(<TeamDetailPage teamId="team-1" onBack={vi.fn()} />)
    expect(await screen.findByRole('button', { name: 'Remove' })).toBeDisabled()
  })

  it('requires confirmation before resending the code and reports regeneration', async () => {
    mockedResendCode.mockResolvedValue({
      teamId: 'team-1',
      codeGeneration: 2,
      regenerated: true,
      queuedDeliveryCount: 3,
    })
    render(<TeamDetailPage teamId="team-1" onBack={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Resend code' }))
    expect(screen.getByRole('dialog', { name: 'Confirm code resend' })).toBeInTheDocument()
    expect(mockedResendCode).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(mockedResendCode).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: 'Resend code' }))
    fireEvent.click(screen.getByRole('button', { name: 'Confirm resend' }))
    await waitFor(() => expect(mockedResendCode).toHaveBeenCalledWith('team-1'))
    expect(await screen.findByRole('status')).toHaveTextContent('New code generated (generation 2)')
  })

  it('shows member phone numbers in the table', async () => {
    render(<TeamDetailPage teamId="team-1" onBack={vi.fn()} />)
    expect(await screen.findByText('+216 20 123 456')).toBeInTheDocument()
  })

  it('requires a phone when adding a member and sends it', async () => {
    mockedAddMember.mockResolvedValue({
      id: 'member-2',
      fullName: 'New Member',
      email: 'new@example.com',
      university: null,
      phone: '+216 99 888 777',
      createdAt: '2026-01-01T00:00:00Z',
      updatedAt: '2026-01-01T00:00:00Z',
    })
    render(<TeamDetailPage teamId="team-1" onBack={vi.fn()} />)
    fireEvent.change(await screen.findByLabelText('New member full name'), {
      target: { value: 'New Member' },
    })
    fireEvent.change(screen.getByLabelText('New member email'), { target: { value: 'new@example.com' } })
    expect(screen.getByRole('button', { name: 'Add' })).toBeDisabled()
    fireEvent.change(screen.getByLabelText('New member phone'), { target: { value: '+216 99 888 777' } })
    fireEvent.click(screen.getByRole('button', { name: 'Add' }))
    await waitFor(() =>
      expect(mockedAddMember).toHaveBeenCalledWith('team-1', {
        fullName: 'New Member',
        email: 'new@example.com',
        university: null,
        phone: '+216 99 888 777',
      }),
    )
  })

  it('prefills the phone when editing a member and does not allow clearing it', async () => {
    mockedUpdateMember.mockResolvedValue({
      id: 'member-1',
      fullName: 'Mario Rossi',
      email: 'mario@example.com',
      university: null,
      phone: '+216 20 123 456',
      createdAt: '2026-01-01T00:00:00Z',
      updatedAt: '2026-01-01T00:00:00Z',
    })
    render(<TeamDetailPage teamId="team-1" onBack={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Edit' }))
    expect(screen.getByLabelText('Edit phone')).toHaveValue('+216 20 123 456')
    fireEvent.change(screen.getByLabelText('Edit phone'), { target: { value: '  ' } })
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled()
    fireEvent.change(screen.getByLabelText('Edit phone'), { target: { value: '+216 20 123 456' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() =>
      expect(mockedUpdateMember).toHaveBeenCalledWith('team-1', 'member-1', {
        fullName: 'Mario Rossi',
        email: 'mario@example.com',
        university: null,
        phone: '+216 20 123 456',
      }),
    )
  })
})
