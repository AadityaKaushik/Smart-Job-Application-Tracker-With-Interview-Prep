import { API_BASE_URL, apiFetch } from '@/lib/api-client'

export interface AuthUser {
  id: string
  email: string
  display_name: string
}

/** Tokens are null while the account still has to confirm its email with a code. */
export interface AuthResponse {
  user: AuthUser
  access_token: string | null
  refresh_token: string | null
  verification_required: boolean
}

export const EMAIL_NOT_VERIFIED = 'EMAIL_NOT_VERIFIED'

export function registerRequest(input: { email: string; password: string; display_name: string }) {
  return apiFetch<AuthResponse>('/auth/register', { method: 'POST', body: input, skipAuth: true })
}

export function loginRequest(input: { email: string; password: string }) {
  return apiFetch<AuthResponse>('/auth/login', { method: 'POST', body: input, skipAuth: true })
}

export function logoutRequest(refreshToken: string) {
  return apiFetch<void>('/auth/logout', {
    method: 'POST',
    body: { refresh_token: refreshToken },
    skipAuth: true,
  })
}

export function requestPasswordReset(email: string) {
  return apiFetch<void>('/auth/password-reset/request', { method: 'POST', body: { email }, skipAuth: true })
}

export function confirmPasswordReset(input: { email: string; code: string; new_password: string }) {
  return apiFetch<void>('/auth/password-reset/confirm', { method: 'POST', body: input, skipAuth: true })
}

export function requestEmailVerification(email: string) {
  return apiFetch<void>('/auth/email-verification/request', { method: 'POST', body: { email }, skipAuth: true })
}

export function confirmEmailVerification(input: { email: string; code: string }) {
  return apiFetch<AuthResponse>('/auth/email-verification/confirm', { method: 'POST', body: input, skipAuth: true })
}

export type OAuthProvider = 'google' | 'github' | 'linkedin'

export async function listOAuthProviders(): Promise<OAuthProvider[]> {
  const response = await apiFetch<{ providers: OAuthProvider[] }>('/auth/oauth/providers', { skipAuth: true })
  return response.providers
}

export const OAUTH_PROVIDER_LABELS: Record<OAuthProvider, string> = {
  google: 'Google',
  github: 'GitHub',
  linkedin: 'LinkedIn',
}

/** Where the browser goes to start a sign-in. The API runs the provider round trip and sends the user back to /oauth/callback. */
export function oauthStartUrl(provider: OAuthProvider): string {
  const apiOrigin = API_BASE_URL.replace(/\/api\/v1\/?$/, '')
  return `${apiOrigin}/oauth2/authorization/${provider}`
}

/** The message for the ?oauth_error= code the API puts on /login when a provider sign-in did not finish. */
export function oauthErrorMessage(code: string | null): string | null {
  switch (code) {
    case null:
    case '':
      return null
    case 'unverified_email':
      return "That provider hasn't verified your email address, so it can't be linked to an existing account. Verify it with the provider, or log in with your password."
    case 'missing_email':
      return "That provider didn't share an email address, so we couldn't create your account. Sign up with your email instead."
    default:
      return "Signing in with that provider didn't work. Please try again, or use your email and password."
  }
}

