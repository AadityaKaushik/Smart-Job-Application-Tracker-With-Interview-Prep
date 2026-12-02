import { describe, expect, it } from 'vitest'
import { oauthErrorMessage, oauthStartUrl } from '@/lib/auth-api'

describe('oauthStartUrl', () => {
  it('points at the API origin, not at the /api/v1 prefix', () => {
    expect(oauthStartUrl('google')).toBe('http://localhost:8080/oauth2/authorization/google')
    expect(oauthStartUrl('github')).toMatch(/\/oauth2\/authorization\/github$/)
    expect(oauthStartUrl('linkedin')).not.toContain('/api/v1')
  })
})

describe('oauthErrorMessage', () => {
  it('says nothing when there is no error', () => {
    expect(oauthErrorMessage(null)).toBeNull()
    expect(oauthErrorMessage('')).toBeNull()
  })

  it('explains an unverified provider email', () => {
    expect(oauthErrorMessage('unverified_email')).toMatch(/hasn't verified your email/)
  })

  it('explains a provider that shares no email', () => {
    expect(oauthErrorMessage('missing_email')).toMatch(/didn't share an email/)
  })

  it('falls back to a general message for anything else', () => {
    expect(oauthErrorMessage('failed')).toMatch(/didn't work/)
    expect(oauthErrorMessage('something_new')).toMatch(/didn't work/)
  })
})
