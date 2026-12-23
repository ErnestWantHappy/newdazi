import request from '@/utils/request'

// 获取学生当前课程及题目
export function getCurrentLesson() {
  return request({
    url: '/business/student-home/current-lesson',
    method: 'get'
  })
}

/** 查询当前课本节机位保护状态；子路由防绕过使用静默请求。 */
export function getClassroomSeatGuardStatus(lessonId) {
  return request({
    url: '/business/classroom-guard/student/status',
    method: 'get',
    params: lessonId ? { lessonId } : {},
    silentError: true
  })
}

/** 在本节机位保护拦截时申请临时换机；由服务端读取当前会话机位。 */
export function requestClassroomSeatSwitch(lessonId, reason) {
  return request({
    url: '/business/classroom-guard/student/request',
    method: 'post',
    data: { lessonId, reason }
  })
}

/** 学生课堂签到（不计作业分） */
export function studentCheckin(lessonId) {
  return request({
    url: '/business/student-home/checkin',
    method: 'post',
    data: { lessonId }
  })
}

// 提交学生答案
export function submitAnswers(data) {
  return request({
    url: '/business/student-home/submit-answers',
    method: 'post',
    data: data
  })
}

export function getReturnedPractical() {
  return request({ url: '/business/student-home/returned-practical', method: 'get' })
}

// 将已暂存文件提交为一个新的操作题作品版本
export function submitPracticalArtifact(data) {
  return request({
    url: '/business/student-home/practical-artifact/submit',
    method: 'post',
    data
  })
}

// 删除当前操作题作品；服务器仍保留历史版本用于审计
export function deletePracticalArtifact(data) {
  return request({
    url: '/business/student-home/practical-artifact/delete',
    method: 'post',
    data
  })
}

// 上报进入题目或开始作答；提交/批改状态由服务端业务动作自动生成。
export function markClassroomTaskState(data) {
  return request({
    url: '/business/classroom-state/student',
    method: 'post',
    data
  })
}

// 获取学生历史成绩单
export function getHistoryScores(year) {
  return request({
    url: '/business/student-home/history-scores',
    method: 'get',
    params: { year }
  })
}

// 获取错题列表
export function getWrongQuestions(lessonId) {
  return request({
    url: '/business/student-home/wrong-questions',
    method: 'get',
    params: { lessonId }
  })
}
