/**
 * Python 学情的纯展示逻辑。
 * 状态口径只在这里映射，矩阵、个人明细和图表复用同一套结果，避免页面上各说各话。
 */

export const ANALYTICS_STATUS = Object.freeze({
  PASSED: { label: '已通过', symbol: '✓', tone: 'success' },
  PASSED_BEFORE: { label: '曾通过', symbol: '✓', tone: 'warning' },
  FAILED: { label: '未通过', symbol: '×', tone: 'danger' },
  NOT_STARTED: { label: '未做', symbol: '—', tone: 'info' },
  JUDGING: { label: '判题中', symbol: '…', tone: 'primary' },
  SUBMITTED: { label: '已提交', symbol: '↑', tone: 'primary' },
  SCORED: { label: '已评分', symbol: '分', tone: 'info' }
})

export function statusMeta(status) {
  return ANALYTICS_STATUS[status] || ANALYTICS_STATUS.NOT_STARTED
}

export function orderQuestions(questions = []) {
  return [...questions].sort((a, b) => {
    const bySort = Number(a?.sort_no ?? 0) - Number(b?.sort_no ?? 0)
    return bySort || Number(a?.question_id ?? 0) - Number(b?.question_id ?? 0)
  })
}

export function cellKey(studentId, questionId) {
  return `${studentId}:${questionId}`
}

export function buildCellMap(cells = []) {
  const result = new Map()
  for (const cell of cells || []) result.set(cellKey(cell.student_id, cell.question_id), cell)
  return result
}

export function studentIdentity(student) {
  return {
    name: student?.student_name || '姓名未登记',
    studentNo: student?.student_no || '学号未登记',
    userName: student?.user_name || '账号未登记',
    classLabel: student?.class_label || '班级未登记',
    seatNo: student?.seat_no
  }
}

export function cellTooltip(cell, question) {
  if (!cell) return `${question?.question_title || '题目'}：未做`
  const lines = [
    `第 ${cell.sort_no ?? question?.sort_no ?? '-'} 题 · ${cell.question_title || question?.question_title || '未命名题目'}`,
    `状态：${statusMeta(cell.status).label}`,
    `最好分：${displayValue(cell.best_score, '暂无')}`,
    `最近分：${displayValue(cell.latest_score, '暂无')}`,
    `提交次数：${Number(cell.submit_count || 0)}`,
    `最近练习：${formatDateTime(cell.last_practice_time)}`
  ]
  if (cell.total_case_count != null) {
    lines.push(`测试点：${Number(cell.passed_case_count || 0)}/${Number(cell.total_case_count)}`)
  }
  return lines.join('\n')
}

export function displayValue(value, fallback = '-') {
  return value === null || value === undefined || value === '' ? fallback : value
}

export function formatDateTime(value) {
  if (!value) return '暂无'
  return String(value).replace('T', ' ').slice(0, 19)
}

export function difficultyLabel(value) {
  if (value === 'SIMPLE') return '简单'
  if (value === 'HARD') return '困难'
  return '中等'
}

export function completionRate(summary) {
  const value = Number(summary?.completionRate)
  return Number.isFinite(value) ? Math.min(100, Math.max(0, value)) : 0
}

export function buildCompletionOption(charts = {}) {
  const completion = charts.completion || {}
  const data = [
    { name: '当前全部完成', value: Number(completion.allPassed || 0), itemStyle: { color: '#22c55e' } },
    { name: '部分完成', value: Number(completion.partial || 0), itemStyle: { color: '#f59e0b' } },
    { name: '未开始', value: Number(completion.notStarted || 0), itemStyle: { color: '#cbd5e1' } }
  ]
  return {
    tooltip: { trigger: 'item' },
    legend: { bottom: 0, icon: 'circle' },
    series: [{
      type: 'pie',
      radius: ['46%', '68%'],
      center: ['50%', '44%'],
      label: { formatter: '{b}\n{c} 人', color: '#475569' },
      data
    }]
  }
}

