<script setup>
import { computed, onBeforeUnmount, onMounted, shallowRef } from 'vue'

const props = defineProps({ data: { type: Object, required: true } })
const root = shallowRef(null)
const width = shallowRef(0)
let observer
const lines = computed(() => (props.data.lines || []).map(line => ({
  ...line,
  chars: (line.chars || []).map(char => {
    const [left, top, right, bottom] = char.bbox
    return {
      text: char.text,
      style: {
        left: `${left * 100}%`, top: `${top * 100}%`,
        width: `${(right - left) * 100}%`, height: `${(bottom - top) * 100}%`,
        fontSize: `${Math.max(1, (bottom - top) * width.value * props.data.height / props.data.width * 0.9)}px`
      }
    }
  })
})))

onMounted(() => {
  width.value = root.value?.clientWidth || 0
  // 旧浏览器没有 ResizeObserver 时退回窗口尺寸监听，缩放仍能重新对齐。
  if (typeof ResizeObserver === 'undefined') {
    window.addEventListener('resize', measure)
    return
  }
  observer = new ResizeObserver(measure)
  observer.observe(root.value)
})
onBeforeUnmount(() => {
  observer?.disconnect()
  window.removeEventListener('resize', measure)
})

function measure(entries) {
  width.value = entries?.[0]?.contentRect?.width ?? root.value?.clientWidth ?? 0
}
</script>

<template>
  <div ref="root" class="page-text-layer" aria-label="可选择的教材文字">
    <!-- 首帧还没量到页宽时先不渲染单字：按 0 宽度算出的字号只有 1px，会闪一下且容易点偏。 -->
    <template v-if="width > 0">
      <template v-for="(line, index) in lines" :key="index"><span v-for="(char, charIndex) in line.chars" :key="`${index}-${charIndex}`" class="text-char" :style="char.style">{{ char.text }}</span><span class="line-break">{{ '\n' }}</span></template>
    </template>
  </div>
</template>

<style scoped>
.page-text-layer { position: absolute; inset: 0; overflow: hidden; cursor: text; user-select: text; -webkit-user-select: text; color: transparent; line-height: 1; }
.text-char { position: absolute; display: inline-block; white-space: pre; color: transparent; font-family: sans-serif; }
.text-char::selection, .line-break::selection { color: transparent; background: rgba(30, 122, 235, 0.32); }
.line-break { white-space: pre; font-size: 0; }
</style>
