<template>
  <el-drawer
    :model-value="modelValue"
    :title="drawerTitle"
    size="92%"
    append-to-body
    class="python-analytics-drawer"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="analytics-page">
      <template v-if="data && data.summary">
        <section class="analytics-hero">
          <div>
            <h3>{{ title }}</h3>
            <p>
              <span>{{ scopeLabel }}</span>
              <span>{{ selectedClassLabel || data.plan?.classLabel || '目标班级待选择' }}</span>
              <span>{{ data.plan?.questionCount || questions.length }} 道题</span>
              <span>第 {{ data.plan?.versionNo || '-' }} 版</span>
            </p>
          </div>
          <el-tag type="success" effect="plain">数据只统计正式提交，样例运行不计入</el-tag>
        </section>

        <section class="summary-grid">
          <div><b>{{ summary.targetStudents }}</b><span>目标学生</span></div>
          <div><b>{{ summary.startedStudents }}</b><span>已开始</span></div>
          <div><b>{{ summary.latestCompletedStudents ?? summary.completedStudents }}</b><span>当前全部完成</span></div>
          <div><b>{{ summary.everCompletedStudents ?? 0 }}</b><span>曾经全部完成</span></div>
          <div><b>{{ completionRate(summary) }}%</b><span>当前完成率</span></div>
          <div><b>{{ summary.totalSubmissions }}</b><span>正式提交次数</span></div>
          <div><b>{{ summary.averagePassedQuestions ?? 0 }}</b><span>人均通过题数</span></div>
        </section>

        <section class="chart-grid">
          <article class="chart-card">
            <h4>学生完成状态</h4>
            <insight-chart :option="completionOption" :height="250" label="学生完成状态环形图" />
          </article>
          <article class="chart-card">
            <h4>每题通过率</h4>
            <insight-chart :option="questionPassOption" :height="250" label="每题通过率柱状图" />
          </article>
          <article class="chart-card">
            <h4>学生完成题数分布</h4>
            <insight-chart :option="bucketOption" :height="250" label="学生完成题数分布柱状图" />
          </article>
          <article class="chart-card">
            <h4>知识点通过率 <small>按题目次数统计</small></h4>
            <insight-chart :option="knowledgeOption" :height="250" label="知识点通过率柱状图" />
          </article>
          <article class="chart-card chart-card--wide">
            <h4>近 14 天提交与通过趋势</h4>
            <insight-chart :option="trendOption" :height="260" label="近十四天提交与通过趋势折线图" />
          </article>
        </section>

        <el-tabs v-model="activeTab" class="analytics-tabs">
          <el-tab-pane label="学生 × 题目矩阵" name="matrix">
            <div class="matrix-tip">点击学生或题目格查看个人明细；横向滚动时学生身份固定在最左侧。</div>
            <el-table
              v-if="students.length"
              :data="students"
              row-key="student_id"
              border
              size="small"
              max-height="520"
              class="matrix-table"
              @row-click="openStudent"
            >
              <el-table-column label="学生" width="230" fixed="left">
                <template #default="{ row }">
                  <div class="student-identity">
                    <b>{{ row.student_no || '学号未登记' }} · {{ row.student_name || '姓名未登记' }}</b>
                    <span>{{ row.user_name || '账号未登记' }} · {{ row.class_label || '班级未登记' }}</span>
                    <span v-if="row.seat_no != null" class="seat">拓展课座位号 {{ row.seat_no }}</span>
                  </div>
                </template>
              </el-table-column>
              <el-table-column
                v-for="question in questions"
                :key="question.question_id"
                :label="`第${question.sort_no}题`"
                width="64"
                align="center"
              >
                <template #default="{ row }">
                  <el-tooltip :content="cellTooltip(cellMap.get(cellKey(row.student_id, question.question_id)), question)" placement="top">
                    <button
                      type="button"
                      class="status-cell"
                      :class="`is-${statusMeta(cellMap.get(cellKey(row.student_id, question.question_id))?.status).tone}`"
                      @click.stop="openStudent(row, question)"
                    >
                      {{ statusMeta(cellMap.get(cellKey(row.student_id, question.question_id))?.status).symbol }}
                    </button>
                  </el-tooltip>
                </template>
              </el-table-column>
              <el-table-column label="完成题数" width="90" align="center" fixed="right">
                <template #default="{ row }">{{ row.latest_completed_count }}/{{ row.question_count }}</template>
              </el-table-column>
            </el-table>
            <el-empty v-else description="该班还没有可统计的学生" />
          </el-tab-pane>

          <el-tab-pane label="学生明细" name="students">
            <el-table :data="students" row-key="student_id" @row-click="openStudent">
              <el-table-column label="学生" min-width="190">
                <template #default="{ row }">
                  <b>{{ row.student_no || '学号未登记' }} · {{ row.student_name || '姓名未登记' }}</b>
                  <div class="row-sub">{{ row.user_name || '账号未登记' }} · {{ row.class_label || '班级未登记' }}</div>
                </template>
              </el-table-column>
              <el-table-column v-if="isExtension" label="座位号" width="86" align="center">
                <template #default="{ row }">{{ row.seat_no ?? '未登记' }}</template>
              </el-table-column>
              <el-table-column label="当前完成" width="100" align="center">
                <template #default="{ row }">{{ row.latest_completed_count }}/{{ row.question_count }}</template>
              </el-table-column>
              <el-table-column label="曾经完成" width="96" align="center">
                <template #default="{ row }">{{ row.completed_count }}/{{ row.question_count }}</template>
              </el-table-column>
              <el-table-column prop="attempted_count" label="已尝试" width="86" align="center" />
              <el-table-column prop="submit_count" label="提交次数" width="90" align="center" />
              <el-table-column label="最近练习" min-width="160">
                <template #default="{ row }">{{ formatDateTime(row.last_practice_time) }}</template>
              </el-table-column>
              <el-table-column label="操作" width="90" fixed="right">
                <template #default="{ row }"><el-button link type="primary" @click.stop="openStudent(row)">看明细</el-button></template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="薄弱题目" name="questions">
            <div class="weak-grid">
              <article v-for="question in weakestQuestions" :key="question.question_id" class="weak-card">
                <header>
                  <b>第{{ question.sort_no }}题 · {{ question.question_title }}</b>
                  <el-tag :type="Number(question.passRate) < 40 ? 'danger' : 'warning'" size="small">{{ question.passRate }}% 通过</el-tag>
                </header>
                <p>{{ question.knowledge_points || '未分类' }} · {{ difficultyLabel(question.difficulty) }}</p>
                <el-progress :percentage="Number(question.passRate || 0)" :stroke-width="8" :show-text="false" />
                <div class="weak-meta">
                  <span>尝试 {{ question.attempted_student_count }}/{{ question.target_student_count }} 人</span>
                  <span>通过 {{ question.passed_student_count }} 人</span>
                  <span>提交 {{ question.submit_count }} 次</span>
                  <span v-if="question.common_failure_label">常见问题：{{ question.common_failure_label }}</span>
                </div>
              </article>
            </div>
            <el-empty v-if="!weakestQuestions.length" description="暂无题目统计" />
          </el-tab-pane>
        </el-tabs>
      </template>
      <el-empty v-else-if="!loading" description="暂无学情数据" />
    </div>

    <el-drawer v-model="detailVisible" :title="detailTitle" size="62%" append-to-body>
      <div v-loading="detailLoading" class="student-detail">
        <template v-if="detailData.student">
          <section class="detail-identity">
            <div>
              <h3>{{ detailData.student.student_no || '学号未登记' }} · {{ detailData.student.student_name }}</h3>
              <p>{{ detailData.student.user_name || '账号未登记' }} · {{ detailData.student.class_label || '班级未登记' }}</p>
              <el-tag v-if="detailData.student.seat_no != null" type="success" effect="plain">拓展课座位号 {{ detailData.student.seat_no }}</el-tag>
            </div>
            <div class="detail-stats">
              <span><b>{{ detailData.student.latest_completed_count }}</b> 当前完成</span>
              <span><b>{{ detailData.student.completed_count }}</b> 曾经完成</span>
              <span><b>{{ detailData.student.submit_count }}</b> 提交</span>
            </div>
          </section>
          <article v-for="cell in detailCells" :key="cell.question_id" class="detail-question">
            <header>
              <div>
                <b>第{{ cell.sort_no }}题 · {{ cell.question_title }}</b>
                <p>{{ cell.knowledge_points || '未分类' }} · {{ difficultyLabel(cell.difficulty) }}</p>
              </div>
              <el-tag :type="tagType(statusMeta(cell.status).tone)">{{ statusMeta(cell.status).label }}</el-tag>
            </header>
            <div class="detail-metrics">
              <span>最好分 {{ displayValue(cell.best_score) }}</span>
              <span>最近分 {{ displayValue(cell.latest_score) }}</span>
              <span>提交 {{ cell.submit_count || 0 }} 次</span>
              <span v-if="cell.total_case_count != null">测试点 {{ cell.passed_case_count || 0 }}/{{ cell.total_case_count }}</span>
              <span>最近 {{ formatDateTime(cell.last_practice_time) }}</span>
            </div>
            <div v-if="cell.recent_submissions?.length" class="recent-submissions">
              <span class="recent-label">最近提交</span>
              <el-tag v-for="item in cell.recent_submissions" :key="item.submission_id" size="small" effect="plain">
                {{ formatDateTime(item.submitted_at) }} · {{ item.status_message || item.status_code }} · {{ displayValue(item.score) }} 分
              </el-tag>
            </div>
            <p v-else class="recent-empty">暂无正式提交记录。</p>
          </article>
        </template>
      </div>
    </el-drawer>
  </el-drawer>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import InsightChart from '@/views/business/teacher/components/InsightChart.vue'
