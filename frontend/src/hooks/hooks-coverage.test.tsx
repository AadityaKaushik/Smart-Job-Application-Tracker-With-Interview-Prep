import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, renderHook, screen, waitFor } from '@testing-library/react'
import { renderToString } from 'react-dom/server'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider, useAuth } from '@/hooks/use-auth'
import { useIsMobile } from '@/hooks/use-mobile'
import { useOnlineStatus } from '@/hooks/use-online-status'
import { isTypingTarget, useShortcuts } from '@/hooks/use-shortcuts'
import { useSoftWarnings } from '@/hooks/use-soft-warnings'
import { ThemeProvider, useTheme } from '@/hooks/use-theme'
import { ToastProvider, useToast } from '@/hooks/use-toast'
import { SESSION_EXPIRED_EVENT } from '@/lib/api-client'
import * as authApi from '@/lib/auth-api'
import { clearTokens, getAccessToken, setTokens } from '@/lib/auth-storage'
import * as usersApi from '@/lib/users-api'

function makeWrapper() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return ({ children }: { children: React.ReactNode }) => (
    <QueryClientProvider client={client}>
      <AuthProvider>{children}</AuthProvider>
    </QueryClientProvider>
  )
}

describe('useAuth and AuthProvider', () => {
  beforeEach(() => {
    clearTokens()
  })

  afterEach(() => {
    clearTokens()
    vi.restoreAllMocks()
  })

  it('throws when useAuth is used outside AuthProvider', () => {
    expect(() => renderHook(() => useAuth())).toThrow('useAuth must be used within an AuthProvider')
  })

  it('handles login, register (with and without tokens), confirmEmail, session expiration, and logout', async () => {
    vi.spyOn(usersApi, 'getMyProfile').mockResolvedValue({
      id: 'u1',
      email: 'a@b.com',
      display_name: 'Anshul',
      target_role: 'SWE',
      graduation_year: 2026,
      timezone: 'UTC',
      fl_opt_in: false,
      fl_privacy_posture: 'standard',
      created_at: '2026-01-01T00:00:00Z',
    })

    const loginSpy = vi.spyOn(authApi, 'loginRequest').mockResolvedValue({
      user: { id: 'u1', email: 'a@b.com', display_name: 'Anshul' },
      access_token: 'acc-1',
      refresh_token: 'ref-1',
      verification_required: false,
    })

    const registerSpy = vi.spyOn(authApi, 'registerRequest').mockResolvedValueOnce({
      user: { id: 'u1', email: 'a@b.com', display_name: 'Anshul' },
      access_token: null,
      refresh_token: null,
      verification_required: true,
    })

    const confirmSpy = vi.spyOn(authApi, 'confirmEmailVerification').mockResolvedValue({
      user: { id: 'u1', email: 'a@b.com', display_name: 'Anshul' },
      access_token: 'acc-2',
      refresh_token: 'ref-2',
      verification_required: false,
    })

    const logoutSpy = vi.spyOn(authApi, 'logoutRequest').mockRejectedValueOnce(new Error('network'))

    const { result } = renderHook(() => useAuth(), { wrapper: makeWrapper() })
    expect(result.current.isAuthenticated).toBe(false)

    // Register requiring verification (null tokens branch)
    let regResult: { verificationRequired: boolean } | undefined = undefined
    await act(async () => {
      regResult = (await result.current.register('a@b.com', 'password123', 'Anshul')) as { verificationRequired: boolean } | undefined
    })
    expect(regResult).toEqual({ verificationRequired: true })
    expect(registerSpy).toHaveBeenCalledOnce()

    // Confirm email -> signs in
    await act(async () => {
      await result.current.confirmEmail?.('a@b.com', '123456')
    })
    expect(confirmSpy).toHaveBeenCalledOnce()
    await waitFor(() => expect(result.current.user?.display_name).toBe('Anshul'))
    expect(result.current.isAuthenticated).toBe(true)

    // Session expiration event
    act(() => {
      window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT))
    })
    expect(result.current.isAuthenticated).toBe(false)
    expect(result.current.sessionMessage).toBe('Your session has expired. Please log in again.')

    // Login clears sessionMessage
    await act(async () => {
      await result.current.login('a@b.com', 'password123')
    })
    expect(loginSpy).toHaveBeenCalledOnce()
    expect(result.current.sessionMessage).toBeNull()
    expect(getAccessToken()).toBe('acc-1')

    // Logout with refresh token (catching server error silently)
    await act(async () => {
      await result.current.logout()
    })
    expect(logoutSpy).toHaveBeenCalledWith('ref-1')
    expect(result.current.isAuthenticated).toBe(false)

    // Logout without refresh token
    await act(async () => {
      await result.current.logout()
    })
    expect(logoutSpy).toHaveBeenCalledTimes(1)
  })

  it('initializes authenticated when token is already stored and registers full-token response', async () => {
    setTokens('pre-acc', 'pre-ref')
    vi.spyOn(usersApi, 'getMyProfile').mockResolvedValue({
      id: 'u1',
      email: 'a@b.com',
      display_name: 'Anshul',
      target_role: null,
      graduation_year: null,
      timezone: null,
      fl_opt_in: false,
      fl_privacy_posture: 'standard',
      created_at: '2026-01-01T00:00:00Z',
    })
    vi.spyOn(authApi, 'registerRequest').mockResolvedValue({
      user: { id: 'u1', email: 'a@b.com', display_name: 'Anshul' },
      access_token: 'acc-reg',
      refresh_token: 'ref-reg',
      verification_required: false,
    })

    const { result, unmount } = renderHook(() => useAuth(), { wrapper: makeWrapper() })
    await waitFor(() => expect(result.current.isAuthenticated).toBe(true))

    let regResult: { verificationRequired: boolean } | undefined = undefined
    await act(async () => {
      regResult = (await result.current.register('b@b.com', 'password123', 'B')) as { verificationRequired: boolean } | undefined
    })
    expect(regResult).toEqual({ verificationRequired: false })
    unmount()
  })
})

