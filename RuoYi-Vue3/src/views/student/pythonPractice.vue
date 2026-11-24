<template>
  <div ref="workspace" class="oj-page">
    <header class="oj-header">
      <div class="header-left">
        <el-button text class="list-button" @click="listVisible = true">{{ practiceSpace === 'extension' ? 'Python 拓展练习' : '题目列表' }}</el-button>
        <span class="header-divider">/</span>
        <strong>{{ questionTitle }}</strong>
      </div>
      <div v-if="currentPlanQuestions.length" class="question-navigation">
        <el-button size="small" :disabled="currentPlanIndex <= 0 || questionLoading" @click="goRelative(-1)">上一题</el-button>
        <span>第 {{ currentPlanIndex + 1 }} / {{ currentPlanQuestions.length }} 题</span>
        <el-button size="small" :disabled="currentPlanIndex < 0 || currentPlanIndex >= currentPlanQuestions.length - 1 || questionLoading" @click="goRelative(1)">下一题</el-button>
      </div>
      <div class="header-actions">
        <el-tag type="success" effect="plain">已完成 {{ passedCount }}/{{ questions.length }}</el-tag>
        <el-button text @click="toggleFullscreen">{{ fullscreen ? '退出全屏' : '全屏' }}</el-button>
        <el-button text @click="$router.push(practiceSpace === 'extension' ? '/student/extension' : '/student/index')">返回首页</el-button>
      </div>
    </header>

    <el-alert v-if="pageError" type="error" :closable="false" class="page-alert">
      <template #default>{{ pageError }}<el-button text type="primary" @click="loadOverview">重试</el-button></template>
    </el-alert>

    <!-- 判题结果悬浮弹窗提醒（支持全屏内展示、自动消失、悬停暂停） -->
    <transition name="judge-popup-transition">
      <div
        v-if="judgePopup"
        :key="judgePopup.key"
        class="judge-result-popup"
        :class="[`is-${judgePopup.tone}`, { 'is-paused': judgePopupPaused }]"
        role="status"
        aria-live="polite"
        @mouseenter="pauseJudgePopup"
        @mouseleave="resumeJudgePopup"
      >
        <div class="judge-popup-main">
          <div class="judge-popup-icon" aria-hidden="true">
            <!-- 通过：动态勋章打勾 + 闪星图标 -->
            <svg v-if="judgePopup.tone === 'success'" viewBox="0 0 56 56" fill="none">
              <circle cx="28" cy="28" r="24" fill="url(#judgeSuccessGrad)" />
              <circle cx="28" cy="28" r="21" stroke="rgba(255,255,255,0.45)" stroke-width="1.5" stroke-dasharray="4 3" />
              <path class="judge-svg-check" d="M18.5 28.5L25 35L38.5 21.5" stroke="#fff" stroke-width="4.2" stroke-linecap="round" stroke-linejoin="round" />
              <path class="judge-svg-spark" d="M44 10L45.2 13.3L48.5 14.5L45.2 15.7L44 19L42.8 15.7L39.5 14.5L42.8 13.3L44 10Z" fill="#fde047" />
              <defs>
                <linearGradient id="judgeSuccessGrad" x1="8" y1="6" x2="48" y2="50" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#22c55e" />
                  <stop offset="1" stop-color="#15803d" />
                </linearGradient>
              </defs>
            </svg>
            <!-- 部分通过：琥珀闪电星标图标 -->
            <svg v-else-if="judgePopup.tone === 'partial'" viewBox="0 0 56 56" fill="none">
              <circle cx="28" cy="28" r="24" fill="url(#judgePartialGrad)" />
              <circle cx="28" cy="28" r="21" stroke="rgba(255,255,255,0.4)" stroke-width="1.5" />
              <path d="M30.5 15L19 30H27.5L25.5 41L37 26H28.5L30.5 15Z" fill="#fff" stroke="#fff" stroke-width="1.5" stroke-linejoin="round" />
              <defs>
                <linearGradient id="judgePartialGrad" x1="8" y1="6" x2="48" y2="50" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#f59e0b" />
                  <stop offset="1" stop-color="#d97706" />
                </linearGradient>
              </defs>
            </svg>
            <!-- 错误 / 未通过：醒目珊瑚红叉号告警图标 -->
            <svg v-else viewBox="0 0 56 56" fill="none">
              <circle cx="28" cy="28" r="24" fill="url(#judgeErrorGrad)" />
              <circle cx="28" cy="28" r="21" stroke="rgba(255,255,255,0.38)" stroke-width="1.5" />
              <path class="judge-svg-cross" d="M20.5 20.5L35.5 35.5M35.5 20.5L20.5 35.5" stroke="#fff" stroke-width="4.2" stroke-linecap="round" />
              <defs>
                <linearGradient id="judgeErrorGrad" x1="8" y1="6" x2="48" y2="50" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#f43f5e" />
                  <stop offset="1" stop-color="#be123c" />
                </linearGradient>
              </defs>
            </svg>
          </div>

          <div class="judge-popup-body">
            <div class="judge-popup-title-row">
              <strong class="judge-popup-title">{{ judgePopup.title }}</strong>
              <span v-if="judgePopup.badge" class="judge-popup-badge">{{ judgePopup.badge }}</span>
            </div>
            <p class="judge-popup-desc">{{ judgePopup.subtitle }}</p>
            <p v-if="judgePopup.detail" class="judge-popup-detail">{{ judgePopup.detail }}</p>
          </div>

          <div class="judge-popup-actions">
            <el-button
              v-if="judgePopup.showNext && hasNextPlanQuestion"
              type="success"
              size="small"
              round
              class="judge-next-btn"
              @click="goNextFromPopup"
            >
              下一题 →
            </el-button>
            <button type="button" class="judge-popup-close" title="关闭提示" aria-label="关闭提示" @click="closeJudgePopup">×</button>
          </div>
        </div>
        <div class="judge-popup-progress">
          <span class="judge-popup-progress-bar" :style="{ animationDuration: `${judgePopup.durationMs}ms` }" />
        </div>
      </div>
    </transition>

    <div v-if="current" v-loading="questionLoading" class="oj-workspace">
      <!-- 数据分析实验题专属模式 -->
      <data-lab-experiment
        :key="keyOf(current)"
        v-if="isDataLab"
        :question="current"
        :source-type="current.source_type"
        :source-id="current.source_id"
        @submitted="onDataLabSubmitted"
      />
      <splitpanes v-else class="main-split" @resized="refreshEditor">
        <pane :size="50" :min-size="28">
          <section class="statement-pane">
            <div class="statement-scroll">
              <div class="problem-heading">
                <h1>{{ questionTitle }}</h1>
                <div class="problem-meta">
                  <el-tag v-if="current.difficulty" size="small" :type="difficultyType(current.difficulty)">{{ difficultyLabel(current.difficulty) }}</el-tag>
                  <el-tag v-for="tag in knowledgeTags" :key="tag" size="small" effect="plain">{{ tag }}</el-tag>
                  <span>时间限制：{{ current.time_limit_seconds || 2 }}s</span>
                  <span>内存限制：{{ formatMemory(current.memory_limit_kb) }}</span>
                </div>
              </div>

              <statement-block title="题目描述" :content="current.question_content" />
              <statement-block title="输入格式" :content="current.input_description || (current.no_input === '1' ? '本题没有输入。' : '')" />
              <statement-block title="输出格式" :content="current.output_description" />
              <statement-block v-if="current.constraints_text" title="数据范围" :content="current.constraints_text" />

              <section v-if="current.publicCases?.length" class="statement-section">
                <h2>样例</h2>
                <div v-for="(item, index) in current.publicCases" :key="item.snapshot_case_id" class="sample-card">
                  <div class="sample-title">样例 {{ index + 1 }}</div>
                  <div class="sample-grid">
                    <div><div class="sample-label">输入</div><pre>{{ item.input_text || '（无输入）' }}</pre></div>
                    <div><div class="sample-label">输出</div><pre>{{ item.expected_output }}</pre></div>
                  </div>
                </div>
              </section>
              <statement-block v-if="current.sample_explanation" title="样例解释" :content="current.sample_explanation" />
              <statement-block v-if="current.notes_text" title="提示" :content="current.notes_text" />
            </div>
          </section>
        </pane>

        <pane :size="50" :min-size="30">
          <splitpanes horizontal class="right-split" @resized="refreshEditor">
            <pane :size="62" :min-size="32">
              <section class="code-pane">
                <div class="pane-toolbar">
                  <div><span class="pane-title">&lt;/&gt; 代码</span><span class="draft-state">{{ draftState }}</span></div>
                  <div class="toolbar-actions">
                    <el-button text @click="darkTheme = !darkTheme">{{ darkTheme ? '浅色' : '深色' }}</el-button>
                    <el-select model-value="Python 3" size="small" class="language-select" disabled><el-option label="Python 3" value="Python 3" /></el-select>
                    <el-button :loading="running" :disabled="isJudging" @click="runSamples">运行样例</el-button>
                    <el-button type="primary" :loading="submitting" :disabled="isJudging" @click="submit">提交</el-button>
                  </div>
                </div>
                <div v-if="isJudging" class="judge-status-bar">
                  <span class="judge-pulse" />{{ pendingLabel }}，请稍候，不需要重复点击
                </div>
                <div ref="editorElement" class="code-editor" :class="{ 'with-judge-status': isJudging }" />
              </section>
            </pane>
            <pane :size="38" :min-size="24">
              <section class="console-pane">
                <el-tabs v-model="consoleTab" class="console-tabs">
                  <el-tab-pane label="运行" name="custom">
                    <!-- 与学生做题页同一个终端：先运行，程序问什么就填什么，不用预先想好全部输入 -->
                    <python-terminal
                      class="practice-terminal"
                      :code="sourceCode"
                      :server-run="runOnServer"
                      note="运行只用于调试，不计分；提交后才会写入成绩和提交记录。"
                    />
                  </el-tab-pane>
                  <el-tab-pane label="样例结果" name="samples">
                    <case-results :result="latestRun" empty-text="运行样例后，在这里查看期望输出与实际输出。" />
                  </el-tab-pane>
                  <el-tab-pane label="判题结果" name="judge">
                    <case-results :result="latestSubmit" empty-text="正式提交后，在这里查看各测试点状态。" />
                  </el-tab-pane>
                  <el-tab-pane label="提交记录" name="history">
                    <el-table :data="history" size="small" height="210" @row-click="showHistoryResult">
                      <el-table-column prop="submitted_at" label="时间" min-width="150" />
                      <el-table-column prop="submit_type" label="类型" width="105"><template #default="scope">{{ submitTypeLabel(scope.row.submit_type) }}</template></el-table-column>
                      <el-table-column prop="status_message" label="状态" min-width="100" />
                      <el-table-column prop="score" label="得分" width="68"><template #default="scope">{{ scope.row.score ?? '-' }}</template></el-table-column>
                    </el-table>
                  </el-tab-pane>
                </el-tabs>
              </section>
            </pane>
          </splitpanes>
        </pane>
      </splitpanes>
    </div>
    <el-empty v-else v-loading="overviewLoading" class="empty-state" description="暂无可练习的 Python 题目" />

    <el-drawer v-model="listVisible" title="我的 Python 题单" size="360px">
      <div class="filter-row"><el-radio-group v-model="filter" size="small"><el-radio-button label="ALL">全部</el-radio-button><el-radio-button label="TODO">未完成</el-radio-button><el-radio-button label="DONE">已完成</el-radio-button><el-radio-button label="WRONG">错题</el-radio-button></el-radio-group></div>
      <div v-for="section in sections" :key="section.key" class="question-section">
        <div class="section-label">{{ section.label }}</div>
        <button v-for="item in section.items" :key="keyOf(item)" class="question-item" :class="{ active: activeKey === keyOf(item) }" @click="selectQuestion(item); listVisible = false">
          <span><b>{{ item.sort_no }}.</b> <el-tag v-if="item.practical_mode === 'DATA_LAB'" size="small" type="warning" style="margin-right: 4px;">实验</el-tag>{{ titleOf(item) }}</span><small :class="statusClass(item)">{{ statusOf(item) }}</small>
        </button>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router'
