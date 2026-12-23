import { displaySeatName } from './seatHelper.js'

export function isSeatGuardExemptPath(path) {
  const value = String(path || '')
  if (!value.startsWith('/student')) return true
  if (value === '/student/index') return true
  return value === '/student/county-exam' || value.startsWith('/student/county-exam/')
}

export function isStudentSubRouteBlocked(path, roles, guardState, currentUserId) {
  if (!Array.isArray(roles) || !roles.includes('student')) return false
  if (isSeatGuardExemptPath(path)) return false
  return Boolean(guardState?.blocked) && guardState?.checkedAccount === currentUserId
}

export function seatAssociationSignature(status) {
  if (!status || !status.associated) return ''
  return `${status.roomName || ''}|${status.seatName || ''}|${status.localIp || ''}`
}

export function formatSeatDisplay(roomName, seatName, fallback = '') {
  const room = String(roomName || '').trim()
  const rawSeat = String(seatName || '').trim()
  const cleanedSeat = displaySeatName(rawSeat)
  const parts = [room && room !== '未分配机房' ? room : '', cleanedSeat].filter(Boolean)
  if (parts.length) return parts.join(' · ')
  return rawSeat || fallback
}