describe('useIsMobile & useOnlineStatus', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('tracks viewport changes and removes listener on unmount', () => {
    let listener: (() => void) | undefined
    const removeEventListener = vi.fn()
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: true,
      media: '(max-width: 767px)',
      onchange: null,
      addEventListener: (_event: string, cb: EventListenerOrEventListenerObject) => {
        listener = cb as () => void
      },
      removeEventListener,
      addListener: () => {},
      removeListener: () => {},
      dispatchEvent: () => false,
    } as unknown as MediaQueryList)

    Object.defineProperty(window, 'innerWidth', { value: 500, configurable: true })
    const { result, unmount } = renderHook(() => useIsMobile())
    expect(result.current).toBe(true)

    act(() => {
      Object.defineProperty(window, 'innerWidth', { value: 1024, configurable: true })
      listener?.()
    })
    expect(result.current).toBe(false)

    unmount()
    expect(removeEventListener).toHaveBeenCalledOnce()
  })

  it('tracks navigator.onLine status events', () => {
    const onLineSpy = vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(true)
    const { result, unmount } = renderHook(() => useOnlineStatus())
    expect(result.current).toBe(true)

    act(() => {
      onLineSpy.mockReturnValue(false)
      window.dispatchEvent(new Event('offline'))
    })
    expect(result.current).toBe(false)

    act(() => {
      onLineSpy.mockReturnValue(true)
      window.dispatchEvent(new Event('online'))
    })
    expect(result.current).toBe(true)

    function SsrOnlineProbe() {
      return <span>{useOnlineStatus() ? 'ssr-online' : 'ssr-offline'}</span>
    }
    expect(renderToString(<SsrOnlineProbe />)).toContain('ssr-online')
    unmount()
  })
})

describe('useShortcuts', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('handles typing targets, dialogs, modifier keys, single shortcuts, and g chords', () => {
    expect(isTypingTarget(null)).toBe(false)
    const input = document.createElement('input')
    const div = document.createElement('div')
    const editable = document.createElement('div')
    Object.defineProperty(editable, 'isContentEditable', { value: true })
    expect(isTypingTarget(input)).toBe(true)
    expect(isTypingTarget(div)).toBe(false)
    expect(isTypingTarget(editable)).toBe(true)

    const onAction = vi.fn()
    renderHook(() => useShortcuts(onAction))

    // Modified or typing target ignored
    fireEvent.keyDown(window, { key: '?', ctrlKey: true })
    fireEvent.keyDown(input, { key: '?' })
    expect(onAction).not.toHaveBeenCalled()

    // Dialog open ignored
    const dialog = document.createElement('div')
    dialog.setAttribute('role', 'dialog')
    document.body.appendChild(dialog)
    fireEvent.keyDown(window, { key: '?' })
    expect(onAction).not.toHaveBeenCalled()
    dialog.remove()

    // Single-key shortcuts
    fireEvent.keyDown(window, { key: '?' })
    fireEvent.keyDown(window, { key: 'n' })
    fireEvent.keyDown(window, { key: '/' })
    expect(onAction.mock.calls.map((c) => c[0])).toEqual(['help', 'new-application', 'search'])

    // g + a chord
    fireEvent.keyDown(window, { key: 'g' })
    fireEvent.keyDown(window, { key: 'a' })
    expect(onAction).toHaveBeenLastCalledWith('go-applications')

    // Unknown key ignored
    fireEvent.keyDown(window, { key: 'x' })
    expect(onAction).toHaveBeenCalledTimes(4)
  })
})

