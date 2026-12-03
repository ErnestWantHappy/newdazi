import { classroomIp, displaySeatName } from '../../../utils/seatHelper.js'

function normalizeStudentNumber(value) {
  return String(value ?? '').trim()
}

export function studentNumberText(student) {
  const studentNo = normalizeStudentNumber(student?.studentNo)
  return studentNo || '学号未登记'
}

export function studentMachineLabel(observation) {
  return displaySeatName(observation?.seatName) || displaySeatName(observation?.expectedSeat) || ''
}

export function formatIp(ip) {
  if (!ip) return ''
  if (ip === '127.0.0.1' || ip === '0:0:0:0:0:0:0:1') return '本机'
  return ip.replace('::ffff:', '')
}

export function studentIpText(student, observation) {
  const ip = classroomIp(student, observation)
  return ip.value ? `${ip.source}：${formatIp(ip.value)}` : ''
}

export function studentMetaItems(student, observation) {
  return [studentMachineLabel(observation), studentIpText(student, observation)].filter(Boolean)
}

export function studentIdentityTitle(student, observation, stateLabel = '') {
  const parts = [
    `学号：${studentNumberText(student)}`,
    `姓名：${student?.studentName || '未登记'}`
  ]
  const machine = studentMachineLabel(observation)
  if (machine) parts.push(`机位：${machine}`)
  const ip = studentIpText(student, observation)
  if (ip) parts.push(ip)
  parts.push(`状态：${stateLabel || (student?.online ? '在线' : '离线')}`)
  return parts.join(' | ')
}
