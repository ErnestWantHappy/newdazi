import request from '@/utils/request'

export function startTypingRank(data) {
  return request({ url: '/business/student/typing-rank/start', method: 'post', data })
}

export function reportTypingRank(data) {
  return request({ url: '/business/student/typing-rank/report', method: 'post', data })
}

export function getTypingRankSnapshot(params) {
  return request({ url: '/business/student/typing-rank/snapshot', method: 'get', params })
}

export function getTypingRankSetting(params) {
  return request({ url: '/business/classroom/typing-rank', method: 'get', params })
}

export function setTypingRankSetting(data) {
  return request({ url: '/business/classroom/typing-rank', method: 'put', data })
}
