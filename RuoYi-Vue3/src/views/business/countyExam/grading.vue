<template>
  <div class="app-container county-grading-page" ref="gradingPageRef">
    <div class="grading-header" v-show="!isFullscreen">
      <div class="header-title">
        <h2>区域抽测评卷</h2>
        <span>匿名答卷仅显示题目、文件和评卷状态</span>
      </div>
      <div class="header-actions">
        <el-radio-group v-model="query.gradingStatus" :disabled="submitting" @change="() => loadTasks(false)">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="0">待评</el-radio-button>
          <el-radio-button value="1">已评</el-radio-button>
        </el-radio-group>
        <el-button :icon="Refresh" :disabled="submitting" @click="loadTasks">刷新</el-button>
        <el-button type="primary" plain :icon="FullScreen" @click="toggleFullscreen">
          {{ isFullscreen ? '退出全屏' : '全屏评卷' }}
        </el-button>
      </div>
    </div>

    <div class="grading-main" v-loading="loading">
      <aside class="task-list-panel">
        <div class="panel-title">
          <span>匿名答卷</span>
          <em>待评 {{ pendingCount }} / {{ submittedCount }}</em>
        </div>
        <el-scrollbar class="task-scroll">
          <button
            v-for="(task, index) in tasks"
            :key="task.answerId"
            class="task-item"
            :class="{ active: currentAnswerId === task.answerId, done: task.gradingStatus === '1' }"
            @click="selectTask(task.answerId)"
          >
            <span class="task-seq">答卷 #{{ index + 1 }}</span>
            <strong>{{ task.examName }}</strong>
            <span class="task-question">{{ trimText(task.questionContent, 46) }}</span>
            <span class="task-bottom">
              <el-tag size="small" :type="task.gradingStatus === '1' ? 'success' : 'warning'">
                {{ task.gradingStatus === '1' ? '已评' : '待评' }}
              </el-tag>
              <em>{{ previewStatusLabel(task) }}</em>
            </span>
          </button>
          <el-empty v-if="!loading && tasks.length === 0" description="暂无评卷任务" :image-size="80" />
        </el-scrollbar>
      </aside>

      <section class="preview-panel" v-loading="detailLoading">
        <template v-if="detail">
          <div class="preview-header">
            <div>
              <el-tag effect="plain">答卷 #{{ currentTaskNumber }}</el-tag>
              <h3>{{ detail.questionContent }}</h3>
              <p>{{ detail.examName }} · 满分 {{ maxScore }} 分</p>
            </div>
            <el-button v-if="detail.studentAnswer" :icon="Download" @click="openFile(detail.studentAnswer)">下载原文件</el-button>
          </div>
          <div v-if="normalizedPages.length" class="county-normalized-pages">
            <img
              v-for="(pagePath, pageIndex) in normalizedPages"
              :key="pagePath"
              :src="protectedPreviewUrl(pagePath)"
              :alt="`答卷第 ${pageIndex + 1} 页`"
            />
          </div>
          <div
            v-else-if="isHtmlWork"
            v-loading="htmlPreviewLoading"
            class="county-html-preview"
            :class="{ 'is-expanded': htmlPreviewExpanded }"
          >
            <div class="html-preview-toolbar">
              <el-radio-group v-model="htmlPreviewMode" size="small">
                <el-radio-button value="effect">网页效果</el-radio-button>
                <el-radio-button value="source">源码</el-radio-button>
              </el-radio-group>
              <div class="html-preview-actions">
                <span class="html-preview-tip">安全沙箱预览，仅支持内联样式与脚本</span>
                <el-button type="primary" plain size="small" @click="htmlPreviewExpanded = !htmlPreviewExpanded">
                  {{ htmlPreviewExpanded ? '退出放大' : '放大查看' }}
                </el-button>
              </div>
            </div>
            <el-alert v-if="htmlPreviewError" :title="htmlPreviewError" type="warning" :closable="false" show-icon>
              <template #default>
                <el-button type="primary" link @click="reloadHtmlPreview">重试加载</el-button>
              </template>
            </el-alert>
            <iframe
              v-else-if="htmlPreviewMode === 'effect'"
              :srcdoc="htmlPreviewDocument"
              sandbox="allow-scripts"
              referrerpolicy="no-referrer"
              title="学生网页作品效果"
              class="html-work-frame"
            />
            <pre v-else class="html-source-work">{{ htmlPreviewSource }}</pre>
          </div>
          <iframe v-else-if="previewUrl" :src="previewUrl" class="preview-frame" />
          <div v-else class="preview-empty">
            <el-icon><Document /></el-icon>
            <strong>{{ previewEmptyTitle }}</strong>
            <span>{{ previewEmptyDesc }}</span>
          </div>
        </template>
        <el-empty v-else description="请选择一份匿名答卷" />
      </section>

      <aside class="score-panel" v-if="detail">
        <div class="score-card">
          <div class="score-title">
            <span>评分</span>
            <el-tag :type="detail.gradingStatus === '1' ? 'success' : 'warning'" size="small">
              {{ detail.gradingStatus === '1' ? '已评' : '待评' }}
            </el-tag>
          </div>

          <div class="score-switch" v-if="scoringItems.length">
            <el-switch v-model="useItemScoring" active-text="分项评分" inactive-text="直接打分" />
          </div>

          <div v-if="useItemScoring && scoringItems.length" class="item-score-list">
            <div v-for="(item, index) in scoringItems" :key="item.itemId" class="item-score-row">
              <span>{{ item.itemName }}</span>
              <div>
                <el-input-number
                  :ref="el => setItemInputRef(el, index)"
                  v-model="itemScores[item.itemId]"
                  :min="0"
                  :max="Number(item.maxScore || 0)"
                  :precision="1"
                  :step="0.5"
                  controls-position="right"
                  @keyup.enter="onItemEnter(index)"
                />
                <em>/ {{ item.maxScore || 0 }}</em>
              </div>
            </div>
            <div class="score-total">
              <span>合计</span>
              <strong>{{ totalItemScore }}</strong>
            </div>
          </div>

          <el-form v-else label-position="top">
            <el-form-item label="得分">
              <el-input-number
                ref="manualScoreRef"
                v-model="manualScore"
                :min="0"
                :max="maxScore"
                :precision="1"
                :step="0.5"
                controls-position="right"
                @keyup.enter="submitGrade"
              />
            </el-form-item>
          </el-form>

          <el-button type="primary" class="submit-btn" :icon="Check" :loading="submitting" :disabled="detailLoading" @click="submitGrade">
            提交并下一份
          </el-button>
          <div class="nav-actions">
            <el-button :icon="ArrowLeft" :disabled="currentIndex <= 0" @click="prevTask">上一份</el-button>
            <el-button :icon="ArrowRight" :disabled="currentIndex >= tasks.length - 1" @click="nextTask">下一份</el-button>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup name="CountyExamGrading">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import axios from 'axios'
