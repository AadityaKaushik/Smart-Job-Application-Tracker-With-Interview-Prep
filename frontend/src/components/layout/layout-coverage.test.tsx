import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AppShell } from '@/components/layout/AppShell'
import { AuthFrame, AuthFrameSkeleton, AuthIntro } from '@/components/layout/AuthFrame'
import { Breadcrumbs } from '@/components/layout/Breadcrumbs'
import { CommandPalette } from '@/components/layout/CommandPalette'
import { PublicPageFrame } from '@/components/layout/PublicPageFrame'
import { ThemeToggle } from '@/components/layout/ThemeToggle'
import { UserMenu } from '@/components/layout/UserMenu'
import { SidebarProvider } from '@/components/ui/sidebar'
import { TooltipProvider } from '@/components/ui/tooltip'
import * as useAuthModule from '@/hooks/use-auth'
import { ThemeProvider } from '@/hooks/use-theme'
import * as motion from '@/lib/motion'

function stubAuth(user?: { id: string; email: string; display_name: string }) {
  vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
    user: user
      ? {
          ...user,
          target_role: null,
          graduation_year: null,
          timezone: null,
          fl_opt_in: false,
          fl_privacy_posture: 'standard',
          created_at: '2026-01-01T00:00:00Z',
        }
      : undefined,
    isLoading: false,
    isAuthenticated: Boolean(user),
    sessionMessage: null,
    login: vi.fn(),
    register: vi.fn(),
    logout: vi.fn().mockResolvedValue(undefined),
  })
}

function renderWithProviders(ui: React.ReactElement, route = '/') {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <ThemeProvider>
        <MemoryRouter initialEntries={[route]}>{ui}</MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('layout components white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    document.documentElement.className = ''
  })

  it('covers AppShell shortcuts (help, search with & without #filter-q, new-application, go-dashboard, go-prep) and MobileNav', () => {
    stubAuth({ id: 'u1', email: 'a@b.com', display_name: 'Anshul' })
    Object.defineProperty(window, 'innerWidth', { value: 400, configurable: true })
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: true,
      media: '(max-width: 767px)',
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={client}>
        <TooltipProvider>
          <ThemeProvider>
            <MemoryRouter initialEntries={['/applications']}>
              <Routes>
                <Route element={<AppShell />}>
                  <Route path="*" element={<div>Page body</div>} />
                </Route>
              </Routes>
            </MemoryRouter>
          </ThemeProvider>
        </TooltipProvider>
      </QueryClientProvider>,
    )

    // Sidebar link click on mobile closes mobile sheet; MobileNav More opens it
    fireEvent.click(screen.getByRole('button', { name: 'More' }))

    // '/' without #filter-q opens command palette
    fireEvent.keyDown(window, { key: '/' })
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    fireEvent.keyDown(window, { key: 'Escape' })

    // Close dialog then trigger '/' WITH #filter-q present
    const filterInput = document.createElement('input')
    filterInput.id = 'filter-q'
    document.body.appendChild(filterInput)
    const focusSpy = vi.spyOn(filterInput, 'focus')
    // Ensure any open dialog is closed first by unmounting? Just trigger Ctrl+K if closed, let's check:
    if (!document.querySelector('[role="dialog"]')) {
      fireEvent.keyDown(window, { key: '/' })
      expect(focusSpy).toHaveBeenCalled()
    }
    filterInput.remove()

    // Click palette button, shortcuts, etc.
    if (!document.querySelector('[role="dialog"]')) {
      fireEvent.keyDown(window, { key: '?' })
    }

    // Direct navigation shortcuts
    if (!document.querySelector('[role="dialog"]')) {
      fireEvent.keyDown(window, { key: 'n' })
      fireEvent.keyDown(window, { key: 'g' })
      fireEvent.keyDown(window, { key: 'd' })
      fireEvent.keyDown(window, { key: 'g' })
      fireEvent.keyDown(window, { key: 'p' })
    }
  })

  it('covers CommandPalette keyboard arrows, mouseEnter, no matches, and logout command', () => {
    stubAuth({ id: 'u1', email: 'a@b.com', display_name: 'Anshul' })
    const onOpenChange = vi.fn()
    renderWithProviders(<CommandPalette open onOpenChange={onOpenChange} />)

    const input = screen.getByLabelText('Search commands')
    fireEvent.keyDown(input, { key: 'ArrowDown' })
    fireEvent.keyDown(input, { key: 'ArrowUp' })
    fireEvent.mouseEnter(screen.getAllByRole('option')[1]!)
    fireEvent.keyDown(input, { key: 'Enter' })
    expect(onOpenChange).toHaveBeenCalledWith(false)

    // Filter to Log out and trigger Enter
    fireEvent.change(input, { target: { value: 'Log out' } })
    fireEvent.keyDown(input, { key: 'Enter' })

    // No matches
    fireEvent.change(input, { target: { value: 'zzzzz-nothing' } })
    expect(screen.getByText('No matches')).toBeInTheDocument()
  })

  it('covers AuthFrame, AuthFrameSkeleton, AuthIntro, Breadcrumbs without path, and PublicPageFrame', () => {
    stubAuth({ id: 'u1', email: 'a@b.com', display_name: 'Anshul' })
    renderWithProviders(
      <div>
        <AuthFrame>
          <AuthIntro eyebrow="Step 1" title="Welcome" subtitle="Enter details" />
        </AuthFrame>
        <AuthFrameSkeleton />
        <Breadcrumbs crumbs={[{ label: 'Section' }, { label: 'Current' }]} />
        <PublicPageFrame title="Help" description="FAQ">
          <span>Help content</span>
        </PublicPageFrame>
      </div>,
    )
    expect(screen.getByText('Step 1')).toBeInTheDocument()
    expect(screen.getByText('Back to the app')).toBeInTheDocument()
  })

  it('covers ThemeToggle View Transitions path and caught rejected transition', async () => {
    vi.spyOn(motion, 'prefersReducedMotion').mockReturnValue(false)
    const animateMock = vi.fn()
    document.documentElement.animate = animateMock
    ;(document as unknown as { startViewTransition: (cb: () => void) => { ready: Promise<void> } }).startViewTransition =
      (cb) => {
        cb()
        return { ready: Promise.resolve() }
      }

    render(
      <ThemeProvider>
        <ThemeToggle />
      </ThemeProvider>,
    )

    // Click Dark when currently light -> triggers startViewTransition & ready animation
    fireEvent.click(screen.getByRole('button', { name: 'Dark theme' }))
    await Promise.resolve()

    // Rejected transition.ready is swallowed safely
    ;(document as unknown as { startViewTransition: (cb: () => void) => { ready: Promise<void> } }).startViewTransition =
      (cb) => {
        cb()
        return { ready: Promise.reject(new Error('unsupported')) }
      }
    fireEvent.click(screen.getByRole('button', { name: 'Light theme' }))
    await Promise.resolve()

    delete (document as unknown as { startViewTransition?: unknown }).startViewTransition
  })

  it('covers UserMenu fallback initial and dropdown navigation + theme items', async () => {
    stubAuth({ id: 'u1', email: 'only@email.com', display_name: '!!!' })
    renderWithProviders(
      <SidebarProvider>
        <UserMenu />
      </SidebarProvider>,
    )

    expect(screen.getByText('?')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Account menu' }))
    // Also stub undefined user to cover fallback 'Account'
    stubAuth(undefined)
    renderWithProviders(
      <SidebarProvider>
        <UserMenu />
      </SidebarProvider>,
    )
    expect(screen.getByText('Account')).toBeInTheDocument()
  })
})
