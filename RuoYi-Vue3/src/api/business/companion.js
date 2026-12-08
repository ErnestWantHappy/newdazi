import request from '@/utils/request'

export function getCompanion(scene, params, signal) {
  return request({
    url: `/business/companion/${scene}`,
    method: 'get',
    params,
    signal,
    silentError: true
  })
}
