// 历史空值按原权限保留，不把私有题按新建默认值打开。
export function existingPythonVisibility(value) {
  return ['1', 'Y'].includes(String(value).trim().toUpperCase()) ? 'Y' : 'N'
}

// 原始工作表只读。切换范围或重新分配权重后仍可恢复逐题设置。
export function pythonImportPayload(payload, mode) {
  if (mode === 'sheet') return payload
  if (!['Y', 'N'].includes(mode)) throw new Error('请选择有效的题库可见范围')
  return { ...payload, questions: payload.questions.map(row => ({ ...row, isPublic: mode })) }
}

export function pythonVisibilitySummary(rows = []) {
  const shared = rows.filter(row => row.isPublic === 'Y').length
  return '公开 ' + shared + ' 道，私有 ' + (rows.length - shared) + ' 道'
}

// 所有教师、教研员和管理员都能查看 Python 参考答案；学生账号不具备教师角色。
export function canReadPythonReferenceAnswer(row, userId, roles = [], permissions = []) {
  if (!row) return false
  return roles.some(role => ['teacher', 'researcher', 'admin', 'ROLE_ADMIN'].includes(role))
    || permissions.includes('*:*:*')
}

// 隐藏测试点仍只对题目创建者或管理员开放，避免普通教师误改或外泄隐藏数据。
export function canManagePythonQuestion(row, userId, roles = [], permissions = []) {
  if (!row) return false
  const admin = roles.includes('admin') || roles.includes('ROLE_ADMIN') || permissions.includes('*:*:*')
  const owner = row.creatorId != null && String(row.creatorId) === String(userId)
  const canEdit = permissions.includes('*:*:*') || permissions.includes('business:question:edit')
  return canEdit && (admin || owner)
}
