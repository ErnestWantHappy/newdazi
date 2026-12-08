import sendRequest from '@/utils/request'
// 反馈由当前弹窗或操作区显示，后台刷新不反复弹出通知。
const request = config => sendRequest({ ...config, silentError: true })
const teacher = '/business/extension/teacher'
const student = '/business/extension/student'
export const getExtensionContext = () => request({ url: `${student}/context` })
export const saveStudentSpace = space => request({ url: `${student}/space`, method: 'post', data: { space } })
export const getExtensionHome = () => request({ url: `${student}/home` })
export const getExtensionClasses = () => request({ url: `${teacher}/classes` })
export const getExtensionTeachers = () => request({ url: `${teacher}/teachers` })
export const createExtensionClass = data => request({ url: `${teacher}/classes`, method: 'post', data })
export const updateExtensionClass = (id, data) => request({ url: `${teacher}/classes/${id}`, method: 'put', data })
export const archiveExtensionClass = id => request({ url: `${teacher}/classes/${id}/archive`, method: 'post' })
export const getExtensionMembers = (id, signal) => request({ url: `${teacher}/classes/${id}/members`, signal })
export const getExtensionCandidateFilters = signal => request({ url: `${teacher}/candidate-filters`, signal })
export const getExtensionCandidates = (params = {}, signal) => request({ url: `${teacher}/candidates`, params, signal })
export const importExtensionMembers = (id, file) => {
  const data = new FormData()
  data.append('file', file)
  return request({
    url: `${teacher}/classes/${id}/members/import`,
    method: 'post',
    data,
    // 全局默认按 JSON 发送，multipart 必须显式声明，否则文件内容会被序列化坏掉。
    headers: { 'Content-Type': 'multipart/form-data', repeatSubmit: false },
    timeout: 120000
  })
}
export const addExtensionMembers = (id, studentIds) => request({ url: `${teacher}/classes/${id}/members`, method: 'post', data: { studentIds } })
export const removeExtensionMember = (id, sid) => request({ url: `${teacher}/classes/${id}/members/${sid}`, method: 'delete' })
// 只改本拓展班显示名；displayName 传空串表示恢复学籍姓名。
export const renameExtensionMember = (id, sid, displayName) => request({ url: `${teacher}/classes/${id}/members/${sid}/name`, method: 'put', data: { displayName } })
// 座位号只在本拓展班使用，班级内唯一。
export const updateExtensionMemberSeat = (id, sid, seatNo) => request({ url: `${teacher}/classes/${id}/members/${sid}/seat`, method: 'put', data: { seatNo } })
// 拓展班成员可能来自不同行政班，负责人可直接把本班有效成员重置为初始密码。
export const resetExtensionMemberPassword = (id, sid) => request({ url: `${teacher}/classes/${id}/members/${sid}/reset-password`, method: 'put' })
export const createExtensionLesson = (id, data) => request({ url: `${teacher}/classes/${id}/lessons`, method: 'post', data })
// 只把本班活跃成员补进当前课的冻结名单，历史课名单不受影响。
export const addExtensionLessonMembers = (id, lessonId, studentIds) => request({ url: `${teacher}/classes/${id}/lessons/${lessonId}/members`, method: 'post', data: { studentIds } })
export const getExtensionDashboard = id => request({ url: `${teacher}/classes/${id}/dashboard` })
export const getExtensionLegacy = id => request({ url: `${teacher}/classes/${id}/legacy` })
export const getExtensionRoster = (id, lessonId) => request({ url: `${teacher}/classes/${id}/lessons/${lessonId}/roster` })