import { ElMessage } from 'element-plus'
import { ArrowLeft, ArrowRight, Check, Document, Download, FullScreen, Refresh } from '@element-plus/icons-vue'
import DownloadFile from '@/plugins/download'
import { getAuthorizationHeader } from '@/utils/session'
import {
  buildCountyExamHtmlPreviewDocument,
  decodeHtmlPreviewBytes,
  isCountyExamHtmlFile
} from '@/utils/countyExamHtmlPreview'
import {
  getCountyExamGradingAnswer,
  getCountyExamGradingTasks,
  gradeCountyExamAnswer
} from '@/api/business/countyExam'

const loading = ref(false)
const detailLoading = ref(false)
const submitting = ref(false)
const tasks = ref([])
const detail = ref(null)
const currentAnswerId = ref(null)
const scoringItems = ref([])
const itemScores = reactive({})
const itemInputRefs = ref([])
const manualScore = ref(0)
const manualScoreRef = ref(null)
const useItemScoring = ref(false)
const gradingPageRef = ref(null)
const isFullscreen = ref(false)
const query = reactive({ gradingStatus: '0' })
let taskRequestVersion = 0
let detailRequestVersion = 0
const htmlPreviewLoading = ref(false)
const htmlPreviewError = ref('')
const htmlPreviewSource = ref('')
const htmlPreviewMode = ref('effect')
const htmlPreviewExpanded = ref(false)
let htmlPreviewController = null

