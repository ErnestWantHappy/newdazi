import test from 'node:test'
import assert from 'node:assert/strict'

import {
  IMPORT_FILE_MAX_BYTES,
  buildCandidateQuery,
  buildLessonMembersPayload,
  buildRenamePayload,
  createLatestRequest,
  formatClassLabel,
  gradeLabelFor,
  isCanceledError,
  labelOrDash,
  normalizeAbsentMembers,
  normalizeCandidateFilters,
  normalizeCandidates,
  normalizeImportResult,
  normalizeMembers,
  readAddedCount,
  resolveClassLabel,
  resolveMemberDisplayName,
  validateImportFile
} from '../memberUtils.js'

test('原班级按后端班号原样展示，不补零', () => {
  assert.equal(formatClassLabel('2024', '1'), '2024级1班')
  assert.equal(formatClassLabel('2024', '01'), '2024级01班')
  assert.equal(formatClassLabel(2024, 3), '2024级3班')
  assert.equal(formatClassLabel('2024', '901班'), '2024级901班')
  assert.equal(formatClassLabel('2024', ''), '2024级')
  assert.equal(formatClassLabel('', '01'), '01班')
})

test('年级文案只取后端 entryYears 映射，缺失时回退入学年份', () => {
  const grades = [
    { value: '2023', label: '2023级（四年级）' },
    { value: '2022', label: '2022级（五年级）' }
  ]
  assert.equal(gradeLabelFor(grades, '2023'), '2023级（四年级）')
  assert.equal(gradeLabelFor(grades, 2023), '2023级（四年级）')
  assert.equal(gradeLabelFor(grades, '2020'), '2020级')
  assert.equal(gradeLabelFor(grades, ''), '')
})

test('拓展班显示名优先 display_name，空值时回退学籍姓名', () => {
  assert.equal(
    resolveMemberDisplayName({ display_name: '小刘', original_name: '21刘洋', student_name: '小刘' }),
    '小刘'
  )
  assert.equal(
    resolveMemberDisplayName({ display_name: '', original_name: '21刘洋', student_name: '21刘洋' }),
    '21刘洋'
  )
  assert.equal(
    resolveMemberDisplayName({ display_name: '   ', original_name: '', student_name: '叶梓青' }),
    '叶梓青'
  )
  assert.equal(resolveMemberDisplayName({}), '')
  assert.equal(resolveMemberDisplayName(null), '')
})

test('年级班级优先后端 class_label，缺失时按入学年份与班号回退', () => {
  assert.equal(
    resolveClassLabel({ class_label: '四年级1班', entry_year: '2023', class_code: '1' }),
    '四年级1班'
  )
  assert.equal(resolveClassLabel({ class_label: '', entry_year: '2023', class_code: '02' }), '2023级02班')
  assert.equal(resolveClassLabel({ entry_year: '2023', class_code: '' }), '2023级')
  assert.equal(resolveClassLabel({}), '')
  assert.equal(resolveClassLabel(null), '')
})

test('新字段缺失统一显示破折号', () => {
  assert.equal(labelOrDash(''), '—')
  assert.equal(labelOrDash('   '), '—')
  assert.equal(labelOrDash(null), '—')
  assert.equal(labelOrDash(undefined), '—')
  assert.equal(labelOrDash(' 张三 '), '张三')
  assert.equal(labelOrDash(0), '0')
})

test('成员列表归一化补齐显示名、登录账号与年级班级', () => {
  const rows = normalizeMembers({
    code: 200,
    data: [
      {
        student_id: 7,
        user_id: 11,
        user_name: '2023710121',
        student_no: '21',
        student_name: '小刘',
        original_name: '21刘洋',
        display_name: '小刘',
        entry_year: 2023,
        class_code: 1,
        grade_name: '四年级',
        class_label: '四年级1班',
        seat_no: 7,
        dept_id: 139,
        join_time: '2026-11-01 10:00:00'
      },
      { student_id: 8, student_name: '叶梓青', seat_no: '' }
    ]
  })
  assert.equal(rows.length, 2)
  assert.equal(rows[0].student_name, '小刘')
  assert.equal(rows[0].user_name, '2023710121')
  assert.equal(rows[0].class_label, '四年级1班')
  assert.equal(rows[0].join_time, '2026-11-01 10:00:00')
  assert.equal(rows[0].seat_no, 7)
  assert.equal(rows[1].seat_no, null)
  assert.equal(rows[0].entry_year, '2023')
  assert.equal(rows[1].student_name, '叶梓青')
  assert.equal(rows[1].user_name, '')
  assert.equal(rows[1].class_label, '')
  assert.deepEqual(normalizeMembers(null), [])
})

