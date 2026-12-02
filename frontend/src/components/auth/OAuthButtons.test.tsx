import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import { OAuthButtons } from '@/components/auth/OAuthButtons'
import * as authApi from '@/lib/auth-api'

afterEach(() => {
  vi.restoreAllMocks()
})

describe('OAuthButtons', () => {
  it('offers a button for each provider the API has set up', async () => {
    vi.spyOn(authApi, 'listOAuthProviders').mockResolvedValue(['google', 'github', 'linkedin'])
    render(<OAuthButtons />)

    const google = await screen.findByRole('link', { name: 'Continue with Google' })
    expect(google).toHaveAttribute('href', 'http://localhost:8080/oauth2/authorization/google')
    expect(screen.getByRole('link', { name: 'Continue with GitHub' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Continue with LinkedIn' })).toBeInTheDocument()
  })

  it('ignores providers it has no button for', async () => {
    vi.spyOn(authApi, 'listOAuthProviders').mockResolvedValue(['github', 'myspace' as authApi.OAuthProvider])
    render(<OAuthButtons />)

    expect(await screen.findByRole('link', { name: 'Continue with GitHub' })).toBeInTheDocument()
    expect(screen.queryByText(/myspace/i)).not.toBeInTheDocument()
  })

  it('shows nothing when no provider is configured', async () => {
    const spy = vi.spyOn(authApi, 'listOAuthProviders').mockResolvedValue([])
    const { container } = render(<OAuthButtons />)

    await waitFor(() => expect(spy).toHaveBeenCalled())
    expect(container).toBeEmptyDOMElement()
  })

  it('shows nothing when the provider list cannot be loaded', async () => {
    const spy = vi.spyOn(authApi, 'listOAuthProviders').mockRejectedValue(new Error('offline'))
    const { container } = render(<OAuthButtons />)

    await waitFor(() => expect(spy).toHaveBeenCalled())
    expect(container).toBeEmptyDOMElement()
  })

  it('does not update after it has been unmounted', async () => {
    let resolve: (value: authApi.OAuthProvider[]) => void = () => undefined
    vi.spyOn(authApi, 'listOAuthProviders').mockReturnValue(new Promise((done) => (resolve = done)))
    const { unmount, container } = render(<OAuthButtons />)

    unmount()
    resolve(['google'])
    await Promise.resolve()

    expect(container).toBeEmptyDOMElement()
  })
})
