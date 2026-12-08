import { onScopeDispose, shallowRef } from 'vue'
import { ElMessage } from 'element-plus'
import { getCompanion } from '@/api/business/companion'

export function useCompanionEntry() {
  const opening = shallowRef(false)
  let pending

  function cancel() {
    if (!pending) return
    pending.controller.abort()
    pending.tab.close()
    pending = undefined
    opening.value = false
  }

  onScopeDispose(cancel)

  async function open(scene, params) {
    if (opening.value) return
    // 在点击事件里同步占好标签页，异步权限校验完成后再导航。
    const tab = window.open('about:blank', '_blank')
    if (!tab) {
      ElMessage.warning('浏览器拦截了新标签页，请允许本站打开新标签页后重试')
      return
    }
    tab.opener = null
    const doc = tab.document
    const referrer = doc.createElement('meta')
    referrer.name = 'referrer'
    referrer.content = 'no-referrer'
    doc.head.append(referrer)
    doc.title = '正在打开智能学伴'
    doc.body.textContent = '正在打开智能学伴…'

    const task = { tab, controller: new AbortController() }
    pending = task
    opening.value = true
    try {
      const { data } = await getCompanion(scene, { ...params, open: true }, task.controller.signal)
      if (pending !== task || tab.closed) return
      const url = new URL(data.url)
      if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password) {
        throw new Error('智能学伴地址有误')
      }
      if (scene === 'classroom') {
        // 原版看板由老师显式发起上课，这里只提示刚核对过的班级和课次。
        doc.title = '智能学伴上课入口'
        const heading = doc.createElement('h1')
        heading.textContent = `${data.classCode}班 · ${data.volume}第${data.lesson}课`
        const instruction = doc.createElement('p')
        instruction.textContent = '请在学伴看板用个人教师账号登录，选择上方班级和课次，再进入上课模式。'
        const link = doc.createElement('a')
        link.href = url.href
        link.rel = 'noreferrer'
        link.textContent = '打开教师看板'
        doc.body.replaceChildren(heading, instruction, link)
      } else {
        tab.location.replace(url.href)
      }
    } catch (error) {
      if (pending !== task) return
      tab.close()
      ElMessage.warning(error.response?.data?.msg || error.message || '智能学伴暂不可用，请稍后重试')
    } finally {
      if (pending === task) {
        pending = undefined
        opening.value = false
      }
    }
  }

  return { opening, open, cancel }
}