import { getTeacherAnalyticsStudent } from '@/api/business/pythonPractice'
import {
  buildBucketOption,
  buildCellMap,
  buildCompletionOption,
  buildKnowledgeOption,
  buildQuestionPassOption,
  buildTrendOption,
  cellKey,
  cellTooltip,
  completionRate,
  difficultyLabel,
  displayValue,
  formatDateTime,
  orderQuestions,
  statusMeta
} from '../analytics.js'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  data: { type: Object, default: () => ({}) },
  loading: { type: Boolean, default: false },
  title: { type: String, default: 'Python 学情分析' },
  selectedClassLabel: { type: String, default: '' },
  queryContext: { type: Object, default: () => ({}) }
})
const emit = defineEmits(['update:modelValue'])

const activeTab = ref('matrix')
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailData = ref({})
const detailStudent = ref(null)

const summary = computed(() => props.data?.summary || {})
const questions = computed(() => orderQuestions(props.data?.questions || []))
const students = computed(() => props.data?.students || [])
const cellMap = computed(() => buildCellMap(props.data?.cells || []))
const isExtension = computed(() => props.data?.plan?.planScope === 'extension' || props.data?.plan?.planScope === 'legacy')
const scopeLabel = computed(() => isExtension.value ? `拓展班 · ${props.data?.plan?.extensionClassName || '未命名'}` : '普通班级题单')
const drawerTitle = computed(() => `Python 学情分析 · ${props.title || props.data?.plan?.planName || '题单'}`)
const detailTitle = computed(() => detailStudent.value ? `${detailStudent.value.student_name} · Python 学情明细` : '学生 Python 学情明细')
const detailCells = computed(() => orderQuestions(detailData.value?.questions || []).map(question => {
  return (detailData.value.cells || []).find(cell => Number(cell.question_id) === Number(question.question_id)) || {
    ...question,
    status: 'NOT_STARTED',
    submit_count: 0
  }
}))
const weakestQuestions = computed(() => [...questions.value].sort((a, b) => Number(a.passRate || 0) - Number(b.passRate || 0)))

