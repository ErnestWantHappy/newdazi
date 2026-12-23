import request from '@/utils/request'

export function getQuestionContext(contextId) {
  return request({
    url: `/business/question/contexts/${contextId}`,
    method: 'get'
  })
}

export function updateQuestionContext(contextId, data) {
  return request({
    url: `/business/question/contexts/${contextId}`,
    method: 'put',
    data
  })
}

export function bindQuestionContext(data) {
  return request({
    url: '/business/question/contexts/bind',
    method: 'post',
    data
  })
}

export function unbindQuestionContext(questionIds) {
  return request({
    url: '/business/question/contexts/unbind',
    method: 'post',
    data: questionIds
  })
}
