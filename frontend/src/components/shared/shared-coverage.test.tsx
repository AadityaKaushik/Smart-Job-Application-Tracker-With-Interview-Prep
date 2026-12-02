import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { BriefcaseIcon } from 'lucide-react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ConfirmDialog } from '@/components/shared/ConfirmDialog'
import { DataTable, Pagination } from '@/components/shared/DataTable'
import { DetailList } from '@/components/shared/DetailList'
import { DifficultyBadge } from '@/components/shared/DifficultyBadge'
import { EmptyState } from '@/components/shared/EmptyState'
import { ErrorBoundary } from '@/components/shared/ErrorBoundary'
import { CheckboxField, FormActions, FormError, FormField, FormSection } from '@/components/shared/Form'
import { LoadingCards, PageSkeleton } from '@/components/shared/QueryStates'
import { SectionCard } from '@/components/shared/SectionCard'
import { StatGrid, StatTile } from '@/components/shared/StatTile'
import { OutcomeBadge, PriorityBadge, ToneBadge } from '@/components/shared/ToneBadge'
import { UploadDropzone } from '@/components/shared/UploadDropzone'
import { criticalViolations } from '@/test/a11y'

interface Row {
  id: string
  name: string
  score: number
}

describe('shared components white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers ConfirmDialog cancel and confirm buttons', () => {
    const onOpenChange = vi.fn()
    const onConfirm = vi.fn()
    render(
      <ConfirmDialog
        open
        onOpenChange={onOpenChange}
        title="Confirm remove"
        description="Are you sure?"
        onConfirm={onConfirm}
      />,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(onOpenChange).toHaveBeenCalledWith(false)
    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    expect(onConfirm).toHaveBeenCalledOnce()
  })

  it('covers DataTable desktop sorting, keyboard activation, mobile cards, and Pagination', () => {
    const onRowClick = vi.fn()
    const onSortChange = vi.fn()
    const onPageChange = vi.fn()
    const rows: Row[] = [{ id: '1', name: 'Acme', score: 95 }]
    const columns = [
      { key: 'name', header: 'Company', sortKey: 'name', render: (r: Row) => r.name },
      { key: 'score', header: 'Score', sortKey: 'score', align: 'end' as const, render: (r: Row) => r.score },
      { key: 'plain', header: 'Plain', render: (r: Row) => `row-${r.id}` },
    ]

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

    const { rerender, unmount } = render(
      <div>
        <DataTable
          columns={columns}
          data={rows}
          getRowId={(r) => r.id}
          onRowClick={onRowClick}
          rowLabel={(r) => r.name}
          sort="name"
          direction="asc"
          onSortChange={onSortChange}
        />
        <Pagination page={1} totalPages={3} onPageChange={onPageChange} />
      </div>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Company' }))
    fireEvent.click(screen.getByRole('button', { name: 'Score' }))
    expect(onSortChange).toHaveBeenCalledWith('name')
    expect(onSortChange).toHaveBeenCalledWith('score')

    const rowEl = screen.getByLabelText('Acme')
    fireEvent.keyDown(rowEl, { key: 'Enter' })
    fireEvent.keyDown(rowEl, { key: ' ' })
    fireEvent.keyDown(rowEl, { key: 'Escape' })
    fireEvent.click(rowEl)
    expect(onRowClick).toHaveBeenCalledTimes(3)

    fireEvent.click(screen.getByRole('button', { name: 'Previous' }))
    fireEvent.click(screen.getByRole('button', { name: 'Next' }))
    expect(onPageChange).toHaveBeenCalledWith(0)
    expect(onPageChange).toHaveBeenCalledWith(2)

    rerender(
      <DataTable
        columns={columns}
        data={rows}
        getRowId={(r) => r.id}
        sort="name"
        direction="desc"
        onSortChange={onSortChange}
      />,
    )

    // Mobile cards view (fresh mount so useIsMobile effect initializes)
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

    const { rerender: rerenderMobile } = render(
      <DataTable
        columns={columns}
        data={rows}
        getRowId={(r) => r.id}
        onRowClick={onRowClick}
        rowLabel={(r) => r.name}
      />,
    )
    const card = screen.getByTestId('data-cards').querySelector('li')!
    fireEvent.keyDown(card, { key: 'Enter' })
    fireEvent.click(card)
    expect(onRowClick).toHaveBeenCalledTimes(5)

    rerenderMobile(<DataTable columns={columns} data={rows} getRowId={(r) => r.id} />)
  })

  it('covers DetailList, DifficultyBadge, Form helpers, QueryStates, SectionCard, StatTile, ToneBadge', () => {
    const onCheck = vi.fn()
    render(
      <div>
        <DetailList
          items={[
            { label: 'Narrow', value: 'V1' },
            { label: 'Wide', value: 'V2', wide: true },
          ]}
        />
        <DifficultyBadge level={null} />
        <DifficultyBadge level={3} />
        <FormField id="raw" label="Raw" hint="Helpful">
          {'plain-text' as unknown as React.ReactElement<Record<string, unknown>>}
        </FormField>
        <FormField id="err" label="Err" error="Required">
          <input id="err" />
        </FormField>
        <FormSection title="Section" columns={1}>
          <span>ColSingle</span>
        </FormSection>
        <FormSection title="Section3" description="Desc" columns={3}>
          <span>Col1</span>
        </FormSection>
        <EmptyState icon={BriefcaseIcon} title="Nothing" description="None yet" />
        <EmptyState icon={BriefcaseIcon} title="Nothing2" description="None yet" action={<button type="button">Add</button>} />
        <FormActions>
          <button type="button">Save</button>
        </FormActions>
        <FormError>Form failed</FormError>
        <CheckboxField checked={false} onChange={onCheck} label="Opt in" description="Details" />
        <LoadingCards />
        <PageSkeleton variant="form" />
        <PageSkeleton variant="detail" />
        <SectionCard title="Danger" description="Watch out" action={<button type="button">Act</button>} tone="danger" />
        <SectionCard title="WithChildren">Child body</SectionCard>
        <SectionCard>Body only</SectionCard>
        <StatGrid>
          <StatTile label="NullTile" value={null} muted icon={BriefcaseIcon} hint="None" />
          <StatTile label="LoadTile" value={5} loading />
          <StatTile label="NumTile" value={42} />
        </StatGrid>
        <ToneBadge tone="primary" dot>
          PrimaryDot
        </ToneBadge>
        <PriorityBadge priority={null} />
        <PriorityBadge priority="custom" />
        <OutcomeBadge outcome="custom_outcome" />
      </div>,
    )

    fireEvent.click(screen.getByRole('checkbox'))
    expect(onCheck).toHaveBeenCalledWith(true)
    expect(screen.getByText('No sourced rating')).toBeInTheDocument()
    expect(screen.getByText('Difficulty 3/5')).toBeInTheDocument()
    expect(screen.getByText('plain-text')).toBeInTheDocument()
    expect(screen.getByText('PrimaryDot')).toBeInTheDocument()
    expect(screen.getByText('custom')).toBeInTheDocument()
    expect(screen.getByText('custom_outcome')).toBeInTheDocument()
  })

  it('covers ErrorBoundary inline and full-page modes plus resetKey recovery', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    const reloadSpy = vi.fn()
    const origLocation = window.location
    Object.defineProperty(window, 'location', {
      value: { ...origLocation, reload: reloadSpy },
      configurable: true,
    })

    function Bomb({ shouldThrow }: { shouldThrow: boolean }) {
      if (shouldThrow) throw new Error('boom')
      return <span>Healthy</span>
    }

    const { rerender } = render(
      <MemoryRouter>
        <ErrorBoundary variant="inline" resetKey="k1">
          <Bomb shouldThrow />
        </ErrorBoundary>
      </MemoryRouter>,
    )

    expect(screen.getByText('This page hit a problem')).toBeInTheDocument()
    // Reset key recovers
    rerender(
      <MemoryRouter>
        <ErrorBoundary variant="inline" resetKey="k2">
          <Bomb shouldThrow={false} />
        </ErrorBoundary>
      </MemoryRouter>,
    )
    expect(screen.getByText('Healthy')).toBeInTheDocument()

    // Full page variant + reload click
    rerender(
      <MemoryRouter>
        <ErrorBoundary resetKey="k3">
          <Bomb shouldThrow />
        </ErrorBoundary>
      </MemoryRouter>,
    )
    expect(screen.getByText('Cohort ran into a problem')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: /reload page/i }))
    expect(reloadSpy).toHaveBeenCalledOnce()

    // Inline retry button
    rerender(
      <MemoryRouter>
        <ErrorBoundary variant="inline" resetKey="k4">
          <Bomb shouldThrow />
        </ErrorBoundary>
      </MemoryRouter>,
    )
    fireEvent.click(screen.getByRole('button', { name: /try again/i }))

    Object.defineProperty(window, 'location', { value: origLocation, configurable: true })
  })

  it('covers UploadDropzone keyboard, click, drag-and-drop, disabled, and file input change', () => {
    const onFileSelected = vi.fn()
    const file = new File(['hello'], 'resume.pdf', { type: 'application/pdf' })

    const { rerender } = render(<UploadDropzone onFileSelected={onFileSelected} />)
    const zone = screen.getByRole('button')
    const input = screen.getByTestId('upload-dropzone-input') as HTMLInputElement
    const clickSpy = vi.spyOn(input, 'click').mockImplementation(() => {})

    fireEvent.click(zone)
    fireEvent.keyDown(zone, { key: 'Enter' })
    fireEvent.keyDown(zone, { key: ' ' })
    fireEvent.keyDown(zone, { key: 'Tab' })
    expect(clickSpy).toHaveBeenCalledTimes(3)

    fireEvent.dragOver(zone)
    fireEvent.dragLeave(zone)
    fireEvent.drop(zone, { dataTransfer: { files: [file] } })
    fireEvent.drop(zone, { dataTransfer: { files: [] } })
    fireEvent.change(input, { target: { files: [file] } })
    fireEvent.change(input, { target: { files: [] } })
    expect(onFileSelected).toHaveBeenCalledTimes(2)

    rerender(<UploadDropzone onFileSelected={onFileSelected} disabled isUploading />)
    const disabledZone = screen.getByRole('button')
    fireEvent.dragOver(disabledZone)
    fireEvent.drop(disabledZone, { dataTransfer: { files: [file] } })
    fireEvent.keyDown(disabledZone, { key: 'Enter' })
    expect(onFileSelected).toHaveBeenCalledTimes(2)
  })

  it('covers criticalViolations filter and map callbacks in a11y helper', async () => {
    const { container } = render(<button type="button" />)
    const ids = await criticalViolations(container)
    expect(ids).toContain('button-name')
  })
})
