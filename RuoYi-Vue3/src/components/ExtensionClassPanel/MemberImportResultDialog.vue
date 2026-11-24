<script setup>
import { computed, useTemplateRef } from 'vue'
import { formatClassLabel } from './memberUtils'

const props = defineProps({
  result: { type: Object, default: null }
})
const visible = defineModel({ type: Boolean, default: false })
const resultBodyRef = useTemplateRef('resultBody')

const alertType = computed(() => {
  const result = props.result
  if (!result) return 'info'
  if (result.errorCount > 0 && result.successCount === 0) return 'error'
  if (result.errorCount > 0 || result.skippedCount > 0) return 'warning'
  return 'success'
})

function focusResult() {
  resultBodyRef.value?.focus?.()
}
</script>

<template>
  <el-dialog
    v-model="visible"
    title="导入结果"
    width="min(880px,96vw)"
    append-to-body
    class="member-import-result-dialog"
    @opened="focusResult"
  >
    <div
      v-if="result"
      ref="resultBody"
      class="import-result"
      tabindex="-1"
      role="status"
      aria-live="polite"
    >
      <el-alert :title="result.message || '导入完成'" :type="alertType" :closable="false" show-icon />
      <p v-if="result.sheetName || result.total" class="result-meta">
        工作表：{{ result.sheetName || '—' }} · 读取 {{ result.total }} 行
      </p>

      <section class="result-section" aria-labelledby="import-success-title">
        <h4 id="import-success-title" class="result-title">
          成功
          <span class="section-count">{{ result.successCount }}</span>
        </h4>
        <el-table
          :data="result.success"
          size="small"
          max-height="210"
          empty-text="无成功记录"
          aria-label="导入成功的行"
        >
          <el-table-column label="行号" width="64">
            <template #default="{ row }">{{ row.row ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="姓名" min-width="90">
            <template #default="{ row }">{{ row.name || '—' }}</template>
          </el-table-column>
          <el-table-column label="入学年份" width="92">
            <template #default="{ row }">{{ row.entryYear || '—' }}</template>
          </el-table-column>
          <el-table-column label="班级" width="100">
            <template #default="{ row }">
              {{ row.classCode ? formatClassLabel(row.entryYear, row.classCode) : '—' }}
            </template>
          </el-table-column>
          <el-table-column prop="message" label="结果说明" min-width="160" />
        </el-table>
      </section>

      <section class="result-section" aria-labelledby="import-skipped-title">
        <h4 id="import-skipped-title" class="result-title">
          跳过
          <span class="section-count">{{ result.skippedCount }}</span>
        </h4>
        <el-table
          :data="result.skipped"
          size="small"
          max-height="210"
          empty-text="无跳过记录"
          aria-label="导入时跳过的行"
        >
          <el-table-column label="行号" width="64">
            <template #default="{ row }">{{ row.row ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="姓名" min-width="90">
            <template #default="{ row }">{{ row.name || '—' }}</template>
          </el-table-column>
          <el-table-column label="入学年份" width="92">
            <template #default="{ row }">{{ row.entryYear || '—' }}</template>
          </el-table-column>
          <el-table-column label="班级" width="100">
            <template #default="{ row }">
              {{ row.classCode ? formatClassLabel(row.entryYear, row.classCode) : '—' }}
            </template>
          </el-table-column>
          <el-table-column prop="message" label="跳过原因" min-width="160" />
        </el-table>
      </section>

      <section class="result-section" aria-labelledby="import-error-title">
        <h4 id="import-error-title" class="result-title">
          错误
          <span class="section-count">{{ result.errorCount }}</span>
        </h4>
        <el-table
          :data="result.errors"
          size="small"
          max-height="210"
          empty-text="无错误记录"
          aria-label="导入出错的行"
        >
          <el-table-column label="行号" width="64">
            <template #default="{ row }">{{ row.row ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="姓名" min-width="90">
            <template #default="{ row }">{{ row.name || '—' }}</template>
          </el-table-column>
          <el-table-column label="入学年份" width="92">
            <template #default="{ row }">{{ row.entryYear || '—' }}</template>
          </el-table-column>
          <el-table-column label="班级" width="100">
            <template #default="{ row }">
              {{ row.classCode ? formatClassLabel(row.entryYear, row.classCode) : '—' }}
            </template>
          </el-table-column>
          <el-table-column prop="message" label="错误原因" min-width="180" />
        </el-table>
      </section>
    </div>
    <template #footer>
      <el-button type="primary" @click="visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.import-result {
  border-radius: 8px;
  outline: none;
}

.import-result:focus-visible {
  box-shadow: 0 0 0 2px rgba(31, 95, 191, 0.35);
}

.result-meta {
  margin: 10px 0 0;
  color: #7a8699;
  font-size: 12px;
}

.result-section {
  margin-top: 16px;
}

.result-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 8px;
  color: #1f2d3d;
  font-size: 14px;
  font-weight: 600;
}

.section-count {
  padding: 1px 8px;
  border-radius: 999px;
  background: #eef4ff;
  color: #1f5fbf;
  font-size: 12px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
}
</style>