const route = useRoute()
const practiceSpace = computed(() => route.query.space === 'extension' ? 'extension' : 'regular')
import { autocompletion, completeFromList } from '@codemirror/autocomplete'
import { defaultKeymap, history as cmHistory, historyKeymap, indentWithTab } from '@codemirror/commands'
import { python } from '@codemirror/lang-python'
import { bracketMatching, defaultHighlightStyle, indentOnInput, syntaxHighlighting } from '@codemirror/language'
import { Compartment, EditorState } from '@codemirror/state'
import { oneDark } from '@codemirror/theme-one-dark'
import { EditorView, keymap, lineNumbers } from '@codemirror/view'
import { computed, defineComponent, h, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Pane, Splitpanes } from 'splitpanes'
import 'splitpanes/dist/splitpanes.css'
import { getStudentPracticeOverview, getStudentPracticeQuestion, saveStudentPracticeDraft, submitStudentPractice, runStudentPractice } from '@/api/business/pythonPractice'
import DataLabExperiment from '@/components/DataLabExperiment/index.vue'
import PythonTerminal from '@/components/PythonRunner/PythonTerminal.vue'

const StatementBlock = defineComponent({
  props: { title: String, content: String },
  setup(props) { return () => props.content ? h('section', { class: 'statement-section' }, [h('h2', props.title), h('div', { class: 'statement-text' }, props.content)]) : null }
})

