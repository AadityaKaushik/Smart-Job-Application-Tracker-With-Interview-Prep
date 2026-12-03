import { useState, type FormEvent } from 'react'
import { useMutation } from '@tanstack/react-query'
import { DownloadIcon, Trash2Icon } from 'lucide-react'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { ProfileForm } from '@/components/account/ProfileForm'
import { FormActions, FormError, FormField } from '@/components/shared/Form'
import { PageHeader } from '@/components/shared/PageHeader'
import { SectionCard } from '@/components/shared/SectionCard'
import { useAuth } from '@/hooks/use-auth'
import { ApiError } from '@/lib/api-client'
import { PASSWORD_HINT, passwordComplexity } from '@/lib/validation'
import {
  changeMyPassword,
  deleteMyAccount,
  exportMyData,
  exportReportFile,
  type ReportFormat,
  type ReportType,
} from '@/lib/users-api'

const DELETE_CONFIRMATION = 'DELETE'

type ExportScope = 'full_backup' | ReportType

function messageOf(cause: unknown, fallback: string) {
  return cause instanceof ApiError ? cause.message : fallback
}

function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}

export function AccountPage() {
  const { logout, user } = useAuth()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [passwordError, setPasswordError] = useState<string | null>(null)
  const [confirmation, setConfirmation] = useState('')
  const [exportOpen, setExportOpen] = useState(false)
  const [exportScope, setExportScope] = useState<ExportScope>('full_backup')
  const [reportFormat, setReportFormat] = useState<ReportFormat>('pdf')

  const passwordMutation = useMutation({
    mutationFn: () => changeMyPassword({ current_password: currentPassword, new_password: newPassword }),
    onSuccess: () => logout(),
  })
  const exportMutation = useMutation({
    mutationFn: async () => {
      if (exportScope === 'full_backup') {
        const result = await exportMyData()
        return { ...result, fallbackName: 'cohort-data-export.json' }
      }
      const result = await exportReportFile({ report_type: exportScope, format: reportFormat })
      return { ...result, fallbackName: `cohort-${exportScope}.${reportFormat}` }
    },
    onSuccess: ({ blob, filename, fallbackName }) => {
      saveBlob(blob, filename ?? fallbackName)
      setExportOpen(false)
    },
  })
  const deleteMutation = useMutation({
    mutationFn: () => deleteMyAccount(confirmation),
    onSuccess: () => logout(),
  })

  function submitPassword(event: FormEvent) {
    event.preventDefault()
    const problem = passwordComplexity(newPassword)
    if (problem) {
      setPasswordError(problem)
      return
    }
    setPasswordError(null)
    passwordMutation.mutate()
  }

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <PageHeader
        title="Profile"
        description={user?.email}
        meta={user ? <span className="text-xs text-muted-foreground">{user.display_name}</span> : undefined}
      />

      <div className="space-y-6">
        <ProfileForm />

        <SectionCard title="Change password" description="You will be signed out everywhere and asked to sign in again.">
          <form className="space-y-4" onSubmit={submitPassword} noValidate>
            <div className="grid gap-4 sm:grid-cols-2">
              <FormField id="current-password" label="Current password">
                <Input id="current-password" type="password" autoComplete="current-password" value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} required />
              </FormField>
              <FormField id="new-password" label="New password" hint={PASSWORD_HINT}>
                <Input id="new-password" type="password" autoComplete="new-password" minLength={10} value={newPassword} onChange={(e) => setNewPassword(e.target.value)} required />
              </FormField>
            </div>
            {passwordError ? (
              <FormError>{passwordError}</FormError>
            ) : passwordMutation.isError ? (
              <FormError>{messageOf(passwordMutation.error, 'Could not change the password.')}</FormError>
            ) : null}
            <FormActions>
              <Button type="submit" disabled={passwordMutation.isPending}>
                Change password
              </Button>
            </FormActions>
          </form>
        </SectionCard>

        <SectionCard
          title="Export my data"
          description="Download a full account backup (JSON) or formatted reports (PDF / CSV)."
          action={
            <Button variant="outline" onClick={() => setExportOpen(true)}>
              <DownloadIcon aria-hidden />
              Download my data
            </Button>
          }
        >
          {exportMutation.isError ? <FormError>{messageOf(exportMutation.error, 'Could not export your data.')}</FormError> : null}
        </SectionCard>

        <SectionCard
          tone="danger"
          title="Delete account"
          description="Permanently removes your account, applications, resumes, files and federated-learning data. This cannot be undone."
        >
          <div className="space-y-4">
            <FormField id="delete-confirmation" label={`Type ${DELETE_CONFIRMATION} to confirm`} className="sm:max-w-xs">
              <Input id="delete-confirmation" value={confirmation} onChange={(e) => setConfirmation(e.target.value)} autoComplete="off" />
            </FormField>
            {deleteMutation.isError ? <FormError>{messageOf(deleteMutation.error, 'Could not delete the account.')}</FormError> : null}
            <Button
              variant="destructive"
              onClick={() => deleteMutation.mutate()}
              disabled={confirmation !== DELETE_CONFIRMATION || deleteMutation.isPending}
            >
              <Trash2Icon aria-hidden />
              Delete my account
            </Button>
          </div>
        </SectionCard>
      </div>

      <Dialog open={exportOpen} onOpenChange={setExportOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Export my data</DialogTitle>
            <DialogDescription>Choose what you want to download and in which format.</DialogDescription>
          </DialogHeader>
          <div className="space-y-4">
            <FormField id="export-scope" label="What to export">
              <select
                id="export-scope"
                value={exportScope}
                onChange={(e) => setExportScope(e.target.value as ExportScope)}
                className="flex h-9 w-full rounded-md border border-input bg-card px-3 py-1 text-sm text-foreground focus-visible:outline-2 focus-visible:outline-ring"
              >
                <option value="full_backup">Full account backup (everything + resumes)</option>
                <option value="applications">Applications report</option>
                <option value="analytics_summary">Analytics summary</option>
                <option value="progress_report">Full progress report (applications + analytics)</option>
              </select>
            </FormField>

            {exportScope === 'full_backup' ? (
              <p className="text-xs text-muted-foreground">Format: JSON (.json)</p>
            ) : (
              <FormField id="export-format" label="Format">
                <select
                  id="export-format"
                  value={reportFormat}
                  onChange={(e) => setReportFormat(e.target.value as ReportFormat)}
                  className="flex h-9 w-full rounded-md border border-input bg-card px-3 py-1 text-sm text-foreground focus-visible:outline-2 focus-visible:outline-ring"
                >
                  <option value="pdf">PDF (.pdf)</option>
                  <option value="csv">CSV spreadsheet (.csv)</option>
                </select>
              </FormField>
            )}

            {exportMutation.isError ? (
              <FormError>{messageOf(exportMutation.error, 'Could not export your data.')}</FormError>
            ) : null}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setExportOpen(false)}>
              Cancel
            </Button>
            <Button onClick={() => exportMutation.mutate()} disabled={exportMutation.isPending}>
              <DownloadIcon aria-hidden />
              {exportMutation.isPending ? 'Preparing...' : 'Download'}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}
