<template>
  <el-dialog v-model="visible" :title="title" width="min(420px, 92vw)" append-to-body
    :close-on-click-modal="false" :show-close="!busy" :close-on-press-escape="!busy" @closed="clear">
    <el-alert v-if="reset && !masked" type="warning" :closable="false"
      title="尚未绑定手机长号，请联系学校管理员重置密码，登录后再绑定本人手机号。" />
    <el-form v-else label-position="top" @submit.prevent="submit">
      <p class="hint">{{ masked ? '已绑定手机 ' + masked : '绑定本人手机长号，忘记密码时可通过短信找回。' }}</p>
      <template v-if="!reset">
        <el-form-item label="当前登录密码">
          <el-input v-model="form.password" type="password" autocomplete="current-password" show-password />
        </el-form-item>
        <el-form-item :label="masked ? '新手机长号' : '手机长号'">
          <el-input v-model.trim="form.mobile" maxlength="11" inputmode="tel" placeholder="请输入11位手机号" />
        </el-form-item>
      </template>
      <el-form-item v-for="item in fields" :key="item.key" :label="item.label">
        <el-input v-model.trim="form[item.key]" maxlength="6" inputmode="numeric" placeholder="6位验证码">
          <template #append>
            <el-button :disabled="busy || !!ticks[item.key]" @click="send(item.key)">
              {{ ticks[item.key] ? ticks[item.key] + '秒后重发' : '获取验证码' }}
            </el-button>
          </template>
        </el-input>
      </el-form-item>
      <template v-if="reset">
        <el-form-item label="新密码">
          <el-input v-model="form.password" type="password" show-password autocomplete="new-password" placeholder="6至20位，含大小写字母、数字和特殊字符" />
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input v-model="repeat" type="password" autocomplete="new-password" show-password />
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="visible = false">{{ reset ? '返回登录' : masked ? '取消' : '稍后再说' }}</el-button>
      <el-button v-if="!reset || masked" type="primary" :loading="busy" @click="submit">
        {{ reset ? '重置密码' : masked ? '确认更换' : '确认绑定' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import useUserStore from '@/store/modules/user'

const props = defineProps({ ticket: String, auto: Boolean })
const emit = defineEmits(['done'])
const store = useUserStore()
const reset = computed(() => !!props.ticket)
const visible = ref(false)
const busy = ref(false)
const masked = ref('')
const repeat = ref('')
const form = reactive({})
const ticks = reactive({ code: 0, oldCode: 0 })
const title = computed(() => reset.value ? '找回登录密码' : masked.value ? '更换安全手机号' : '绑定手机长号')
const fields = computed(() => !reset.value && masked.value
  ? [{ key: 'oldCode', label: '原手机验证码' }, { key: 'code', label: '新手机验证码' }]
  : [{ key: 'code', label: '短信验证码' }])
let timer
function clear() {
  clearInterval(timer)
  Object.assign(form, { mobile: '', password: '', code: '', oldCode: '' })
  repeat.value = ''
  ticks.code = ticks.oldCode = 0
}
onBeforeUnmount(clear)

function api(path, data) {
  return request({
    url: '/teacher/security/' + path, method: data ? 'post' : 'get', data,
    headers: { repeatSubmit: false, isToken: !reset.value },
    silentError: props.auto && path === 'status'
  })
}
async function open() {
  if (busy.value) return
  const identity = store.token
  const ticket = props.ticket
  busy.value = true
  try {
    const result = ticket ? await api('reset/info', { ticket }) : await api('status')
    if (identity !== store.token || ticket !== props.ticket || !result.enabled) return
    if (props.auto && result.masked) return
    clear()
    masked.value = result.masked
    if (!ticket && !masked.value && /^1[3-9]\d{9}$/.test(store.name)) form.mobile = store.name
    visible.value = true
    timer = setInterval(() => {
      for (const key of Object.keys(ticks)) if (ticks[key]) ticks[key]--
    }, 1000)
  } catch { /* 请求层已提示，自动提醒失败不阻塞进入系统 */ }
  finally { busy.value = false }
}
async function send(key) {
  if (busy.value || ticks[key]) return
  if (!reset.value && (!/^1[3-9]\d{9}$/.test(form.mobile) || !form.password))
    return ElMessage.warning('请填写当前密码和11位手机长号')
  busy.value = true
  try {
    if (reset.value) await api('reset/send', { ticket: props.ticket })
    else await api('send', { mobile: form.mobile, password: form.password, old: key === 'oldCode' })
    ticks[key] = 60
    ElMessage.success('验证码已发送，5分钟内有效')
  } catch { /* 请求层已提示 */ }
  finally { busy.value = false }
}
async function submit() {
  if (busy.value || (reset.value && !masked.value)) return
  if (fields.value.some(item => !/^\d{6}$/.test(form[item.key]))) return ElMessage.warning('请输入6位短信验证码')
  if (reset.value && !/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9]).{6,20}$/.test(form.password))
    return ElMessage.warning('密码须为6至20位，包含大小写字母、数字和特殊字符')
  if (reset.value && (!form.password || form.password !== repeat.value)) return ElMessage.warning('请填写两次一致的新密码')
  busy.value = true
  try {
    if (reset.value) await api('reset/confirm', { ticket: props.ticket, code: form.code, password: form.password })
    else await api('bind', { mobile: form.mobile, code: form.code, oldCode: form.oldCode })
    ElMessage.success(reset.value ? '密码已重置，请使用新密码登录' : '安全手机号已保存')
    visible.value = false
    emit('done')
  } catch { /* 请求层已提示 */ }
  finally { busy.value = false }
}
watch(() => store.token, () => { visible.value = false; clear() })
if (props.auto) {
  watch(() => [store.smsReady, store.needsSchoolSelection, store.needChangePwd, store.id], () => {
    if (store.smsReady && !store.needsSchoolSelection && !store.needChangePwd && store.id && sessionStorage.getItem('teacherBindPending')) {
      sessionStorage.removeItem('teacherBindPending')
      open()
    }
  }, { immediate: true })
}
defineExpose({ open })
</script>

<style scoped>
.hint { margin: 0 0 18px; color: var(--el-text-color-regular); line-height: 1.6; }
</style>