const submittedCount = computed(() => tasks.value.length)
const gradedCount = computed(() => tasks.value.filter(item => item.gradingStatus === '1').length)
const pendingCount = computed(() => Math.max(submittedCount.value - gradedCount.value, 0))
const currentIndex = computed(() => tasks.value.findIndex(item => item.answerId === currentAnswerId.value))
const currentTaskNumber = computed(() => currentIndex.value >= 0 ? currentIndex.value + 1 : '-')
const maxScore = computed(() => Number(detail.value?.questionScore || 0))
const normalizedPages = computed(() => Array.isArray(detail.value?.normalizedPages)
  ? detail.value.normalizedPages
  : [])
const isHtmlWork = computed(() => isCountyExamHtmlFile(detail.value?.studentAnswer))
const htmlPreviewDocument = computed(() => buildCountyExamHtmlPreviewDocument(htmlPreviewSource.value))
const previewUrl = computed(() => {
  if (!detail.value?.previewPath) return ''
  return protectedPreviewUrl(detail.value.previewPath)
})
const previewEmptyTitle = computed(() => {
  if (detail.value?.previewStatus === 'pending') return '预览等待生成'
  if (detail.value?.previewStatus === 'converting') return '预览正在生成'
  if (detail.value?.previewStatus === 'failed') return '预览暂不可用'
  return '暂无可预览文件'
})
const previewEmptyDesc = computed(() => {
  if (detail.value?.previewStatus === 'failed') return '可下载原文件完成评阅，后台会继续记录转换诊断。'
  if (['pending', 'converting'].includes(detail.value?.previewStatus)) return '请稍候刷新，或先下载原文件查看。'
  return '该答卷没有生成预览文件。'
})
const totalItemScore = computed(() => {
  const total = scoringItems.value.reduce((sum, item) => sum + Number(itemScores[item.itemId] || 0), 0)
  return Number(total.toFixed(1))
})

async function loadTasks(keepCurrent = true) {
  if (submitting.value) return
  const version = ++taskRequestVersion
  const status = query.gradingStatus
  if (!keepCurrent) {
    tasks.value = []
    clearCurrentTask()
  }
  loading.value = true
  try {
    const previousAnswerId = currentAnswerId.value
    const response = await getCountyExamGradingTasks({ gradingStatus: status })
    if (version !== taskRequestVersion || status !== query.gradingStatus) return
    tasks.value = response.data || []
    if (tasks.value.length === 0) {
      clearCurrentTask()
      return
    }
    const preserved = keepCurrent
      ? tasks.value.find(item => item.answerId === currentAnswerId.value) || tasks.value.find(item => item.answerId === previousAnswerId)
      : null
    const nextTask = preserved || tasks.value.find(item => item.gradingStatus !== '1') || tasks.value[0]
    await selectTask(nextTask.answerId)
  } finally {
    if (version === taskRequestVersion) loading.value = false
  }
}

async function selectTask(answerId, force = false) {
  if (submitting.value && !force) return
  const version = ++detailRequestVersion
  currentAnswerId.value = answerId
  detail.value = null
  scoringItems.value = []
  resetHtmlPreview()
  detailLoading.value = true
  try {
    const response = await getCountyExamGradingAnswer(answerId)
    if (version !== detailRequestVersion || currentAnswerId.value !== answerId) return
    detail.value = response.data
    scoringItems.value = response.data?.scoringItems || []
    Object.keys(itemScores).forEach(key => delete itemScores[key])
    const saved = {}
    ;(response.data?.scoringDetails || []).forEach(item => {
      saved[item.itemId] = item.score
    })
    scoringItems.value.forEach(item => {
      itemScores[item.itemId] = Number(saved[item.itemId] || 0)
    })
    useItemScoring.value = scoringItems.value.length > 0
    manualScore.value = Number(response.data?.score || 0)
    if (!normalizedPages.value.length && isCountyExamHtmlFile(response.data?.studentAnswer)) {
      loadHtmlWorkPreview(response.data.studentAnswer, version, answerId)
    }
    focusScoreInput()
  } finally {
    if (version === detailRequestVersion) detailLoading.value = false
  }
}

