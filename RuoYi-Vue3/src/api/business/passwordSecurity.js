import request from '@/utils/request'

export function getPasswordSecuritySummary() {
  return request({ url: '/business/password-security/summary', method: 'get' })
}

export function getPasswordSecurityClassPolicies() {
  return request({ url: '/business/password-security/class-policies', method: 'get' })
}

export function updatePasswordSecurityClassPolicy(data) {
  return request({ url: '/business/password-security/class-policy', method: 'put', data })
}

export function getPasswordSecurityEvents(limit = 30) {
  return request({ url: '/business/password-security/events', method: 'get', params: { limit } })
}

export function markPasswordSecurityEventRead(eventId) {
  return request({ url: `/business/password-security/events/${eventId}/read`, method: 'post' })
}

export function handlePasswordSecurityEvent(eventId, note) {
  return request({ url: `/business/password-security/events/${eventId}/handle`, method: 'post', data: { note } })
}

export function getPasswordSecurityAudits(limit = 50) {
  return request({ url: '/business/password-security/audits', method: 'get', params: { limit } })
}
