<script setup>
import { shallowRef, watch } from 'vue'
import useUserStore from '@/store/modules/user'
import { getCompanion } from '@/api/business/companion'
import { useCompanionEntry } from '@/composables/useCompanionEntry'

const props = defineProps({
  scene: { type: String, required: true },
  lessonId: { type: [Number, String], required: true },
  entryYear: String,
  classCode: String
})

const user = useUserStore()
const available = shallowRef(false)
const { opening, open, cancel } = useCompanionEntry()

watch(() => [props.scene, props.lessonId, props.entryYear, props.classCode, user.id, user.currentDeptId],
  async ([scene, lessonId, entryYear, classCode, userId], _, onCleanup) => {
    cancel()
    available.value = false
    if (!userId || !lessonId || (scene === 'classroom' && !user.roles.includes('teacher'))) return
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    try {
      const { data } = await getCompanion(scene, { lessonId, entryYear, classCode }, controller.signal)
      if (!controller.signal.aborted) available.value = data === true
    } catch {
      // 检查失败时隐藏入口，原课程和课堂监控照常使用。
    }
  }, { immediate: true })

function openCurrent() {
  open(props.scene, { lessonId: props.lessonId, entryYear: props.entryYear, classCode: props.classCode })
}
</script>

<template>
  <el-button v-if="available" size="small" type="primary" link :loading="opening" @click="openCurrent">
    {{ scene === 'student' ? '打开智能学伴' : '学伴上课' }}
  </el-button>
</template>
