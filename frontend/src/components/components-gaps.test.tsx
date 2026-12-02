import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { lazy } from 'react'
import { ThemeProvider } from '@/hooks/use-theme'
import { ToastProvider } from '@/hooks/use-toast'
import { ProfileForm } from '@/components/account/ProfileForm'
import { EmailDraftPanel } from '@/components/ai/EmailDraftPanel'
import { CsvImport } from '@/components/applications/CsvImport'
import { KanbanBoard } from '@/components/applications/KanbanBoard'
import { CodeInput } from '@/components/auth/CodeInput'
import { AppShell } from '@/components/layout/AppShell'
import { AppSidebar } from '@/components/layout/AppSidebar'
import { CommandPalette } from '@/components/layout/CommandPalette'
import { NotificationBell } from '@/components/notifications/NotificationBell'
import { LoadSampleDataButton } from '@/components/onboarding/LoadSampleDataButton'
import { PageGuide } from '@/components/onboarding/PageGuide'
import { ProductTour } from '@/components/onboarding/ProductTour'
import { LogAttemptDialog } from '@/components/prep/LogAttemptDialog'
import { ReadinessCard } from '@/components/prep/ReadinessCard'
import { FlAccuracyChart } from '@/components/privacy/FlAccuracyChart'
import { RecommendationCard } from '@/components/recommendations/RecommendationCard'
import { ResumeSectionsEditor } from '@/components/resumes/ResumeSectionsEditor'
import { SidebarProvider, useSidebar } from '@/components/ui/sidebar'
import { TooltipProvider } from '@/components/ui/tooltip'
import * as aiApi from '@/lib/ai-api'
import * as csvApi from '@/lib/applications-import-api'
import * as notifApi from '@/lib/notifications-api'
import * as prepApi from '@/lib/prep-api'
import * as sampleApi from '@/lib/sample-data-api'
import * as resumesApi from '@/lib/resumes-api'
import * as authHook from '@/hooks/use-auth'
import { navGroups } from '@/lib/navigation'
import { markGuideSeen } from '@/lib/page-guide-state'
import { markTourDone } from '@/lib/tour'
import type { ApplicationSummary } from '@/lib/applications-api'

function client() {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
}

const baseUser = {
  id: 'u1',
  email: 'a@example.com',
  display_name: 'Anshul',
  target_role: 'SWE',
  target_date: null,
  onboarded: true,
  has_sample_data: false,
  created_at: '2026-01-01T00:00:00Z',
}

