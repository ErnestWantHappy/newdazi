/**
 * 拓展班成员管理的纯逻辑：展示文案、接口字段归一化、请求竞态与文件校验。
 * 接口字段以 ExtensionTeacherController/ExtensionClassService 实际返回为准，页面只消费稳定结构。
 */

export const IMPORT_TEMPLATE_HEADERS = Object.freeze(['姓名', '入学年份', '班级'])
export const IMPORT_FILE_MAX_BYTES = 2 * 1024 * 1024
/** 后端新增字段在旧版本或异常数据中可能缺失，统一用破折号占位，避免表格出现 undefined。 */
export const EMPTY_TEXT = '—'

function unwrapData(payload) {
  if (
    payload &&
    typeof payload === 'object' &&
    !Array.isArray(payload) &&
    payload.data !== undefined &&
    ('code' in payload || 'msg' in payload)
  ) {
    return payload.data ?? {}
  }
  return payload ?? {}
}

function textValue(value) {
  return String(value ?? '').trim()
}

function toCount(value) {
  const number = Number.parseInt(String(value ?? ''), 10)
  return Number.isInteger(number) && number >= 0 ? number : 0
}

function countOrLength(value, rows) {
  const text = textValue(value)
  if (text !== '' && /^\d+$/.test(text)) return Number.parseInt(text, 10)
  return rows.length
}

/**
 * 原班级按后端返回的班号原样展示。数据库里同时存在 “1” 和 “01”，
 * 前端不能补零，否则筛选参数或导入匹配会与真实班级错位。
 */
export function formatClassLabel(entryYear, classCode) {
  const year = textValue(entryYear)
  const code = textValue(classCode)
  if (!year && !code) return ''
  if (!year) return /班$/.test(code) ? code : `${code}班`
  if (!code) return `${year}级`
  return `${year}级${/班$/.test(code) ? code : `${code}班`}`
}

/** 年级文案直接使用后端 entryYears[].label，前端不重算学段/学年，避免 7 月 20 日边界错位。 */
export function gradeLabelFor(grades, entryYear) {
  const year = textValue(entryYear)
  if (!year) return ''
  const match = (Array.isArray(grades) ? grades : []).find(item => textValue(item?.value) === year)
  return textValue(match?.label) || `${year}级`
}

/** 表格展示统一容错：空值显示破折号，保留后端原文不做二次解释。 */
export function labelOrDash(value) {
  return textValue(value) || EMPTY_TEXT
}

/**
 * 拓展班显示名：优先教师维护的 display_name，其次学籍昵称 original_name，
 * 最后才用后端已算好的 student_name，兼容尚未返回新字段的旧接口。
 */
export function resolveMemberDisplayName(row = {}) {
  return (
    textValue(row?.display_name) ||
    textValue(row?.original_name) ||
    textValue(row?.student_name)
  )
}

/** 年级班级优先使用后端 class_label；缺失时按入学年份与原始班号回退，班号不补零。 */
export function resolveClassLabel(row = {}) {
  const label = textValue(row?.class_label)
  if (label) return label
  return formatClassLabel(row?.entry_year, row?.class_code)
}

/** 班级编号按后端原值透传，空值不发送无意义参数。 */
export function buildCandidateQuery(filters = {}) {
  const keyword = textValue(filters.keyword)
  const entryYear = textValue(filters.entryYear)
  const classCode = textValue(filters.classCode)
  const query = {}
  if (keyword) query.keyword = keyword
  if (/^\d{4}$/.test(entryYear)) query.entryYear = entryYear
  if (classCode) query.classCode = classCode
  return query
}

/**
 * GET /candidate-filters 实际返回：
 * { valid, schoolType, schoolTypeName, academicStartYear, entryYears:[{value,label,grade,gradeName}],
 *   classCodes:["1","2"], classesByEntryYear:{"2023":["1","2"]}, message? }
 */
