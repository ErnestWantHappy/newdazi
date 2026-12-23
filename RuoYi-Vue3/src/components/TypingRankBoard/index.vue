<template>
  <section v-if="visible" class="typing-rank-board" :class="{ 'is-collapsed': collapsed }">
    <button
      class="rank-board-header"
      type="button"
      :aria-expanded="collapsed ? 'false' : 'true'"
      @click="collapsed = !collapsed"
    >
      <span class="title-wrap">
        <span class="live-dot" />
        <strong>打字争霸榜</strong>
        <span class="total-pill">{{ total }}人</span>
      </span>
      <span class="collapse-hint">{{ collapsed ? '展开' : '收起' }}</span>
    </button>

    <div v-show="!collapsed" class="rank-board-body">
      <div v-if="!top.length" class="rank-empty">
        <span class="empty-lightning">⚡</span>
        <span>等待同学开始打字…</span>
      </div>

      <template v-else>
        <div class="rank-section">
          <div class="rank-section-title">
            <span>🏆 班级前三</span>
            <span class="refresh-hint">每5秒刷新</span>
          </div>
          <div class="rank-list">
            <div
              v-for="entry in top"
              :key="`top-${entry.studentId}`"
              class="rank-row"
              :class="rowClass(entry)"
            >
              <span class="rank-no" :class="`rank-no-${entry.rank}`">{{ medal(entry.rank) }}</span>
              <span class="rank-person">
                <strong>{{ displayName(entry) }}</strong>
                <small v-if="entry.finalResult === false">预估</small>
              </span>
              <span class="rank-score">
                <strong>{{ Number(entry.score || 0).toFixed(0) }}</strong>
                <small>{{ entry.typingSpeed || 0 }}字/分</small>
              </span>
            </div>
          </div>
        </div>

        <div class="rank-section">
          <div class="rank-section-title">
            <span>🎯 我附近的对手</span>
          </div>
          <div v-if="selfRank" class="self-summary">我的名次 <strong>{{ selfRank }}/{{ total }}</strong></div>
          <div v-if="nearby.length" class="rank-list">
            <div
              v-for="entry in nearbyVisible"
              :key="`near-${entry.studentId}`"
              class="rank-row"
              :class="rowClass(entry)"
            >
              <span class="rank-no">{{ entry.rank }}</span>
              <span class="rank-person">
                <strong>{{ displayName(entry) }}</strong>
                <small v-if="entry.finalResult === false">预估</small>
              </span>
              <span class="rank-score">
                <strong>{{ Number(entry.score || 0).toFixed(0) }}</strong>
                <small>{{ entry.typingSpeed || 0 }}字/分</small>
              </span>
            </div>
          </div>
          <div v-else class="rank-self-hint">
            继续输入，进入榜单后会显示你和前后同学的名次。
          </div>
        </div>
      </template>
    </div>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { getTypingRankSnapshot, reportTypingRank } from '@/api/business/typingRank'

const props = defineProps({
  lessonId: { type: [String, Number], default: '' },
  questionId: { type: [String, Number], default: '' },
  answer: { type: String, default: '' },
  running: { type: Boolean, default: false },
  reportReady: { type: Boolean, default: true },
  refreshToken: { type: Number, default: 0 }
})

const enabled = ref(true)
// 组件挂在打字题卡片内部（普通文档流），不再悬浮；打字中默认展开，结束后默认折叠。
const collapsed = ref(!props.running)
const top = ref([])
const nearby = ref([])
const total = ref(0)
const selfRank = ref(null)
const previousRanks = ref(new Map())
const upIds = ref(new Set())
const downIds = ref(new Set())
let timer = null
let disposed = false
let loading = false
let requestSeq = 0
let pendingRefresh = false
let clearHighlightTimer = null

const visible = computed(() =>
  enabled.value && Boolean(props.lessonId) && Boolean(props.questionId)
)

// 后端最多返回自己前后各 3 名（共 7 行），这里只显示前 5 行：自己一定在其中，窄栏高度更可控。
const nearbyVisible = computed(() => nearby.value.slice(0, 5))

function displayName(entry) {
  return entry.studentNo
    ? `${entry.studentNo} ${entry.studentName || ''}`.trim()
    : (entry.studentName || '同学')
}

function medal(rank) {
  return rank === 1 ? '🥇' : rank === 2 ? '🥈' : rank === 3 ? '🥉' : String(rank)
}