describe('useSoftWarnings', () => {
  it('checks, accepts, and dismisses warnings', () => {
    const { result } = renderHook(() => useSoftWarnings())
    let msgs: string[] = []
    act(() => {
      msgs = result.current.check('note', 'the tea there was not good', true)
    })
    expect(msgs.length).toBeGreaterThan(0)
    expect(result.current.shown.note).toEqual(msgs)

    act(() => {
      result.current.accept('note', 'the tea there was not good')
    })
    expect(result.current.shown.note).toEqual([])

    act(() => {
      msgs = result.current.check('note', 'the tea there was not good', true)
    })
    expect(msgs).toEqual([])

    act(() => {
      result.current.check('other', 'email me at test@example.com for details', true)
    })
    expect(result.current.shown.other?.length).toBe(1)

    act(() => {
      result.current.dismiss('other')
    })
    expect(result.current.shown.other).toEqual([])
  })
})

describe('useTheme and ThemeProvider uncovered branches', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
    localStorage.clear()
    document.documentElement.className = ''
  })

  it('uses fallback default context outside ThemeProvider and handles missing matchMedia & storage errors', () => {
    const { result: fallback } = renderHook(() => useTheme())
    expect(fallback.current.preference).toBe('system')
    expect(fallback.current.setPreference('dark')).toBeUndefined()

    const origMatchMedia = window.matchMedia
    Object.defineProperty(window, 'matchMedia', { value: undefined, configurable: true })

    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('denied')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('denied')
    })
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new Error('denied')
    })

    vi.useFakeTimers()
    const { result } = renderHook(() => useTheme(), {
      wrapper: ({ children }) => <ThemeProvider>{children}</ThemeProvider>,
    })

    expect(result.current.preference).toBe('system')
    act(() => result.current.setPreference('dark'))
    expect(document.documentElement.classList.contains('theme-transition')).toBe(true)
    act(() => vi.advanceTimersByTime(300))
    expect(document.documentElement.classList.contains('theme-transition')).toBe(false)

    act(() => result.current.setPreference('system'))
    expect(result.current.resolvedTheme).toBe('light')

    Object.defineProperty(window, 'matchMedia', { value: origMatchMedia, configurable: true })
  })

  it('updates resolvedTheme when system color-scheme changes', () => {
    let changeHandler: ((event: MediaQueryListEvent) => void) | undefined
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: false,
      media: '(prefers-color-scheme: dark)',
      onchange: null,
      addEventListener: (_event: string, cb: EventListenerOrEventListenerObject) => {
        changeHandler = cb as (event: MediaQueryListEvent) => void
      },
      removeEventListener: vi.fn(),
      addListener: () => {},
      removeListener: () => {},
      dispatchEvent: () => false,
    } as unknown as MediaQueryList)

    const { result } = renderHook(() => useTheme(), {
      wrapper: ({ children }) => <ThemeProvider>{children}</ThemeProvider>,
    })
    expect(result.current.resolvedTheme).toBe('light')
    act(() => {
      changeHandler?.({ matches: true } as MediaQueryListEvent)
    })
    expect(result.current.resolvedTheme).toBe('dark')
  })
})

describe('useToast and ToastProvider', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('falls back outside provider and handles action clicks, error/info variants, dismiss button, and timers', () => {
    const { result: outside } = renderHook(() => useToast())
    expect(outside.current.toast({ title: 'noop' })).toBeUndefined()

    vi.useFakeTimers()
    const actionSpy = vi.fn()

    function Harness() {
      const { toast } = useToast()
      return (
        <div>
          <button
            type="button"
            onClick={() =>
              toast({
                title: 'Error occurred',
                description: 'Details here',
                variant: 'error',
                action: { label: 'Retry', onClick: actionSpy },
              })
            }
          >
            Trigger error
          </button>
          <button
            type="button"
            onClick={() => toast({ title: 'Info note', variant: 'info', durationMs: 200 })}
          >
            Trigger info
          </button>
          <button
            type="button"
            onClick={() => toast({ title: 'Success note', durationMs: 500 })}
          >
            Trigger success
          </button>
        </div>
      )
    }

    render(
      <ToastProvider>
        <Harness />
      </ToastProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Trigger error' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Error occurred')
    expect(screen.getByText('Details here')).toBeInTheDocument()

    // Click action button -> runs callback + dismisses
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(actionSpy).toHaveBeenCalledOnce()
    act(() => vi.advanceTimersByTime(200))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()

    // Info & success toasts together so dismissing one exercises non-matching branch
    fireEvent.click(screen.getByRole('button', { name: 'Trigger info' }))
    fireEvent.click(screen.getByRole('button', { name: 'Trigger success' }))
    const dismissButtons = screen.getAllByRole('button', { name: 'Dismiss notification' })
    fireEvent.click(dismissButtons[0]!)
    act(() => vi.advanceTimersByTime(200))
    expect(screen.getByText('Success note')).toBeInTheDocument()
    act(() => vi.advanceTimersByTime(5500))
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })
})