const CaseResults = defineComponent({
  props: { result: Object, emptyText: String },
  setup(props) {
    return () => {
      if (!props.result) return h('div', { class: 'result-empty' }, props.emptyText)
      const cases = props.result.caseResults || []
      return h('div', { class: 'result-panel' }, [
        h('div', { class: ['result-summary', statusClassName(props.result.status_code)] }, resultTitle(props.result)),
        cases.length ? h('div', { class: 'case-grid' }, cases.map((item, index) => h('div', { class: ['case-card', statusClassName(item.status_code)] }, [
          h('div', { class: 'case-head' }, [h('strong', item.case_name || `测试点 ${index + 1}`), h('span', statusLabel(item.status_code))]),
          h('div', { class: 'case-metrics' }, `${item.time_seconds ?? '-'}s · ${item.memory_kb ?? '-'}KB`),
          item.is_public === '1' && item.expected_output != null ? h('div', { class: 'case-compare' }, [h('div', [h('label', '期望输出'), h('pre', item.expected_output)]), h('div', [h('label', '实际输出'), h('pre', item.output_text || '（无输出）')])]) : null,
          item.error_summary ? h('pre', { class: 'case-error' }, item.error_summary) : null
        ]))) : h('div', { class: 'result-empty' }, '判题结果正在生成，请稍候。')
      ])
    }
  }
})

const workspace = ref(null); const questions = ref([]); const current = ref(null); const sourceCode = ref(''); const history = ref([]); const activeKey = ref(''); const filter = ref('ALL'); const saving = ref(false); const running = ref(false); const submitting = ref(false); const overviewLoading = ref(false); const questionLoading = ref(false); const pageError = ref(''); const questionError = ref(''); const draftState = ref('草稿未保存'); const editorElement = ref(null); const listVisible = ref(false); const consoleTab = ref('custom'); const darkTheme = ref(false); const fullscreen = ref(false); const selectedHistory = ref(null); let editorView; let pollTimer; let pollAttempts = 0; let savePromise = Promise.resolve(); let selectionPending = false
let overviewGeneration = 0
const themeCompartment = new Compartment()
const isDataLab = computed(() => current.value?.practical_mode === 'DATA_LAB')
function isComplete(item) { return item.practical_mode === 'DATA_LAB' ? item.progress?.completed_flag === '1' : item.progress?.passed_flag === '1' }
const passedCount = computed(() => questions.value.filter(isComplete).length)
const questionTitle = computed(() => current.value ? titleOf(current.value) : (practiceSpace.value === 'extension' ? 'Python 拓展练习' : 'Python 练习'))
const knowledgeTags = computed(() => String(current.value?.knowledge_points || '').split(/[,，]/).map(item => item.trim()).filter(Boolean))
const filteredQuestions = computed(() => questions.value.filter(item => { const progress = item.progress; if (filter.value === 'DONE') return isComplete(item); if (filter.value === 'WRONG') return progress && progress.passed_flag !== '1' && progress.submit_count > 0 && progress.pending_grading !== '1'; if (filter.value === 'TODO') return !isComplete(item); return true }))
const sections = computed(() => {
  const groups = new Map()
  filteredQuestions.value.forEach(item => {
    const key = String(item.source_id)
    if (!groups.has(key)) groups.set(key, { key, label: item.plan_name || 'Python 练习题单', items: [] })
    groups.get(key).items.push(item)
  })
  return [...groups.values()]
})
const latestRun = computed(() => selectedHistory.value?.submit_type === 'RUN' ? selectedHistory.value : history.value.find(item => item.submit_type === 'RUN'))
const latestSubmit = computed(() => selectedHistory.value?.submit_type === 'SUBMIT' ? selectedHistory.value : history.value.find(item => item.submit_type === 'SUBMIT'))
const currentPlanQuestions = computed(() => {
  if (!current.value) return []
  return questions.value.filter(item => String(item.source_type) === String(current.value.source_type) && String(item.source_id) === String(current.value.source_id))
})
const currentPlanIndex = computed(() => currentPlanQuestions.value.findIndex(item => keyOf(item) === activeKey.value))
const hasNextPlanQuestion = computed(() => currentPlanIndex.value >= 0 && currentPlanIndex.value < currentPlanQuestions.value.length - 1)
const judgePopup = ref(null)
const judgePopupPaused = ref(false)
let judgePopupTimer = null
let judgePopupRemainingMs = 0
let judgePopupStartedAt = 0
let lastNotifiedSubmissionKey = ''
const pendingSubmission = computed(() => {
  const newest = selectedHistory.value?.submission_id === history.value[0]?.submission_id
    ? selectedHistory.value
    : history.value[0] || selectedHistory.value
  return newest && (newest.status_code === 'WAITING' || newest.status_code === 'JUDGING') ? newest : null
})
const isJudging = computed(() => Boolean(pendingSubmission.value))
const pendingLabel = computed(() => pendingSubmission.value?.status_code === 'JUDGING' ? '正在判题' : '正在排队')

