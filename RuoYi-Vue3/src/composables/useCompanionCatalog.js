import { shallowRef, watch } from 'vue'
import useUserStore from '@/store/modules/user'
import { getCompanion } from '@/api/business/companion'

export function useCompanionCatalog(enabled = () => true) {
  const user = useUserStore()
  const catalog = shallowRef(null)

  watch(() => [enabled(), user.id, user.currentDeptId, user.roles], async ([active, id, , roles], _, onCleanup) => {
    catalog.value = null
    if (!active || !id || !roles.some(role => ['admin', 'teacher', 'researcher'].includes(role))) return
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    try {
      const { data } = await getCompanion('catalog', undefined, controller.signal)
      if (!controller.signal.aborted) catalog.value = data
    } catch {
      // 学伴是可选入口，查询失败时保留正常教材阅读。
    }
  }, { immediate: true })

  return catalog
}