function rowClass(entry) {
  return {
    'is-self': !!entry.self,
    'is-first': entry.rank === 1,
    'is-up': upIds.value.has(String(entry.studentId)),
    'is-down': downIds.value.has(String(entry.studentId))
  }
}

function applySnapshot(data) {
  if (!data) return
  enabled.value = data.enabled !== false
  if (!enabled.value) {
    top.value = []
    nearby.value = []
    total.value = 0
    selfRank.value = null
    return
  }
  const nextRanks = new Map()
  const nextUp = new Set()
  const nextDown = new Set()
  const all = [...(data.top || []), ...(data.nearby || [])]
  all.forEach((entry) => {
    const key = String(entry.studentId)
    nextRanks.set(key, Number(entry.rank))
    const previous = previousRanks.value.get(key)
    if (previous != null && Number(entry.rank) < previous) nextUp.add(key)
    if (previous != null && Number(entry.rank) > previous) nextDown.add(key)
  })
  previousRanks.value = nextRanks
  top.value = data.top || []
  nearby.value = data.nearby || []
  total.value = Number(data.total || 0)
  selfRank.value = data.selfRank == null ? null : Number(data.selfRank)
  upIds.value = nextUp
  downIds.value = nextDown
  if (clearHighlightTimer) clearTimeout(clearHighlightTimer)
  clearHighlightTimer = setTimeout(() => {
    upIds.value = new Set()
    downIds.value = new Set()
  }, 1400)
}

async function tick(force = false) {
  if (disposed || !props.lessonId || !props.questionId) return
  if (loading) {
    if (force) {
      pendingRefresh = true
      requestSeq++
    }
    return
  }
  loading = true
  const seq = ++requestSeq
  try {
    const params = {
      lessonId: props.lessonId,
      questionId: props.questionId
    }
    const shouldReport = props.running && props.reportReady && Boolean(props.answer)
    const response = shouldReport
      ? await reportTypingRank({ ...params, answer: props.answer })
      : await getTypingRankSnapshot(params)
    if (!disposed && seq === requestSeq) applySnapshot(response?.data)
  } catch {
    // 课堂网络抖动时不弹错，下一轮自动恢复。
  } finally {
    loading = false
    if (pendingRefresh && !disposed) {
      pendingRefresh = false
      tick()
    }
  }
}

function restartTimer(force = false) {
  if (timer) clearInterval(timer)
  tick(force)
  timer = setInterval(() => tick(false), 5000)
}

// 打字开始默认展开，交卷或时间到后默认折叠；学生手动切换只在本次状态内有效。
watch(() => props.running, (running) => {
  collapsed.value = !running
})

watch(
  () => [props.running, props.refreshToken, props.reportReady],
  ([running, refreshToken, reportReady], [prevRunning, prevToken, prevReady]) => {
    const runningChanged = running !== prevRunning
    const tokenChanged = refreshToken !== prevToken
    const readyToReport = Boolean(reportReady && !prevReady && running && props.answer)
    if (runningChanged || tokenChanged || readyToReport) {
      restartTimer(true)
    }
  }
)

watch(() => [props.lessonId, props.questionId], () => {
  previousRanks.value = new Map()
  top.value = []
  nearby.value = []
  total.value = 0
  selfRank.value = null
  enabled.value = true
  restartTimer(true)
})

onMounted(() => restartTimer())
onBeforeUnmount(() => {
  disposed = true
  if (timer) clearInterval(timer)
  if (clearHighlightTimer) clearTimeout(clearHighlightTimer)
})
</script>

<style scoped>
/* 内嵌在打字题左侧统计栏（提交按钮下方）里：占普通文档流，永远不会盖住任何按钮或其他页面。 */
.typing-rank-board {
  width: 100%;
  margin-top: 0;
  border: 1px solid rgba(64, 158, 255, 0.28);
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
  color: #1d2129;
  font-size: 10px;
  line-height: 1.35;
}

.rank-board-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-height: 24px;
  padding: 3px 7px;
  border: 0;
  cursor: pointer;
  color: #fff;
  background: linear-gradient(120deg, #1d39c4 0%, #2f54eb 46%, #722ed1 100%);
}

.title-wrap {
  display: inline-flex;
  align-items: center;
  min-width: 0;
  gap: 4px;
  font-size: 11px;
}