test('absentMembers 归一化支持数组与 dashboard 对象', () => {
  const rows = normalizeAbsentMembers([
    { student_id: 9, student_name: '张三', entry_year: '2024', class_code: '1', class_label: '四年级1班' }
  ])
  assert.equal(rows.length, 1)
  assert.equal(rows[0].student_name, '张三')
  assert.equal(rows[0].class_label, '四年级1班')

  const fromDashboard = normalizeAbsentMembers({
    code: 200,
    data: { absentMembers: [{ student_id: 10, original_name: '李四', entry_year: '2024', class_code: '2' }] }
  })
  assert.equal(fromDashboard.length, 1)
  assert.equal(fromDashboard[0].student_name, '李四')
  assert.equal(fromDashboard[0].class_label, '2024级2班')

  assert.deepEqual(normalizeAbsentMembers(null), [])
  assert.deepEqual(normalizeAbsentMembers({ absentMembers: null }), [])
  assert.deepEqual(normalizeAbsentMembers([]), [])
})

test('改名请求保留空串用于恢复学籍姓名', () => {
  assert.deepEqual(buildRenamePayload(' 小刘 '), { displayName: '小刘' })
  assert.deepEqual(buildRenamePayload('   '), { displayName: '' })
  assert.deepEqual(buildRenamePayload(null), { displayName: '' })
})

test('补入当前课请求去重并过滤非法学生ID', () => {
  assert.deepEqual(buildLessonMembersPayload([3, '3', 5, 0, -1, 'x', null, 2.5]), { studentIds: [3, 5] })
  assert.deepEqual(buildLessonMembersPayload([]), { studentIds: [] })
  assert.deepEqual(buildLessonMembersPayload(null), { studentIds: [] })
})

test('补入结果读取 added 计数，缺失或非法按 0', () => {
  assert.equal(readAddedCount({ code: 200, data: { added: 3 } }), 3)
  assert.equal(readAddedCount({ added: '2' }), 2)
  assert.equal(readAddedCount({ data: {} }), 0)
  assert.equal(readAddedCount(null), 0)
  assert.equal(readAddedCount({ data: { added: -1 } }), 0)
})

test('候选查询透传后端班号，不带空筛选', () => {
  assert.deepEqual(buildCandidateQuery({}), {})
  assert.deepEqual(
    buildCandidateQuery({ keyword: ' 张 ', entryYear: '2024', classCode: '01' }),
    { keyword: '张', entryYear: '2024', classCode: '01' }
  )
  assert.deepEqual(
    buildCandidateQuery({ keyword: '   ', entryYear: '24', classCode: '' }),
    {}
  )
})

test('筛选选项按后端实际字段归一化，保留原始班号', () => {
  const filters = normalizeCandidateFilters({
    code: 200,
    data: {
      valid: true,
      schoolType: 2,
      schoolTypeName: '初中',
      academicStartYear: 2026,
      entryYears: [
        { value: 2023, label: '2023级（八年级）', grade: 8, gradeName: '八年级' },
        { value: '2022', label: '2022级（九年级）', grade: 9, gradeName: '九年级' },
        { value: 'bad', label: '忽略' }
      ],
      classCodes: ['1', '02', ''],
      classesByEntryYear: {
        2023: ['1', '02'],
        2022: ['3'],
        bad: ['9']
      },
      message: ''
    }
  })

  assert.equal(filters.valid, true)
  assert.equal(filters.schoolType, '2')
  assert.equal(filters.schoolTypeName, '初中')
  assert.equal(filters.academicStartYear, 2026)
  assert.deepEqual(filters.grades, [
    { value: '2023', label: '2023级（八年级）', grade: 8, gradeName: '八年级' },
    { value: '2022', label: '2022级（九年级）', grade: 9, gradeName: '九年级' }
  ])
  assert.deepEqual(filters.classCodes, ['1', '02'])
  assert.deepEqual(filters.classesByEntryYear, {
    2023: ['1', '02'],
    2022: ['3']
  })
  assert.equal(filters.message, '')
})

test('学校未设置有效学段时标记 valid=false 并保留提示', () => {
  const filters = normalizeCandidateFilters({
    valid: false,
    schoolType: null,
    schoolTypeName: '',
    academicStartYear: 2026,
    entryYears: [],
    classCodes: [],
    classesByEntryYear: {},
    message: '当前学校未设置有效学段，无法筛选在读学生'
  })
  assert.equal(filters.valid, false)
  assert.deepEqual(filters.grades, [])
  assert.equal(filters.schoolType, '')
  assert.equal(filters.message, '当前学校未设置有效学段，无法筛选在读学生')
})

test('旧版筛选响应缺少 valid 字段时按可用处理', () => {
  const filters = normalizeCandidateFilters({
    entryYears: [{ value: '2025', label: '2025级（一年级）' }],
    classesByEntryYear: { 2025: ['1'] }
  })
  assert.equal(filters.valid, true)
  assert.equal(filters.grades.length, 1)
})

test('候选结果保留后端字段并识别截断标记', () => {
  const payload = normalizeCandidates({
    code: 200,
    data: {
      truncated: true,
      items: [
        {
          student_id: 9,
          student_name: '张三',
          student_no: 7,
          entry_year: 2024,
          class_code: 1,
          extension_class_id: 3,
          extension_class_name: '周五拓展班'
        }
      ]
    }
  })
  assert.equal(payload.truncated, true)
  assert.deepEqual(payload.items[0], {
    student_id: 9,
    student_name: '张三',
    student_no: '7',
    entry_year: '2024',
    class_code: '1',
    extension_class_id: 3,
    extension_class_name: '周五拓展班'
  })
})

