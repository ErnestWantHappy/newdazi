<script setup>
import { computed, shallowRef, useTemplateRef, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as XLSX from 'xlsx'
import * as api from '@/api/business/extension'
import MemberImportResultDialog from './MemberImportResultDialog.vue'
import {
  IMPORT_TEMPLATE_HEADERS,
  buildCandidateQuery,
  buildRenamePayload,
  createLatestRequest,
  formatClassLabel,
  gradeLabelFor,
  isCanceledError,
  labelOrDash,
  normalizeCandidateFilters,
  normalizeCandidates,
  normalizeImportResult,
  normalizeMembers,
  resolveClassLabel,
  validateImportFile
} from './memberUtils'

const props = defineProps({
  extensionClass: { type: Object, default: null }
})
const visible = defineModel({ type: Boolean, default: false })
const emit = defineEmits(['changed'])

const classId = computed(() => props.extensionClass?.extension_class_id ?? null)
const drawerTitle = computed(() => `${props.extensionClass?.class_name || '拓展班'} · 成员管理`)

const members = shallowRef([])
const membersLoading = shallowRef(false)
const memberError = shallowRef('')
const memberRemoving = shallowRef(null)
const memberResetting = shallowRef(null)

const renameVisible = shallowRef(false)
const renameRow = shallowRef(null)
const renameValue = shallowRef('')
const renameSaving = shallowRef(false)
const renameError = shallowRef('')

const seatVisible = shallowRef(false)
const seatRow = shallowRef(null)
const seatValue = shallowRef(1)
const seatSaving = shallowRef(false)
const seatError = shallowRef('')

const filters = shallowRef({
  valid: true,
  schoolType: '',
  schoolTypeName: '',
  academicStartYear: null,
  grades: [],
  classCodes: [],
  classesByEntryYear: {},
  message: ''
})
const filtersLoading = shallowRef(false)
const filtersError = shallowRef('')
const selectedEntryYear = shallowRef('')
const selectedClassCode = shallowRef('')
const keyword = shallowRef('')

const candidates = shallowRef([])
const candidatesLoading = shallowRef(false)
const candidatesTruncated = shallowRef(false)
const candidateError = shallowRef('')
const chosen = shallowRef([])
const adding = shallowRef(false)
const activeTab = shallowRef('add')

const importFile = shallowRef(null)
const importing = shallowRef(false)
const importError = shallowRef('')
const importResult = shallowRef(null)
const importResultVisible = shallowRef(false)
const dragActive = shallowRef(false)

const fileInputRef = useTemplateRef('fileInput')

const memberRequests = createLatestRequest()
const filterRequests = createLatestRequest()
const searchRequests = createLatestRequest()

const gradeOptions = computed(() =>
  filters.value.grades.map(item => ({ value: item.value, label: item.label }))
)

const classOptions = computed(() => {
  if (!selectedEntryYear.value) return []
  const codes = filters.value.classesByEntryYear[selectedEntryYear.value] || []
  return codes.map(code => ({
    value: code,
    label: formatClassLabel(selectedEntryYear.value, code)
  }))
})

const classPlaceholder = computed(() => (selectedEntryYear.value ? '全部班级' : '先选择年级'))
const filtersHint = computed(() => filters.value.message)
const filtersValid = computed(() => filters.value.valid !== false)
const gradeDisabled = computed(() => !filtersValid.value || !gradeOptions.value.length)

watch(
  [visible, classId],
  ([open, id], previous = []) => {
    if (!open) {
      cancelPending()
      importResultVisible.value = false
      return
    }
    if (!id) return
    const wasOpen = Boolean(previous?.[0])
    const previousId = previous?.[1] ?? null
    if (!wasOpen || id !== previousId) {
      resetForOpen()
      void initialize()
    }
  },
  { immediate: true }
)

function resetForOpen() {
  members.value = []
  memberError.value = ''
  memberRemoving.value = null
  memberResetting.value = null
  renameVisible.value = false
  renameRow.value = null
  renameValue.value = ''
  renameSaving.value = false
  renameError.value = ''
  seatVisible.value = false
  seatRow.value = null
  seatValue.value = 1
  seatSaving.value = false
  seatError.value = ''
  filters.value = {
    valid: true,
    schoolType: '',
    schoolTypeName: '',
    academicStartYear: null,
    grades: [],
    classCodes: [],
    classesByEntryYear: {},
    message: ''
  }
  filtersError.value = ''
  selectedEntryYear.value = ''
  selectedClassCode.value = ''
  keyword.value = ''
  candidates.value = []
  candidatesTruncated.value = false
  candidateError.value = ''
  chosen.value = []
  activeTab.value = 'add'
  importFile.value = null
  importError.value = ''
  importResult.value = null
  importResultVisible.value = false
  dragActive.value = false
}

function cancelPending() {
  memberRequests.cancel()
  filterRequests.cancel()
  searchRequests.cancel()
  membersLoading.value = false
  filtersLoading.value = false
  candidatesLoading.value = false
}

async function initialize() {
  const id = classId.value
  if (!id) return
  await Promise.all([loadMembers(), loadFilters()])
  if (visible.value && classId.value === id) await searchCandidates()
}

async function loadMembers() {
  const id = classId.value
  if (!id) return
  const request = memberRequests.begin()
  membersLoading.value = true
  memberError.value = ''
  try {
    const response = await api.getExtensionMembers(id, request.signal)
    if (!request.isCurrent()) return
    members.value = normalizeMembers(response?.data)
  } catch (error) {
    if (!request.isCurrent() || isCanceledError(error)) return
    memberError.value = error?.message || '成员加载失败，请稍后重试'
  } finally {
    if (request.isCurrent()) membersLoading.value = false
  }
}

async function loadFilters() {
  const request = filterRequests.begin()
  filtersLoading.value = true
  filtersError.value = ''
  try {
    const response = await api.getExtensionCandidateFilters(request.signal)
    if (!request.isCurrent()) return
    const next = normalizeCandidateFilters(response?.data)
    filters.value = next
    if (selectedEntryYear.value && !next.grades.some(item => item.value === selectedEntryYear.value)) {
      selectedEntryYear.value = ''
      selectedClassCode.value = ''
    }
    if (selectedClassCode.value) {
      const codes = next.classesByEntryYear[selectedEntryYear.value] || []
      if (!codes.includes(selectedClassCode.value)) selectedClassCode.value = ''
    }
  } catch (error) {
    if (!request.isCurrent() || isCanceledError(error)) return
    filtersError.value =
      error?.message || '年级与班级筛选加载失败，可直接输入姓名或学号搜索'
    filters.value = {
      valid: true,
      schoolType: '',
      schoolTypeName: '',
      academicStartYear: null,
      grades: [],
      classCodes: [],
      classesByEntryYear: {},
      message: ''
    }
    selectedEntryYear.value = ''
    selectedClassCode.value = ''
  } finally {
    if (request.isCurrent()) filtersLoading.value = false
  }
}

async function searchCandidates() {
  const id = classId.value
  if (!id) return
  const request = searchRequests.begin()
  candidatesLoading.value = true
  candidateError.value = ''
  chosen.value = []
  try {
    const response = await api.getExtensionCandidates(
      buildCandidateQuery({
        keyword: keyword.value,
        entryYear: selectedEntryYear.value,
        classCode: selectedClassCode.value
      }),
      request.signal
    )
    if (!request.isCurrent()) return
    const result = normalizeCandidates(response?.data)
    candidates.value = result.items
    candidatesTruncated.value = result.truncated
  } catch (error) {
    if (!request.isCurrent() || isCanceledError(error)) return
    candidateError.value = error?.message || '候选学生加载失败，请稍后重试'
    candidates.value = []
    candidatesTruncated.value = false
  } finally {
    if (request.isCurrent()) candidatesLoading.value = false
  }
}

function handleGradeChange() {
  if (
    selectedClassCode.value &&
    !classOptions.value.some(item => item.value === selectedClassCode.value)
  ) {
    selectedClassCode.value = ''
  }
  searchCandidates()
}

function resetFilters() {
  selectedEntryYear.value = ''
  selectedClassCode.value = ''
  keyword.value = ''
  searchCandidates()
}

function handleSelectionChange(rows) {
  chosen.value = Array.isArray(rows) ? rows : []
}

function canSelectCandidate(row) {
  return !row.extension_class_id
}

async function addSelected() {
  const id = classId.value
  const ids = chosen.value
    .map(row => row.student_id)
    .filter(value => value !== null && value !== undefined)
  if (!id || !ids.length || adding.value) return
  adding.value = true
  candidateError.value = ''
  try {
    await api.addExtensionMembers(id, ids)
    if (classId.value !== id) return
    ElMessage.success(`已加入 ${ids.length} 名学生，下节课起可签到`)
    chosen.value = []
    emit('changed')
    await Promise.all([loadMembers(), loadFilters()])
    if (classId.value === id) await searchCandidates()
  } catch (error) {
    candidateError.value = error?.message || '加入失败，请刷新后重试'
  } finally {
    adding.value = false
  }
}

async function removeMember(row) {
  try {
    await ElMessageBox.confirm(
      `将${row.student_name}移出？历史签到和题单记录仍会保留。`,
      '移出成员',
      { type: 'warning' }
    )
  } catch {
    return
  }
  const id = classId.value
  if (!id || memberRemoving.value !== null) return
  memberRemoving.value = row.student_id
  memberError.value = ''
  try {
    await api.removeExtensionMember(id, row.student_id)
    if (classId.value !== id) return
    ElMessage.success('成员已移出')
    emit('changed')
    await Promise.all([loadMembers(), loadFilters()])
    if (classId.value === id) await searchCandidates()
  } catch (error) {
    memberError.value = error?.message || '移出失败，请稍后重试'
  } finally {
    memberRemoving.value = null
  }
}

async function resetMemberPassword(row) {
  try {
    await ElMessageBox.confirm(
      `将 ${row.student_name} 的密码重置为初始密码 123456？该学生所有已登录设备会被强制下线。`,
      '重置成员密码',
      { type: 'warning', confirmButtonText: '确认重置' }
    )
  } catch {
    return
  }
  const id = classId.value
  if (!id || memberResetting.value !== null) return
  memberResetting.value = row.student_id
  memberError.value = ''
  try {
    await api.resetExtensionMemberPassword(id, row.student_id)
    if (classId.value !== id) return
    ElMessage.success('密码已重置为 123456，旧登录会话已下线')
  } catch (error) {
    memberError.value = error?.message || '密码重置失败，请稍后重试'
  } finally {
    memberResetting.value = null
  }
}

function openRename(row) {
  renameRow.value = row
  // 输入框回填当前自定义名，而不是有效显示名；留空保存即恢复学籍姓名。
  renameValue.value = row?.display_name || ''
  renameError.value = ''
  renameVisible.value = true
}

async function submitRename() {
  const id = classId.value
  const row = renameRow.value
  if (!id || !row || renameSaving.value) return
  const payload = buildRenamePayload(renameValue.value)
  renameSaving.value = true
  renameError.value = ''
  try {
    await api.renameExtensionMember(id, row.student_id, payload.displayName)
    if (classId.value !== id) return
    renameVisible.value = false
    ElMessage.success(payload.displayName ? '显示名已更新' : '已恢复学籍姓名')
    await loadMembers()
  } catch (error) {
    renameError.value = error?.message || '改名失败，请稍后重试'
  } finally {
    renameSaving.value = false
  }
}

function openSeat(row) {
  seatRow.value = row
  seatValue.value = row?.seat_no || 1
  seatError.value = ''
  seatVisible.value = true
}

async function submitSeat() {
  const id = classId.value
  const row = seatRow.value
  const seatNo = Number(seatValue.value)
  if (!id || !row || seatSaving.value) return
  if (!Number.isInteger(seatNo) || seatNo < 1 || seatNo > 999) {
    seatError.value = '座位号需为1至999的整数'
    return
  }
  seatSaving.value = true
  seatError.value = ''
  try {
    await api.updateExtensionMemberSeat(id, row.student_id, seatNo)
    if (classId.value !== id) return
    seatVisible.value = false
    ElMessage.success(`座位号已设为 ${seatNo}`)
    await loadMembers()
  } catch (error) {
    seatError.value = error?.message || '座位号保存失败，请稍后重试'
  } finally {
    seatSaving.value = false
  }
}

function downloadTemplate() {
  const workbook = XLSX.utils.book_new()
  const sheet = XLSX.utils.aoa_to_sheet([IMPORT_TEMPLATE_HEADERS])
  sheet['!cols'] = [{ wch: 16 }, { wch: 12 }, { wch: 10 }]
  // 预先把班级列设为文本格式，避免 Excel 把 01 存成数字 1 后与平台原值不匹配。
  for (let rowNumber = 2; rowNumber <= 501; rowNumber += 1) {
    const address = `C${rowNumber}`
    if (!sheet[address]) sheet[address] = { t: 's', v: '' }
    sheet[address].z = '@'
  }
  sheet['!ref'] = 'A1:C501'
  XLSX.utils.book_append_sheet(workbook, sheet, '成员名单')

  const notes = XLSX.utils.aoa_to_sheet([
    ['拓展班成员导入说明'],
    ['1. 姓名：学生真实姓名，必须与平台学籍一致。'],
    ['2. 入学年份：填四位实际入学年份，例如 2026；不要填“七年级”。'],
    ['3. 班级：填写平台上的班级编号原值，例如 1 或 01，不带“班”字；不要自行补零，也不要填 803班、八年级3班。'],
    ['4. 每行一名学生，不要修改“成员名单”工作表的表头；表头可不在第一行，但必须在前 10 行内。'],
    ['5. 同一姓名、入学年份、班级必须能唯一匹配到平台学生。'],
    ['6. 仅支持 .xlsx / .xls，文件不超过 2 MB，单次最多 500 行学生数据。'],
    ['7. 可在“可选年级与班级”工作表查看本校当前可填写的入学年份和班级编号。'],
    [],
    ['示例', '姓名', '入学年份', '班级'],
    ['示例', '张小明', '2026', '1']
  ])
  notes['!cols'] = [{ wch: 8 }, { wch: 16 }, { wch: 12 }, { wch: 10 }]
  XLSX.utils.book_append_sheet(workbook, notes, '填写说明')

  // 把后端当前可选的入学年份和原始班号一并带给教师，避免自行补零或填“803班”导致匹配失败。
  const optionRows = [['入学年份', '年级', '班级编号']]
  for (const grade of filters.value.grades) {
    const codes = filters.value.classesByEntryYear[grade.value] || []
    for (const code of codes) {
      optionRows.push([grade.value, grade.gradeName || grade.label, code])
    }
  }
  if (optionRows.length > 1) {
    const options = XLSX.utils.aoa_to_sheet(optionRows)
    options['!cols'] = [{ wch: 12 }, { wch: 18 }, { wch: 10 }]
    XLSX.utils.book_append_sheet(workbook, options, '可选年级与班级')
  }

  XLSX.writeFile(workbook, `拓展班成员导入模板_${new Date().getTime()}.xlsx`)
}

function chooseImportFile() {
  fileInputRef.value?.click()
}

function applyImportFile(file) {
  const result = validateImportFile(file)
  if (!result.ok) {
    importFile.value = null
    importError.value = result.message
    return
  }
  importFile.value = file
  importError.value = ''
}

function handleFileInput(event) {
  const file = event.target?.files?.[0]
  if (file) applyImportFile(file)
  event.target.value = ''
}

function handleDrop(event) {
  dragActive.value = false
  const file = event.dataTransfer?.files?.[0]
  if (file) applyImportFile(file)
}

function clearImportFile() {
  importFile.value = null
  importError.value = ''
}

async function submitImport() {
  const id = classId.value
  const file = importFile.value
  if (!id || !file || importing.value) return
  importing.value = true
  importError.value = ''
  try {
    const response = await api.importExtensionMembers(id, file)
    // 后端即使全部行失败也返回 code 200，必须按 data 里的成功/跳过/错误计数判定结果。
    const result = normalizeImportResult(response?.data)
    const stillOpen = visible.value && classId.value === id
    if (stillOpen) {
      importResult.value = result
      importResultVisible.value = true
    } else {
      // 抽屉已关闭或切换了拓展班：不弹旧班级的结果框，但保留一条可读的完成提示。
      ElMessage({
        message: result.message || '导入完成',
        type: result.errorCount ? 'warning' : 'success',
        duration: 5000
      })
    }
    if (result.successCount > 0) {
      if (stillOpen) ElMessage.success('成员已导入')
      importFile.value = null
      emit('changed')
      if (classId.value === id) {
        await Promise.all([loadMembers(), loadFilters()])
        if (classId.value === id) await searchCandidates()
      }
    }
  } catch (error) {
    importError.value = error?.message || '导入失败，请检查文件内容后重试'
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <el-drawer
    v-model="visible"
    :title="drawerTitle"
    size="min(860px,100vw)"
    append-to-body
    destroy-on-close
    class="member-manager-drawer"
  >
    <div class="member-manager">
      <section
        v-loading="membersLoading"
        class="member-section"
        aria-labelledby="extension-member-title"
      >
        <div class="section-heading">
          <h4 id="extension-member-title" class="section-title">
            当前成员
            <span class="section-count">{{ members.length }} 人</span>
          </h4>
          <el-button size="small" :loading="membersLoading" @click="loadMembers">刷新</el-button>
        </div>
        <el-alert
          v-if="memberError"
          :title="memberError"
          type="error"
          :closable="false"
          show-icon
          role="alert"
        />
        <el-empty
          v-if="!membersLoading && !members.length"
          description="暂无成员，可在下方添加或批量导入"
          :image-size="44"
        />
        <el-table
          v-else
          :data="members"
          size="small"
          max-height="260"
          aria-label="当前拓展班成员"
        >
          <el-table-column label="姓名" min-width="150">
            <template #default="{ row }">
              <span class="member-name">{{ labelOrDash(row.student_name) }}</span>
              <el-button
                link
                type="primary"
                class="rename-link"
                :aria-label="`修改 ${labelOrDash(row.student_name)} 的本拓展班显示名`"
                @click="openRename(row)"
              >
                改名
              </el-button>
            </template>
          </el-table-column>
          <el-table-column label="登录账号" min-width="120">
            <template #default="{ row }">{{ labelOrDash(row.user_name) }}</template>
          </el-table-column>
          <el-table-column label="年级班级" min-width="130">
            <template #default="{ row }">{{ labelOrDash(row.class_label) }}</template>
          </el-table-column>
          <el-table-column label="座位号" width="130">
            <template #default="{ row }">
              <span class="seat-number">{{ row.seat_no || '未设置' }}</span>
              <el-button
                link
                type="primary"
                class="rename-link"
                :aria-label="`设置 ${labelOrDash(row.student_name)} 的拓展课座位号`"
                @click="openSeat(row)"
              >
                设置
              </el-button>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="180" align="right">
            <template #default="{ row }">
              <el-button
                link
                type="warning"
                :loading="memberResetting === row.student_id"
                @click="resetMemberPassword(row)"
              >
                重置密码
              </el-button>
              <el-button
                link
                type="danger"
                :loading="memberRemoving === row.student_id"
                @click="removeMember(row)"
              >
                移出
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </section>

      <el-tabs v-model="activeTab" class="member-tabs" aria-label="成员管理操作">
        <el-tab-pane label="添加学生" name="add">
          <section class="member-section" aria-labelledby="extension-candidate-title">
            <div class="section-heading">
              <h4 id="extension-candidate-title" class="section-title">从本校学生中添加</h4>
              <span class="section-hint">
                <template v-if="filters.schoolTypeName">当前学段：{{ filters.schoolTypeName }} · </template>
                已在其他拓展班的学生需先移出
              </span>
            </div>

            <div class="filter-bar" role="search" aria-label="筛选候选学生">
              <div class="filter-field">
                <label class="filter-label" for="extension-candidate-grade">年级</label>
                <el-select
                  id="extension-candidate-grade"
                  v-model="selectedEntryYear"
                  :disabled="gradeDisabled"
                  :loading="filtersLoading"
                  clearable
                  :placeholder="filtersHint || '全部年级'"
                  aria-label="按年级筛选"
                  @change="handleGradeChange"
                >
                  <el-option
                    v-for="item in gradeOptions"
                    :key="item.value"
                    :label="item.label"
                    :value="item.value"
                  />
                </el-select>
              </div>
              <div class="filter-field">
                <label class="filter-label" for="extension-candidate-class">班级</label>
                <el-select
                  id="extension-candidate-class"
                  v-model="selectedClassCode"
                  :disabled="!filtersValid || !selectedEntryYear"
                  :loading="filtersLoading"
                  clearable
                  :placeholder="classPlaceholder"
                  aria-label="按班级筛选"
                  @change="searchCandidates"
                >
                  <el-option
                    v-for="item in classOptions"
                    :key="item.value"
                    :label="item.label"
                    :value="item.value"
                  />
                </el-select>
              </div>
              <div class="filter-field filter-field--grow">
                <label class="filter-label" for="extension-candidate-keyword">关键词</label>
                <el-input
                  id="extension-candidate-keyword"
                  v-model="keyword"
                  clearable
                  placeholder="姓名、学号或原班级"
                  aria-label="搜索姓名、学号或原班级"
                  @keyup.enter="searchCandidates"
                />
              </div>
              <div class="filter-actions">
                <el-button type="primary" :loading="candidatesLoading" @click="searchCandidates">
                  搜索
                </el-button>
                <el-button :disabled="candidatesLoading" @click="resetFilters">重置</el-button>
              </div>
            </div>

            <el-alert
              v-if="filtersHint"
              :title="filtersHint"
              type="warning"
              :closable="false"
              show-icon
              role="status"
            />
            <el-alert
              v-if="filtersError"
              :title="filtersError"
              type="warning"
              :closable="false"
              show-icon
              role="status"
            />
            <el-alert
              v-if="candidateError"
              :title="candidateError"
              type="error"
              :closable="false"
              show-icon
              role="alert"
            />
            <div
              v-if="candidatesTruncated"
              class="truncation-hint"
              role="status"
              aria-live="polite"
            >
              结果超过 200 人，当前只显示前 200 人。请选择年级、班级或输入更精确的关键词。
            </div>

            <el-table
              :data="candidates"
              v-loading="candidatesLoading"
              size="small"
              max-height="340"
              empty-text="没有匹配的学生，请调整年级、班级或关键词"
              aria-label="候选学生"
              @selection-change="handleSelectionChange"
            >
              <el-table-column type="selection" width="44" :selectable="canSelectCandidate" />
              <el-table-column prop="student_name" label="姓名" min-width="100" />
              <el-table-column label="登录账号" min-width="120">
                <template #default="{ row }">{{ labelOrDash(row.user_name) }}</template>
              </el-table-column>
              <el-table-column prop="student_no" label="学号" width="90" />
              <el-table-column label="年级" min-width="120">
                <template #default="{ row }">{{ gradeLabelFor(filters.grades, row.entry_year) }}</template>
              </el-table-column>
              <el-table-column label="原班级" min-width="130">
                <template #default="{ row }">
                  {{ labelOrDash(resolveClassLabel(row)) }}
                </template>
              </el-table-column>
              <el-table-column label="当前拓展班" min-width="130">
                <template #default="{ row }">{{ row.extension_class_name || '未加入' }}</template>
              </el-table-column>
            </el-table>

            <div class="candidate-footer">
              <p class="section-hint">本节课建课后加入的学生，从下一节课开始签到。</p>
              <el-button
                type="primary"
                :loading="adding"
                :disabled="!chosen.length || adding"
                @click="addSelected"
              >
                {{ chosen.length ? `加入所选 ${chosen.length} 名学生` : '加入所选学生' }}
              </el-button>
            </div>
          </section>
        </el-tab-pane>

        <el-tab-pane label="Excel 导入" name="import">
          <section class="member-section" aria-labelledby="extension-import-title">
            <div class="section-heading">
              <h4 id="extension-import-title" class="section-title">Excel 批量导入</h4>
              <el-button link type="primary" @click="downloadTemplate">下载导入模板</el-button>
            </div>

            <el-alert type="info" :closable="false" show-icon>
              <template #title>模板列为“姓名、入学年份、班级”</template>
              入学年份填四位数字（如 2023）；班级填写平台班级编号原样（如 3 或 03），不要填“803班”。
            </el-alert>

            <div
              class="import-dropzone"
              :class="{ 'is-dragging': dragActive }"
              role="group"
              aria-label="选择 Excel 文件"
              @dragover.prevent="dragActive = true"
              @dragleave="dragActive = false"
              @drop.prevent="handleDrop"
            >
              <input
                ref="fileInput"
                class="visually-hidden"
                type="file"
                accept=".xlsx,.xls"
                tabindex="-1"
                aria-hidden="true"
                @change="handleFileInput"
              />
              <div class="dropzone-icon" aria-hidden="true">XLS</div>
              <p class="dropzone-title">把 Excel 拖到这里，或</p>
              <el-button plain @click="chooseImportFile">选择 Excel 文件</el-button>
              <p class="dropzone-hint">仅支持 .xlsx / .xls，不超过 2 MB，单次最多 500 行</p>
              <p v-if="importFile" class="selected-file">
                <span class="selected-file-name">{{ importFile.name }}</span>
                <el-button link @click="clearImportFile">移除</el-button>
              </p>
            </div>

            <div class="import-actions">
              <el-button
                type="primary"
                :loading="importing"
                :disabled="!importFile || importing"
                @click="submitImport"
              >
                {{ importing ? '正在导入…' : '开始导入' }}
              </el-button>
            </div>

            <el-alert
              v-if="importError"
              :title="importError"
              type="error"
              :closable="false"
              show-icon
              role="alert"
            />

            <div v-if="importResult" class="import-last-result">
              <el-button link type="primary" @click="importResultVisible = true">
                查看上次导入结果
              </el-button>
            </div>
          </section>
        </el-tab-pane>
      </el-tabs>
    </div>
  </el-drawer>

  <el-dialog
    v-model="renameVisible"
    title="修改拓展班显示名"
    width="min(440px,94vw)"
    append-to-body
  >
    <div class="rename-dialog">
      <p class="rename-student">
        学生：{{ labelOrDash(renameRow?.student_name) }}
        <span v-if="renameRow?.original_name" class="section-hint">
          （学籍姓名：{{ renameRow.original_name }}）
        </span>
      </p>
      <label class="filter-label" for="extension-rename-input">显示名</label>
      <el-input
        id="extension-rename-input"
        v-model="renameValue"
        maxlength="30"
        show-word-limit
        clearable
        placeholder="留空保存将恢复学籍姓名"
        aria-describedby="extension-rename-hint"
        @keyup.enter="submitRename"
      />
      <p id="extension-rename-hint" class="section-hint" role="status">
        只改本拓展班显示名，不影响学籍；留空保存即恢复学籍姓名。
      </p>
      <el-alert
        v-if="renameError"
        :title="renameError"
        type="error"
        :closable="false"
        show-icon
        role="alert"
      />
    </div>
    <template #footer>
      <el-button @click="renameVisible = false">取消</el-button>
      <el-button type="primary" :loading="renameSaving" @click="submitRename">保存</el-button>
    </template>
  </el-dialog>

  <el-dialog
    v-model="seatVisible"
    title="设置拓展课座位号"
    width="min(440px,94vw)"
    append-to-body
  >
    <div class="rename-dialog">
      <p class="rename-student">学生：{{ labelOrDash(seatRow?.student_name) }}</p>
      <label class="filter-label" for="extension-seat-input">座位号</label>
      <el-input-number
        id="extension-seat-input"
        v-model="seatValue"
        :min="1"
        :max="999"
        :step="1"
        step-strictly
        controls-position="right"
        aria-describedby="extension-seat-hint"
      />
      <p id="extension-seat-hint" class="section-hint" role="status">
        座位号只在本拓展班使用，按机房实际座位设置；同一班内不能重复。
      </p>
      <el-alert
        v-if="seatError"
        :title="seatError"
        type="error"
        :closable="false"
        show-icon
        role="alert"
      />
    </div>
    <template #footer>
      <el-button @click="seatVisible = false">取消</el-button>
      <el-button type="primary" :loading="seatSaving" @click="submitSeat">保存</el-button>
    </template>
  </el-dialog>

  <MemberImportResultDialog v-model="importResultVisible" :result="importResult" />
</template>

<style scoped>
.member-manager {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.member-section {
  padding: 16px;
  border: 1px solid #e4e9f2;
  border-radius: 10px;
  background: #fff;
}

.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: #1f2d3d;
  font-size: 15px;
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

.section-hint {
  margin: 0;
  color: #7a8699;
  font-size: 12px;
}

.member-name {
  margin-right: 8px;
}

.rename-link {
  font-size: 12px;
}

.rename-dialog {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rename-student {
  margin: 0;
  color: #303133;
  font-size: 14px;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
  margin-bottom: 12px;
}

.filter-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 140px;
}

.filter-field--grow {
  flex: 1 1 220px;
}

.filter-label {
  color: #606266;
  font-size: 12px;
  font-weight: 600;
}

.filter-actions {
  display: flex;
  gap: 8px;
}

.truncation-hint {
  margin: 0 0 12px;
  padding: 9px 12px;
  border: 1px solid #ffd591;
  border-radius: 6px;
  background: #fff7e6;
  color: #ad6800;
  font-size: 13px;
  line-height: 1.5;
}

.candidate-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
}

.member-tabs :deep(.el-tabs__header) {
  margin-bottom: 12px;
}

.member-tabs :deep(.el-tabs__item) {
  font-weight: 600;
}

.import-dropzone {
  margin-top: 14px;
  padding: 24px 16px;
  border: 1px dashed #b9c6da;
  border-radius: 10px;
  background: #f8fafd;
  text-align: center;
  transition: border-color 0.18s ease, background-color 0.18s ease;
}

.import-dropzone.is-dragging {
  border-color: #1f5fbf;
  background: #eef4ff;
}

.dropzone-icon {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  margin: 0 auto 10px;
  border-radius: 12px;
  background: #e8f0ff;
  color: #1f5fbf;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.5px;
}

.dropzone-title {
  margin: 0 0 10px;
  color: #303133;
  font-size: 14px;
}

.dropzone-hint {
  margin: 10px 0 0;
  color: #909399;
  font-size: 12px;
}

.selected-file {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 12px 0 0;
  color: #1f5fbf;
  font-size: 13px;
}

.selected-file-name {
  max-width: min(440px, 70vw);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.import-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}

.import-last-result {
  margin-top: 10px;
}

.visually-hidden {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
  border: 0;
}

@media (max-width: 720px) {
  .filter-field,
  .filter-field--grow {
    flex: 1 1 100%;
    min-width: 100%;
  }

  .filter-actions {
    width: 100%;
  }

  .filter-actions .el-button {
    flex: 1;
  }

  .candidate-footer {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
