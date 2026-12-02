import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApplicationFilterBar, NO_FILTERS } from '@/components/applications/ApplicationFilterBar'
import { CsvImport } from '@/components/applications/CsvImport'
import { KanbanBoard } from '@/components/applications/KanbanBoard'
import { QuickStatusMenu } from '@/components/applications/QuickStatusMenu'
import { ToastProvider } from '@/hooks/use-toast'
import { ApiError } from '@/lib/api-client'
import * as appsApi from '@/lib/applications-api'
import * as importApi from '@/lib/applications-import-api'

function appSummary(overrides: Partial<appsApi.ApplicationSummary> = {}): appsApi.ApplicationSummary {
  return {
    id: 'app-1',
    company: { id: 'c1', name: 'Acme', website: null, industry: null },
    job_title: 'SWE',
    status: 'SAVED',
    current_stage: 'SAVED',
    days_in_stage: 2,
    date_applied: '2026-01-10',
    priority: 'medium',
    archived: false,
    allowed_next_statuses: ['APPLIED'],
    correction_statuses: [],
    ...overrides,
  }
}

describe('application components white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers ApplicationFilterBar form submit, work_mode filter, and clear button', () => {
    const onChange = vi.fn()
    render(
      <ApplicationFilterBar
        filters={{ ...NO_FILTERS, status: 'APPLIED', q: 'acme' }}
        onChange={onChange}
      />,
    )

    fireEvent.submit(screen.getByRole('search'))
    fireEvent.change(screen.getByLabelText('Work mode'), { target: { value: 'remote' } })
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ work_mode: 'remote' }))

    fireEvent.click(screen.getByRole('button', { name: /clear filters/i }))
    expect(onChange).toHaveBeenCalledWith(NO_FILTERS)
  })

  it('covers CsvImport oversized file, empty selection, API errors, mobile cards, and cohort format', async () => {
    const importSpy = vi.spyOn(importApi, 'importApplicationsCsv')
    const onImported = vi.fn()
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    // First mount desktop mode
    vi.spyOn(window, 'matchMedia').mockReturnValue({
      matches: false,
      media: '',
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    } as unknown as MediaQueryList)
    Object.defineProperty(window, 'innerWidth', { value: 1200, configurable: true })

    const { unmount } = render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <CsvImport onImported={onImported} />
        </ToastProvider>
      </QueryClientProvider>,
    )

    const input = screen.getByLabelText('CSV file') as HTMLInputElement

    // Empty selection
    fireEvent.change(input, { target: { files: [] } })

    // Oversized file (> 1MB)
    const bigFile = new File(['x'], 'big.csv', { type: 'text/csv' })
    Object.defineProperty(bigFile, 'size', { value: importApi.IMPORT_MAX_BYTES + 1 })
    fireEvent.change(input, { target: { files: [bigFile] } })
    expect(screen.getByText(/over 1 MB/i)).toBeInTheDocument()

    // Error fallback (non-ApiError)
    const smallFile = new File(['company,role\nAcme,SWE'], 'small.csv', { type: 'text/csv' })
    importSpy.mockRejectedValueOnce(new Error('network'))
    fireEvent.change(input, { target: { files: [smallFile] } })
    await waitFor(() => expect(screen.getByText(/Could not read that file/i)).toBeInTheDocument())

    // ApiError
    importSpy.mockRejectedValueOnce(new ApiError(400, 'Missing role column'))
    fireEvent.change(input, { target: { files: [smallFile] } })
    await waitFor(() => expect(screen.getByText('Missing role column')).toBeInTheDocument())

    // Mobile view with blank company/role & Cohort format (single import)
    unmount()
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

    importSpy
      .mockResolvedValueOnce({
        dry_run: true,
        source: 'Cohort format',
        total: 2,
        importable: 1,
        duplicates: 0,
        invalid: 1,
        created: 0,
        columns: [
          { header: '', field: null },
          { header: 'Company', field: 'company' },
        ],
        rows: [
          { line: 2, company: 'Stripe', role: 'SWE', status: 'APPLIED', date_applied: null, location: null, url: null, outcome: 'import', warnings: ['Check date'] },
          { line: 3, company: '', role: '', status: null, date_applied: null, location: null, url: null, outcome: 'invalid', warnings: [] },
        ],
      })
      .mockResolvedValueOnce({
        dry_run: false,
        source: 'Cohort format',
        total: 1,
        importable: 1,
        duplicates: 0,
        invalid: 0,
        created: 1,
        columns: [],
        rows: [],
      })

    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <CsvImport onImported={onImported} />
        </ToastProvider>
      </QueryClientProvider>,
    )

    fireEvent.change(screen.getByLabelText('CSV file'), { target: { files: [smallFile] } })
    await waitFor(() => expect(screen.getByLabelText('Rows that need attention')).toBeInTheDocument())
    expect(screen.getByText(/Row 2 · Will import as Applied/i)).toBeInTheDocument()

    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Import 1 application' }))
    })
    await waitFor(() => expect(onImported).toHaveBeenCalledWith(1))
  })

  it('covers KanbanBoard drag, dragOver, dragLeave, dragEnd, drop with dataTransfer, and non-droppable card', () => {
    const onMove = vi.fn()
    const apps = [
      appSummary({ id: 'a1', status: 'SAVED', allowed_next_statuses: ['APPLIED'], correction_statuses: ['OA'] }),
      appSummary({ id: 'a2', company: { id: 'c2', name: 'NoMoves', website: null, industry: null }, status: 'APPLIED', allowed_next_statuses: [], correction_statuses: [] }),
    ]

    render(
      <MemoryRouter>
        <KanbanBoard applications={apps} onMove={onMove} />
      </MemoryRouter>,
    )

    const card1 = screen.getByText('Acme').closest('li')!
    const savedCol = screen.getByLabelText('Saved column')
    const appliedCol = screen.getByLabelText('Applied column')
    const oaCol = screen.getByLabelText('OA column')
    const rejectedCol = screen.getByLabelText('Rejected column')

    // DragOver while nothing dragged -> no-op
    fireEvent.dragOver(appliedCol)

    const dataTransfer = {
      setData: vi.fn(),
      getData: vi.fn().mockReturnValue('a1'),
      effectAllowed: '',
    }

    fireEvent.dragStart(card1, { dataTransfer })
    fireEvent.dragOver(oaCol)
    fireEvent.dragOver(rejectedCol)
    fireEvent.dragLeave(oaCol)
    fireEvent.dragLeave(appliedCol)
    fireEvent.dragEnd(card1)

    // Drop via dataTransfer fallback when draggedId is null
    fireEvent.drop(savedCol, { dataTransfer }) // same status -> no move
    fireEvent.drop(appliedCol, { dataTransfer }) // different status -> calls onMove
    expect(onMove).toHaveBeenCalledTimes(1)
    expect(onMove).toHaveBeenCalledWith(apps[0], 'APPLIED')

    // Card select onChange with empty value vs valid value
    const select = screen.getByLabelText('Move Acme to')
    fireEvent.change(select, { target: { value: '' } })
    fireEvent.change(select, { target: { value: 'OA' } })
    expect(onMove).toHaveBeenCalledWith(apps[0], 'OA')
  })

  it('covers QuickStatusMenu non-ApiError toast fallback and propagation stops', async () => {
    vi.spyOn(appsApi, 'changeApplicationStatus').mockRejectedValueOnce(new Error('network'))
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    const app = appSummary()
    render(
      <QueryClientProvider client={client}>
        <ToastProvider>
          <QuickStatusMenu application={app} />
        </ToastProvider>
      </QueryClientProvider>,
    )

    const select = screen.getByLabelText(/Change status of Acme/)
    fireEvent.click(select.parentElement!)
    fireEvent.keyDown(select.parentElement!, { key: 'Enter' })
    fireEvent.change(select, { target: { value: 'APPLIED' } })

    await waitFor(() =>
      expect(screen.getByText('Something went wrong. The status was not changed.')).toBeInTheDocument(),
    )
  })
})
