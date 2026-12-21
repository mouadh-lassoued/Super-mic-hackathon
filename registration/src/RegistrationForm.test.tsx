import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import RegistrationForm from './components/RegistrationForm'
import { ApiError, registerTeam } from './api/client'

vi.mock('./api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api/client')>()
  return { ...actual, registerTeam: vi.fn() }
})

const mockedRegister = vi.mocked(registerTeam)

function fillValidForm() {
  fireEvent.change(screen.getByPlaceholderText('Team Mushroom'), { target: { value: 'Team Mushroom' } })
  const names = screen.getAllByPlaceholderText('Mario Rossi')
  const emails = screen.getAllByPlaceholderText('mario@example.com')
  const memberData = [
    ['Mario Rossi', 'mario@example.com'],
    ['Luigi Bianchi', 'luigi@example.com'],
    ['Peach Moreau', 'peach@example.com'],
  ]
  memberData.forEach(([name, email], index) => {
    fireEvent.change(names[index], { target: { value: name } })
    fireEvent.change(emails[index], { target: { value: email } })
  })
}

describe('RegistrationForm', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('starts with three members and enforces the 3–5 limits in the UI', () => {
    render(<RegistrationForm onSuccess={vi.fn()} />)
    expect(screen.getAllByText(/Member \d/)).toHaveLength(3)
    expect(screen.getAllByRole('button', { name: 'Remove member' })[0]).toBeDisabled()

    const add = screen.getByRole('button', { name: /Add member/ })
    fireEvent.click(add)
    fireEvent.click(add)
    expect(screen.getAllByText(/Member \d/)).toHaveLength(5)
    expect(add).toBeDisabled()

    fireEvent.click(screen.getAllByRole('button', { name: 'Remove member' })[4])
    expect(screen.getAllByText(/Member \d/)).toHaveLength(4)
    expect(add).toBeEnabled()
  })

  it('shows validation errors and does not call the API for an empty form', async () => {
    render(<RegistrationForm onSuccess={vi.fn()} />)
    fireEvent.click(screen.getByRole('button', { name: 'Register team' }))
    expect(await screen.findByText('Team name is required')).toBeInTheDocument()
    expect(screen.getAllByText('Full name is required')).toHaveLength(3)
    expect(mockedRegister).not.toHaveBeenCalled()
  })

  it('submits a normalized payload and reports success', async () => {
    const onSuccess = vi.fn()
    mockedRegister.mockResolvedValue({
      teamId: 'team-1',
      memberCount: 3,
      message: 'Registration received. The verification code is being sent to all members.',
    })
    render(<RegistrationForm onSuccess={onSuccess} />)
    fillValidForm()
    fireEvent.click(screen.getByRole('button', { name: 'Register team' }))

    await waitFor(() => expect(mockedRegister).toHaveBeenCalledTimes(1))
    expect(mockedRegister).toHaveBeenCalledWith({
      name: 'Team Mushroom',
      members: [
        { fullName: 'Mario Rossi', email: 'mario@example.com', university: null },
        { fullName: 'Luigi Bianchi', email: 'luigi@example.com', university: null },
        { fullName: 'Peach Moreau', email: 'peach@example.com', university: null },
      ],
    })
    await waitFor(() => expect(onSuccess).toHaveBeenCalledTimes(1))
  })

  it('surfaces server conflicts as field errors and a banner', async () => {
    mockedRegister.mockRejectedValue(
      new ApiError(409, 'TEAM_NAME_TAKEN', 'Team name is already registered'),
    )
    render(<RegistrationForm onSuccess={vi.fn()} />)
    fillValidForm()
    fireEvent.click(screen.getByRole('button', { name: 'Register team' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Team name is already registered')
    expect(screen.getByText('This team name is already registered')).toBeInTheDocument()
  })
})
