import { computed, onBeforeUnmount, shallowReactive, shallowRef, watch } from 'vue'
import { getTextbookPageText } from '@/api/business/textbook'

/** 同一阅读器内共用原页文字和侧栏结果，换册或离开即清理。 */
export function usePageText(bookId, pageNo) {
  const selecting = shallowRef(false)
  const panelVisible = shallowRef(false)
  const entries = shallowReactive(new Map())
  const current = computed(() => entries.get(pageNo.value))
  const requests = new Map()
  let generation = 0

  async function load(force = false) {
    const id = bookId.value
    const page = pageNo.value
    if (!id || !page || requests.has(page)) return
    if (!force && entries.has(page)) return
    const ticket = generation
    const controller = new AbortController()
    requests.set(page, controller)
    entries.set(page, { loading: true, data: null, error: '' })
    try {
      const result = await getTextbookPageText(id, page, controller.signal)
      if (ticket === generation) entries.set(page, { loading: false, data: result.data, error: '' })
    } catch (error) {
      if (ticket === generation && !controller.signal.aborted) {
        entries.set(page, { loading: false, data: null, error: error?.message || '本页文字暂时无法提取，请稍后重试' })
      }
    } finally {
      if (ticket === generation) {
        requests.delete(page)
        // 只保留最近使用的少量页面，避免整册单字节点占用内存。
        for (const key of entries.keys()) {
          if (entries.size <= 8) break
          if (key !== pageNo.value && !requests.has(key)) entries.delete(key)
        }
      }
    }
  }

  function clear() {
    generation += 1
    requests.forEach(controller => controller.abort())
    requests.clear()
    entries.clear()
  }

  watch(bookId, clear, { flush: 'sync' })
  watch([bookId, pageNo, selecting, panelVisible], () => {
    if (selecting.value || panelVisible.value) load()
  }, { immediate: true })
  onBeforeUnmount(clear)

  return { selecting, panelVisible, entries, current, retry: () => load(true) }
}
