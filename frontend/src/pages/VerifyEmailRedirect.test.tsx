import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { LoginPage } from '@/pages/LoginPage'
import { RegisterPage } from '@/pages/RegisterPage'
import { useAuth } from '@/hooks/use-auth'
import { ApiError } from '@/lib/api-client'

vi.mock('@/hooks/use-auth')

const login = vi.fn()
const register = vi.fn()

function VerifyStub() {
  const state = useLocation().state as { email?: string; sendCode?: boolean } | null
  return (
    <p>
      verify page for {state?.email} {state?.sendCode ? '(send code)' : '(code already sent)'}
    </p>
  )
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/verify-email" element={<VerifyStub />} />
        <Route path="/" element={<p>dashboard</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('email code step', () => {
  beforeEach(() => {
    login.mockReset()
    register.mockReset()
    vi.mocked(useAuth).mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login,
      register,
      logout: vi.fn(),
    })
  })

  it('sends a new account to the code page instead of the dashboard', async () => {
    register.mockResolvedValueOnce({ verificationRequired: true })
    const user = userEvent.setup()
    renderAt('/register')

    await user.type(screen.getByLabelText(/display name/i), 'Jane Doe')
    await user.type(screen.getByLabelText(/email/i), 'jane@example.com')
    await user.type(screen.getByLabelText(/^password/i), 'correcthorsebattery')
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText(/verify page for jane@example.com \(code already sent\)/)).toBeInTheDocument()
  })

  it('goes straight to the dashboard when no code is needed', async () => {
    register.mockResolvedValueOnce({ verificationRequired: false })
    const user = userEvent.setup()
    renderAt('/register')

    await user.type(screen.getByLabelText(/display name/i), 'Jane Doe')
    await user.type(screen.getByLabelText(/email/i), 'jane@example.com')
    await user.type(screen.getByLabelText(/^password/i), 'correcthorsebattery')
    await user.click(screen.getByRole('button', { name: /create account/i }))

    await waitFor(() => expect(screen.getByText('dashboard')).toBeInTheDocument())
  })

  it('sends an unconfirmed account that logs in to the code page and asks for a fresh code', async () => {
    login.mockRejectedValueOnce(new ApiError(403, 'Confirm your email first.', 'EMAIL_NOT_VERIFIED'))
    const user = userEvent.setup()
    renderAt('/login')

    await user.type(screen.getByLabelText(/email/i), 'jane@example.com')
    await user.type(screen.getByLabelText(/^password/i), 'correcthorsebattery')
    await user.click(screen.getByRole('button', { name: /log in/i }))

    expect(await screen.findByText(/verify page for jane@example.com \(send code\)/)).toBeInTheDocument()
  })
})