const completionOption = computed(() => buildCompletionOption(props.data?.charts || {}))
const questionPassOption = computed(() => buildQuestionPassOption(questions.value))
const bucketOption = computed(() => buildBucketOption(props.data?.charts || {}))
const knowledgeOption = computed(() => buildKnowledgeOption(props.data?.charts || {}))
const trendOption = computed(() => buildTrendOption(props.data?.charts || {}))

function tagType(tone) {
  return ['success', 'warning', 'danger', 'primary', 'info'].includes(tone) ? tone : 'info'
}

async function openStudent(row, question) {
  if (!row || !props.queryContext?.planVersionId) return
  detailStudent.value = row
  detailVisible.value = true
  detailLoading.value = true
  detailData.value = {}
  try {
    const response = await getTeacherAnalyticsStudent({
      planVersionId: props.queryContext.planVersionId,
      entryYear: props.queryContext.entryYear,
      classCode: props.queryContext.classCode,
      studentId: row.student_id
    })
    detailData.value = response.data || {}
    if (question?.question_id) {
      const cell = detailCells.value.find(item => Number(item.question_id) === Number(question.question_id))
      if (cell) activeTab.value = 'matrix'
    }
  } catch (error) {
    ElMessage.error(error?.message || '学生明细加载失败')
  } finally {
    detailLoading.value = false
  }
}
</script>

