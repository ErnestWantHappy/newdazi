<template>
  <transition name="rank-board">
    <aside v-if="visible" class="typing-rank-board" :class="{ 'is-collapsed': collapsed }">
      <button class="rank-board-header" type="button" @click="collapsed = !collapsed">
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
          <div class="rank-section-title">
            <span>🏆 班级前三</span>
            <span class="refresh-hint">每5秒刷新</span>
          </div>
          <div class="rank-list top-list">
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
                <small>{{ entry.typingSpeed || 0 }} 字/分</small>
              </span>
            </div>
          </div>

          <div v-if="selfRank" class="self-summary">
            <span>我的名次</span>
            <strong>{{ selfRank }} / {{ total }}</strong>
          </div>

          <template v-if="nearby.length">
            <div class="rank-section-title nearby-title">
              <span>🎯 我附近的对手</span>
            </div>
            <div class="rank-list nearby-list">
              <div
                v-for="entry in nearby"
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
                  <small>{{ entry.typingSpeed || 0 }} 字/分</small>
                </span>
              </div>
            </div>
          </template>

          <div v-else-if="!selfRank" class="rank-self-hint">
            继续输入，进入榜单后会显示你和前后同学的名次。
          </div>
        </template>
      </div>
    </aside>
  </transition>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { getTypingRankSnapshot, reportTypingRank } from '@/api/business/typingRank'

const props = defineProps({
  lessonId: { type: [String, Number], default: '' },
  questionId: { type: [String, Number], default: '' },
  answer: { type: String, default: '' },
  running: { type: Boolean, default: false }
})

const enabled = ref(true)
const collapsed = ref(false)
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
let clearHighlightTimer = null

const visible = computed(() =>
  enabled.value && Boolean(props.lessonId) && Boolean(props.questionId)
)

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

async function tick() {
  if (disposed || loading || !props.lessonId || !props.questionId) return
  loading = true
  try {
    const params = {
      lessonId: props.lessonId,
      questionId: props.questionId
    }
    const response = props.running && props.answer
      ? await reportTypingRank({ ...params, answer: props.answer })
      : await getTypingRankSnapshot(params)
    if (!disposed) applySnapshot(response?.data)
  } catch {
    // 课堂网络抖动时不弹错，下一轮自动恢复。
  } finally {
    loading = false
  }
}

function restartTimer() {
  if (timer) clearInterval(timer)
  tick()
  timer = setInterval(tick, 5000)
}

watch(() => [props.lessonId, props.questionId], () => {
  previousRanks.value = new Map()
  top.value = []
  nearby.value = []
  total.value = 0
  selfRank.value = null
  enabled.value = true
  restartTimer()
})

onMounted(restartTimer)
onBeforeUnmount(() => {
  disposed = true
  if (timer) clearInterval(timer)
  if (clearHighlightTimer) clearTimeout(clearHighlightTimer)
})
</script>

<style scoped>
.typing-rank-board {
  position: fixed;
  top: 92px;
  right: 18px;
  z-index: 2600;
  width: 310px;
  border-radius: 14px;
  overflow: hidden;
  background: rgba(255, 255, 255, 0.97);
  border: 1px solid rgba(64, 158, 255, 0.22);
  box-shadow: 0 16px 38px rgba(31, 45, 61, 0.16);
  backdrop-filter: blur(10px);
}

.typing-rank-board.is-collapsed {
  width: 220px;
}

.rank-board-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  border: 0;
  padding: 12px 14px;
  cursor: pointer;
  color: #fff;
  background: linear-gradient(120deg, #1d39c4 0%, #2f54eb 46%, #722ed1 100%);
}

.title-wrap {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 14px;
}

.live-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #52c41a;
  box-shadow: 0 0 0 0 rgba(82, 196, 26, 0.6);
  animation: live-pulse 1.6s infinite;
}

.total-pill {
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.2);
  font-size: 11px;
}

.collapse-hint {
  font-size: 11px;
  opacity: 0.72;
}

.rank-board-body {
  max-height: min(62vh, 560px);
  overflow-y: auto;
  padding: 10px 10px 12px;
}

.rank-section-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 3px 4px 7px;
  font-size: 12px;
  font-weight: 700;
  color: #4e5969;
}

.refresh-hint {
  font-size: 10px;
  font-weight: 400;
  color: #86909c;
}

.nearby-title {
  margin-top: 10px;
}

.rank-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.rank-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 45px;
  padding: 7px 8px;
  border-radius: 9px;
  background: #f7f8fa;
  border: 1px solid transparent;
  transition: transform 0.35s ease, background 0.35s ease, border-color 0.35s ease;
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
  width: 28px;
  flex: 0 0 28px;
  text-align: center;
  font-size: 14px;
  font-weight: 800;
  color: #86909c;
}

.rank-no-1 {
  font-size: 19px;
}

.rank-no-2,
.rank-no-3 {
  font-size: 17px;
}

.rank-person {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.rank-person strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: #1d2129;
}

.rank-person small {
  width: fit-content;
  margin-top: 2px;
  padding: 0 4px;
  border-radius: 3px;
  font-size: 9px;
  color: #d46b08;
  background: #fff3e0;
}

.rank-score {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  line-height: 1.1;
}

.rank-score strong {
  font-size: 17px;
  color: #2f54eb;
}

.rank-score small {
  margin-top: 2px;
  font-size: 9px;
  color: #86909c;
}

.self-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 9px;
  padding: 8px 10px;
  border-radius: 8px;
  font-size: 12px;
  color: #1d39c4;
  background: linear-gradient(100deg, #f0f5ff, #e6f7ff);
  border: 1px dashed #91caff;
}

.self-summary strong {
  font-size: 15px;
}

.rank-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 24px 8px;
  color: #86909c;
  font-size: 12px;
}

.empty-lightning {
  font-size: 28px;
}

.rank-self-hint {
  margin-top: 10px;
  padding: 9px 10px;
  border-radius: 8px;
  color: #86909c;
  background: #f7f8fa;
  font-size: 11px;
  line-height: 1.6;
}

@keyframes live-pulse {
  0% { box-shadow: 0 0 0 0 rgba(82, 196, 26, 0.62); }
  70% { box-shadow: 0 0 0 8px rgba(82, 196, 26, 0); }
  100% { box-shadow: 0 0 0 0 rgba(82, 196, 26, 0); }
}

@keyframes rank-up-flash {
  0% { transform: translateY(6px); background: #f6ffed; border-color: #b7eb8f; }
  100% { transform: translateY(0); }
}

@keyframes rank-down-flash {
  0% { transform: translateY(-6px); background: #fff1f0; border-color: #ffa39e; }
  100% { transform: translateY(0); }
}

.rank-board-enter-active,
.rank-board-leave-active {
  transition: opacity 0.25s ease, transform 0.25s ease;
}

.rank-board-enter-from,
.rank-board-leave-to {
  opacity: 0;
  transform: translateX(20px);
}

@media (max-width: 768px) {
  .typing-rank-board,
  .typing-rank-board.is-collapsed {
    top: auto;
    right: 10px;
    bottom: 10px;
    left: 10px;
    width: auto;
    max-height: 52vh;
  }

  .rank-board-body {
    max-height: 42vh;
  }
}
</style>
