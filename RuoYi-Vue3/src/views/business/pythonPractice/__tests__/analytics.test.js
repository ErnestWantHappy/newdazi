import test from 'node:test'
import assert from 'node:assert/strict'
import {
  buildCellMap,
  buildCompletionOption,
  buildQuestionPassOption,
  cellTooltip,
  fillTrendRows,
  orderQuestions,
  studentIdentity,
  statusMeta
} from '../analytics.js'

test('题号按 sort_no 排序，缺失时回退 question_id', () => {
  const rows = orderQuestions([
    { question_id: 9, sort_no: 2 },
    { question_id: 2, sort_no: 1 },
    { question_id: 1 }
  ])
  assert.deepEqual(rows.map(row => row.question_id), [1, 2, 9])
})

test('五种学习状态有教师可读文案', () => {
  assert.equal(statusMeta('PASSED').label, '已通过')
  assert.equal(statusMeta('PASSED_BEFORE').label, '曾通过')
  assert.equal(statusMeta('FAILED').label, '未通过')
  assert.equal(statusMeta('NOT_STARTED').label, '未做')
  assert.equal(statusMeta('JUDGING').label, '判题中')
})

test('学生身份优先展示学号、账号、真实班级和当前拓展课座位号', () => {
  assert.deepEqual(studentIdentity({
    student_name: '张三',
    student_no: '07',
    user_name: '202607',
    class_label: '2024级3班',
    seat_no: 8
  }), {
    name: '张三',
    studentNo: '07',
    userName: '202607',
    classLabel: '2024级3班',
    seatNo: 8
  })
  assert.equal(studentIdentity({}).studentNo, '学号未登记')
})

test('学生题目单元格按学生和题目唯一索引', () => {
  const map = buildCellMap([{ student_id: 7, question_id: 3, status: 'PASSED' }])
  assert.equal(map.get('7:3').status, 'PASSED')
  assert.equal(map.get('7:4'), undefined)
})

test('题目标题悬浮提示包含分数、次数和测试点', () => {
  const text = cellTooltip({
    sort_no: 2,
    question_title: '循环求和',
    status: 'PASSED_BEFORE',
    best_score: 100,
    latest_score: 80,
    submit_count: 4,
    passed_case_count: 3,
    total_case_count: 4
  }, {})
  assert.match(text, /曾通过/)
  assert.match(text, /最好分：100/)
  assert.match(text, /提交次数：4/)
  assert.match(text, /测试点：3\/4/)
})

test('暂无提交时补齐最近 14 天，方便趋势图连续显示', () => {
  const rows = fillTrendRows([{ date: '2026-12-01', submissions: 5, passed: 3 }], 14, new Date(2026, 11, 2))
  assert.equal(rows.length, 14)
  assert.equal(rows.at(-2).submissions, 5)
  assert.equal(rows.at(-1).date, '2026-12-02')
})

test('完成率环形图使用最近一次通过口径', () => {
  const option = buildCompletionOption({ completion: { allPassed: 3, partial: 2, notStarted: 1 } })
  assert.deepEqual(option.series[0].data.map(row => row.value), [3, 2, 1])
})

test('每题通过率按题号顺序输出，低通过率用暖色', () => {
  const option = buildQuestionPassOption([
    { sort_no: 2, question_title: '第二题', passRate: 40 },
    { sort_no: 1, question_title: '第一题', passRate: 90 }
  ])
  assert.deepEqual(option.yAxis.data, ['第1题', '第2题'])
  assert.deepEqual(option.series[0].data.map(row => row.value), [90, 40])
  assert.equal(option.series[0].data[1].itemStyle.color, '#f97316')
})
