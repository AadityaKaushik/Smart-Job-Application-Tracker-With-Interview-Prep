import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider, useAuth } from '@/hooks/use-auth'
import { clearTokens, getAccessToken, getRefreshToken } from '@/lib/auth-storage'
import * as usersApi from '@/lib/users-api'

function wrapper({ children }: { children: React.ReactNode }) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return (
    <QueryClientProvider client={client}>
      <AuthProvider>{children}</AuthProvider>
    </QueryClientProvider>
  )
}

describe('completeOAuthSignIn', () => {
  beforeEach(() => {
    clearTokens()
    vi.spyOn(usersApi, 'getMyProfile').mockRejectedValue(new Error('not needed'))
  })

  afterEach(() => {
    clearTokens()
    vi.restoreAllMocks()
  })

  it('stores both tokens and reports success', () => {
    const { result } = renderHook(() => useAuth(), { wrapper })

    let stored = false
    act(() => {
      stored = result.current.completeOAuthSignIn?.('access-1', 'refresh-1') ?? false
    })

    expect(stored).toBe(true)
    expect(getAccessToken()).toBe('access-1')
    expect(getRefreshToken()).toBe('refresh-1')
  })

  it('refuses to sign in when a token is missing', () => {
    const { result } = renderHook(() => useAuth(), { wrapper })

    let stored = true
    act(() => {
      stored = result.current.completeOAuthSignIn?.('access-1', null) ?? true
    })

    expect(stored).toBe(false)
    expect(getAccessToken()).toBeNull()
  })
})