async function submitGrade() {
  if (submitting.value || detailLoading.value || !detail.value || detail.value.answerId !== currentAnswerId.value) return
  const score = useItemScoring.value && scoringItems.value.length ? totalItemScore.value : Number(manualScore.value || 0)
  if (score < 0) {
    ElMessage.warning('得分不能为负数')
    return
  }
  if (score > maxScore.value) {
    ElMessage.warning(`得分不能超过题目满分 ${maxScore.value} 分`)
    return
  }
  const previousIndex = currentIndex.value
  submitting.value = true
  try {
    await gradeCountyExamAnswer({
      answerId: detail.value.answerId,
      score,
      scoringDetails: useItemScoring.value
        ? scoringItems.value.map(item => ({ itemId: item.itemId, score: Number(itemScores[item.itemId] || 0) }))
        : null
    })
    ElMessage.success('评分已提交')
    await reloadAfterSubmit(previousIndex)
  } finally {
    submitting.value = false
  }
}

async function reloadAfterSubmit(previousIndex) {
  const version = ++taskRequestVersion
  const status = query.gradingStatus
  const response = await getCountyExamGradingTasks({ gradingStatus: status })
  if (version !== taskRequestVersion || status !== query.gradingStatus) return
  tasks.value = response.data || []
  if (tasks.value.length === 0) {
    clearCurrentTask()
    return
  }
  const nextTask = tasks.value.find((item, index) => index >= previousIndex && item.gradingStatus !== '1')
    || tasks.value.find(item => item.gradingStatus !== '1')
    || tasks.value[Math.min(previousIndex + 1, tasks.value.length - 1)]
    || tasks.value[0]
  await selectTask(nextTask.answerId, true)
}

function clearCurrentTask() {
  ++detailRequestVersion
  resetHtmlPreview()
  detailLoading.value = false
  detail.value = null
  currentAnswerId.value = null
  scoringItems.value = []
  Object.keys(itemScores).forEach(key => delete itemScores[key])
}

function resetHtmlPreview() {
  if (htmlPreviewController) {
    htmlPreviewController.abort()
    htmlPreviewController = null
  }
  htmlPreviewLoading.value = false
  htmlPreviewError.value = ''
  htmlPreviewSource.value = ''
  htmlPreviewMode.value = 'effect'
  htmlPreviewExpanded.value = false
}

async function loadHtmlWorkPreview(path, version, answerId) {
  resetHtmlPreview()
  if (!isCountyExamHtmlFile(path)) return
  const controller = new AbortController()
  htmlPreviewController = controller
  htmlPreviewLoading.value = true
  try {
    const url = import.meta.env.VITE_APP_BASE_API + '/common/download/resource?resource=' + encodeURIComponent(path)
    const response = await axios.get(url, {
      responseType: 'arraybuffer',
      headers: { ...getAuthorizationHeader() },
      signal: controller.signal,
      timeout: 15000
    })
    if (version !== detailRequestVersion || currentAnswerId.value !== answerId) return
    const contentType = String(response.headers?.['content-type'] || '').toLowerCase()
    if (contentType.includes('application/json')) {
      let errMsg = '网页预览加载失败，请点击右上角「下载原文件」查看。'
      try {
        const parsed = JSON.parse(new TextDecoder('utf-8').decode(new Uint8Array(response.data)))
        if (parsed?.msg) errMsg = parsed.msg
      } catch (_) {}
      htmlPreviewError.value = errMsg
      return
    }
    htmlPreviewSource.value = decodeHtmlPreviewBytes(response.data)
  } catch (error) {
    if (error?.name === 'CanceledError' || error?.name === 'AbortError' || error?.code === 'ERR_CANCELED') {
      return
    }
    if (version === detailRequestVersion && currentAnswerId.value === answerId) {
      htmlPreviewError.value = error?.message || '网页预览加载失败，请点击右上角「下载原文件」查看。'
    }
  } finally {
    if (htmlPreviewController === controller) {
      htmlPreviewController = null
      htmlPreviewLoading.value = false
    }
  }
}

