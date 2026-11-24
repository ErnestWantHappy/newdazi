<script setup>
import { shallowRef, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { copyToClipboard } from '@/utils/clipboard'

const props = defineProps({
  pageNo: { type: Number, required: true },
  entry: { type: Object, default: null }
})
const emit = defineEmits(['close', 'retry'])
const draft = shallowRef('')
watch(() => [props.pageNo, props.entry?.data], () => { draft.value = props.entry?.data?.text || '' }, { immediate: true })
async function copy() {
  if (!draft.value) return
  const ok = await copyToClipboard(draft.value)
  if (ok) ElMessage.success('本页文字已复制')
  else ElMessage.warning('复制未成功，请在文字框中选择文字后按 Ctrl+C')
}
</script>

<template>
  <aside class="page-text-panel" aria-label="提取本页文字">
    <header class="panel-head">
      <strong>第 {{ pageNo }} 页文字</strong>
      <el-button text size="small" @click="emit('close')">关闭</el-button>
    </header>
    <div v-if="!entry || entry.loading" class="panel-state" role="status">正在提取本页文字…</div>
    <div v-else-if="entry?.error" class="panel-state" role="alert">
      <p>{{ entry.error }}</p>
      <el-button size="small" @click="emit('retry')">重试</el-button>
    </div>
    <template v-else-if="entry?.data">
      <p class="panel-note">{{ entry.data.method === 'OCR' ? '图片识别结果，请核对错字。' : '已提取教材文字。' }}可临时修改后复制，切换页面后恢复原文。</p>
      <textarea v-if="entry.data.text" v-model="draft" class="text-draft" :aria-label="`第 ${pageNo} 页提取文字，可临时修改`" spellcheck="false" />
      <div v-else class="panel-state">本页没有识别到可复制的文字。</div>
      <el-button type="primary" :disabled="!draft" @click="copy">复制本页文字</el-button>
    </template>
  </aside>
</template>

<style scoped>
.page-text-panel { flex: 0 0 340px; width: 340px; max-width: 100%; min-height: 0; display: flex; flex-direction: column; gap: 12px; padding: 14px; box-sizing: border-box; background: #fff; border-left: 1px solid #dcdfe6; z-index: 12; }
.panel-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; color: #303133; }
.panel-note { margin: 0; font-size: 12px; line-height: 1.7; color: #737b88; }
.panel-state { padding: 24px 4px; color: #737b88; font-size: 14px; line-height: 1.7; }
.text-draft { flex: 1; min-height: 120px; width: 100%; resize: none; box-sizing: border-box; border: 1px solid #dcdfe6; border-radius: 5px; padding: 12px; font: 14px/1.9 'Microsoft YaHei', sans-serif; color: #303133; }
.text-draft:focus { outline: 2px solid #409eff; outline-offset: 1px; }
@media (max-width: 1200px) { .page-text-panel { position: absolute; right: 0; top: 0; bottom: 0; box-shadow: -6px 0 20px #0002; } }
@media (max-width: 600px) { .page-text-panel { width: min(340px, 100%); } }
</style>