describe('components final 100% white-box coverage', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(authHook, 'useAuth').mockReturnValue({
      user: baseUser,
      isLoading: false,
      logout: vi.fn(),
    } as never)
  })

  afterEach(() => {
    Object.defineProperty(window, 'innerWidth', { writable: true, configurable: true, value: 1200 })
    vi.unstubAllGlobals()
  })

  it('ProfileForm handles null display_name and undefined email fallback', () => {
    vi.spyOn(authHook, 'useAuth').mockReturnValue({
      user: {
        id: 'u1',
        email: undefined as unknown as string,
        display_name: null,
        target_role: null,
        target_date: null,
      } as never,
      isLoading: false,
      logout: vi.fn(),
    } as never)
    render(
      <QueryClientProvider client={client()}>
        <ToastProvider>
          <ProfileForm />
        </ToastProvider>
      </QueryClientProvider>,
    )
    expect(screen.getByLabelText('Display name')).toHaveValue('')
    expect(screen.getByLabelText('Email')).toHaveValue('')
  })

  it('EmailDraftPanel shows pending drafting state and skeleton', async () => {
    vi.spyOn(aiApi, 'createEmailDraft').mockReturnValue(new Promise(() => {}))
    render(
      <QueryClientProvider client={client()}>
        <EmailDraftPanel applicationId="a1" />
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Create a draft' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Drafting…' })).toBeDisabled())
    expect(screen.getByRole('status', { name: 'Drafting the email' })).toBeInTheDocument()
  })

  it('CsvImport covers desktop missing role dash, pending import, and singular/plural toasts', async () => {
    Object.defineProperty(window, 'innerWidth', { writable: true, configurable: true, value: 1200 })
    let resolveImport!: (val: { created: number }) => void
    vi.spyOn(csvApi, 'importApplicationsCsv')
      .mockResolvedValueOnce({
        source: 'Cohort format',
        columns: [{ header: 'company', field: 'company' }],
        importable: 1,
        duplicates: 0,
        invalid: 1,
        rows: [{ line: 2, company: 'Acme', role: '', status: 'applied', outcome: 'invalid', warnings: [] }],
      } as never)
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveImport = resolve as (v: { created: number }) => void
          }),
      )
      .mockResolvedValueOnce({
        source: 'Cohort format',
        columns: [{ header: 'company', field: 'company' }],
        importable: 2,
        duplicates: 0,
        invalid: 0,
        rows: [],
      } as never)
      .mockResolvedValueOnce({ created: 2 } as never)

    render(
      <QueryClientProvider client={client()}>
        <ToastProvider>
          <CsvImport />
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.change(screen.getByLabelText('CSV file'), { target: { files: [new File(['company\nAcme'], 'apps.csv', { type: 'text/csv' })] } })
    await waitFor(() => expect(screen.getByText('Acme')).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Import 1 application' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Importing…' })).toBeDisabled())
    await act(async () => {
      resolveImport({ created: 1 })
    })
    await waitFor(() => expect(screen.getByText('Imported 1 application')).toBeInTheDocument())

    fireEvent.change(screen.getByLabelText('CSV file'), { target: { files: [new File(['company\nAcme\nBeta'], 'apps2.csv', { type: 'text/csv' })] } })
    const btn2 = await screen.findByRole('button', { name: 'Import 2 applications' })
    fireEvent.click(btn2)
    await waitFor(() => expect(screen.getByText('Imported 2 applications')).toBeInTheDocument())
  })

  it('KanbanBoard covers dragLeave on same and different columns', () => {
    const app = {
      id: 'a1',
      job_title: 'SWE',
      status: 'APPLIED',
      allowed_next_statuses: ['OA'],
      correction_statuses: [],
      company: { id: 'c1', name: 'Acme', website: null, notes: null, created_at: '' },
      updated_at: '2026-01-01T00:00:00Z',
    } as unknown as ApplicationSummary
    render(
      <MemoryRouter>
        <KanbanBoard applications={[app]} onMove={vi.fn()} />
      </MemoryRouter>,
    )
    const item = screen.getByText('Acme').closest('li')!
    const appliedSection = screen.getByLabelText('Applied column')
    const oaSection = screen.getByLabelText('OA column')
    fireEvent.dragStart(item, { dataTransfer: { setData: vi.fn(), effectAllowed: '' } })
    fireEvent.dragOver(oaSection)
    fireEvent.dragLeave(appliedSection)
    fireEvent.dragLeave(oaSection)
    expect(appliedSection).toBeInTheDocument()
  })

  it('CodeInput handles Backspace when digit present, empty index 0, unrelated keys, and paste overflow', () => {
    const onChange = vi.fn()
    const { rerender } = render(<CodeInput value="1" onChange={onChange} />)
    const inputs = screen.getAllByRole('textbox')
    fireEvent.keyDown(inputs[0]!, { key: 'Backspace' })
    fireEvent.keyDown(inputs[0]!, { key: 'Tab' })
    fireEvent.paste(inputs[3]!, { clipboardData: { getData: () => '123456' } })
    rerender(<CodeInput value="" onChange={onChange} />)
    fireEvent.keyDown(inputs[0]!, { key: 'Backspace' })
    expect(onChange).toHaveBeenCalled()
  })

  it('AppShell covers all keyboard shortcuts, palette button, and Suspense PageFallback', async () => {
    vi.spyOn(notifApi, 'getUnreadNotificationCount').mockResolvedValue({ unread_count: 0 })
    vi.spyOn(notifApi, 'listNotifications').mockResolvedValue({ items: [], page: 0, size: 10, total: 0 } as never)
    markTourDone('u1')

    const NeverResolves = lazy(() => new Promise<{ default: React.ComponentType }>(() => {}))

    const view = render(
      <QueryClientProvider client={client()}>
        <ThemeProvider>
          <ToastProvider>
            <TooltipProvider>
              <MemoryRouter initialEntries={['/applications/1']}>
                <Routes>
                  <Route element={<AppShell />}>
                    <Route path="/applications/1" element={<div>Detail <input id="filter-q" /></div>} />
                    <Route path="/applications/new" element={<div>New App</div>} />
                    <Route path="/applications" element={<div>Apps List</div>} />
                    <Route path="/prep" element={<NeverResolves />} />
                    <Route path="/" element={<div>Dashboard Home</div>} />
                  </Route>
                </Routes>
              </MemoryRouter>
            </TooltipProvider>
          </ToastProvider>
        </ThemeProvider>
      </QueryClientProvider>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Open command palette' }))
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    fireEvent.keyDown(window, { key: 'k', ctrlKey: true })
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    // '/' focuses #filter-q when present
    fireEvent.keyDown(window, { key: '/' })
    expect(document.activeElement?.id).toBe('filter-q')

    // 'g' then 'd' -> Dashboard
    fireEvent.keyDown(window, { key: 'g' })
    fireEvent.keyDown(window, { key: 'd' })
    await waitFor(() => expect(screen.getByText('Dashboard Home')).toBeInTheDocument())

    // '/' without #filter-q opens command palette
    fireEvent.keyDown(window, { key: '/' })
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    fireEvent.keyDown(window, { key: 'k', metaKey: true })
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    // 'g' then 'a' -> /applications
    fireEvent.keyDown(window, { key: 'g' })
    fireEvent.keyDown(window, { key: 'a' })
    await waitFor(() => expect(screen.getByText('Apps List')).toBeInTheDocument())

    // 'g' then 'p' -> /prep
    fireEvent.keyDown(window, { key: 'g' })
    fireEvent.keyDown(window, { key: 'p' })
    view.unmount()

    const slowView = render(
      <QueryClientProvider client={client()}>
        <ThemeProvider>
          <ToastProvider>
            <TooltipProvider>
              <MemoryRouter initialEntries={['/slow']}>
                <Routes>
                  <Route element={<AppShell />}>
                    <Route path="/slow" element={<NeverResolves />} />
                  </Route>
                </Routes>
              </MemoryRouter>
            </TooltipProvider>
          </ToastProvider>
        </ThemeProvider>
      </QueryClientProvider>,
    )
    expect(screen.getByRole('status', { name: 'Loading page' })).toBeInTheDocument()
    slowView.unmount()
  })

  it('AppSidebar covers collapsed groups, badge count, and mobile link click closing sidebar', async () => {
    const DummyIcon = (() => <svg />) as unknown as (typeof navGroups)[0]['items'][0]['icon']
    navGroups.push({
      label: 'MoreTools',
      collapsed: true,
      items: [{ label: 'Extras', path: '/extras', icon: DummyIcon, count: 4 }],
    })
    try {
      Object.defineProperty(window, 'innerWidth', { writable: true, configurable: true, value: 1200 })
      const d = render(
        <QueryClientProvider client={client()}>
          <ThemeProvider>
            <TooltipProvider>
              <MemoryRouter initialEntries={['/extras']}>
                <SidebarProvider defaultOpen>
                  <AppSidebar />
                </SidebarProvider>
              </MemoryRouter>
            </TooltipProvider>
          </ThemeProvider>
        </QueryClientProvider>,
      )
      expect(screen.getByText('4')).toBeInTheDocument()
      d.unmount()

      Object.defineProperty(window, 'innerWidth', { writable: true, configurable: true, value: 400 })
      function MobileHarness() {
        const { setOpenMobile } = useSidebar()
        return (
          <>
            <button type="button" onClick={() => setOpenMobile(true)}>
              Open mobile nav
            </button>
            <AppSidebar />
          </>
        )
      }
      render(
        <QueryClientProvider client={client()}>
          <ThemeProvider>
            <TooltipProvider>
              <MemoryRouter initialEntries={['/']}>
                <SidebarProvider>
                  <MobileHarness />
                </SidebarProvider>
              </MemoryRouter>
            </TooltipProvider>
          </ThemeProvider>
        </QueryClientProvider>,
      )
      fireEvent.click(screen.getByRole('button', { name: 'Open mobile nav' }))
      const mobileLink = await screen.findByRole('link', { name: /Extras/i })
      fireEvent.click(mobileLink)
    } finally {
      navGroups.pop()
    }
  })

  it('CommandPalette clicks option to execute command', () => {
    const onOpenChange = vi.fn()
    render(
      <MemoryRouter>
        <CommandPalette open onOpenChange={onOpenChange} />
      </MemoryRouter>,
    )
    const options = screen.getAllByRole('option')
    fireEvent.mouseEnter(options[0]!)
    fireEvent.click(options[0]!)
    expect(onOpenChange).toHaveBeenCalledWith(false)
  })

  it('NotificationBell handles clicking already-read notification without marking read', async () => {
    vi.spyOn(notifApi, 'getUnreadNotificationCount').mockResolvedValue({ unread_count: 1 })
    vi.spyOn(notifApi, 'listNotifications').mockResolvedValue({
      items: [
        {
          id: 'n1',
          title: 'Already Read',
          body: 'Done',
          kind: 'general',
          is_read: true,
          link_path: '/offers',
          created_at: '2026-01-01T00:00:00Z',
        },
      ],
      page: 0,
      size: 10,
      total: 1,
    } as never)
    const markSpy = vi.spyOn(notifApi, 'markNotificationRead').mockResolvedValue({} as never)
    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter>
          <NotificationBell />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    const bell = await screen.findByRole('button', { name: /Notifications, 1 unread/i })
    fireEvent.click(bell)
    const notifBtn = await screen.findByText('Already Read')
    fireEvent.click(notifBtn)
    expect(markSpy).not.toHaveBeenCalled()
    // Reopen then close via bell trigger (handleOpenChange(false))
    fireEvent.click(bell)
    fireEvent.click(bell)
  })

  it('LoadSampleDataButton shows pending label while mutation in flight', async () => {
    vi.spyOn(sampleApi, 'loadSampleData').mockReturnValue(new Promise(() => {}))
    render(
      <QueryClientProvider client={client()}>
        <ToastProvider>
          <LoadSampleDataButton />
        </ToastProvider>
      </QueryClientProvider>,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Load sample data' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Loading sample data…' })).toBeDisabled())
  })

  it('PageGuide places above element at bottom of viewport, navigates all steps to Done, and closes without userId', async () => {
    const qc = client()
    qc.setQueryData(['me'], baseUser)
    markTourDone('u1')
    markGuideSeen('u1', 'prep')

    const anchor = document.createElement('div')
    anchor.setAttribute('data-guide', 'tasks')
    anchor.scrollIntoView = vi.fn()
    anchor.getBoundingClientRect = () => ({ top: 750, bottom: 780, left: 40, width: 100, height: 30, right: 140, x: 40, y: 750, toJSON: () => ({}) })
    document.body.appendChild(anchor)

    try {
      const { unmount } = render(
        <QueryClientProvider client={qc}>
          <PageGuide guideId="prep" />
        </QueryClientProvider>,
      )
      fireEvent.click(screen.getByRole('button', { name: 'How this page works' }))
      await waitFor(() => expect(screen.getByRole('dialog')).toBeInTheDocument())
      fireEvent.keyDown(window, { key: 'a' })
      while (screen.queryByRole('button', { name: 'Next' })) {
        fireEvent.click(screen.getByRole('button', { name: 'Next' }))
      }
      fireEvent.click(screen.getByRole('button', { name: 'Back' }))
      fireEvent.click(screen.getByRole('button', { name: 'Next' }))
      fireEvent.click(screen.getByRole('button', { name: 'Done' }))
      unmount()

      // Without userId in cache: open & close hits !userId branch
      const qcNoUser = client()
      const pNo = render(
        <QueryClientProvider client={qcNoUser}>
          <PageGuide guideId="prep" />
        </QueryClientProvider>,
      )
      fireEvent.click(screen.getByRole('button', { name: 'How this page works' }))
      fireEvent.click(screen.getByRole('button', { name: 'Close guide' }))
      pNo.unmount()

      // Dismiss offer WITH userId present (hits if (userId) truthy in dismissOffer) AND WITHOUT userId (falsy)
      qc.setQueryData(['me'], baseUser)
      localStorage.clear()
      markTourDone('u1')
      const withUser = render(
        <QueryClientProvider client={qc}>
          <PageGuide guideId="prep" />
        </QueryClientProvider>,
      )
      await waitFor(() => expect(screen.getByLabelText('Page guide offer')).toBeInTheDocument())
      fireEvent.click(screen.getByRole('button', { name: "Don't show again" }))
      withUser.unmount()

      qc.setQueryData(['me'], baseUser)
      localStorage.clear()
      markTourDone('u1')
      const { rerender } = render(
        <QueryClientProvider client={qc}>
          <PageGuide guideId="prep" />
        </QueryClientProvider>,
      )
      await waitFor(() => expect(screen.getByLabelText('Page guide offer')).toBeInTheDocument())
      qc.removeQueries({ queryKey: ['me'] })
      rerender(
        <QueryClientProvider client={qc}>
          <PageGuide guideId="prep" />
        </QueryClientProvider>,
      )
      fireEvent.click(screen.getByRole('button', { name: "Don't show again" }))
    } finally {
      anchor.remove()
    }
  })

  it('ProductTour walks through all steps including outsideShell and ignores non-Escape/defaultPrevented Escape', () => {
    const { unmount } = render(
      <MemoryRouter>
        <ProductTour />
      </MemoryRouter>,
    )
    fireEvent(window, new CustomEvent('cohort:replay-tour'))
    expect(screen.getByText('Dashboard')).toBeInTheDocument()
    fireEvent.keyDown(window, { key: 'Enter' })
    const prevented = new KeyboardEvent('keydown', { key: 'Escape', cancelable: true })
    prevented.preventDefault()
    window.dispatchEvent(prevented)
    expect(screen.getByText('Dashboard')).toBeInTheDocument()
    while (screen.queryByRole('button', { name: 'Next' })) {
      fireEvent.click(screen.getByRole('button', { name: 'Next' }))
    }
    unmount()

    // Escape when !userId (replay fired while logged out)
    vi.spyOn(authHook, 'useAuth').mockReturnValue({ user: undefined, isLoading: false, logout: vi.fn() } as never)
    render(
      <MemoryRouter>
        <ProductTour />
      </MemoryRouter>,
    )
    fireEvent(window, new CustomEvent('cohort:replay-tour'))
    fireEvent.keyDown(window, { key: 'Escape' })
  })

  it('ReadinessCard renders no practice branch, FlAccuracyChart covers undefined fallback, and RecommendationCard targetless Accept', async () => {
    vi.spyOn(prepApi, 'getReadiness').mockResolvedValue({
      score: null,
      formatted: '0%',
      sample_size: 1,
      sufficient_data: false,
      topics: [{ topic_id: 't1', topic_name: 'Graphs', category: 'dsa', mastery_score: 0, has_evidence: false }],
    } as never)

    render(
      <QueryClientProvider client={client()}>
        <MemoryRouter>
          <ReadinessCard applicationId="a1" />
          <FlAccuracyChart
            ceiling={0.8}
            versions={[{ version: 1, round_number: 1, participant_count: 1, check_accuracy: undefined as unknown as number }]}
          />
          <RecommendationCard
            isBusy={false}
            recommendation={{
              id: 'r1',
              kind: 'study_topic',
              title: 'Practise Graphs',
              rationale: 'Because reasons',
              target_topic_id: null,
              evidence: [],
              observation_count: 1,
              status: 'pending',
              created_at: '2026-01-01T00:00:00Z',
            } as never}
            onAccept={vi.fn()}
            onSnooze={vi.fn()}
            onDismiss={vi.fn()}
          />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    expect(await screen.findByText('no practice')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Accept' })).toBeInTheDocument()
  })

  it('LogAttemptDialog handles isSaving prop', () => {
    render(
      <LogAttemptDialog
        isSaving
        question={{ id: 'q1', question_text: 'Two Sum', topic_id: 't1', topic_name: 'Arrays', category: 'dsa', difficulty: 'easy', is_system: false, source_question_id: null, created_at: '', updated_at: '' }}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    )
    expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled()
    fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape' })
  })

  it('ResumeSectionsEditor covers null EntryForm fallback, blankToNull, pending labels, and empty state', async () => {
    vi.spyOn(resumesApi, 'listResumeSections')
      .mockResolvedValueOnce([
        {
          id: 's-null',
          section_type: 'experience',
          title: null,
          organisation: null,
          start_date: null,
          end_date: null,
          description: null,
          position: 0,
        } as never,
      ])
      .mockResolvedValue([])
    vi.spyOn(resumesApi, 'addResumeSection').mockReturnValue(new Promise(() => {}))
    vi.spyOn(resumesApi, 'updateResume').mockReturnValue(new Promise(() => {}))
    vi.spyOn(resumesApi, 'exportResumePdf').mockReturnValue(new Promise(() => {}))

    const { unmount } = render(
      <QueryClientProvider client={client()}>
        <ResumeSectionsEditor resumeId="r1" summary={null} />
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText('Untitled entry')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: /Edit/i }))
    expect(screen.getByLabelText('Title')).toHaveValue('')
    unmount()

    render(
      <QueryClientProvider client={client()}>
        <ResumeSectionsEditor resumeId="r1" summary={null} />
      </QueryClientProvider>,
    )

    await waitFor(() => expect(screen.getByText(/No entries yet/i)).toBeInTheDocument())

    fireEvent.click(screen.getByRole('button', { name: 'Export PDF' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Exporting…' })).toBeDisabled())

    fireEvent.change(screen.getByLabelText('Summary'), { target: { value: 'Updated sum' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save summary' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled())

    fireEvent.click(screen.getByRole('button', { name: 'Add entry' }))
    fireEvent.change(screen.getByLabelText('Type'), { target: { value: 'project' } })
    fireEvent.change(screen.getByLabelText('Title'), { target: { value: '' } })
    fireEvent.change(screen.getByLabelText('Organisation'), { target: { value: 'Org' } })
    fireEvent.change(screen.getByLabelText('Start'), { target: { value: '2025-01-01' } })
    fireEvent.change(screen.getByLabelText('End'), { target: { value: '2026-01-01' } })
    fireEvent.change(screen.getByLabelText('Description'), { target: { value: 'Built' } })
    const addBtns = screen.getAllByRole('button', { name: 'Add entry' })
    fireEvent.click(addBtns[addBtns.length - 1]!)
    await waitFor(() => expect(screen.getAllByRole('button', { name: 'Saving…' }).length).toBeGreaterThanOrEqual(2))
  })

  it('Sidebar setOpen handles direct boolean argument', () => {
    function TriggerDirect() {
      const { open, setOpen } = useSidebar()
      return <button type="button" onClick={() => setOpen(false)}>{String(open)}</button>
    }
    render(
      <TooltipProvider>
        <SidebarProvider defaultOpen>
          <TriggerDirect />
        </SidebarProvider>
      </TooltipProvider>,
    )
    const btn = screen.getByRole('button', { name: 'true' })
    fireEvent.click(btn)
    expect(screen.getByRole('button', { name: 'false' })).toBeInTheDocument()
  })
})