function reloadHtmlPreview() {
  if (!detail.value?.studentAnswer) return
  loadHtmlWorkPreview(detail.value.studentAnswer, detailRequestVersion, currentAnswerId.value)
}

function prevTask() {
  if (currentIndex.value <= 0) return
  selectTask(tasks.value[currentIndex.value - 1].answerId)
}

function nextTask() {
  if (currentIndex.value >= tasks.value.length - 1) {
    ElMessage.info('已经是最后一份答卷')
    return
  }
  selectTask(tasks.value[currentIndex.value + 1].answerId)
}

function setItemInputRef(el, index) {
  if (el) itemInputRefs.value[index] = el
}

function onItemEnter(index) {
  if (index < scoringItems.value.length - 1) {
    focusNumberInput(itemInputRefs.value[index + 1])
    return
  }
  submitGrade()
}

function focusScoreInput() {
  nextTick(() => {
    if (useItemScoring.value && scoringItems.value.length) {
      focusNumberInput(itemInputRefs.value[0])
      return
    }
    focusNumberInput(manualScoreRef.value)
  })
}

function focusNumberInput(inputRef) {
  setTimeout(() => {
    const input = inputRef?.$el?.querySelector?.('input')
    input?.focus?.()
    input?.select?.()
  }, 80)
}

function previewStatusLabel(task) {
  if (task.normalizedStatus === 'success') return '页图可预览'
  if (task.normalizedStatus === 'converting') return '页图生成中'
  if (task.normalizedStatus === 'failed') return '页图暂不可用'
  if (task.previewPath || task.previewStatus === 'success') return '可预览'
  if (isCountyExamHtmlFile(task.studentAnswer)) return '网页可预览'
  if (task.previewStatus === 'pending') return '待转换'
  if (task.previewStatus === 'converting') return '转换中'
  if (task.previewStatus === 'failed') return '预览暂不可用'
  return '已提交'
}

function openFile(path) {
  if (!path) return
  DownloadFile.resource(path)
}

function protectedPreviewUrl(path) {
  return import.meta.env.VITE_APP_BASE_API + '/common/resource/view?resource=' + encodeURIComponent(path)
}

function trimText(text, length) {
  if (!text) return ''
  return text.length > length ? text.slice(0, length) + '...' : text
}

function toggleFullscreen() {
  if (!document.fullscreenElement) {
    gradingPageRef.value?.requestFullscreen?.()
    return
  }
  document.exitFullscreen?.()
}

function handleFullscreenChange() {
  isFullscreen.value = !!document.fullscreenElement
}

function handleKeydown(event) {
  if (event.key === 'Escape' && htmlPreviewExpanded.value) {
    event.preventDefault()
    htmlPreviewExpanded.value = false
    return
  }
  if (submitting.value) return
  if (event.key === 'PageUp') {
    event.preventDefault()
    prevTask()
  }
  if (event.key === 'PageDown') {
    event.preventDefault()
    nextTask()
  }
}

onMounted(() => {
  loadTasks(false)
  document.addEventListener('fullscreenchange', handleFullscreenChange)
  document.addEventListener('keydown', handleKeydown)
})

onBeforeUnmount(() => {
  ++taskRequestVersion
  ++detailRequestVersion
  resetHtmlPreview()
  document.removeEventListener('fullscreenchange', handleFullscreenChange)
  document.removeEventListener('keydown', handleKeydown)
})
</script>

<style scoped lang="scss">
.county-grading-page {
  height: calc(100vh - 84px);
  min-height: 680px;
  display: flex;
  flex-direction: column;
  background: #f5f7fa;

  &:fullscreen {
    height: 100vh;
    min-height: 100vh;
    padding: 16px;
    background: #f5f7fa;
  }
}

.grading-header {
  min-height: 68px;
  padding: 12px 16px;
  margin-bottom: 12px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.header-title {
  h2 {
    margin: 0 0 4px;
    font-size: 20px;
    letter-spacing: 0;
  }

  span {
    color: #606266;
    font-size: 13px;
  }
}

.header-actions,
.nav-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.grading-main {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr) 330px;
  gap: 12px;
}

.task-list-panel,
.preview-panel,
.score-panel {
  min-height: 0;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
}

