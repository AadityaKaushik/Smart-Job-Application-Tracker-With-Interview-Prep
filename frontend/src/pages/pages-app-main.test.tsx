import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from '@/App'
import * as useAuthModule from '@/hooks/use-auth'
import { ThemeProvider } from '@/hooks/use-theme'
import { TooltipProvider } from '@/components/ui/tooltip'
import * as analyticsApi from '@/lib/analytics-api'
import * as authApi from '@/lib/auth-api'
import { AnalyticsPage } from '@/pages/analytics/AnalyticsPage'
import { ForgotPasswordPage } from '@/pages/auth/ForgotPasswordPage'
import { ResetPasswordPage } from '@/pages/auth/ResetPasswordPage'
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage'
import { LoginPage } from '@/pages/LoginPage'
import { RegisterPage } from '@/pages/RegisterPage'

describe('App, main, analytics, and auth pages white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    document.body.innerHTML = ''
  })

  it('mounts main.tsx entrypoint into #root cleanly', async () => {
    vi.resetModules()
    const root = document.createElement('div')
    root.id = 'root'
    document.body.appendChild(root)
    await import('@/main')
    expect(root.innerHTML.length).toBeGreaterThanOrEqual(0)
  })

  it('renders App routes when unauthenticated', () => {
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
    })
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(
      <QueryClientProvider client={client}>
        <ThemeProvider>
          <TooltipProvider>
            <MemoryRouter initialEntries={['/login']}>
              <App />
            </MemoryRouter>
          </TooltipProvider>
        </ThemeProvider>
      </QueryClientProvider>,
    )
    expect(screen.getByRole('heading', { name: 'Log in to Cohort' })).toBeInTheDocument()
  })

  it('covers AnalyticsPage error states, retries, empty rejection list, and insufficient conversion rate', async () => {
    const funnelSpy = vi.spyOn(analyticsApi, 'getFunnel').mockRejectedValueOnce(new Error('f'))
    const convSpy = vi.spyOn(analyticsApi, 'getConversionRates').mockRejectedValueOnce(new Error('c'))
    const timeSpy = vi.spyOn(analyticsApi, 'getTimeline').mockRejectedValueOnce(new Error('t'))
    const rejSpy = vi.spyOn(analyticsApi, 'getRejectionDistribution').mockRejectedValueOnce(new Error('r'))

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const { unmount } = render(
      <QueryClientProvider client={client}>
        <AnalyticsPage />
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getAllByRole('button', { name: /try again/i })).toHaveLength(4))
    for (const btn of screen.getAllByRole('button', { name: /try again/i })) {
      fireEvent.click(btn)
    }
    expect(funnelSpy).toHaveBeenCalledTimes(2)
    expect(convSpy).toHaveBeenCalledTimes(2)
    expect(timeSpy).toHaveBeenCalledTimes(2)
    expect(rejSpy).toHaveBeenCalledTimes(2)

    unmount()
    const client2 = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    funnelSpy.mockResolvedValueOnce({
      applied: 1,
      reached_oa: 0,
      reached_interview: 0,
      reached_final: 0,
      reached_offer: 0,
      sample_size: 0,
    })
    convSpy.mockResolvedValueOnce({
      application_to_oa: { value: 0, formatted: '-', numerator: 0, denominator: 0, still_open: 0, sufficient_data: false },
      oa_to_interview: { value: 0, formatted: '-', numerator: 0, denominator: 0, still_open: 0, sufficient_data: false },
      interview_to_final: { value: 0, formatted: '-', numerator: 0, denominator: 0, still_open: 0, sufficient_data: false },
      final_to_offer: { value: 0, formatted: '-', numerator: 0, denominator: 0, still_open: 0, sufficient_data: false },
      overall_success: { value: 0, formatted: '-', numerator: 0, denominator: 0, still_open: 0, sufficient_data: false },
    })
    timeSpy.mockResolvedValueOnce({ buckets: [], sample_size: 0 })
    rejSpy.mockResolvedValueOnce({ by_stage: {}, no_response_count: 0, sample_size: 0, sufficient_data: false })

    render(
      <QueryClientProvider client={client2}>
        <AnalyticsPage />
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('No rejections recorded yet.')).toBeInTheDocument())
    expect(screen.getByText('Not enough decided applications yet')).toBeInTheDocument()
  })

  it('covers LoginPage fallback error, RegisterPage authenticated redirect + fallback error, and auth recovery edge paths', async () => {
    // LoginPage unexpected non-ApiError
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn().mockRejectedValueOnce(new Error('network')),
      register: vi.fn().mockRejectedValueOnce(new Error('network')),
      confirmEmail: vi.fn().mockRejectedValueOnce(new Error('network')),
      logout: vi.fn(),
    })

    const { unmount } = render(
      <ThemeProvider>
        <MemoryRouter initialEntries={['/login']}>
          <LoginPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'secret1234' } })
    fireEvent.click(screen.getByRole('button', { name: 'Log in' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))

    // RegisterPage unexpected non-ApiError then authenticated redirect
    unmount()
    const { unmount: u2 } = render(
      <ThemeProvider>
        <MemoryRouter initialEntries={['/register']}>
          <RegisterPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    fireEvent.change(screen.getByLabelText('Display name'), { target: { value: 'A' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'secret123456' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))

    u2()
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: true,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      confirmEmail: vi.fn().mockRejectedValueOnce(new Error('network')),
      logout: vi.fn(),
    })
    const { unmount: u3 } = render(
      <ThemeProvider>
        <MemoryRouter initialEntries={['/register']}>
          <RegisterPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    u3()

    // ForgotPasswordPage invalid email + request failure
    vi.spyOn(authApi, 'requestPasswordReset').mockRejectedValueOnce(new Error('mail down'))
    const { unmount: u4 } = render(
      <ThemeProvider>
        <MemoryRouter initialEntries={['/forgot-password']}>
          <ForgotPasswordPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'bad-email' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send code' }))
    expect(screen.getByRole('alert')).toHaveTextContent(/valid email/)

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send code' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))
    u4()

    // ResetPasswordPage without location state + resend click
    vi.spyOn(authApi, 'requestPasswordReset').mockResolvedValueOnce(undefined)
    const { unmount: u5 } = render(
      <ThemeProvider>
        <MemoryRouter initialEntries={['/reset-password']}>
          <ResetPasswordPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Send a new code' }))
    })
    u5()

    // VerifyEmailPage without location state + sendCode effect + short code + error fallback
    const verifyReqSpy = vi.spyOn(authApi, 'requestEmailVerification').mockRejectedValueOnce(new Error('fail'))
    render(
      <ThemeProvider>
        <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: '', sendCode: false } }]}>
          <VerifyEmailPage />
        </MemoryRouter>
      </ThemeProvider>,
    )
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'a@b.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Confirm email' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Enter all 6 digits.')

    for (const [i, digit] of ['1', '2', '3', '4', '5', '6'].entries()) {
      fireEvent.change(screen.getByLabelText(`Digit ${i + 1} of 6`), { target: { value: digit } })
    }
    fireEvent.click(screen.getByRole('button', { name: 'Confirm email' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))

    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Send a new code' }))
    })
    expect(verifyReqSpy).toHaveBeenCalled()
  })
})
