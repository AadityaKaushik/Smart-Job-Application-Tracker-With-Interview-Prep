import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ProfileForm } from '@/components/account/ProfileForm'
import { ToastProvider } from '@/hooks/use-toast'
import * as useAuthModule from '@/hooks/use-auth'
import { ApiError } from '@/lib/api-client'
import * as usersApi from '@/lib/users-api'

function renderProfileForm(user?: usersApi.UserProfile) {
  vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
    user,
    isLoading: false,
    isAuthenticated: Boolean(user),
    sessionMessage: null,
    login: vi.fn(),
    register: vi.fn(),
    logout: vi.fn(),
  })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <ProfileForm />
      </ToastProvider>
    </QueryClientProvider>,
  )
}

describe('ProfileForm white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('validates required fields, saves with unchanged & changed email, and displays API & fallback errors', async () => {
    const updateSpy = vi.spyOn(usersApi, 'updateMyProfile')
    const { unmount } = renderProfileForm({
      id: 'u1',
      email: 'anshul@dau.ac.in',
      display_name: 'Anshul',
      target_role: 'SWE',
      graduation_year: 2026,
      target_date: '2026-11-01',
      timezone: 'Asia/Kolkata',
      fl_opt_in: false,
      fl_privacy_posture: 'standard',
      created_at: '2026-01-01T00:00:00Z',
    })

    // Invalid empty fields -> client validation error
    fireEvent.change(screen.getByLabelText('Display name'), { target: { value: '' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'invalid' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save profile' }))
    expect(screen.getByText('Display name is required.')).toBeInTheDocument()

    // Save unchanged email (clear optional role/date -> null)
    updateSpy.mockResolvedValueOnce({} as usersApi.UserProfile)
    fireEvent.change(screen.getByLabelText('Display name'), { target: { value: 'Anshul Rai' } })
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ANSHUL@DAU.AC.IN' } })
    fireEvent.change(screen.getByLabelText('Target role'), { target: { value: '' } })
    fireEvent.change(screen.getByLabelText('Interview-ready by'), { target: { value: '' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save profile' }))
    await waitFor(() => expect(screen.getByText('Profile saved')).toBeInTheDocument())
    expect(updateSpy).toHaveBeenCalledWith({
      display_name: 'Anshul Rai',
      email: 'ANSHUL@DAU.AC.IN',
      target_role: null,
      target_date: null,
    })

    // Save changed email -> emailChanged notification
    updateSpy.mockResolvedValueOnce({} as usersApi.UserProfile)
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'new@dau.ac.in' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save profile' }))
    await waitFor(() => expect(screen.getByText(/sent a code to new@dau.ac.in/i)).toBeInTheDocument())

    // ApiError
    updateSpy.mockRejectedValueOnce(new ApiError(409, 'Email taken'))
    fireEvent.click(screen.getByRole('button', { name: 'Save profile' }))
    await waitFor(() => expect(screen.getByText('Email taken')).toBeInTheDocument())

    // Generic error fallback
    updateSpy.mockRejectedValueOnce(new Error('network'))
    fireEvent.click(screen.getByRole('button', { name: 'Save profile' }))
    await waitFor(() => expect(screen.getByText('Could not save your profile.')).toBeInTheDocument())

    unmount()
    // Render without user & with null user fields
    renderProfileForm({
      id: 'u2',
      email: 'u2@dau.ac.in',
      display_name: 'U2',
      target_role: null,
      graduation_year: null,
      target_date: null,
      timezone: null,
      fl_opt_in: false,
      fl_privacy_posture: 'standard',
      created_at: '2026-01-01T00:00:00Z',
    })
  })
})