.task-list-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.panel-title {
  min-height: 52px;
  padding: 12px;
  border-bottom: 1px solid #eef0f3;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-weight: 700;

  em {
    color: #606266;
    font-size: 12px;
    font-style: normal;
    font-weight: 400;
  }
}

.task-scroll {
  flex: 1;
  padding: 10px;
}

.task-item {
  width: 100%;
  min-height: 112px;
  margin-bottom: 8px;
  padding: 10px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.16s, background 0.16s;

  &:hover,
  &.active {
    border-color: #409eff;
    background: #ecf5ff;
  }

  &.done {
    border-color: #d1ead2;
  }

  strong,
  span,
  em {
    display: block;
  }
}

.task-seq {
  color: #409eff;
  font-weight: 700;
  font-size: 13px;
}

.task-question {
  min-height: 38px;
  color: #606266;
  line-height: 1.45;
  margin: 5px 0 8px;
}

.task-bottom {
  display: flex !important;
  align-items: center;
  justify-content: space-between;
  gap: 8px;

  em {
    color: #909399;
    font-size: 12px;
    font-style: normal;
  }
}

.preview-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.preview-header {
  min-height: 96px;
  padding: 14px 16px;
  border-bottom: 1px solid #eef0f3;
  display: flex;
  justify-content: space-between;
  gap: 12px;

  h3 {
    margin: 10px 0 6px;
    font-size: 17px;
    line-height: 1.5;
  }

  p {
    margin: 0;
    color: #606266;
  }
}

.preview-frame {
  flex: 1;
  width: 100%;
  min-height: 0;
  border: 0;
  background: #fff;
}

.county-normalized-pages {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 14px;
  background: #eef1f5;

  img {
    display: block;
    width: min(100%, 1200px);
    height: auto;
    margin: 0 auto 14px;
    border-radius: 4px;
    background: #fff;
    box-shadow: 0 2px 10px rgb(0 0 0 / 10%);
  }
}

.county-html-preview {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 14px;
  background: #f8fafc;
  overflow: hidden;

  &.is-expanded {
    position: fixed;
    inset: 16px;
    z-index: 4000;
    border: 1px solid #dcdfe6;
    border-radius: 8px;
    box-shadow: 0 12px 32px rgb(0 0 0 / 22%);
  }
}

.html-preview-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  flex: none;
}

.html-preview-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.html-preview-tip {
  color: #606266;
  font-size: 12px;
}

.html-work-frame {
  flex: 1 1 auto;
  width: 100%;
  min-height: 320px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #fff;
}

.html-source-work {
  flex: 1 1 auto;
  min-height: 320px;
  margin: 0;
  padding: 14px 16px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font: 14px/1.6 Consolas, 'Courier New', monospace;
  color: #1f2937;
  background: #fff;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
}

.preview-empty {
  flex: 1;
  min-height: 360px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #606266;
  background: #f8fafc;

  .el-icon {
    font-size: 42px;
    color: #909399;
  }

  strong {
    color: #303133;
  }
}

.score-panel {
  padding: 12px;
  overflow: auto;
}

.score-card {
  display: grid;
  gap: 14px;
}

.score-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-bottom: 10px;
  border-bottom: 1px solid #eef0f3;
  font-weight: 700;
}

.score-switch {
  display: flex;
  justify-content: center;
}

.item-score-list {
  display: grid;
  gap: 10px;
}

.item-score-row {
  display: grid;
  gap: 6px;
  padding-bottom: 10px;
  border-bottom: 1px dashed #e5e7eb;

  > span {
    color: #303133;
    line-height: 1.45;
  }

  > div {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  em {
    color: #909399;
    font-style: normal;
  }
}

.score-total {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px;
  border-radius: 8px;
  background: #f8fafc;

  strong {
    font-size: 22px;
    color: #409eff;
  }
}

.submit-btn {
  width: 100%;
}

.nav-actions {
  justify-content: space-between;

  .el-button {
    flex: 1;
  }
}

@media (max-width: 1180px) {
  .grading-main {
    grid-template-columns: 270px minmax(0, 1fr);
  }

  .score-panel {
    grid-column: 1 / -1;
  }
}
</style>
