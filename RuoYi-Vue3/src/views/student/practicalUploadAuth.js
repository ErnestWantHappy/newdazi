import { handleSessionExpired, isSessionExpiredCode, isSessionExpiredError } from '@/utils/session'

function tryParseErrorMessageJson(message) {
  if (!message || typeof message !== 'string') return null
  const text = message.trim()
  const jsonStart = text.indexOf('{')
  if (jsonStart < 0) return null
  try {
    return JSON.parse(text.slice(jsonStart))
  } catch (_) {
    return null
  }
}

export function extractUploadResponse(resOrError) {
  if (!resOrError) return null
  if (resOrError?.response?.data && typeof resOrError.response.data === 'object') {
    return resOrError.response.data
  }
  const parsed = tryParseErrorMessageJson(resOrError?.message)
  if (parsed && typeof parsed === 'object') {
    return parsed
  }
  if (typeof resOrError === 'object' && 'code' in resOrError) {
    return resOrError
  }
  return null
}

export function isPracticalUploadSessionExpired(resOrError) {
  if (!resOrError) return false
  if (isSessionExpiredError(resOrError)) return true
  const payload = extractUploadResponse(resOrError)
  return isSessionExpiredCode(payload?.code)
}

export function notifyPracticalUploadSessionExpired(resOrError, triggerSessionExpired = handleSessionExpired) {
  if (!isPracticalUploadSessionExpired(resOrError)) {
    return false
  }
  const payload = extractUploadResponse(resOrError)
  const msg = payload?.msg || resOrError?.msg || resOrError?.message
  triggerSessionExpired(msg, { forcePrompt: true })
  return true
}