export function normalizeCandidateFilters(payload) {
  const data = unwrapData(payload)
  const grades = (Array.isArray(data.entryYears) ? data.entryYears : [])
    .map(item => {
      const value = textValue(item?.value)
      if (!/^\d{4}$/.test(value)) return null
      return {
        value,
        label: textValue(item?.label) || `${value}级`,
        grade: Number.isInteger(Number(item?.grade)) ? Number(item.grade) : null,
        gradeName: textValue(item?.gradeName)
      }
    })
    .filter(Boolean)

  const classCodes = (Array.isArray(data.classCodes) ? data.classCodes : [])
    .map(code => textValue(code))
    .filter(Boolean)

  const classesByEntryYear = {}
  if (data.classesByEntryYear && typeof data.classesByEntryYear === 'object') {
    for (const [year, codes] of Object.entries(data.classesByEntryYear)) {
      if (!/^\d{4}$/.test(year) || !Array.isArray(codes)) continue
      classesByEntryYear[year] = codes.map(code => textValue(code)).filter(Boolean)
    }
  }

  return {
    valid: data.valid !== false,
    schoolType: textValue(data.schoolType),
    schoolTypeName: textValue(data.schoolTypeName),
    academicStartYear: Number.isInteger(Number(data.academicStartYear))
      ? Number(data.academicStartYear)
      : null,
    grades,
    classCodes,
    classesByEntryYear,
    message: textValue(data.message)
  }
}

/** GET /candidates 实际返回 { items, truncated }；items 保持后端原有字段。 */
export function normalizeCandidates(payload) {
  const data = unwrapData(payload)
  const rawItems = Array.isArray(data) ? data : Array.isArray(data.items) ? data.items : []
  return {
    items: rawItems.map(item => ({
      ...item,
      student_id: item.student_id ?? null,
      student_name: textValue(item.student_name),
      student_no: textValue(item.student_no),
      entry_year: textValue(item.entry_year),
      class_code: textValue(item.class_code),
      extension_class_id: item.extension_class_id ?? null,
      extension_class_name: textValue(item.extension_class_name)
    })),
    truncated: data?.truncated === true
  }
}

/** 成员/名单行统一补齐显示名、登录账号与年级班级；其余后端字段原样保留。 */
function normalizeMemberRow(row) {
  const source = row && typeof row === 'object' && !Array.isArray(row) ? row : {}
  return {
    ...source,
    student_id: source.student_id ?? null,
    user_id: source.user_id ?? null,
    user_name: textValue(source.user_name),
    student_no: textValue(source.student_no),
    // 座位号只在拓展班内有效，空值表示尚未分配。
    seat_no: Number.isInteger(Number(source.seat_no)) && Number(source.seat_no) > 0 ? Number(source.seat_no) : null,
    student_name: resolveMemberDisplayName(source),
    original_name: textValue(source.original_name),
    display_name: textValue(source.display_name),
    entry_year: textValue(source.entry_year),
    class_code: textValue(source.class_code),
    grade_name: textValue(source.grade_name),
    class_label: resolveClassLabel(source),
    dept_id: source.dept_id ?? null
  }
}

/** GET /classes/{id}/members 返回数组（或包裹在 data 中），统一归一化后再渲染。 */
export function normalizeMembers(payload) {
  const data = unwrapData(payload)
  const rows = Array.isArray(data) ? data : Array.isArray(data.items) ? data.items : []
  return rows.map(normalizeMemberRow)
}

/**
 * dashboard.absentMembers 是当前活跃成员中不在当前课快照里的学生。
 * 入参既支持 dashboard 数组本身，也支持 { absentMembers } 或 { data: { absentMembers } }。
 */
export function normalizeAbsentMembers(payload) {
  const data = unwrapData(payload)
  let rows = []
  if (Array.isArray(data)) rows = data
  else if (Array.isArray(data?.absentMembers)) rows = data.absentMembers
  return rows.map(normalizeMemberRow)
}

