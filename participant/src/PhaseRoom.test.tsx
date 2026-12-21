import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import PhaseRoom from './components/PhaseRoom'
import { participantApi } from './api/participant'
import type { ParticipantMeResponse, SubmissionResponse } from './api/types'

vi.mock('./api/participant', () => ({
  participantApi: { submissions: vi.fn(), submit: vi.fn() },
}))

const mockedSubmissions = vi.mocked(participantApi.submissions)
const mockedSubmit = vi.mocked(participantApi.submit)

function me(unlocked: boolean): ParticipantMeResponse {
  return {
    team: { id: 'team-1', name: 'Team Mushroom' },
    phases: {
      PROBLEM: { unlocked },
      IDEATE_BUILD: { unlocked },
      PITCH: { unlocked },
    },
    submissions: { PROBLEM: null, IDEATE_BUILD: null, PITCH: null },
  }
}

function submission(overrides: Partial<SubmissionResponse>): SubmissionResponse {
  return {
    id: 'sub-1',
    phaseCode: 'PROBLEM',
    versionNumber: 1,
    status: 'PENDING_REVIEW',
    submittedAt: '2026-01-01T10:00:00Z',
    files: [],
    links: [],
    review: null,
    ...overrides,
  }
}

function chooseFile() {
  const file = new File(['%PDF-1.4 test'], 'problem.pdf', { type: 'application/pdf' })
  fireEvent.change(screen.getByLabelText('PDF file'), { target: { files: [file] } })
  return file
}

describe('PhaseRoom', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockedSubmissions.mockResolvedValue([])
  })

  it('shows a locked banner and no submission form when the phase is locked', async () => {
    render(<PhaseRoom phase="PROBLEM" me={me(false)} onChanged={vi.fn()} />)
    expect(await screen.findByText(/locked by the organizers/)).toBeInTheDocument()
    expect(screen.queryByLabelText('PDF file')).not.toBeInTheDocument()
  })

  it('requires a file before submitting', async () => {
    render(<PhaseRoom phase="PROBLEM" me={me(true)} onChanged={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Submit' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Choose a PDF file')
    expect(mockedSubmit).not.toHaveBeenCalled()
  })

  it('submits a PDF and refreshes state', async () => {
    const onChanged = vi.fn()
    mockedSubmit.mockResolvedValue(submission({}))
    render(<PhaseRoom phase="PROBLEM" me={me(true)} onChanged={onChanged} />)
    await screen.findByRole('button', { name: 'Submit' })
    const file = chooseFile()
    fireEvent.click(screen.getByRole('button', { name: 'Submit' }))
    await waitFor(() => expect(mockedSubmit).toHaveBeenCalledWith('PROBLEM', file, undefined))
    expect(await screen.findByRole('status')).toHaveTextContent('Version 1 submitted')
    await waitFor(() => expect(onChanged).toHaveBeenCalled())
  })

  it('requires all five links for IDEATE_BUILD and sends the links payload', async () => {
    mockedSubmissions.mockResolvedValue([])
    mockedSubmit.mockResolvedValue(submission({ phaseCode: 'IDEATE_BUILD' }))
    render(<PhaseRoom phase="IDEATE_BUILD" me={me(true)} onChanged={vi.fn()} />)
    await screen.findByRole('button', { name: 'Submit' })
    chooseFile()
    fireEvent.click(screen.getByRole('button', { name: 'Submit' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('All five links are required')

    fireEvent.change(screen.getByLabelText(/Business Model Canvas/), {
      target: { value: 'https://canva.com/x/view' },
    })
    fireEvent.change(screen.getByLabelText(/Charte graphique/), {
      target: { value: 'https://charter.example.com' },
    })
    fireEvent.change(screen.getByLabelText(/Plan marketing/), {
      target: { value: 'https://plan.example.com' },
    })
    fireEvent.change(screen.getByLabelText(/Instagram/), {
      target: { value: 'https://instagram.com/team' },
    })
    fireEvent.change(screen.getByLabelText('Implementation link URL'), {
      target: { value: 'https://github.com/team/project' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Submit' }))
    await waitFor(() =>
      expect(mockedSubmit).toHaveBeenCalledWith('IDEATE_BUILD', expect.any(File), {
        BMC_CANVA: 'https://canva.com/x/view',
        IMPLEMENTATION: { kind: 'GITHUB', url: 'https://github.com/team/project' },
        GRAPHIC_CHARTER: 'https://charter.example.com',
        MARKETING_PLAN: 'https://plan.example.com',
        INSTAGRAM: 'https://instagram.com/team',
      }),
    )
  })

  it('hides the form while a submission is pending review', async () => {
    mockedSubmissions.mockResolvedValue([submission({})])
    render(<PhaseRoom phase="PROBLEM" me={me(true)} onChanged={vi.fn()} />)
    expect(await screen.findByText('Your submission is awaiting review by the organizers.')).toBeInTheDocument()
    expect(screen.queryByLabelText('PDF file')).not.toBeInTheDocument()
  })

  it('offers a new version after a rejection that allows resubmission', async () => {
    mockedSubmissions.mockResolvedValue([
      submission({
        status: 'REJECTED',
        review: {
          decision: 'REJECTED',
          rejectionNote: 'Add context.',
          resubmissionAllowed: true,
          reviewedByAdminId: 'admin-1',
          reviewedAt: '2026-01-01T11:00:00Z',
        },
      }),
    ])
    render(<PhaseRoom phase="PROBLEM" me={me(true)} onChanged={vi.fn()} />)
    expect(await screen.findByRole('button', { name: 'Submit new version' })).toBeInTheDocument()
    expect(screen.getByText(/Add context\./)).toBeInTheDocument()
    expect(screen.getByText(/You may submit a new version\./)).toBeInTheDocument()
  })
})
