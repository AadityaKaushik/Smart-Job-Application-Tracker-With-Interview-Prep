import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AccountPage } from '@/pages/account/AccountPage'
import { ToastProvider } from '@/hooks/use-toast'
import * as useAuthModule from '@/hooks/use-auth'
import { ApiError } from '@/lib/api-client'
import * as usersApi from '@/lib/users-api'

describe('AccountPage white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers password change, data backup & report exports, delete confirmation, and error fallbacks', async () => {
    const logoutSpy = vi.fn().mockResolvedValue(undefined)
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: {
        id: 'u1',
        email: 'anshul@dau.ac.in',
        display_name: 'Anshul Rai',
        target_role: 'SWE',
        graduation_year: 2026,
        timezone: 'UTC',
        fl_opt_in: false,
        fl_privacy_posture: 'standard',
        created_at: '2026-01-01T00:00:00Z',
      },
      isLoading: false,
      isAuthenticated: true,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: logoutSpy,
    })

    const changePwdSpy = vi
      .spyOn(usersApi, 'changeMyPassword')
      .mockRejectedValueOnce(new ApiError(400, 'Wrong current password'))
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce(undefined)

    const exportDataSpy = vi
      .spyOn(usersApi, 'exportMyData')
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce({ blob: new Blob(['{}']), filename: null })

    const exportReportSpy = vi
      .spyOn(usersApi, 'exportReportFile')
      .mockResolvedValueOnce({ blob: new Blob(['csv']), filename: 'custom.csv' })

    const deleteSpy = vi
      .spyOn(usersApi, 'deleteMyAccount')
      .mockRejectedValueOnce(new ApiError(400, 'Delete failed'))
      .mockResolvedValueOnce(undefined)

    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:export')
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    const { unmount } = render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <AccountPage />
        </ToastProvider>
      </QueryClientProvider>,
    )

    expect(
      screen.getByText('At least 10 characters, with uppercase, lowercase, a digit, and a special character.'),
    ).toBeInTheDocument()

    // Client-side password complexity check blocks weak passwords before calling the API
    fireEvent.change(screen.getByLabelText('Current password'), { target: { value: 'oldpass1234' } })
    fireEvent.change(screen.getByLabelText('New password'), { target: { value: 'newpass12345' } })
    fireEvent.click(screen.getByRole('button', { name: 'Change password' }))
    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent(
        'Password must include uppercase, lowercase, a digit, and a special character.',
      ),
    )
    expect(changePwdSpy).not.toHaveBeenCalled()

    // Password change ApiError, fallback Error, and success -> logout
    fireEvent.change(screen.getByLabelText('New password'), { target: { value: 'Newpass12345!' } })
    fireEvent.click(screen.getByRole('button', { name: 'Change password' }))
    await waitFor(() => expect(screen.getByText('Wrong current password')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Change password' }))
    await waitFor(() => expect(screen.getByText('Could not change the password.')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Change password' }))
    await waitFor(() => expect(changePwdSpy).toHaveBeenCalledTimes(3))
    expect(logoutSpy).toHaveBeenCalledTimes(1)

    // Open export modal -> backup failure -> backup success -> report csv success
    fireEvent.click(screen.getByRole('button', { name: 'Download my data' }))
    fireEvent.click(screen.getByRole('button', { name: 'Download' }))
    await waitFor(() => expect(screen.getAllByText('Could not export your data.').length).toBeGreaterThanOrEqual(1))

    fireEvent.click(screen.getByRole('button', { name: 'Download' }))
    await waitFor(() => expect(exportDataSpy).toHaveBeenCalledTimes(2))
    expect(clickSpy).toHaveBeenCalled()

    // Open export modal again, choose applications + csv, then test Cancel too
    fireEvent.click(screen.getByRole('button', { name: 'Download my data' }))
    fireEvent.change(screen.getByLabelText('What to export'), { target: { value: 'applications' } })
    fireEvent.change(screen.getByLabelText('Format'), { target: { value: 'csv' } })
    fireEvent.click(screen.getByRole('button', { name: 'Download' }))
    await waitFor(() => expect(exportReportSpy).toHaveBeenCalledWith({ report_type: 'applications', format: 'csv' }))

    fireEvent.click(screen.getByRole('button', { name: 'Download my data' }))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

    // Delete account: type DELETE -> ApiError -> success
    fireEvent.change(screen.getByLabelText('Type DELETE to confirm'), { target: { value: 'DELETE' } })
    fireEvent.click(screen.getByRole('button', { name: 'Delete my account' }))
    await waitFor(() => expect(screen.getByText('Delete failed')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Delete my account' }))
    await waitFor(() => expect(deleteSpy).toHaveBeenCalledTimes(2))

    // Render without user
    unmount()
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: logoutSpy,
    })
    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <AccountPage />
        </ToastProvider>
      </QueryClientProvider>,
    )
  })
})
