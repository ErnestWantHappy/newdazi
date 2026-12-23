<template>
  <div v-if="showPanel" class="class-seat-guard">
    <el-tag :type="data.guardEnabled ? 'success' : 'info'" effect="plain" size="small">
      {{ data.guardEnabled ? `本节保护 ${data.confirmedCount || 0} 人` : '本节保护未开启' }}
    </el-tag>
    <el-button
      v-if="data.enabled"
      type="primary"
      size="small"
      :disabled="!data.isCurrent"
      @click="openConfirm"
    >
      {{ data.guardEnabled ? '更新本节机位' : '确认并开启本节保护' }}
    </el-button>
    <el-button v-if="data.guardEnabled" size="small" @click="openRequests">
      换机申请<span v-if="data.pendingCount">（{{ data.pendingCount }}）</span>
    </el-button>
    <el-button v-if="data.guardEnabled" size="small" @click="openLogs">异常记录</el-button>
    <el-button
      v-if="data.guardEnabled"
      size="small"
      type="danger"
      plain
      :disabled="!data.isCurrent"
      @click="disableGuard"
    >
      关闭保护
    </el-button>
    <span v-if="!data.enabled && !loadError" class="guard-hint">机位助手未启用</span>
    <span v-else-if="!data.isCurrent && !historical" class="guard-hint">历史课堂只读</span>
    <el-button v-if="loadError" link type="primary" size="small" @click="loadOverview()">加载失败，重试</el-button>

    <el-dialog v-model="confirmVisible" title="确认本节课机位" width="920px" append-to-body>
      <el-alert
        title="只冻结老师现在确认的电脑。学生换电脑后须由老师批准，旧电脑立即失效；课程推进或关闭保护后不再生效。"
        type="info"
        :closable="false"
        show-icon
      />
      <div class="confirm-toolbar">
        <span>机房</span>
        <el-select v-model="confirmRoom" style="width: 220px" :disabled="confirmBusy" @change="reloadConfirmRoom">
          <el-option v-for="room in confirmRooms" :key="room" :value="room" :label="room" />
        </el-select>
        <span>已勾选 {{ selectedCount }} 人</span>
      </div>
      <el-table :data="confirmRows" size="small" max-height="430" border>
        <el-table-column width="54" align="center">
          <template #default="{ row }">
            <el-checkbox v-model="row.selected" :disabled="!row.selectable || confirmBusy" />
          </template>
        </el-table-column>
        <el-table-column prop="studentName" label="学生" min-width="100" />
        <el-table-column prop="studentNo" label="学号" width="90" />
        <el-table-column prop="seatName" label="识别机位" min-width="120" />
        <el-table-column prop="localIp" label="内网 IP" width="130" />
        <el-table-column label="状态" min-width="120">
          <template #default="{ row }">
            <el-tag :type="row.selectable ? 'success' : 'warning'" size="small">
              {{ stateText(row.state) }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button :disabled="confirmBusy" @click="confirmVisible = false">取消</el-button>
        <el-button type="primary" :loading="confirmBusy" :disabled="!selectedCount" @click="submitConfirm">
          冻结名单并开启保护
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="requestsVisible" title="本节换机申请" width="980px" append-to-body>
      <div class="dialog-actions">
        <el-button size="small" :loading="requestsLoading" @click="loadRequests">刷新</el-button>
        <span>仅处理当前课堂。批准后新电脑立即生效，原电脑失去授权。</span>
      </div>
      <el-table :data="requests" size="small" max-height="460" border>
        <el-table-column prop="studentName" label="学生" min-width="100" />
        <el-table-column label="申请换到" min-width="190">
          <template #default="{ row }">
            {{ row.seatName || '未命名机位' }}<span v-if="row.localIp"> · {{ row.localIp }}</span>
          </template>
        </el-table-column>
        <el-table-column label="当前授权" min-width="170">
          <template #default="{ row }">{{ row.currentSeatName || '尚未授权' }}</template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="150" show-overflow-tooltip />
        <el-table-column label="状态" width="96">
          <template #default="{ row }">
            <el-tag :type="requestStatusType(row.status)" size="small">{{ requestStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <template v-if="row.status === 'PENDING'">
              <el-button link type="primary" @click="resolveRequest(row, true)">批准</el-button>
              <el-button link type="danger" @click="resolveRequest(row, false)">拒绝</el-button>
            </template>
            <span v-else class="muted">已处理</span>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <el-dialog v-model="logsVisible" title="本节机位拦截记录" width="980px" append-to-body>
      <div class="dialog-actions">
        <el-button size="small" :loading="logsLoading" @click="loadLogs">刷新</el-button>
        <span>仅记录被拦截的敏感操作，同一学生同一动作 30 秒内合并。账号和机位不能证明实际操作人。</span>
      </div>
      <el-table :data="logs" size="small" max-height="460" border>
        <el-table-column prop="studentName" label="登录学生" min-width="100" />
        <el-table-column label="操作" width="104">
          <template #default="{ row }">{{ actionText(row.action) }}</template>
        </el-table-column>
        <el-table-column label="当时机位" min-width="180">
          <template #default="{ row }">
            {{ row.seatName || '未识别' }}<span v-if="row.localIp"> · {{ row.localIp }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="拦截原因" min-width="260" />
        <el-table-column prop="occurredAt" label="时间" width="170" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'

const props = defineProps({
  lessonId: [String, Number],
  entryYear: String,
  classCode: String,
  historical: Boolean
})
const data = ref({ enabled: false, guardEnabled: false, isCurrent: false, rows: [] })
const loadError = ref(false)
const confirmVisible = ref(false)
const confirmBusy = ref(false)
const confirmRoom = ref('')
const confirmRows = ref([])
const requestsVisible = ref(false)
const requestsLoading = ref(false)
const requests = ref([])
const logsVisible = ref(false)
const logsLoading = ref(false)
const logs = ref([])
let timer
let sequence = 0
let disposed = false
let busy = false

const showPanel = computed(() => !props.historical && props.lessonId && props.entryYear && props.classCode
  && (data.value.enabled || data.value.guardEnabled || loadError.value))
const confirmRooms = computed(() => (data.value.rooms || []).filter(room => room && room !== '未分配机房'))
const selectedCount = computed(() => confirmRows.value.filter(row => row.selected && row.selectable).length)
const scope = (roomName) => ({
  lessonId: props.lessonId,
  entryYear: props.entryYear,
  classCode: props.classCode,
  ...(roomName ? { roomName } : {})
})
const selectable = row => Boolean(row && row.deviceId && row.localIp && row.roomMatches !== false
  && !['SHARED_DEVICE', 'UNIDENTIFIED'].includes(row.state))

async function loadOverview(roomName) {
  if (props.historical || !props.lessonId || !props.entryYear || !props.classCode) {
    data.value = { enabled: false, guardEnabled: false, isCurrent: false, rows: [] }
    return
  }
  const ticket = ++sequence
  try {
    const response = await request({ url: '/business/classroom-guard/overview', params: scope(roomName) })
    if (disposed || ticket !== sequence) return
    data.value = response.data || { enabled: false, guardEnabled: false, isCurrent: false, rows: [] }
    loadError.value = false
  } catch {
    if (!disposed && ticket === sequence) loadError.value = true
  }
}

function openConfirm() {
  confirmRoom.value = data.value.roomName || confirmRooms.value[0] || ''
  confirmRows.value = []
  confirmVisible.value = true
  reloadConfirmRoom()
}

async function reloadConfirmRoom() {
  await loadOverview(confirmRoom.value)
  confirmRoom.value = data.value.roomName || confirmRoom.value
  confirmRows.value = (data.value.rows || []).map(row => ({
    ...row,
    selectable: selectable(row),
    selected: selectable(row)
  }))
}

async function submitConfirm() {
  const chosen = confirmRows.value.filter(row => row.selected && row.selectable)
  if (!chosen.length || confirmBusy.value) return
  confirmBusy.value = true
  busy = true
  try {
    await request({
      url: '/business/classroom-guard/confirm',
      method: 'post',
      data: {
        ...scope(),
        roomName: confirmRoom.value,
        students: chosen.map(row => ({
          studentId: row.studentId,
          deviceId: row.deviceId,
          localIp: row.localIp
        }))
      }
    })
    confirmVisible.value = false
    ElMessage.success(`已冻结 ${chosen.length} 名学生的本节机位，保护已开启`)
    await loadOverview()
  } catch {
    // 统一请求层已展示冲突或变化原因。
  } finally {
    confirmBusy.value = false
    busy = false
  }
}

async function disableGuard() {
  try {
    await ElMessageBox.confirm(
      '关闭后，学生在本节课不再受机位限制，当前冻结名单和待处理换机申请立即失效。确定关闭吗？',
      '关闭本节机位保护',
      { type: 'warning', confirmButtonText: '确定关闭' }
    )
  } catch {
    return
  }
  try {
    await request({ url: '/business/classroom-guard/disable', method: 'post', data: scope() })
    ElMessage.success('本节课机位保护已关闭')
    await loadOverview()
  } catch {
    // 统一请求层已提示。
  }
}

async function openRequests() {
  requestsVisible.value = true
  await loadRequests()
}

async function loadRequests() {
  requestsLoading.value = true
  try {
    const response = await request({ url: '/business/classroom-guard/requests', params: scope() })
    requests.value = response.data || []
  } catch {
    requests.value = []
  } finally {
    requestsLoading.value = false
  }
}

async function resolveRequest(row, approve) {
  try {
    await ElMessageBox.confirm(
      approve
        ? `批准 ${row.studentName} 换到“${row.seatName || row.localIp || '新机位'}”？原授权电脑会立即失效。`
        : `拒绝 ${row.studentName} 的本次换机申请？`,
      approve ? '批准换机' : '拒绝换机',
      { type: approve ? 'warning' : 'info', confirmButtonText: approve ? '确认批准' : '确认拒绝' }
    )
  } catch {
    return
  }
  try {
    await request({
      url: `/business/classroom-guard/requests/${row.requestId}/resolve`,
      method: 'post',
      data: { approve, note: approve ? '教师已核对并批准本节换机' : '教师未批准本次换机' }
    })
    ElMessage.success(approve ? '已批准换机' : '已拒绝换机')
    await Promise.all([loadRequests(), loadOverview()])
  } catch {
    // 统一请求层已提示设备占用或课程已变化。
  }
}

async function openLogs() {
  logsVisible.value = true
  await loadLogs()
}

async function loadLogs() {
  logsLoading.value = true
  try {
    const response = await request({ url: '/business/classroom-guard/logs', params: scope() })
    logs.value = response.data || []
  } catch {
    logs.value = []
  } finally {
    logsLoading.value = false
  }
}

function stateText(state) {
  return {
    NORMAL: '与常用机位一致',
    UNBOUND: '新识别机位',
    CHANGED: '与常用机位不同',
    IP_MISMATCH: '内网 IP 变化',
    SHARED_DEVICE: '设备或 IP 重复，不能授权',
    UNIDENTIFIED: '无法识别'
  }[state] || '待识别'
}
function actionText(action) {
  return {
    READ: '查看/下载作品',
    UPLOAD: '上传/暂存',
    SUBMIT: '提交作业',
    DELETE: '删除当前作品',
    PASSWORD: '修改密码',
    RUN: '运行代码',
    SWITCH: '申请换机'
  }[action] || action || '其他'
}
function requestStatusText(status) {
  return { PENDING: '待处理', APPROVED: '已批准', REJECTED: '已拒绝', CANCELLED: '已取消' }[status] || status
}
function requestStatusType(status) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELLED: 'info' }[status] || 'info'
}

watch(
  () => [props.lessonId, props.entryYear, props.classCode, props.historical],
  () => {
    clearInterval(timer)
    sequence++
    confirmVisible.value = false
    requestsVisible.value = false
    logsVisible.value = false
    loadError.value = false
    data.value = { enabled: false, guardEnabled: false, isCurrent: false, rows: [] }
    loadOverview()
    if (!disposed && !props.historical && props.lessonId && props.entryYear && props.classCode) {
      timer = setInterval(() => {
        if (!busy && !confirmVisible.value && !requestsVisible.value && !logsVisible.value) loadOverview()
      }, 5000)
    }
  },
  { immediate: true }
)

onBeforeUnmount(() => {
  disposed = true
  sequence++
  clearInterval(timer)
})
</script>

<style scoped>
.class-seat-guard {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 4px 10px;
  border-radius: 8px;
  background: #f0f9eb;
  font-size: 13px;
}
.guard-hint, .muted { color: #909399; font-size: 12px; }
.confirm-toolbar, .dialog-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin: 14px 0 10px;
  color: #606266;
  font-size: 13px;
}
</style>
