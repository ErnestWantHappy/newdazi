<template>
  <div class="student-layout">
    <app-main />
    <BrandLogoLanding />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { AppMain } from './components'
import BrandLogoLanding from '@/components/BrandLogoLanding/index.vue'
import { provideStudentSeatSession } from '@/components/SeatHelper/studentSession'
import useUserStore from '@/store/modules/user'
import useStudentSeatGuardStore from '@/store/modules/studentSeatGuard'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const seatGuardStore = useStudentSeatGuardStore()
const seatHelperPaused = computed(() => route.path.startsWith('/student/county-exam'))
provideStudentSeatSession({ paused: seatHelperPaused })

function handleLayoutSeatGuardBlocked(event) {
  if (route.path.startsWith('/student/county-exam')) return
  seatGuardStore.markBlocked(event?.detail, userStore.id)
  if (route.path !== '/student/index') {
    router.replace('/student/index')
  }
}

let socket
let heartbeatTimer
let reconnectTimer
let disposed = false
let reconnectAttempts = 0
const MAX_RECONNECT_DELAY = 60000

function deviceId() {
  const key = 'classroom-presence-device-id'
  let id = localStorage.getItem(key)
  if (!id) {
    // 内网 HTTP 不提供 randomUUID，仍需生成稳定的本机终端标识以维持 Presence 连接。
    id = typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID().replace(/-/g, '')
      : `${Date.now().toString(16)}${Math.random().toString(16).slice(2)}`
    localStorage.setItem(key, id)
  }
  return id
}

function connectPresence() {
  if (disposed) return
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  socket = new WebSocket(`${protocol}//${window.location.host}/ws/presence/${deviceId()}`)
  socket.onopen = () => {
    if (disposed) { socket.close(); return }
    reconnectAttempts = 0
    heartbeatTimer = window.setInterval(() => { if (socket?.readyState === WebSocket.OPEN) socket.send('{"type":"heartbeat"}') }, 30000)
  }
  socket.onclose = () => {
    window.clearInterval(heartbeatTimer)
    if (!disposed) {
      const delay = Math.min(5000 * Math.pow(2, reconnectAttempts++), MAX_RECONNECT_DELAY)
      const jitter = Math.round(Math.random() * 1000)
      reconnectTimer = window.setTimeout(connectPresence, delay + jitter)
    }
  }
}

onMounted(() => { disposed = false; window.addEventListener('seat-guard-blocked', handleLayoutSeatGuardBlocked); connectPresence() })
onBeforeUnmount(() => { disposed = true; window.removeEventListener('seat-guard-blocked', handleLayoutSeatGuardBlocked); window.clearInterval(heartbeatTimer); window.clearTimeout(reconnectTimer); socket?.close() })
</script>

<style lang="scss" scoped>
.student-layout {
  min-height: 100vh;
}

/* AppMain 默认隐藏溢出会成为 sticky 的非滚动祖先，导致学生页顶部导航随页面滚走。 */
.student-layout :deep(.app-main) {
  overflow: visible;
}
</style>
