<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getPasswordSecurityAudits,
  getPasswordSecurityEvents,
  getPasswordSecuritySummary,
  handlePasswordSecurityEvent,
  markPasswordSecurityEventRead
} from '@/api/business/passwordSecurity'

const loading = ref(false)
const eventsLoading = ref(false)
const auditsLoading = ref(false)
const summary = ref({ unreadCount: 0, todayAuditCount: 0 })
const events = ref([])
const audits = ref([])

const unreadText = computed(() => {
  const count = Number(summary.value.unreadCount || 0)
  return count > 0 ? `${count} 条疑似风险未读` : '暂无未读风险提示'
})

const actionLabel = {
  SELF_CHANGE: '学生自助改密',
  TEACHER_RESET: '教师重置',
  EXTENSION_RESET: '拓展班重置',
  CLASS_LOCK: '开启密码锁定',
  CLASS_UNLOCK: '关闭密码锁定'
}

function formatTime(value) {
  if (!value) return '-'
  return String(value).replace('T', ' ').slice(0, 19)
}

function parseTargets(row) {
  try {
    const list = JSON.parse(row.targetStudentsJson || '[]')
    if (!Array.isArray(list)) return []
    return list.map(item => ({
      studentName: item.targetStudentName || item.studentName || '学生',
      classLabel: `${item.entryYear || ''}级${item.classCode || ''}班`
    }))
  } catch (error) {
    return []
  }
}

function targetSummary(row) {
  const targets = parseTargets(row)
  if (!targets.length) return `涉及 ${row.targetCount || 0} 名学生`
  const names = targets.map(item => `${item.studentName}（${item.classLabel}）`)
  if (row.targetCount > targets.length) names.push('其他班级账号已隐藏')
  return names.join('、')
}

function sourceLabel(row) {
  const type = row.sourceType === 'DEVICE' ? '同一机位' : '历史网络记录'
  return `${type}：${row.sourceLabel || row.sourceKey || '-'}`
}

async function loadSummary() {
  const response = await getPasswordSecuritySummary()
  summary.value = response?.data || { unreadCount: 0, todayAuditCount: 0 }
}

async function loadEvents() {
  eventsLoading.value = true
  try {
    const response = await getPasswordSecurityEvents(30)
    events.value = response?.data || []
  } catch (error) {
    ElMessage.error(error?.message || '密码风险事件加载失败')
  } finally {
    eventsLoading.value = false
  }
}

async function loadAudits() {
  auditsLoading.value = true
  try {
    const response = await getPasswordSecurityAudits(60)
    audits.value = response?.data || []
  } catch (error) {
    ElMessage.error(error?.message || '改密审计加载失败')
  } finally {
    auditsLoading.value = false
  }
}

async function refresh() {
  loading.value = true
  try {
    await Promise.all([loadSummary(), loadEvents(), loadAudits()])
  } finally {
    loading.value = false
  }
}

async function readEvent(row) {
  if (row.readFlag === 'Y') return
  await markPasswordSecurityEventRead(row.eventId)
  row.readFlag = 'Y'
  await loadSummary()
}

async function handleEvent(row) {
  if (row.status === 'HANDLED') return
  const result = await ElMessageBox.prompt('请填写处理说明，例如：已核实为课堂统一重置/已提醒班主任。', '处理风险事件', {
    confirmButtonText: '标记已处理',
    cancelButtonText: '取消',
    inputType: 'textarea',
    inputPlaceholder: '可留空，最多200字',
    inputValidator: value => String(value || '').length <= 200 || '处理说明不能超过200字'
  }).catch(() => null)
  if (!result) return
  await handlePasswordSecurityEvent(row.eventId, result.value || '')
  ElMessage.success('已标记为处理完成')
  await refresh()
}

onMounted(refresh)
</script>

