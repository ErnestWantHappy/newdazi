<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getPasswordSecuritySummary } from '@/api/business/passwordSecurity'

const router = useRouter()
const unreadCount = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const response = await getPasswordSecuritySummary()
    unreadCount.value = Number(response?.data?.unreadCount || 0)
  } catch (error) {
    // 首页提示不能阻断课程设置；失败时静默，教师仍可从班级管理进入审计页。
    unreadCount.value = 0
  } finally {
    loading.value = false
  }
}

function openSecurity() {
  router.push({ path: '/teacherClass', query: { tab: 'security' } })
}

onMounted(load)
</script>

<template>
  <div v-if="unreadCount > 0" class="password-risk-alert" @click="openSecurity">
    <div class="alert-main">
      <el-icon class="alert-icon"><WarningFilled /></el-icon>
      <div>
        <strong>同一机位有多个账号改密，请核实座位</strong>
        <span>系统检测到 {{ unreadCount }} 条未读风险提示，请及时核查并提醒班主任。</span>
      </div>
    </div>
    <el-button type="danger" plain size="small" :loading="loading">查看审计</el-button>
  </div>
</template>

<style scoped>
.password-risk-alert {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
  margin-bottom: 14px;
  border: 1px solid #fca5a5;
  background: linear-gradient(90deg, #fff1f2, #fff7ed);
  border-radius: 10px;
  cursor: pointer;
}
.alert-main { display: flex; align-items: center; gap: 12px; min-width: 0; }
.alert-main div { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.alert-main strong { color: #991b1b; font-size: 14px; }
.alert-main span { color: #b45309; font-size: 12px; }
.alert-icon { font-size: 24px; color: #dc2626; flex: none; }
@media (max-width: 720px) {
  .password-risk-alert { align-items: flex-start; }
  .alert-main span { line-height: 1.5; }
}
</style>
