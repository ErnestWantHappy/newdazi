import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import * as Vue from 'vue'
import { createRenderer, effectScope, nextTick, shallowRef, watch } from 'vue'

// 仅适配模块导入，直接执行生产源码；注入同一份真实 Vue，不复制状态机或调度逻辑。
const source = await readFile(new URL('../components/usePageText.js', import.meta.url), 'utf8')
const executable = source
  .replace(/^import \{([^}]+)\} from 'vue'\r?$/m, 'const {$1} = vue')
  .replace(/^import \{ getTextbookPageText \} from '@\/api\/business\/textbook'\r?\n/m, '')
  .replace('export function usePageText(', 'function usePageText(')
assert.doesNotMatch(executable, /^import |^export /m, '新增模块依赖时应明确更新加载边界')
const createUsePageText = new Function('vue', 'getTextbookPageText', `${executable}\nreturn usePageText`)

// 不需要浏览器 DOM，但必须经历真实组件卸载，不能把 onBeforeUnmount 改成空函数。
const renderer = createRenderer({
  createComment: text => ({ text }),
  createText: text => ({ text }),
  createElement: tag => ({ tag, children: [] }),
  insert(node, parent) { parent.children.push(node); node.parent = parent },
  remove(node) {
    const siblings = node.parent?.children
    if (siblings) siblings.splice(siblings.indexOf(node), 1)
  },
  parentNode: node => node.parent,
  nextSibling: () => null,
  setText(node, text) { node.text = text },
  setElementText(node, text) { node.text = text },
  patchProp() {}
})

function fixture(t, initialBook = 'book-a', initialPage = 1) {
  const calls = []
  const usePageText = createUsePageText(Vue, (book, page, signal) => {
    let resolve, reject
    // 故意不因 abort 自动结束：验证迟到响应即使忽略取消，也不能污染新状态。
    const promise = new Promise((yes, no) => { resolve = yes; reject = no })
    calls.push({ book, page, signal, resolve, reject })
    return promise
  })
  const book = shallowRef(initialBook)
  const page = shallowRef(initialPage)
  const observed = []
  let state, scope
  const app = renderer.createApp({
    setup() {
      scope = effectScope()
      scope.run(() => {
        state = usePageText(book, page)
        watch(state.current, value => observed.push(value), { immediate: true })
      })
      return () => null
    }
  })
  app.mount({ children: [] })
  let mounted = true
  const unmount = () => {
    if (!mounted) return
    app.unmount()
    scope.stop()
    mounted = false
  }
  t.after(unmount)
  return { state, book, page, calls, observed, unmount }
}

async function settle(call, data) {
  call.resolve({ code: 200, data })
  await nextTick()
  await nextTick()
}

async function fail(call, error) {
  call.reject(error)
  await nextTick()
  await nextTick()
}

const text = value => ({ text: value, lines: [{ text: value }] })

test('默认两个入口关闭，不因初始化、翻页或换册请求文字', async t => {
  const { state, calls, book, page } = fixture(t)
  assert.equal(state.selecting.value, false)
  assert.equal(state.panelVisible.value, false)
  await nextTick()
  page.value = 2
  await nextTick()
  book.value = 'book-b'
  await nextTick()
  assert.equal(calls.length, 0)
  assert.equal(state.entries.size, 0)
  assert.equal(state.current.value, undefined)
})

test('仅开侧栏即可懒加载，完成后 current 的变化能被真实 watch 观察', async t => {
  const { state, calls, observed } = fixture(t)
  state.panelVisible.value = true
  await nextTick()
  assert.equal(calls.length, 1)
  assert.equal(calls[0].book, 'book-a')
  assert.equal(calls[0].page, 1)
  assert.ok(calls[0].signal instanceof AbortSignal)
  assert.deepEqual(state.current.value, { loading: true, data: null, error: '' })
  const data = text('第一页')
  await settle(calls[0], data)
  assert.deepEqual(state.current.value, { loading: false, data, error: '' })
  assert.equal(observed[0], undefined)
  assert.ok(observed.some(value => value?.loading === true))
  assert.equal(observed.at(-1), state.current.value)
})