<template>
  <div v-loading="loading" class="password-security-panel">
    <div class="security-summary">
      <div class="summary-card" :class="{ 'is-alert': Number(summary.unreadCount) > 0 }">
        <span class="summary-label">未读风险提示</span>
        <strong class="summary-value">{{ summary.unreadCount || 0 }}</strong>
        <span class="summary-hint">{{ unreadText }}</span>
      </div>
      <div class="summary-card">
        <span class="summary-label">今日改密审计</span>
        <strong class="summary-value">{{ summary.todayAuditCount || 0 }}</strong>
        <span class="summary-hint">成功与失败都会记录</span>
      </div>
      <div class="summary-card summary-card--explain">
        <span class="summary-label">判定口径</span>
        <span class="summary-hint">同一机位在 10 分钟内有至少 2 个账号自助改密成功时提醒。共用网络出口只记明细。账号和机位均不能证明实际操作人。</span>
      </div>
      <el-button :loading="loading" icon="Refresh" @click="refresh">刷新</el-button>
    </div>

    <el-card shadow="never" class="security-card">
      <template #header>
        <div class="card-title">
          <span>机位提醒与历史记录</span>
          <el-tag v-if="events.length" type="warning" effect="plain">{{ events.length }} 条</el-tag>
        </div>
      </template>
      <el-table :data="events" :loading="eventsLoading" stripe size="small">
        <el-table-column label="最近发生" width="160">
          <template #default="{ row }">{{ formatTime(row.lastChangeTime) }}</template>
        </el-table-column>
        <el-table-column label="来源" min-width="180">
          <template #default="{ row }">
            <div class="source-cell">{{ sourceLabel(row) }}</div>
            <div v-if="row.sourceType === 'DEVICE'" class="source-hint">机位助手提供的设备/座位证据</div>
            <div v-else class="source-hint">旧规则按网络地址汇总，无法确认是否同一台电脑</div>
          </template>
        </el-table-column>
        <el-table-column label="密码被修改的账号" min-width="240">
          <template #default="{ row }">
            <div class="target-text">{{ targetSummary(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.sourceType === 'IP'" type="info" effect="plain">仅供参考</el-tag>
            <el-tag v-else :type="row.status === 'HANDLED' ? 'success' : 'warning'" effect="plain">
              {{ row.status === 'HANDLED' ? '已处理' : '待处理' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.readFlag !== 'Y'" link type="primary" @click="readEvent(row)">标为已读</el-button>
            <el-button v-if="row.status !== 'HANDLED'" link type="warning" @click="handleEvent(row)">标记处理</el-button>
            <span v-if="row.status === 'HANDLED'" class="handled-hint">{{ row.handledByName || '教师' }} 已处理</span>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!eventsLoading && !events.length" description="暂无风险事件；上线后开始积累审计证据" :image-size="70" />
    </el-card>

    <el-card shadow="never" class="security-card">
      <template #header>
        <div class="card-title">
          <span>改密审计明细</span>
          <span class="card-subtitle">仅记录操作信息。自助改密时，登录账号与被改账号相同。</span>
        </div>
      </template>
      <el-table :data="audits" :loading="auditsLoading" stripe size="small" max-height="520">
        <el-table-column label="时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="动作" width="150">
          <template #default="{ row }">{{ actionLabel[row.action] || row.action }}</template>
        </el-table-column>
        <el-table-column label="结果" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.result === 'SUCCESS' ? 'success' : 'danger'" size="small" effect="plain">
              {{ row.result === 'SUCCESS' ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="被改账号" min-width="130">
          <template #default="{ row }">{{ row.targetStudentName || '-' }}<span class="muted"> / {{ row.targetUsername || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="当时登录账号" min-width="130">
          <template #default="{ row }">{{ row.operatorName || '-' }}<span class="muted"> / {{ row.operatorUsername || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="班级" width="120">
          <template #default="{ row }">{{ row.entryYear || '-' }}级{{ row.classCode || '-' }}班</template>
        </el-table-column>
        <el-table-column label="来源证据" min-width="230">
          <template #default="{ row }">
            <template v-if="row.action === 'SELF_CHANGE' && row.seatDeviceId">
              <div>{{ row.roomName || '机房未命名' }} · {{ row.seatName || '机位未命名' }}</div>
              <div>电脑内网 IP：{{ row.seatLocalIp || '未获取' }}</div>
            </template>
            <div v-else class="muted">发起操作的机位未确认</div>
            <el-popover trigger="click" placement="top" :width="280">
              <template #reference><el-button link type="primary" size="small">网络详情</el-button></template>
              <div>网络入口 IP：{{ row.requestIp || '-' }}</div>
              <div>后端直连 IP：{{ row.directIp || '-' }}</div>
              <div>多台电脑可能共用同一个入口地址。</div>
            </el-popover>
          </template>
        </el-table-column>
        <el-table-column label="常用机位登记 / 操作说明" min-width="210">
          <template #default="{ row }">{{ row.reason || '-' }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.password-security-panel { display: flex; flex-direction: column; gap: 16px; }
.security-summary { display: flex; align-items: stretch; gap: 12px; flex-wrap: wrap; }
.summary-card { min-width: 190px; padding: 14px 16px; border: 1px solid #e5e7eb; border-radius: 10px; background: #fff; display: flex; flex-direction: column; gap: 4px; }
.summary-card.is-alert { border-color: #fca5a5; background: #fff7f7; }
.summary-card--explain { flex: 1; min-width: 300px; justify-content: center; }
.summary-label { color: #6b7280; font-size: 13px; }
.summary-value { font-size: 28px; color: #111827; line-height: 1.1; }
.summary-hint { color: #6b7280; font-size: 12px; line-height: 1.5; }
.security-card { border-radius: 10px; }
.card-title { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.card-subtitle { color: #9ca3af; font-size: 12px; font-weight: normal; }
.source-cell { font-weight: 600; color: #111827; }
.source-hint { color: #9ca3af; font-size: 12px; margin-top: 3px; }
.target-text { line-height: 1.55; color: #374151; }
.muted { color: #9ca3af; }
.handled-hint { color: #16a34a; font-size: 12px; }
</style>