function keyOf(item) { return `${item.source_type}-${item.source_id}-${item.question_id}` }
function titleOf(item) { return item.question_title || String(item.question_content || '').split(/\r?\n/)[0].replace(/^#+\s*/, '') || `Python 题目 ${item.question_id}` }
function statusOf(item) { if (item.practical_mode === 'DATA_LAB' && isComplete(item)) return item.progress.pending_grading === '1' ? '已提交，待批改' : `已评分 ${item.progress.best_score}分`; if (item.progress?.passed_flag === '1') return '已通过'; if (item.progress?.submit_count) return '待改进'; return '未开始' }
function statusClass(item) { return isComplete(item) ? 'accepted' : item.progress?.submit_count ? 'failed' : '' }
function statusClassName(status) { return String(status || '').toLowerCase().replaceAll('_', '-') }
function statusLabel(status) { return ({ ACCEPTED: '通过', PARTIAL: '部分通过', WRONG_ANSWER: '答案错误', SYNTAX_ERROR: '语法错误', RUNTIME_ERROR: '运行时错误', TIME_LIMIT: '运行超时', MEMORY_LIMIT: '内存超限', WAITING: '等待中', JUDGING: '判题中', SERVICE_ERROR: '服务异常', SERVICE_BUSY: '队列繁忙' })[status] || status || '未知' }
function resultTitle(item) { return `${item.status_message || statusLabel(item.status_code)}${item.score == null ? '' : ` · ${item.score} 分`}（${item.passed_case_count || 0}/${item.total_case_count || 0}）` }
function submitTypeLabel(type) { return ({ RUN: '运行样例', SUBMIT: '正式提交', CUSTOM_RUN: '自定义运行' })[type] || type }
function difficultyLabel(value) { return ({ easy: '简单', medium: '中等', hard: '困难', EASY: '简单', MEDIUM: '中等', HARD: '困难' })[value] || value }
function difficultyType(value) { const text = String(value).toLowerCase(); return text === 'hard' ? 'danger' : text === 'medium' ? 'warning' : 'success' }
function formatMemory(kb) { return `${Math.round((Number(kb) || 131072) / 1024)}MB` }
function normalizeSubmission(row) {
  if (!row) return null
  return {
    ...row,
    submission_id: row.submission_id ?? row.submissionId,
    submit_type: row.submit_type ?? row.submitType,
    status_code: row.status_code ?? row.statusCode,
    status_message: row.status_message ?? row.statusMessage,
    passed_case_count: row.passed_case_count ?? row.passedCaseCount,
    total_case_count: row.total_case_count ?? row.totalCaseCount,
    submitted_at: row.submitted_at ?? row.submittedAt,
    caseResults: (row.caseResults || []).map(item => ({
      ...item,
      status_code: item.status_code ?? item.statusCode,
      case_name: item.case_name ?? item.caseName,
      time_seconds: item.time_seconds ?? item.timeSeconds,
      memory_kb: item.memory_kb ?? item.memoryKb,
      is_public: item.is_public ?? item.isPublic,
      expected_output: item.expected_output ?? item.expectedOutput,
      output_text: item.output_text ?? item.outputText,
      error_summary: item.error_summary ?? item.errorSummary
    }))
  }
}

function mountEditor() {
  if (editorView || !editorElement.value) return
  editorView = new EditorView({ state: EditorState.create({ doc: sourceCode.value, extensions: [lineNumbers(), python(), indentOnInput(), bracketMatching(), syntaxHighlighting(defaultHighlightStyle, { fallback: true }), cmHistory(), autocompletion({ override: [completeFromList(['print', 'input', 'if', 'elif', 'else', 'for', 'while', 'range', 'len', 'int', 'float', 'str', 'list', 'dict', 'set', 'sum', 'min', 'max', 'sorted'].map(label => ({ label, type: 'keyword' })))] }), keymap.of([...defaultKeymap, ...historyKeymap, indentWithTab]), themeCompartment.of([]), EditorView.updateListener.of(update => { if (update.docChanged) { sourceCode.value = update.state.doc.toString(); draftState.value = '草稿待保存' } }), EditorView.theme({ '&': { height: '100%', fontSize: '14px' }, '.cm-content': { fontFamily: 'Consolas, "Courier New", monospace', padding: '12px 0' }, '.cm-scroller': { overflow: 'auto' } })] }), parent: editorElement.value })
}
function setCode(value) { sourceCode.value = value || ''; if (editorView && editorView.state.doc.toString() !== sourceCode.value) editorView.dispatch({ changes: { from: 0, to: editorView.state.doc.length, insert: sourceCode.value } }) }
function refreshEditor() { requestAnimationFrame(() => editorView?.requestMeasure()) }
watch(darkTheme, value => editorView?.dispatch({ effects: themeCompartment.reconfigure(value ? oneDark : []) }))

async function loadOverview() {
  const generation = ++overviewGeneration, space = practiceSpace.value
  overviewLoading.value = true; pageError.value = ''
  try {
    const res = await getStudentPracticeOverview({ space })
    if (generation !== overviewGeneration || space !== practiceSpace.value) return
    questions.value = res.data?.questions || []
    if (questions.value.length) await selectQuestion(questions.value[0])
  } catch (error) {
    if (generation !== overviewGeneration) return
    pageError.value = error?.message || '题单加载失败，请重试'
    ElMessage.error(pageError.value)
  } finally { if (generation === overviewGeneration) overviewLoading.value = false }
}
async function selectQuestion(item) {
  if (!item || selectionPending || questionLoading.value || keyOf(item) === activeKey.value) return
  selectionPending = true
  questionLoading.value = true
  while (current.value && (draftState.value === '草稿待保存' || saving.value)) {
    try { await saveDraft() } catch (error) { questionLoading.value = false; selectionPending = false; return }
  }
  const previousKey = activeKey.value
  const previousSelection = selectedHistory.value
  if (typeof closeJudgePopup === 'function') closeJudgePopup()
  clearTimeout(pollTimer); pollAttempts = 0; activeKey.value = keyOf(item); questionError.value = ''; selectedHistory.value = null
  try {
    const requestedSpace = practiceSpace.value
    const res = await getStudentPracticeQuestion({ space: requestedSpace, sourceType: item.source_type, sourceId: item.source_id, questionId: item.question_id })
    if (requestedSpace !== practiceSpace.value) return
    current.value = res.data || {}
    if (!isDataLab.value) {
      await nextTick(mountEditor)
      setCode(current.value.draft?.source_code || current.value.starter_code || '')
      draftState.value = current.value.draft ? '草稿已保存' : '草稿未保存'
      history.value = (current.value.history || []).map(normalizeSubmission)
      if (history.value[0]?.status_code === 'WAITING' || history.value[0]?.status_code === 'JUDGING') { selectedHistory.value = history.value[0]; poll() }
    } else {
      editorView?.destroy()
      editorView = null
      draftState.value = ''
    }
  } catch (error) { activeKey.value = previousKey; selectedHistory.value = previousSelection; questionError.value = '题目加载失败，请重试'; ElMessage.error(questionError.value) } finally { questionLoading.value = false; selectionPending = false }
}
function onDataLabSubmitted() { loadOverview() }
async function saveDraft(item = current.value, code = sourceCode.value) {
  if (!item) return
  const key = keyOf(item)
  const previous = savePromise
  const pending = (async () => {
    try { await previous } catch (error) { /* 前一次失败不阻止当前草稿重试。 */ }
    saving.value = true
    try {
      await saveStudentPracticeDraft({ space: practiceSpace.value, sourceType: item.source_type, sourceId: item.source_id, questionId: item.question_id, sourceCode: code })
      if (activeKey.value === key && sourceCode.value === code) draftState.value = '草稿已保存'
    } catch (error) { ElMessage.error('草稿保存失败，请稍后重试'); throw error }
    finally { if (savePromise === pending) saving.value = false }
  })()
  savePromise = pending
  return pending
}
async function enqueue(type) {
  if (selectionPending || questionLoading.value) return
  if (!current.value || !sourceCode.value.trim()) return ElMessage.warning('请先输入 Python 代码')
  if (isJudging.value || running.value || submitting.value) return ElMessage.info('当前代码仍在排队或判题，请稍候')
  const item = current.value
  const key = keyOf(item)
  const code = sourceCode.value
  if (typeof closeJudgePopup === 'function') closeJudgePopup()
  if (type === 'RUN') running.value = true; else submitting.value = true
  try {
    await saveDraft(item, code)
    const res = await submitStudentPractice({ space: practiceSpace.value, sourceType: item.source_type, sourceId: item.source_id, questionId: item.question_id, sourceCode: code, submitType: type })
    if (activeKey.value !== key) return
    selectedHistory.value = normalizeSubmission(res.data || {})
    history.value = [selectedHistory.value, ...history.value.filter(row => row.submission_id !== selectedHistory.value.submission_id)]
    consoleTab.value = type === 'SUBMIT' ? 'judge' : 'samples'
    if (selectedHistory.value?.status_code && selectedHistory.value.status_code !== 'WAITING' && selectedHistory.value.status_code !== 'JUDGING') {
      if (typeof showJudgePopup === 'function') showJudgePopup(selectedHistory.value)
    } else {
      pollAttempts = 0; poll()
    }
  } catch (error) { ElMessage.error('提交失败，请检查网络后重试') }
  finally { running.value = false; submitting.value = false }
}
function runSamples() { return enqueue('RUN') } function submit() { return enqueue('SUBMIT') }

/**
 * 终端运行走的服务器通道：只跑当前代码，不写提交和成绩。
 * 高版本浏览器会优先在本机跑，只有降级时才调用这里。
 */
function runOnServer(payload) {
  const item = current.value
  if (!item) return Promise.reject(new Error('题目还没有加载完成'))
  return runStudentPractice({
    space: practiceSpace.value,
    sourceType: item.source_type,
    sourceId: item.source_id,
    questionId: item.question_id,
    sourceCode: sourceCode.value,
    stdin: payload?.stdin ?? ''
  })
}
async function poll() {
  clearTimeout(pollTimer)
  if (!current.value) return
  const item = current.value
  const key = keyOf(item)
  if (pollAttempts >= 180) { ElMessage.warning('判题等待较久，后台仍会继续处理，可稍后重新打开本题查看'); return }
  pollAttempts += 1
  pollTimer = setTimeout(async () => {
    if (activeKey.value !== key) return
    try {
      const res = await getStudentPracticeQuestion({ space: practiceSpace.value, sourceType: item.source_type, sourceId: item.source_id, questionId: item.question_id })
      if (activeKey.value !== key) return
      history.value = (res.data?.history || []).map(normalizeSubmission)
      selectedHistory.value = history.value[0] || selectedHistory.value
      if (selectedHistory.value?.status_code === 'WAITING' || selectedHistory.value?.status_code === 'JUDGING') poll()
      else {
        if (typeof showJudgePopup === 'function') showJudgePopup(selectedHistory.value)
        const overview = await getStudentPracticeOverview({ space: practiceSpace.value })
        questions.value = overview.data?.questions || questions.value
      }
    } catch (error) { if (activeKey.value === key) ElMessage.error('判题结果查询失败，可稍后在提交记录中查看') }
  }, 1000)
}
async function goRelative(offset) { const item = currentPlanQuestions.value[currentPlanIndex.value + offset]; if (item) await selectQuestion(item) }
function buildJudgePopupModel(submission) {
  if (!submission || !submission.status_code || submission.status_code === 'WAITING' || submission.status_code === 'JUDGING') return null
  const status = String(submission.status_code).toUpperCase()
  const isRun = submission.submit_type === 'RUN'
  const passed = Number(submission.passed_case_count ?? 0)
  const total = Number(submission.total_case_count ?? 0)
  const score = submission.score
  const firstFailedCase = (submission.caseResults || []).find(item => item.status_code && item.status_code !== 'ACCEPTED')
  const firstErrorLine = String(firstFailedCase?.error_summary || '').split(/\r?\n/).map(s => s.trim()).filter(Boolean)[0] || ''

  if (status === 'ACCEPTED') {
    return {
      key: `${submission.submission_id || Date.now()}-${status}`,
      tone: 'success',
      title: isRun ? '样例全部通过！' : '恭喜通过本题！',
      badge: isRun ? `样例 ${passed}/${total}` : `${score ?? 100} 分`,
      subtitle: isRun
        ? `公开样例（${passed}/${total}）已全部通过，确认无误后请点击“提交”完成正式计分。`
        : `全部 ${passed}/${total} 个测试点均已通过，继续保持！`,
      detail: '',
      showNext: !isRun,
      durationMs: 3600
    }
  }
  if (status === 'PARTIAL') {
    return {
      key: `${submission.submission_id || Date.now()}-${status}`,
      tone: 'partial',
      title: isRun ? '样例部分通过' : '部分测试点通过',
      badge: score != null ? `${score} 分` : `通过 ${passed}/${total}`,
      subtitle: `已通过 ${passed}/${total} 个测试点，离满分只差一步，请查看右下方未通过的测试点。`,
      detail: firstErrorLine ? `提示：${firstErrorLine}` : '',
      showNext: false,
      durationMs: 4500
    }
  }
  const errorTitles = {
    WRONG_ANSWER: isRun ? '样例答案错误' : '答案错误，未通过',
    SYNTAX_ERROR: '代码存在语法错误',
    RUNTIME_ERROR: '代码运行时出错',
    TIME_LIMIT: '程序运行超时',
    MEMORY_LIMIT: '程序内存超限',
    SERVICE_BUSY: '判题队列繁忙',
    SERVICE_ERROR: '判题服务异常'
  }
  return {
    key: `${submission.submission_id || Date.now()}-${status}`,
    tone: 'error',
    title: errorTitles[status] || (submission.status_message || '判题未通过'),
    badge: total > 0 ? `通过 ${passed}/${total}` : (score != null ? `${score} 分` : '未通过'),
    subtitle: total > 0
      ? `通过 ${passed}/${total} 个测试点 · 已在右下角展开结果详情，请检查后重试。`
      : (submission.status_message || '请查看右下角控制台中的错误提示后修改重试。'),
    detail: firstErrorLine && firstErrorLine !== submission.status_message ? `原因：${firstErrorLine}` : '',
    showNext: false,
    durationMs: 4600
  }
}
function showJudgePopup(submission) {
  const model = buildJudgePopupModel(submission)
  if (!model) return
  if (submission?.submission_id && lastNotifiedSubmissionKey === `${submission.submission_id}:${submission.status_code}`) return
  if (submission?.submission_id) lastNotifiedSubmissionKey = `${submission.submission_id}:${submission.status_code}`
  clearTimeout(judgePopupTimer)
  judgePopup.value = model
  judgePopupPaused.value = false
  judgePopupRemainingMs = model.durationMs
  judgePopupStartedAt = Date.now()
  judgePopupTimer = setTimeout(() => { judgePopup.value = null }, judgePopupRemainingMs)
}
function closeJudgePopup() {
  clearTimeout(judgePopupTimer)
  judgePopupTimer = null
  judgePopup.value = null
  judgePopupPaused.value = false
}
function pauseJudgePopup() {
  if (!judgePopup.value || judgePopupPaused.value) return
  judgePopupPaused.value = true
  clearTimeout(judgePopupTimer)
  const elapsed = Date.now() - judgePopupStartedAt
  judgePopupRemainingMs = Math.max(1200, judgePopupRemainingMs - elapsed)
}
function resumeJudgePopup() {
  if (!judgePopup.value || !judgePopupPaused.value) return
  judgePopupPaused.value = false
  judgePopupStartedAt = Date.now()
  clearTimeout(judgePopupTimer)
  judgePopupTimer = setTimeout(() => { judgePopup.value = null }, judgePopupRemainingMs)
}
async function goNextFromPopup() {
  closeJudgePopup()
  await goRelative(1)
}
function showHistoryResult(row) { selectedHistory.value = row; consoleTab.value = row.submit_type === 'SUBMIT' ? 'judge' : row.submit_type === 'RUN' ? 'samples' : 'custom' }
async function toggleFullscreen() { if (!document.fullscreenElement) await workspace.value?.requestFullscreen(); else await document.exitFullscreen() }
function onFullscreenChange() { fullscreen.value = !!document.fullscreenElement; refreshEditor() }
watch(practiceSpace, () => { clearTimeout(pollTimer); closeJudgePopup(); overviewGeneration++; activeKey.value = ''; current.value = null; questions.value = []; history.value = []; sourceCode.value = ''; questionLoading.value = false; selectionPending = false; loadOverview() })
onMounted(async () => { document.addEventListener('fullscreenchange', onFullscreenChange); await nextTick(mountEditor); await loadOverview() })
onUnmounted(() => { document.removeEventListener('fullscreenchange', onFullscreenChange); clearTimeout(pollTimer); closeJudgePopup(); editorView?.destroy() })
</script>

<style scoped>
.oj-page{position:relative;height:calc(100vh - 84px);min-height:640px;background:#fff;color:#252b33;overflow:hidden}.oj-page:fullscreen{height:100vh}.oj-header{height:56px;display:grid;grid-template-columns:minmax(0,1fr) auto minmax(0,1fr);align-items:center;gap:16px;padding:0 20px;border-bottom:1px solid #e7e9ed;background:#fff}.header-left,.header-actions,.toolbar-actions,.problem-meta,.question-navigation{display:flex;align-items:center;gap:12px}.header-left{min-width:0}.header-left strong{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.header-actions{justify-content:flex-end}.question-navigation{color:#606266;font-size:13px}.header-divider{color:#c0c4cc}.list-button{font-size:15px}.page-alert{position:absolute;z-index:5;top:58px;left:12px;right:12px}

/* 判题结果悬浮弹窗提醒 */
.judge-result-popup{position:absolute;z-index:80;top:70px;left:50%;transform:translateX(-50%);width:min(480px,calc(100vw - 28px));border-radius:16px;overflow:hidden;backdrop-filter:blur(12px);box-shadow:0 18px 42px -10px rgba(15,23,42,.22),0 4px 14px rgba(15,23,42,.08);border:1.5px solid transparent}
.judge-result-popup.is-success{background:linear-gradient(135deg,rgba(240,253,244,.97) 0%,rgba(220,252,231,.97) 100%);border-color:#4ade80;box-shadow:0 18px 42px -10px rgba(22,163,74,.28),0 4px 12px rgba(22,163,74,.12)}
.judge-result-popup.is-partial{background:linear-gradient(135deg,rgba(255,251,235,.97) 0%,rgba(254,243,199,.97) 100%);border-color:#fbbf24;box-shadow:0 18px 42px -10px rgba(217,119,6,.26),0 4px 12px rgba(217,119,6,.12)}
.judge-result-popup.is-error{background:linear-gradient(135deg,rgba(255,241,242,.97) 0%,rgba(255,228,230,.97) 100%);border-color:#fb7185;box-shadow:0 18px 42px -10px rgba(225,29,72,.28),0 4px 12px rgba(225,29,72,.12)}
.judge-popup-main{display:flex;align-items:center;gap:14px;padding:15px 16px 14px}
.judge-popup-icon{flex:none;width:54px;height:54px;display:grid;place-items:center;filter:drop-shadow(0 6px 10px rgba(15,23,42,.12))}
.judge-popup-icon svg{width:54px;height:54px}
.judge-result-popup.is-success .judge-popup-icon{animation:judge-icon-pop .45s cubic-bezier(.34,1.56,.64,1)}
.judge-result-popup.is-error .judge-popup-icon{animation:judge-icon-shake .45s ease-in-out}
.judge-svg-check{stroke-dasharray:40;stroke-dashoffset:40;animation:judge-draw-check .45s .1s ease-out forwards}
.judge-svg-spark{transform-origin:44px 14.5px;animation:judge-spark-twinkle 1.4s ease-in-out infinite}
.judge-popup-body{flex:1;min-width:0}
.judge-popup-title-row{display:flex;align-items:center;flex-wrap:wrap;gap:8px;margin-bottom:4px}
.judge-popup-title{font-size:18px;font-weight:700;line-height:1.25;letter-spacing:.2px}
.judge-result-popup.is-success .judge-popup-title{color:#14532d}
.judge-result-popup.is-partial .judge-popup-title{color:#78350f}
.judge-result-popup.is-error .judge-popup-title{color:#881337}
.judge-popup-badge{display:inline-flex;align-items:center;padding:2px 10px;border-radius:999px;font-size:12px;font-weight:700}
.judge-result-popup.is-success .judge-popup-badge{background:#16a34a;color:#fff}
.judge-result-popup.is-partial .judge-popup-badge{background:#d97706;color:#fff}
.judge-result-popup.is-error .judge-popup-badge{background:#e11d48;color:#fff}
.judge-popup-desc{margin:0;font-size:13px;line-height:1.45;color:#334155}
.judge-popup-detail{margin:4px 0 0;padding:4px 8px;border-radius:6px;background:rgba(255,255,255,.68);font:12px/1.4 Consolas,"Courier New",monospace;color:#be123c;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.judge-popup-actions{flex:none;display:flex;align-items:center;gap:6px;align-self:flex-start}
.judge-next-btn{font-weight:600}
.judge-popup-close{width:28px;height:28px;border:0;border-radius:50%;background:rgba(15,23,42,.06);color:#475569;font-size:18px;line-height:1;cursor:pointer;display:grid;place-items:center;transition:background .15s,color .15s}
.judge-popup-close:hover{background:rgba(15,23,42,.14);color:#0f172a}
.judge-popup-progress{height:4px;background:rgba(15,23,42,.06);overflow:hidden}
.judge-popup-progress-bar{display:block;width:100%;height:100%;transform-origin:left center;animation:judge-progress-shrink linear forwards}
.judge-result-popup.is-paused .judge-popup-progress-bar{animation-play-state:paused}
.judge-result-popup.is-success .judge-popup-progress-bar{background:linear-gradient(90deg,#16a34a,#22c55e)}
.judge-result-popup.is-partial .judge-popup-progress-bar{background:linear-gradient(90deg,#d97706,#f59e0b)}
.judge-result-popup.is-error .judge-popup-progress-bar{background:linear-gradient(90deg,#e11d48,#fb7185)}
.judge-popup-transition-enter-active{transition:opacity .26s ease,transform .32s cubic-bezier(.34,1.56,.64,1)}
.judge-popup-transition-leave-active{transition:opacity .22s ease,transform .22s ease}
.judge-popup-transition-enter-from{opacity:0;transform:translate(-50%,-18px) scale(.92)}
.judge-popup-transition-leave-to{opacity:0;transform:translate(-50%,-10px) scale(.96)}
@keyframes judge-progress-shrink{from{transform:scaleX(1)}to{transform:scaleX(0)}}
@keyframes judge-draw-check{to{stroke-dashoffset:0}}
@keyframes judge-spark-twinkle{0%,100%{transform:scale(1) rotate(0deg);opacity:1}50%{transform:scale(1.25) rotate(15deg);opacity:.85}}
@keyframes judge-icon-pop{0%{transform:scale(.6)}70%{transform:scale(1.08)}100%{transform:scale(1)}}
@keyframes judge-icon-shake{0%,100%{transform:translateX(0)}20%,60%{transform:translateX(-5px)}40%,80%{transform:translateX(5px)}}

.oj-workspace{height:calc(100% - 56px)}.main-split,.right-split{height:100%}.statement-pane,.code-pane,.console-pane{height:100%;background:#fff;overflow:hidden}.statement-scroll{height:100%;overflow:auto;padding:26px 28px 60px}.problem-heading h1{margin:0 0 10px;font-size:25px}.problem-meta{flex-wrap:wrap;color:#7b818a;font-size:13px}.statement-section{margin-top:26px}.statement-section h2{margin:0 0 12px;font-size:18px}.statement-text{white-space:pre-wrap;word-break:break-word;line-height:1.85;color:#3a4048}.sample-card{margin:12px 0;border:1px solid #e5e7eb;border-radius:7px;overflow:hidden}.sample-title{padding:8px 12px;background:#f7f8fa;font-weight:600}.sample-grid{display:grid;grid-template-columns:1fr 1fr}.sample-grid>div+div{border-left:1px solid #e5e7eb}.sample-label{padding:7px 12px;color:#737983;font-size:13px;border-bottom:1px solid #eceef1}.sample-grid pre,.case-compare pre{min-height:44px;margin:0;padding:11px 12px;overflow:auto;background:#fff;font:13px/1.55 Consolas,"Courier New",monospace;white-space:pre-wrap}.pane-toolbar{height:48px;display:flex;align-items:center;justify-content:space-between;padding:0 12px;border-bottom:1px solid #e6e8eb;background:#fafbfc}.pane-title{font-weight:600}.draft-state{margin-left:12px;color:#909399;font-size:12px}.language-select{width:112px}.judge-status-bar{height:36px;display:flex;align-items:center;justify-content:center;gap:9px;color:#8a5a00;background:#fff7e6;border-bottom:1px solid #ffe0a3;font-size:13px}.judge-pulse{width:8px;height:8px;border-radius:50%;background:#e6a23c;box-shadow:0 0 0 0 rgba(230,162,60,.55);animation:judge-pulse 1.4s infinite}.code-editor{height:calc(100% - 49px)}.code-editor.with-judge-status{height:calc(100% - 85px)}.code-editor :deep(.cm-focused){outline:none}.console-tabs{height:100%}.console-tabs :deep(.el-tabs__header){height:42px;margin:0;padding:0 14px}.console-tabs :deep(.el-tabs__content){height:calc(100% - 42px);overflow:auto}.console-tabs :deep(.el-tab-pane){height:100%}.practice-terminal{padding:12px 14px}.result-panel{padding:10px 14px 18px}.result-summary{padding:8px 10px;margin-bottom:10px;border-radius:5px;background:#f5f7fa;font-weight:600}.result-summary.accepted{color:#16803b;background:#eef9f1}.result-summary.waiting,.result-summary.judging{color:#8a5a00;background:#fff7e6}.result-summary.wrong-answer,.result-summary.syntax-error,.result-summary.runtime-error,.result-summary.service-error{color:#c13a32;background:#fff1f0}.case-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(190px,1fr));gap:9px}.case-card{padding:10px;border:1px solid #e4e7ed;border-left:4px solid #909399;border-radius:6px}.case-card.accepted{border-left-color:#20a45a}.case-card.wrong-answer,.case-card.syntax-error,.case-card.runtime-error,.case-card.time-limit,.case-card.memory-limit{border-left-color:#e24b43}.case-head{display:flex;justify-content:space-between;gap:8px}.case-metrics{margin-top:5px;color:#909399;font-size:12px}.case-compare{display:grid;grid-template-columns:1fr 1fr;gap:6px;margin-top:8px}.case-compare label{font-size:12px;color:#777}.case-compare pre{margin-top:3px;padding:6px;background:#f7f8fa;border-radius:4px}.case-error{white-space:pre-wrap;color:#c13a32;font-size:12px}.result-empty{display:flex;align-items:center;justify-content:center;height:150px;color:#909399}.empty-state{height:calc(100% - 56px)}.filter-row{margin-bottom:16px}.question-section{margin-bottom:18px}.section-label{padding:8px 10px;background:#f5f7fa;color:#606266;font-weight:600}.question-item{display:flex;align-items:flex-start;justify-content:space-between;gap:10px;width:100%;padding:11px 10px;border:0;border-bottom:1px solid #ebeef5;background:#fff;text-align:left;cursor:pointer;color:#303133}.question-item:hover,.question-item.active{background:#ecf5ff;color:#337ecc}.question-item small{flex:none;color:#909399}.question-item small.accepted{color:#16803b}.question-item small.failed{color:#d98215}.oj-page :deep(.splitpanes__splitter){position:relative;background:#e8eaed}.oj-page :deep(.splitpanes--vertical>.splitpanes__splitter){width:7px}.oj-page :deep(.splitpanes--horizontal>.splitpanes__splitter){height:7px}.oj-page :deep(.splitpanes__splitter:hover){background:#409eff}@keyframes judge-pulse{70%{box-shadow:0 0 0 8px rgba(230,162,60,0)}100%{box-shadow:0 0 0 0 rgba(230,162,60,0)}}@media(max-width:900px){.oj-page{height:auto;min-height:calc(100vh - 84px);overflow:auto}.oj-workspace{height:auto}.main-split{display:block}.main-split>.splitpanes__pane{width:100%!important;height:auto}.statement-pane{height:60vh}.right-split{height:800px}.sample-grid{grid-template-columns:1fr}.sample-grid>div+div{border-left:0;border-top:1px solid #e5e7eb}.header-actions .el-tag{display:none}.oj-header{grid-template-columns:minmax(0,1fr) auto}.question-navigation{grid-row:2;grid-column:1/-1;justify-content:center}.oj-header{height:auto;min-height:56px;padding-top:8px;padding-bottom:8px}.oj-workspace{height:auto}}
</style>