export function buildQuestionPassOption(questions = []) {
  const rows = orderQuestions(questions)
  return {
    grid: { left: 56, right: 32, top: 20, bottom: 24 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: params => {
        const row = rows[params[0]?.dataIndex]
        return row ? `${row.question_title}\n通过率：${Number(row.passRate || 0)}%\n通过 ${row.passed_student_count || 0} / 尝试 ${row.attempted_student_count || 0} 人` : ''
      }
    },
    xAxis: { type: 'value', min: 0, max: 100, axisLabel: { formatter: '{value}%' } },
    yAxis: { type: 'category', inverse: true, data: rows.map(row => `第${row.sort_no}题`) },
    series: [{
      type: 'bar',
      barMaxWidth: 18,
      data: rows.map(row => ({
        value: Number(row.passRate || 0),
        itemStyle: { color: Number(row.passRate || 0) < 60 ? '#f97316' : '#3b82f6', borderRadius: [0, 5, 5, 0] }
      })),
      label: { show: true, position: 'right', formatter: '{c}%' }
    }]
  }
}

export function buildBucketOption(charts = {}) {
  const rows = charts.studentCompletionBuckets || []
  return {
    grid: { left: 42, right: 24, top: 20, bottom: 42 },
    tooltip: { trigger: 'axis' },
    xAxis: { type: 'category', data: rows.map(row => row.label), axisLabel: { interval: 0, rotate: rows.length > 5 ? 20 : 0 } },
    yAxis: { type: 'value', minInterval: 1 },
    series: [{
      type: 'bar',
      barMaxWidth: 34,
      data: rows.map(row => Number(row.count || 0)),
      itemStyle: { color: '#6366f1', borderRadius: [5, 5, 0, 0] },
      label: { show: true, position: 'top' }
    }]
  }
}

export function buildKnowledgeOption(charts = {}) {
  const rows = (charts.knowledgePoints || []).slice(0, 10)
  return {
    grid: { left: 72, right: 34, top: 20, bottom: 24 },
    tooltip: {
      trigger: 'axis',
      formatter: params => {
        const row = rows[params[0]?.dataIndex]
        return row ? `${row.name}\n通过率：${Number(row.rate || 0)}%\n通过 ${row.passed || 0} / 尝试 ${row.attempted || 0} 题次` : ''
      }
    },
    xAxis: { type: 'value', min: 0, max: 100, axisLabel: { formatter: '{value}%' } },
    yAxis: { type: 'category', inverse: true, data: rows.map(row => row.name) },
    series: [{
      type: 'bar',
      barMaxWidth: 18,
      data: rows.map(row => ({
        value: Number(row.rate || 0),
        itemStyle: { color: Number(row.rate || 0) < 60 ? '#ef4444' : '#14b8a6', borderRadius: [0, 5, 5, 0] }
      })),
      label: { show: true, position: 'right', formatter: '{c}%' }
    }]
  }
}

export function fillTrendRows(rows = [], days = 14, today = new Date()) {
  const source = new Map((rows || []).map(row => [String(row.date), row]))
  const result = []
  for (let offset = days - 1; offset >= 0; offset--) {
    const date = new Date(today.getFullYear(), today.getMonth(), today.getDate() - offset)
    const key = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
    const row = source.get(key) || {}
    result.push({ date: key, submissions: Number(row.submissions || 0), passed: Number(row.passed || 0) })
  }
  return result
}

export function buildTrendOption(charts = {}, today = new Date()) {
  const rows = fillTrendRows(charts.submissionTrend || [], 14, today)
  return {
    grid: { left: 42, right: 24, top: 32, bottom: 44 },
    tooltip: { trigger: 'axis' },
    legend: { top: 0, icon: 'circle' },
    xAxis: { type: 'category', boundaryGap: false, data: rows.map(row => row.date.slice(5)) },
    yAxis: { type: 'value', minInterval: 1 },
    series: [
      { name: '正式提交', type: 'line', smooth: true, symbolSize: 6, data: rows.map(row => row.submissions), itemStyle: { color: '#3b82f6' }, areaStyle: { opacity: 0.08 } },
      { name: '通过提交', type: 'line', smooth: true, symbolSize: 6, data: rows.map(row => row.passed), itemStyle: { color: '#22c55e' } }
    ]
  }
}
