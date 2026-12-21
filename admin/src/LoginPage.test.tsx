import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import LoginPage from './components/LoginPage'
import { adminApi } from './api/admin'
import { ApiError } from './api/client'

vi.mock('./api/admin', () => ({
  adminApi: { login: vi.fn() },
}))

const mockedLogin = vi.mocked(adminApi.login)

function fill(email: string, password: string) {
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } })
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: password } })
}

describe('LoginPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('requires email and password', async () => {
    render(<LoginPage onLoggedIn={vi.fn()} />)
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Email and password are required')
    expect(mockedLogin).not.toHaveBeenCalled()
  })

  it('logs in and reports the admin identity', async () => {
    const admin = { id: 'admin-1', email: 'admin@example.com', displayName: 'Administrator' }
    mockedLogin.mockResolvedValue(admin)
    const onLoggedIn = vi.fn()
    render(<LoginPage onLoggedIn={onLoggedIn} />)
    fill('admin@example.com', 'secret')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    await waitFor(() => expect(mockedLogin).toHaveBeenCalledWith('admin@example.com', 'secret'))
    await waitFor(() => expect(onLoggedIn).toHaveBeenCalledWith(admin))
  })

  it('shows a generic message for invalid credentials', async () => {
    mockedLogin.mockRejectedValue(new ApiError(401, 'INVALID_CREDENTIALS', 'Invalid email or password'))
    render(<LoginPage onLoggedIn={vi.fn()} />)
    fill('admin@example.com', 'wrong')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password')
  })

  it('shows a wait message when rate limited', async () => {
    mockedLogin.mockRejectedValue(new ApiError(429, 'RATE_LIMITED', 'Too many login attempts'))
    render(<LoginPage onLoggedIn={vi.fn()} />)
    fill('admin@example.com', 'wrong')
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Too many failed attempts')
  })
})
