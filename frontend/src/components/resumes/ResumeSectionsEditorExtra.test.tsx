import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ResumeSectionsEditor } from '@/components/resumes/ResumeSectionsEditor'
import { ApiError } from '@/lib/api-client'
import * as resumesApi from '@/lib/resumes-api'

function makeSections(): resumesApi.ResumeSection[] {
  return [
    {
      id: 'sec-1',
      section_type: 'experience',
      title: 'Backend Intern',
      organisation: 'Acme',
      start_date: '2025-05-01',
      end_date: '2025-08-01',
      description: 'Built APIs',
      sort_order: 0,
    },
    {
      id: 'sec-2',
      section_type: 'project',
      title: null,
      organisation: null,
      start_date: null,
      end_date: null,
      description: null,
      sort_order: 1,
    },
  ]
}

describe('ResumeSectionsEditor white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('covers loading skeleton, summary update, PDF export, reorder, cancel edit/add, delete, and errors', async () => {
    const sections = makeSections()
    vi.spyOn(resumesApi, 'listResumeSections').mockResolvedValue(sections)
    const updateSummarySpy = vi.spyOn(resumesApi, 'updateResume').mockResolvedValue({} as never)
    const exportSpy = vi
      .spyOn(resumesApi, 'exportResumePdf')
      .mockResolvedValueOnce({ blob: new Blob(['pdf']), filename: null })
      .mockRejectedValueOnce(new Error('export failed'))
    const reorderSpy = vi.spyOn(resumesApi, 'reorderResumeSections').mockResolvedValue(sections)
    const deleteSpy = vi
      .spyOn(resumesApi, 'deleteResumeSection')
      .mockRejectedValueOnce(new ApiError(500, 'Delete blocked'))
      .mockResolvedValueOnce(undefined)

    const createUrlSpy = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:resume')
    const revokeUrlSpy = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})

    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })

    render(
      <QueryClientProvider client={client}>
        <ResumeSectionsEditor resumeId="res-1" summary={null} />
      </QueryClientProvider>,
    )

    expect(screen.getByRole('status', { name: 'Loading entries' })).toBeInTheDocument()
    await waitFor(() => expect(screen.getByText('Backend Intern at Acme')).toBeInTheDocument())
    expect(screen.getByText('Untitled entry')).toBeInTheDocument()

    // Save summary
    fireEvent.change(screen.getByLabelText('Summary'), { target: { value: 'Senior Backend' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save summary' }))
    await waitFor(() => expect(updateSummarySpy).toHaveBeenCalledWith('res-1', { summary: 'Senior Backend' }))

    // Export PDF success (null filename fallback) + failure
    fireEvent.click(screen.getByRole('button', { name: 'Export PDF' }))
    await waitFor(() => expect(exportSpy).toHaveBeenCalledTimes(1))
    expect(createUrlSpy).toHaveBeenCalled()
    expect(clickSpy).toHaveBeenCalled()
    expect(revokeUrlSpy).toHaveBeenCalledWith('blob:resume')

    fireEvent.click(screen.getByRole('button', { name: 'Export PDF' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong. Please try again.'))

    // Cancel add form & cancel edit form
    fireEvent.click(screen.getByRole('button', { name: 'Add entry' }))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    fireEvent.click(screen.getByRole('button', { name: 'Edit entry' }))
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

    // Reorder up and down
    fireEvent.click(screen.getByRole('button', { name: 'Move entry up' }))
    await waitFor(() => expect(reorderSpy).toHaveBeenCalledWith('res-1', ['sec-2', 'sec-1']))
    fireEvent.click(screen.getByRole('button', { name: 'Move Backend Intern down' }))
    await waitFor(() => expect(reorderSpy).toHaveBeenCalledTimes(2))

    // Delete error (ApiError) & delete success
    fireEvent.click(screen.getByRole('button', { name: 'Delete entry' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Delete blocked'))
    fireEvent.click(screen.getByRole('button', { name: 'Delete entry' }))
    await waitFor(() => expect(deleteSpy).toHaveBeenCalledTimes(2))
  })
})
