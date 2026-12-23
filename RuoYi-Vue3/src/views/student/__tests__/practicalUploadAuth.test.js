import test from 'node:test'
import assert from 'node:assert/strict'
import vm from 'node:vm'
import { readFileSync } from 'node:fs'

const sessionSource = readFileSync(new URL('../../../utils/session.js', import.meta.url), 'utf8')
  .split(/\r?\n/).filter(line => !line.trimStart().startsWith('import ')).join('\n')
  .replaceAll('export ', '').replace('import.meta.env.VITE_APP_BASE_API', "'/api'")

const uploadAuthSource = readFileSync(new URL('../practicalUploadAuth.js', import.meta.url), 'utf8')
  .split(/\r?\n/).filter(line => !line.trimStart().startsWith('import ')).join('\n')
  .replaceAll('export ', '')

function harness(getSessionStatus = async () => ({ data: { code: 401 } })) {
  const state = {
    token: 'tok-upload',
    dialogs: [],
    calls: 0,
    now: 1000000,
    isReloginOpen: false,
  }
  const context = vm.createContext({
    axios: { create: () => ({ get: (...args) => { state.calls++; return getSessionStatus(...args) } }) },
    getToken: () => state.token,
    useUserStore: () => ({ logOut: () => Promise.resolve() }),
    ElMessageBox: {
      confirm: (message) => {
        state.dialogs.push(message)
        if (state.isReloginOpen) return new Promise(() => {})
        return Promise.reject('cancel')
      }
    },
    ElNotification: { warning() {} },
    Date: { now: () => state.now },
    document: { hidden: false },
  })
  vm.runInContext(sessionSource + '\n' + uploadAuthSource, context)
  return { context, state }
}

test('识别操作题上传组件的 HTTP 401、JSON 文本 401 与业务码 401 并强提醒重登', async () => {
  const { context: c, state } = harness()

  // 1) HTTP 401 (on-error)
  assert.equal(c.notifyPracticalUploadSessionExpired({ status: 401, message: 'Unauthorized' }), true)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(state.dialogs.length, 1)
  assert.equal(state.calls, 1)

  // 2) 返回体 code === 401 (on-success 非 200 分支)，绕过“留在当前页”静音且不重发复核请求
  assert.equal(c.notifyPracticalUploadSessionExpired({ code: 401, msg: '请求访问：/practical-upload，认证失败，无法访问系统资源' }), true)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(state.dialogs.length, 2)
  assert.equal(state.calls, 1)

  // 3) Element Plus UploadAjaxError 把服务端 JSON 字符串塞在 error.message 中
  const ajaxError = new Error('UploadAjaxError: {"msg":"认证失败，无法访问系统资源","code":401}')
  assert.equal(c.notifyPracticalUploadSessionExpired(ajaxError), true)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(state.dialogs.length, 3)
  assert.match(state.dialogs[2], /重新登录/)
})

test('非 401 上传异常不能误判为会话过期，并发多图上传 401 不重复叠出弹窗', async () => {
  let resolveConfirm
  const h = harness()
  h.context.ElMessageBox.confirm = (message) => {
    h.state.dialogs.push(message)
    return new Promise((_, reject) => { resolveConfirm = () => reject('cancel') })
  }

  assert.equal(h.context.notifyPracticalUploadSessionExpired({ code: 500, msg: '磁盘空间不足' }), false)
  assert.equal(h.context.notifyPracticalUploadSessionExpired({ status: 502, message: 'Bad Gateway' }), false)
  assert.equal(h.state.dialogs.length, 0)

  // 同时 3 张图片上传返回 401：仅弹出 1 个重登确认框
  h.context.notifyPracticalUploadSessionExpired({ status: 401 })
  h.context.notifyPracticalUploadSessionExpired({ code: 401, msg: '认证失败' })
  h.context.notifyPracticalUploadSessionExpired({ response: { status: 401 } })
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(h.state.dialogs.length, 1)
  resolveConfirm?.()
})