test('导入结果归一化成功/跳过/错误三段，直接使用后端总结', () => {
  const result = normalizeImportResult({
    sheetName: 'Sheet1',
    total: 30,
    successCount: 23,
    skippedCount: 2,
    errorCount: 5,
    success: [
      { row: 2, name: '张三', entryYear: '2023', classCode: '1', studentId: 11, studentNo: '01', status: 'SUCCESS', message: '已加入拓展班' }
    ],
    skipped: [
      { row: 3, name: '李四', entryYear: 2023, classCode: '02', status: 'SKIPPED', message: '文件内重复，与第2行相同' }
    ],
    errors: [
      { row: 4, name: '王五', entryYear: '2023', classCode: '3', status: 'ERROR', message: '未在本校找到姓名、入学年份和班级完全匹配的学生' }
    ],
    message: '导入完成：成功23人，跳过2人，错误5人；请按错误原因修正后重新导入未成功的学生'
  })

  assert.equal(result.sheetName, 'Sheet1')
  assert.equal(result.total, 30)
  assert.equal(result.successCount, 23)
  assert.equal(result.skippedCount, 2)
  assert.equal(result.errorCount, 5)
  assert.deepEqual(result.success[0], {
    row: 2,
    name: '张三',
    entryYear: '2023',
    classCode: '1',
    studentId: 11,
    studentNo: '01',
    status: 'SUCCESS',
    message: '已加入拓展班'
  })
  assert.deepEqual(result.skipped[0], {
    row: 3,
    name: '李四',
    entryYear: '2023',
    classCode: '02',
    studentId: null,
    studentNo: '',
    status: 'SKIPPED',
    message: '文件内重复，与第2行相同'
  })
  assert.equal(result.errors[0].message, '未在本校找到姓名、入学年份和班级完全匹配的学生')
  assert.equal(
    result.message,
    '导入完成：成功23人，跳过2人，错误5人；请按错误原因修正后重新导入未成功的学生'
  )
})

test('导入结果缺少计数字段时按明细长度回退', () => {
  const result = normalizeImportResult({
    success: [{ row: 2, name: '张三', entryYear: '2023', classCode: '1', status: 'SUCCESS', message: '已加入' }],
    skipped: [],
    errors: []
  })
  assert.equal(result.successCount, 1)
  assert.equal(result.skippedCount, 0)
  assert.equal(result.errorCount, 0)
  assert.equal(result.total, 1)
})

test('全部行失败时仍按 data 计数展示，不依赖 HTTP/code 200', () => {
  const result = normalizeImportResult({
    total: 2,
    successCount: 0,
    skippedCount: 0,
    errorCount: 2,
    success: [],
    skipped: [],
    errors: [
      { row: 2, name: '张三', entryYear: '2023', classCode: '1', status: 'ERROR', message: '未匹配到学生' },
      { row: 3, name: '李四', entryYear: '2023', classCode: '2', status: 'ERROR', message: '未匹配到学生' }
    ],
    message: '没有学生加入：跳过0人，错误2人；请按错误原因修正后重试'
  })
  assert.equal(result.successCount, 0)
  assert.equal(result.errorCount, 2)
  assert.equal(result.errors.length, 2)
  assert.equal(result.message, '没有学生加入：跳过0人，错误2人；请按错误原因修正后重试')
})

test('导入文件只接受非空 xlsx/xls 且不超过 2MB', () => {
  assert.deepEqual(validateImportFile(null), { ok: false, message: '请选择 Excel 文件' })
  assert.equal(validateImportFile({ name: 'a.csv', size: 10 }).ok, false)
  assert.equal(validateImportFile({ name: 'a.xlsx', size: 0 }).ok, false)
  assert.equal(validateImportFile({ name: 'a.xlsx', size: IMPORT_FILE_MAX_BYTES + 1 }).ok, false)
  assert.deepEqual(validateImportFile({ name: 'a.XLS', size: 1024 }), { ok: true, message: '' })
})

test('最新请求守卫让迟到响应失效并中止上一请求', () => {
  const tracker = createLatestRequest()
  const first = tracker.begin()
  assert.equal(first.isCurrent(), true)
  assert.ok(first.signal instanceof AbortSignal)

  const second = tracker.begin()
  assert.equal(first.isCurrent(), false)
  assert.equal(first.signal.aborted, true)
  assert.equal(second.isCurrent(), true)

  tracker.cancel()
  assert.equal(second.isCurrent(), false)
  assert.equal(second.signal.aborted, true)
})

test('识别 axios/AbortController 取消错误', () => {
  assert.equal(isCanceledError({ code: 'ERR_CANCELED' }), true)
  assert.equal(isCanceledError({ name: 'CanceledError' }), true)
  assert.equal(isCanceledError({ name: 'AbortError' }), true)
  assert.equal(isCanceledError({ __CANCEL__: true }), true)
  assert.equal(isCanceledError(new Error('其他错误')), false)
})