test('原页选字与侧栏共用同页在途请求，完成后重开和回页均命中缓存', async t => {
  const { state, page, calls } = fixture(t)
  state.selecting.value = true
  await nextTick()
  state.panelVisible.value = true
  await nextTick()
  await state.retry()
  assert.equal(calls.length, 1, '第二入口和重复重试不能发起并行请求')
  const data = text('共享文字')
  await settle(calls[0], data)
  state.selecting.value = false
  state.panelVisible.value = false
  await nextTick()
  page.value = 2
  await nextTick()
  page.value = 1
  state.panelVisible.value = true
  await nextTick()
  assert.equal(calls.length, 1)
  assert.equal(state.current.value.data, data)
})

for (const outcome of ['success', 'failure']) {
  test(`翻页后旧页迟到${outcome === 'success' ? '成功' : '失败'}，不覆盖当前页和观察结果`, async t => {
    const { state, page, calls, observed } = fixture(t)
    state.selecting.value = true
    await nextTick()
    page.value = 2
    await nextTick()
    assert.deepEqual(calls.map(call => call.page), [1, 2])
    const currentData = text('第二页')
    await settle(calls[1], currentData)
    const currentEntry = state.current.value
    const observations = observed.length
    if (outcome === 'success') await settle(calls[0], text('迟到第一页'))
    else await fail(calls[0], new Error('旧页失败'))
    assert.equal(state.current.value, currentEntry)
    assert.equal(state.current.value.data, currentData)
    assert.equal(state.current.value.error, '')
    assert.equal(observed.length, observations, '旧页更新不应触发当前页展示变化')
  })
}

test('换册同页立即清缓存并取消旧请求，旧响应和 finally 不干扰新册在途去重', async t => {
  const { state, book, page, calls } = fixture(t)
  state.panelVisible.value = true
  await nextTick()
  await settle(calls[0], text('旧册已缓存第一页'))
  page.value = 2
  await nextTick()
  const old = calls[1]
  book.value = 'book-b'
  assert.equal(old.signal.aborted, true)
  assert.equal(state.entries.size, 0, '换册清理必须同步，不能闪现旧册同页')
  assert.equal(state.current.value, undefined)
  await nextTick()
  const fresh = calls[2]
  assert.equal(fresh.book, 'book-b')
  assert.equal(fresh.page, 2)
  await settle(old, text('旧册迟到第二页'))
  assert.deepEqual(state.current.value, { loading: true, data: null, error: '' })
  state.selecting.value = true
  await nextTick()
  await state.retry()
  assert.equal(calls.length, 3, '旧请求 finally 不得删除新册同页的在途标记')
  const data = text('新册第二页')
  await settle(fresh, data)
  assert.equal(state.current.value.data, data)
  page.value = 1
  await nextTick()
  assert.equal(calls.length, 4, '新册第一页不能复用旧册缓存')
  assert.equal(calls[3].book, 'book-b')
})

test('旧册失败即使迟到，也不能把新册的成功结果改为错误', async t => {
  const { state, book, calls } = fixture(t)
  state.selecting.value = true
  await nextTick()
  book.value = 'book-b'
  await nextTick()
  const data = text('新册第一页')
  await settle(calls[1], data)
  await fail(calls[0], new Error('旧册网络失败'))
  assert.deepEqual(state.current.value, { loading: false, data, error: '' })
})

