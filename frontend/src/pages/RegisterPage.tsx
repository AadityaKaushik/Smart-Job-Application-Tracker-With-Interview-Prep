import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { useAuth } from '@/hooks/use-auth'
import { ApiError } from '@/lib/api-client'
import { PASSWORD_HINT, passwordComplexity } from '@/lib/validation'
import type { VerifyEmailState } from '@/pages/auth/VerifyEmailPage'
import { OAuthButtons } from '@/components/auth/OAuthButtons'
import { PasswordInput } from '@/components/auth/PasswordInput'
import { AuthFrame, AuthIntro } from '@/components/layout/AuthFrame'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'

export function RegisterPage() {
  const { register, isAuthenticated } = useAuth()
  const navigate = useNavigate()

  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [isSubmitting, setIsSubmitting] = useState(false)

  if (isAuthenticated) {
    return <Navigate to="/" replace />
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setFieldErrors({})
    const passwordError = passwordComplexity(password)
    if (passwordError) {
      setFieldErrors({ password: passwordError })
      return
    }
    setIsSubmitting(true)
    try {
      const result = await register(email, password, displayName)
      if (result?.verificationRequired) {
        navigate('/verify-email', { state: { email } satisfies VerifyEmailState })
        return
      }
      navigate('/', { replace: true })
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message)
        setFieldErrors(err.fieldErrors ?? {})
      } else {
        setError('Something went wrong. Please try again.')
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <AuthFrame>
      <AuthIntro title="Create your Cohort account" subtitle="Your data stays private to you, always." />
      <form onSubmit={handleSubmit} className="space-y-4" noValidate>
        <div className="space-y-2">
          <Label htmlFor="displayName">Display name</Label>
          <Input
            id="displayName"
            autoComplete="name"
            className="h-10"
            value={displayName}
            onChange={(event) => setDisplayName(event.target.value)}
            required
          />
          {fieldErrors.displayName && <p className="text-sm text-destructive">{fieldErrors.displayName}</p>}
        </div>
        <div className="space-y-2">
          <Label htmlFor="email">Email</Label>
          <Input
            id="email"
            type="email"
            autoComplete="email"
            className="h-10"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            required
          />
          {fieldErrors.email && <p className="text-sm text-destructive">{fieldErrors.email}</p>}
        </div>
        <div className="space-y-2">
          <Label htmlFor="password">Password</Label>
          <PasswordInput
            id="password"
            autoComplete="new-password"
            minLength={10}
            className="h-10"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            required
          />
          <p className="text-xs text-muted-foreground">{PASSWORD_HINT}</p>
          {fieldErrors.password && <p className="text-sm text-destructive">{fieldErrors.password}</p>}
        </div>
        {error && (
          <p role="alert" className="text-sm text-destructive">
            {error}
          </p>
        )}
        <Button type="submit" size="xl" className="w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Creating account…' : 'Create account'}
        </Button>
      </form>
      <OAuthButtons />
      <p className="mt-5 text-center text-xs text-muted-foreground">
        Before you sign up, read the{' '}
        <Link to="/privacy-policy" className="underline underline-offset-4 hover:text-foreground">
          privacy policy
        </Link>{' '}
        or visit{' '}
        <Link to="/help" className="underline underline-offset-4 hover:text-foreground">
          help
        </Link>
        .
      </p>
      <p className="mt-3 text-center text-sm text-muted-foreground">
        Already have an account?{' '}
        <Link to="/login" className="font-medium text-primary underline-offset-4 hover:underline">
          Log in
        </Link>
      </p>
    </AuthFrame>
  )
}
