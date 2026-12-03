import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { OAuthCallbackPage } from '@/pages/auth/OAuthCallbackPage'
import { useAuth } from '@/hooks/use-auth'

vi.mock('@/hooks/use-auth')

const completeOAuthSignIn = vi.fn()

function Where() {
  const location = useLocation()
  return <p data-testid="where">{location.pathname + location.search + location.hash}</p>
}

function renderAt(entry: string) {
  return render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route path="/oauth/callback" element={<OAuthCallbackPage />} />
        <Route path="*" element={<Where />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('OAuthCallbackPage', () => {
  beforeEach(() => {
    completeOAuthSignIn.mockReset()
    vi.mocked(useAuth).mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      completeOAuthSignIn,
    })
  })

  it('stores the tokens from the URL fragment and goes to the dashboard without them in the URL', async () => {
    completeOAuthSignIn.mockReturnValue(true)
    renderAt('/oauth/callback#access_token=access-1&refresh_token=refresh-1')

    expect(await screen.findByTestId('where')).toHaveTextContent(/^\/$/)
    expect(completeOAuthSignIn).toHaveBeenCalledTimes(1)
    expect(completeOAuthSignIn).toHaveBeenCalledWith('access-1', 'refresh-1')
  })

  it('sends the user back to log in when the tokens are missing', async () => {
    completeOAuthSignIn.mockReturnValue(false)
    renderAt('/oauth/callback')

    expect(await screen.findByTestId('where')).toHaveTextContent('/login?oauth_error=failed')
    expect(completeOAuthSignIn).toHaveBeenCalledWith(null, null)
  })

  it('treats a context that cannot sign in as a failed sign-in', async () => {
    vi.mocked(useAuth).mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
    })
    renderAt('/oauth/callback#access_token=a&refresh_token=b')

    expect(await screen.findByTestId('where')).toHaveTextContent('/login?oauth_error=failed')
  })

  it('completes the sign-in only once even if it renders again', () => {
    completeOAuthSignIn.mockReturnValue(true)
    const page = (
      <MemoryRouter initialEntries={['/oauth/callback#access_token=a&refresh_token=b']}>
        <OAuthCallbackPage />
      </MemoryRouter>
    )
    const { rerender } = render(page)

    const another = vi.fn().mockReturnValue(true)
    vi.mocked(useAuth).mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: null,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      completeOAuthSignIn: another,
    })
    rerender(page)

    expect(completeOAuthSignIn).toHaveBeenCalledTimes(1)
    expect(another).not.toHaveBeenCalled()
  })

  it('shows a short message while it works', () => {
    completeOAuthSignIn.mockReturnValue(true)
    const { container } = render(
      <MemoryRouter initialEntries={['/oauth/callback#access_token=a&refresh_token=b']}>
        <OAuthCallbackPage />
      </MemoryRouter>,
    )
    expect(container.textContent).toContain('Signing you in')
  })
})