/** PUT /members/{sid}/name：空串是合法值，表示恢复学籍姓名，不能省略该字段。 */
export function buildRenamePayload(displayName) {
  return { displayName: textValue(displayName) }
}

/** POST /lessons/{lessonId}/members：过滤非法 ID 并去重，避免脏数据进请求体。 */
export function buildLessonMembersPayload(studentIds) {
  const ids = []
  const seen = new Set()
  for (const value of Array.isArray(studentIds) ? studentIds : []) {
    const id = Number(value)
    if (!Number.isInteger(id) || id <= 0 || seen.has(id)) continue
    seen.add(id)
    ids.push(id)
  }
  return { studentIds: ids }
}

/** 补入接口返回 { added:n }；缺失或异常时按 0 处理，提示文案仍可读。 */
export function readAddedCount(payload) {
  const data = unwrapData(payload)
  const count = Number(data?.added)
  return Number.isInteger(count) && count >= 0 ? count : 0
}

function normalizeImportRows(rows) {
  return (Array.isArray(rows) ? rows : []).map(row => ({
    row: Number.isInteger(Number(row?.row)) && Number(row.row) > 0 ? Number(row.row) : null,
    name: textValue(row?.name),
    entryYear: textValue(row?.entryYear),
    classCode: textValue(row?.classCode),
    studentId: row?.studentId ?? null,
    studentNo: textValue(row?.studentNo),
    status: textValue(row?.status),
    message: textValue(row?.message)
  }))
}

/**
 * POST /classes/{id}/members/import 实际返回：
 * { sheetName,total,successCount,skippedCount,errorCount,success[],skipped[],errors[],message }
 * message 已是完整中文总结，前端直接展示，不再自行拼接数字。
 */
export function normalizeImportResult(payload) {
  const data = unwrapData(payload)
  const success = normalizeImportRows(data.success)
  const skipped = normalizeImportRows(data.skipped)
  const errors = normalizeImportRows(data.errors)
  return {
    sheetName: textValue(data.sheetName),
    total: toCount(data.total) || success.length + skipped.length + errors.length,
    successCount: countOrLength(data.successCount, success),
    skippedCount: countOrLength(data.skippedCount, skipped),
    errorCount: countOrLength(data.errorCount, errors),
    success,
    skipped,
    errors,
    message: textValue(data.message)
  }
}

export function validateImportFile(file) {
  if (!file) return { ok: false, message: '请选择 Excel 文件' }
  if (!/\.(xlsx|xls)$/i.test(textValue(file.name))) {
    return { ok: false, message: '仅支持 .xlsx 或 .xls 格式的 Excel 文件' }
  }
  if (!file.size) return { ok: false, message: '文件为空，请重新选择' }
  if (file.size > IMPORT_FILE_MAX_BYTES) {
    return { ok: false, message: 'Excel 文件不能超过 2 MB，请精简后再导入' }
  }
  return { ok: true, message: '' }
}

/**
 * 同一类请求只认最新一次：筛选、搜索快速切换时旧响应不能覆盖新结果。
 * begin() 会中止上一请求，isCurrent() 用于 finally 中避免旧请求复位 loading。
 */
export function createLatestRequest() {
  let version = 0
  let controller = null
  return {
    begin() {
      version += 1
      if (controller) controller.abort()
      controller = typeof AbortController === 'function' ? new AbortController() : null
      const current = version
      return {
        signal: controller?.signal,
        isCurrent: () => current === version
      }
    },
    cancel() {
      version += 1
      if (controller) controller.abort()
      controller = null
    },
    get version() {
      return version
    }
  }
}

export function isCanceledError(error) {
  return (
    error?.code === 'ERR_CANCELED' ||
    error?.name === 'CanceledError' ||
    error?.name === 'AbortError' ||
    error?.__CANCEL__ === true
  )
}