.title-wrap strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.live-dot {
  width: 5px;
  height: 5px;
  flex: 0 0 5px;
  border-radius: 50%;
  background: #52c41a;
  box-shadow: 0 0 0 0 rgba(82, 196, 26, 0.6);
  animation: live-pulse 1.6s infinite;
}

.total-pill {
  flex: 0 0 auto;
  padding: 0 5px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.2);
  font-size: 9px;
}

.collapse-hint {
  flex: 0 0 auto;
  font-size: 9px;
  opacity: 0.8;
}

/* 左栏只有约 160px 内容宽，固定单列；高度按视口比例封顶。 */
.rank-board-body {
  display: grid;
  grid-template-columns: 1fr;
  gap: 5px;
  box-sizing: border-box;
  max-height: clamp(150px, 32vh, 300px);
  overflow-y: auto;
  padding: 5px 6px 6px;
}

.rank-section {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 4px;
}

.rank-section-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  font-size: 10px;
  font-weight: 700;
  color: #4e5969;
}

.refresh-hint {
  font-size: 8px;
  font-weight: 400;
  color: #86909c;
}

.rank-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.rank-row {
  display: flex;
  align-items: center;
  gap: 4px;
  min-height: 19px;
  padding: 1px 4px;
  border-radius: 6px;
  background: #f7f8fa;
  border: 1px solid transparent;
  transition: background 0.35s ease, border-color 0.35s ease;
}

.rank-row.is-first {
  background: linear-gradient(100deg, #fffbe6, #fff7e6);
  border-color: #ffd591;
}

.rank-row.is-self {
  border-color: #409eff;
  background: #ecf5ff;
  box-shadow: inset 3px 0 0 #409eff;
}

.rank-row.is-up {
  animation: rank-up-flash 1.2s ease;
}

.rank-row.is-down {
  animation: rank-down-flash 1.2s ease;
}

.rank-no {
  width: 16px;
  flex: 0 0 16px;
  text-align: center;
  font-size: 10px;
  font-weight: 800;
  color: #86909c;
}

.rank-no-1 {
  font-size: 12px;
}

.rank-no-2,
.rank-no-3 {
  font-size: 11px;
}

.rank-person {
  display: flex;
  flex: 1;
  min-width: 0;
  align-items: center;
  gap: 4px;
}

.rank-person strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 10.5px;
  font-weight: 600;
  color: #1d2129;
}

.rank-person small {
  flex: 0 0 auto;
  padding: 0 2px;
  border-radius: 3px;
  font-size: 8px;
  color: #d46b08;
  background: #fff3e0;
}

.rank-score {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-end;
  line-height: 1.1;
}

.rank-score strong {
  font-size: 11px;
  color: #2f54eb;
}

.rank-score small {
  font-size: 8px;
  color: #86909c;
}

.self-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 3px 5px;
  border-radius: 5px;
  font-size: 9px;
  color: #1d39c4;
  background: #f0f5ff;
  border: 1px dashed #91caff;
}

.self-summary strong {
  font-size: 10px;
  font-weight: 700;
}

.rank-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 6px;
  color: #86909c;
  font-size: 10px;
}

.empty-lightning {
  font-size: 14px;
}

.rank-self-hint {
  padding: 3px 5px;
  border-radius: 5px;
  color: #86909c;
  background: #f7f8fa;
  font-size: 9px;
  line-height: 1.5;
}

@keyframes live-pulse {
  0% { box-shadow: 0 0 0 0 rgba(82, 196, 26, 0.62); }
  70% { box-shadow: 0 0 0 6px rgba(82, 196, 26, 0); }
  100% { box-shadow: 0 0 0 0 rgba(82, 196, 26, 0); }
}

@keyframes rank-up-flash {
  0% { background: #f6ffed; border-color: #b7eb8f; }
  100% { background: #f7f8fa; }
}

@keyframes rank-down-flash {
  0% { background: #fff1f0; border-color: #ffa39e; }
  100% { background: #f7f8fa; }
}

/* 手机窄屏：统计栏变成整行，榜单仍单列，高度再压一档。 */
@media (max-width: 768px) {
  .rank-board-body {
    max-height: clamp(120px, 26vh, 220px);
  }
}

/* 矮屏（老机房 1024×600 之类）：再压一档。 */
@media (max-height: 620px) {
  .rank-board-body {
    max-height: 28vh;
  }

  .rank-row {
    min-height: 18px;
  }
}
</style>