test('失败结束 loading、保留错误；显式重试清错误并能成功缓存', async t => {
  const { state, calls } = fixture(t)
  state.panelVisible.value = true
  await nextTick()
  await fail(calls[0], new Error('提取服务暂时不可用'))
  assert.deepEqual(state.current.value, {
    loading: false, data: null, error: '提取服务暂时不可用'
  })
  state.selecting.value = true
  await nextTick()
  assert.equal(calls.length, 1, '失败不应因另一入口打开而形成自动请求循环')
  const retry = state.retry()
  assert.equal(calls.length, 2)
  assert.deepEqual(state.current.value, { loading: true, data: null, error: '' })
  const data = text('重试成功')
  await settle(calls[1], data)
  await retry
  assert.deepEqual(state.current.value, { loading: false, data, error: '' })
})

test('无 message 的失败也显示可读错误，空文字成功结果可以缓存', async t => {
  const { state, calls } = fixture(t)
  state.selecting.value = true
  await nextTick()
  await fail(calls[0], {})
  assert.equal(state.current.value.loading, false)
  assert.match(state.current.value.error, /重试/)
  const retry = state.retry()
  const data = text('')
  await settle(calls[1], data)
  await retry
  state.panelVisible.value = true
  await nextTick()
  assert.equal(calls.length, 2)
  assert.deepEqual(state.current.value, { loading: false, data, error: '' })
})

test('卸载取消所有在途请求并清空缓存，迟到成功/失败不能复活状态', async t => {
  const { state, page, calls, unmount } = fixture(t)
  state.selecting.value = true
  await nextTick()
  await settle(calls[0], text('已缓存'))
  page.value = 2
  await nextTick()
  page.value = 3
  await nextTick()
  assert.equal(state.entries.size, 3)
  unmount()
  assert.ok(calls.slice(1).every(call => call.signal.aborted))
  assert.equal(state.entries.size, 0)
  assert.equal(state.current.value, undefined)
  await settle(calls[1], text('卸载后迟到'))
  await fail(calls[2], new Error('卸载后失败'))
  assert.equal(state.entries.size, 0)
  page.value = 4
  state.panelVisible.value = true
  await nextTick()
  assert.equal(calls.length, 3, '组件卸载后 watch 应停止发请求')
})

test('完成多页后缓存有界，保留当前页；命中页不重取，淘汰页回访重新加载', async t => {
  const { state, page, calls } = fixture(t)
  state.panelVisible.value = true
  await nextTick()
  for (let number = 1; number <= 12; number += 1) {
    if (number > 1) {
      page.value = number
      await nextTick()
    }
    await settle(calls.at(-1), text(`第${number}页`))
    assert.ok(state.entries.size <= 8, '已结束请求不应使缓存持续超过八页')
    assert.equal(state.current.value.data.text, `第${number}页`)
    assert.equal(state.entries.has(number), true)
  }
  assert.equal(state.entries.size, 8)
  assert.equal(state.entries.has(1), false)
  page.value = 11
  await nextTick()
  assert.equal(calls.length, 12)
  assert.equal(state.current.value.data.text, '第11页')
  page.value = 1
  await nextTick()
  assert.equal(calls.length, 13)
  assert.equal(state.current.value.loading, true)
  await settle(calls[12], text('重新提取第一页'))
  assert.equal(state.entries.size, 8)
  assert.equal(state.current.value.data.text, '重新提取第一页')
})

test('并发翻页的未完成请求不被缓存淘汰，全部结束后收敛到八页以内', async t => {
  const { state, page, calls } = fixture(t)
  state.panelVisible.value = true
  await nextTick()
  for (let number = 2; number <= 10; number += 1) {
    page.value = number
    await nextTick()
  }
  assert.equal(calls.length, 10)
  await settle(calls[9], text('当前第十页'))
  for (let index = 0; index < 9; index += 1) {
    assert.equal(state.entries.get(index + 1)?.loading, true)
  }
  for (const call of calls.slice(0, 9)) await settle(call, text(`旧页${call.page}`))
  assert.ok(state.entries.size <= 8)
  assert.equal(state.current.value.data.text, '当前第十页')
})