<style scoped>
.analytics-page{min-height:100%;color:#1f2937}
.analytics-hero{display:flex;flex-wrap:wrap;align-items:flex-start;justify-content:space-between;gap:14px;padding:16px 18px;border:1px solid #dbe5f1;border-radius:12px;background:linear-gradient(135deg,#f8fbff,#eef5ff)}
.analytics-hero h3{margin:0;font-size:20px}
.analytics-hero p{display:flex;flex-wrap:wrap;gap:8px 16px;margin:8px 0 0;color:#64748b;font-size:13px}
.summary-grid{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:10px;margin:14px 0}
.summary-grid>div{padding:14px 12px;border:1px solid #e5eaf1;border-radius:10px;background:#fff}
.summary-grid b,.summary-grid span{display:block}
.summary-grid b{font-size:23px;color:#1f5fbf}
.summary-grid span{margin-top:5px;color:#7b8798;font-size:12px}
.chart-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}
.chart-card{padding:12px 14px 6px;border:1px solid #e5eaf1;border-radius:10px;background:#fff}
.chart-card--wide{grid-column:1/-1}
.chart-card h4{margin:0 0 4px;font-size:14px;color:#334155}
.chart-card h4 small{font-weight:400;color:#94a3b8}
.analytics-tabs{margin-top:16px}
.matrix-tip{margin:2px 0 8px;color:#7b8798;font-size:12px}
.student-identity{line-height:1.35}
.student-identity b,.student-identity span{display:block}
.student-identity span{margin-top:2px;color:#7b8798;font-size:12px}
.student-identity .seat{color:#0f766e}
.status-cell{display:inline-grid;place-items:center;width:28px;height:28px;padding:0;border:0;border-radius:50%;font-weight:800;cursor:pointer}
.status-cell.is-success{background:#dcfce7;color:#15803d}
.status-cell.is-warning{background:#fef3c7;color:#b45309}
.status-cell.is-danger{background:#fee2e2;color:#b91c1c}
.status-cell.is-info{background:#f1f5f9;color:#94a3b8}
.status-cell.is-primary{background:#dbeafe;color:#1d4ed8}
.row-sub{margin-top:3px;color:#8a94a3;font-size:12px}
.weak-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}
.weak-card{padding:14px;border:1px solid #e5eaf1;border-radius:10px;background:#fff}
.weak-card header{display:flex;align-items:flex-start;justify-content:space-between;gap:10px}
.weak-card p{margin:6px 0 10px;color:#7b8798;font-size:12px}
.weak-meta{display:flex;flex-wrap:wrap;gap:6px 14px;margin-top:9px;color:#64748b;font-size:12px}
.student-detail{padding-bottom:20px}
.detail-identity{display:flex;flex-wrap:wrap;justify-content:space-between;gap:14px;padding:16px;border:1px solid #dbe5f1;border-radius:12px;background:#f8fbff}
.detail-identity h3{margin:0;font-size:20px}
.detail-identity p{margin:5px 0 8px;color:#64748b}
.detail-stats{display:flex;gap:20px;align-items:center}
.detail-stats span{display:flex;flex-direction:column;align-items:center;color:#7b8798;font-size:12px}
.detail-stats b{font-size:23px;color:#1f5fbf}
.detail-question{margin-top:12px;padding:14px 16px;border:1px solid #e5eaf1;border-radius:10px;background:#fff}
.detail-question header{display:flex;justify-content:space-between;align-items:flex-start;gap:10px}
.detail-question header p{margin:4px 0 0;color:#7b8798;font-size:12px}
.detail-metrics{display:flex;flex-wrap:wrap;gap:8px 18px;margin-top:10px;color:#475569;font-size:13px}
.recent-submissions{display:flex;flex-wrap:wrap;gap:7px;align-items:center;margin-top:10px;padding-top:10px;border-top:1px dashed #e2e8f0}
.recent-label{color:#7b8798;font-size:12px}
.recent-empty{margin:10px 0 0;color:#94a3b8;font-size:12px}
@media(max-width:1100px){.summary-grid{grid-template-columns:repeat(4,minmax(0,1fr))}}
@media(max-width:760px){.summary-grid{grid-template-columns:repeat(2,minmax(0,1fr))}.chart-grid,.weak-grid{grid-template-columns:1fr}.chart-card--wide{grid-column:auto}.detail-stats{width:100%;justify-content:space-between}.analytics-hero{padding:12px}.weak-card header{flex-direction:column}}
</style>
