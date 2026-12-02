import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { TooltipProvider } from '@/components/ui/tooltip'
import { AppShell } from '@/components/layout/AppShell'
import { useAuth } from '@/hooks/use-auth'

vi.mock('@/hooks/use-auth')

function Where() {
  return <p data-testid="where">{useLocation().pathname}</p>
}

describe('UserMenu actions white-box coverage', () => {
  beforeEach(() => {
    vi.mocked(useAuth).mockReturnValue({
      user: {
        id: '1',
        email: 'jane@example.com',
        display_name: 'Jane',
        target_role: null,
        graduation_year: null,
        timezone: null,
        fl_opt_in: false,
        fl_privacy_posture: 'balanced',
        onboarded: true,
        created_at: '',
      },
      isLoading: false,
      isAuthenticated: true,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
    } as never)
  })

  it('opens the user menu to change theme and navigate to Profile and Help', async () => {
    const user = userEvent.setup()
    render(
      <QueryClientProvider client={new QueryClient()}>
        <TooltipProvider>
          <MemoryRouter initialEntries={['/']}>
            <Routes>
              <Route element={<AppShell />}>
                <Route path="*" element={<Where />} />
              </Route>
            </Routes>
          </MemoryRouter>
        </TooltipProvider>
      </QueryClientProvider>,
    )

    await user.click(screen.getByRole('button', { name: 'Account menu' }))
    await user.click(await screen.findByRole('menuitemradio', { name: 'Dark' }))

    await user.click(screen.getByRole('button', { name: 'Account menu' }))
    await user.click(await screen.findByRole('menuitem', { name: 'Profile' }))
    await waitFor(() => expect(screen.getByTestId('where')).toHaveTextContent('/profile'))

    await user.click(screen.getByRole('button', { name: 'Account menu' }))
    await user.click(await screen.findByRole('menuitem', { name: 'Help' }))
    await waitFor(() => expect(screen.getByTestId('where')).toHaveTextContent('/help'))
  })
})
