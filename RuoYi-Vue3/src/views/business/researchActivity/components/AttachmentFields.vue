<template>
  <div class="attachment-fields">
    <div v-for="item in retained" :key="item.resourceId" class="existing-attachment">
      <span>{{ item.originalFileName || item.resourceName }}</span>
      <el-button icon="Delete" link type="danger" :title="`移除 ${item.originalFileName}`" @click="removeExisting(item.resourceId)" />
    </div>
    <el-upload v-model:file-list="fileList" action="#" multiple :auto-upload="false" :limit="10 - retained.length"
      accept=".zip,.rar,.7z,.pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx" :on-change="change" :on-remove="removed"
      :on-exceed="() => ElMessage.warning('每条留言最多10个附件')">
      <el-button icon="Upload">添加附件</el-button>
      <template #tip><div class="el-upload__tip">Word、PDF、Excel、PowerPoint、ZIP、RAR、7z；最多10个，每次上传合计不超过50 MB</div></template>
    </el-upload>
  </div>
</template>
<script setup>
import { ElMessage } from 'element-plus'
import { validatePackageFile, MAX_FILE_BYTES } from '../utils/resourceForm.js'
const props = defineProps({ resources: { type: Array, default: () => [] } })
const emit = defineEmits(['change'])
const fileList = ref([])
const retained = ref(props.resources.filter(item => item.resourceType === 'F'))
// 向上取整到 0.1 MB：超限时显示的合计一定大于 50.0，不会出现“共 50.0 MB 却说超过上限”
const toMb = bytes => Math.ceil(bytes / 104857.6) / 10
function sync() { emit('change', { retainedResourceIds: retained.value.map(item => item.resourceId), files: fileList.value.map(item => item.raw) }) }
function removeExisting(id) { retained.value = retained.value.filter(item => item.resourceId !== id); sync() }
function removed(_file, files) { fileList.value = files; sync() }
function change(file, files) {
  fileList.value = files
  const error = validatePackageFile(file.raw)
  const selected = files.filter(item => item.uid !== file.uid).reduce((sum, item) => sum + (item.raw?.size || 0), 0)
  const total = selected + (file.raw?.size || 0)
  if (error || total > MAX_FILE_BYTES) {
    ElMessage.error(error || `当前已选 ${toMb(selected)} MB，加上该文件共 ${toMb(total)} MB，超过 50 MB 上限，请删除部分附件或改用云盘链接。`)
    // el-upload 在 on-change 之后还会把内部列表回传给 v-model（ElMessage 渲染时会同步触发），同步剔除会被覆盖，
    // 被拒文件会留在列表并随保存请求提交；必须等回传完成后再剔除并同步。
    nextTick(() => { fileList.value = fileList.value.filter(item => item.uid !== file.uid); sync() })
    return
  }
  sync()
}
</script>
<style scoped>
.existing-attachment { display: flex; gap: 12px; align-items: center; margin-bottom: 8px; }
.existing-attachment span { overflow-wrap: anywhere; min-width: 0; }
</style>
