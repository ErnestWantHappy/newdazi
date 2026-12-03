<template>
  <section class="extension-panel" v-loading="loading">
    <div class="panel-heading"><h3>拓展课</h3><el-button type="primary" size="small" @click="openCreate">新建拓展班</el-button><el-button size="small" @click="load">刷新</el-button><span v-if="collapsible" class="panel-toggle" @click="collapsed = !collapsed">{{ collapsed ? '展开' : '收起' }}</span></div>
    <div v-show="!collapsed" class="panel-body">
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-empty v-if="!loading && !classes.length" description="还没有拓展班，可跨年级添加本校学生" :image-size="52"><el-button type="primary" @click="openCreate">去创建拓展班</el-button></el-empty>
    <el-table v-else :data="classes" size="small">
      <el-table-column prop="class_name" label="拓展班" min-width="150" />
      <el-table-column prop="member_count" label="成员" width="70" />
      <el-table-column label="当前签到课" min-width="160"><template #default="{ row }">{{ row.dashboard?.currentLesson?.lesson_title || '暂无' }}<span v-if="row.dashboard?.currentLesson"> · {{ row.dashboard.checkedIn }}/{{ row.dashboard.total }}</span></template></el-table-column>
      <el-table-column label="状态" width="90"><template #default="{ row }">{{ row.status === 'ACTIVE' ? '进行中' : '已归档' }}</template></el-table-column>
      <el-table-column label="操作" min-width="380"><template #default="{ row }"><template v-if="row.status === 'ACTIVE' && !row.legacy_flag"><el-button link type="primary" @click="openLesson(row)">新建签到课</el-button><el-button link type="primary" @click="openMembers(row)">成员管理</el-button><el-button link type="primary" @click="python(row)">Python 题单</el-button><el-button link type="primary" @click="pythonAnalytics(row)">Python 学情</el-button><el-button link @click="openEdit(row)">编辑</el-button><el-button link type="danger" @click="archive(row)">归档</el-button></template><el-button link type="primary" @click="showDashboard(row)">{{ row.legacy_flag ? '历史只读' : '签到情况' }}</el-button></template></el-table-column>
    </el-table>
    </div>
    <el-dialog v-model="createVisible" :title="editing ? '编辑拓展班' : '新建拓展班'" width="min(460px,94vw)" append-to-body>
      <el-form label-width="90px"><el-form-item label="班级名称" required><el-input v-model="form.className" maxlength="100" /></el-form-item><el-form-item v-if="admin && !editing" label="负责人" required><el-select v-model="form.ownerUserId" filterable placeholder="选择本校教师"><el-option v-for="t in teachers" :key="t.user_id" :label="t.nick_name" :value="t.user_id" /></el-select></el-form-item><el-form-item label="说明"><el-input v-model="form.remark" type="textarea" maxlength="500" /></el-form-item></el-form>
      <el-alert v-if="dialogError" :title="dialogError" type="error" :closable="false" /><template #footer><el-button @click="createVisible = false">取消</el-button><el-button type="primary" :loading="saving" :disabled="!form.className.trim() || (admin && !editing && !form.ownerUserId)" @click="saveClass">保存拓展班</el-button></template>
    </el-dialog>
    <MemberManagerDrawer v-model="membersVisible" :extension-class="selected" @changed="load" />
    <el-dialog v-model="lessonVisible" title="新建签到课" width="min(460px,94vw)" append-to-body><p>{{ selected?.class_name }} · 保存后替换当前课，旧课及名单保留。</p><el-form label-width="90px"><el-form-item label="课程名" required><el-input v-model="lesson.lessonTitle" maxlength="100" /></el-form-item><el-form-item label="教师说明"><el-input v-model="lesson.remark" type="textarea" maxlength="500" /></el-form-item><el-form-item label="日期" required><el-date-picker v-model="lesson.lessonDate" type="date" value-format="YYYY-MM-DD" /></el-form-item></el-form><el-alert v-if="dialogError" :title="dialogError" type="error" :closable="false" /><template #footer><el-button @click="lessonVisible = false">取消</el-button><el-button type="primary" :loading="saving" :disabled="!lesson.lessonTitle.trim() || !lesson.lessonDate" @click="saveLesson">保存并发布签到课</el-button></template></el-dialog>
    <el-dialog v-model="dashboardVisible" :title="`${selected?.class_name || ''} · 签到与历史`" width="min(760px,96vw)" append-to-body>
      <div v-loading="dashboardLoading">
        <el-alert v-if="dialogError" :title="dialogError" type="error" :closable="false" role="alert" />
        <template v-if="dashboard">
          <div v-if="dashboard.currentLesson" class="dashboard-heading">
            <p class="dashboard-summary">{{ dashboard.currentLesson.lesson_title }} · 已签到 {{ dashboard.checkedIn }}/{{ dashboard.total }} 人<span v-if="!rosterIsCurrent" class="dashboard-note">（正在查看历史课名单）</span></p>
            <div class="dashboard-actions">
              <el-button v-if="!rosterIsCurrent" link type="primary" @click="refreshDashboard">返回当前课</el-button>
              <el-button v-else type="primary" size="small" :disabled="dashboardLoading" @click="openAbsentDialog">补入本课学生</el-button>
            </div>
          </div>
          <el-table :data="dashboard.roster || []" size="small" max-height="320" :empty-text="rosterEmptyText" aria-label="当前课签到名单">
            <el-table-column label="姓名" min-width="100"><template #default="{ row }">{{ labelOrDash(resolveMemberDisplayName(row)) }}</template></el-table-column>
            <el-table-column label="登录账号" min-width="120"><template #default="{ row }">{{ labelOrDash(row.user_name) }}</template></el-table-column>
            <el-table-column label="年级班级" min-width="130"><template #default="{ row }">{{ labelOrDash(resolveClassLabel(row)) }}</template></el-table-column>
            <el-table-column label="座位号" width="90"><template #default="{ row }">{{ labelOrDash(row.seat_no) }}</template></el-table-column>
            <el-table-column label="签到时间" min-width="150"><template #default="{ row }">{{ row.checkin_time ? String(row.checkin_time).replace('T',' ').slice(0,19) : '未签到' }}</template></el-table-column>
          </el-table>
          <p v-if="dashboard.currentLesson && rosterIsCurrent" class="dashboard-note" role="status">补入只影响当前课，历史课名单不变。</p>
          <p v-else-if="!dashboard.currentLesson" class="dashboard-note" role="status">暂无当前签到课，新建签到课后才可补入学生。</p>
          <h4>历史签到课</h4>
          <el-table :data="dashboard.lessons || []" size="small" aria-label="历史签到课"><el-table-column prop="lesson_title" label="课程" /><el-table-column prop="lesson_date" label="日期" /><el-table-column width="100"><template #default="{ row }"><el-button link @click="historyRoster(row)">查看名单</el-button></template></el-table-column></el-table>
          <template v-if="dashboard.plans"><h4>历史 Python 题单</h4><el-table :data="dashboard.plans" aria-label="历史 Python 题单"><el-table-column prop="plan_name" label="题单" /><el-table-column width="110"><template #default="{ row }"><el-button link type="primary" @click="legacyPython(row)">查看学情</el-button></template></el-table-column></el-table></template>
        </template>
      </div>
    </el-dialog>
    <el-dialog v-model="absentVisible" title="补入本课学生" width="min(560px,96vw)" append-to-body>
      <div class="absent-dialog">
        <p class="dashboard-note" role="status">只补进当前课，历史课名单不变；补入后学生即可在当前课签到。</p>
        <el-alert v-if="absentError" :title="absentError" type="error" :closable="false" role="alert" />
        <el-table :data="absentRows" size="small" max-height="340" empty-text="本班学生都已在当前课名单中" aria-label="未在当前课名单中的本班学生" @selection-change="handleAbsentSelection">
          <el-table-column type="selection" width="44" />
          <el-table-column label="姓名" min-width="110"><template #default="{ row }">{{ labelOrDash(row.student_name) }}</template></el-table-column>
          <el-table-column label="登录账号" min-width="120"><template #default="{ row }">{{ labelOrDash(row.user_name) }}</template></el-table-column>
          <el-table-column label="年级班级" min-width="140"><template #default="{ row }">{{ labelOrDash(row.class_label) }}</template></el-table-column>
        </el-table>
      </div>
      <template #footer><el-button @click="absentVisible = false">取消</el-button><el-button type="primary" :loading="absentSaving" :disabled="!absentChosen.length || absentSaving" @click="submitAbsent">{{ absentChosen.length ? `补入所选 ${absentChosen.length} 人` : '补入所选学生' }}</el-button></template>
    </el-dialog>
  </section>
</template>
<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import useUserStore from '@/store/modules/user'
import * as api from '@/api/business/extension'
import MemberManagerDrawer from './MemberManagerDrawer.vue'
import { buildLessonMembersPayload, labelOrDash, normalizeAbsentMembers, readAddedCount, resolveClassLabel, resolveMemberDisplayName } from './memberUtils'
defineProps({ collapsible: { type: Boolean, default: false } })
const router = useRouter(), user = useUserStore()
const admin = computed(() => user.roles.includes('admin'))
const collapsed = ref(false)
const classes = ref([]), loading = ref(false), saving = ref(false), error = ref(''), dialogError = ref('')
const createVisible = ref(false), editing = ref(null), teachers = ref([]), form = reactive({ className: '', ownerUserId: null, remark: '' })
const selected = ref(null), membersVisible = ref(false)
const lessonVisible = ref(false), lesson = reactive({ lessonTitle: '', remark: '', lessonDate: '' })
const dashboardVisible = ref(false), dashboard = ref(null), dashboardLoading = ref(false)
// 查看历史课名单时 dashboard 会被替换，需区分当前课与历史课，避免把历史课当成可补入对象。
const rosterIsCurrent = ref(true)
const absentVisible = ref(false), absentChosen = ref([]), absentSaving = ref(false), absentError = ref('')
const absentRows = computed(() => normalizeAbsentMembers(dashboard.value?.absentMembers))
const rosterEmptyText = computed(() => (rosterIsCurrent.value ? '当前课还没有学生' : '该历史课没有名单'))
async function load() { loading.value = true; error.value = ''; try { classes.value = (await api.getExtensionClasses()).data || [] } catch (e) { error.value = e.message || '加载失败，请刷新重试' } finally { loading.value = false } }
async function openCreate() { editing.value = null; Object.assign(form, { className: '', ownerUserId: null, remark: '' }); dialogError.value = ''; createVisible.value = true; if (admin.value) try { teachers.value = (await api.getExtensionTeachers()).data || [] } catch (e) { dialogError.value = e.message || '教师加载失败' } }
function openEdit(row) { editing.value = row; Object.assign(form, { className: row.class_name, remark: row.remark || '' }); dialogError.value = ''; createVisible.value = true }
async function saveClass() { saving.value = true; dialogError.value = ''; try { if (editing.value) await api.updateExtensionClass(editing.value.extension_class_id, form); else await api.createExtensionClass(form); createVisible.value = false; ElMessage.success('拓展班已保存'); await load() } catch (e) { dialogError.value = e.message || '保存失败，请重试' } finally { saving.value = false } }
async function archive(row) { try { await ElMessageBox.confirm('归档后释放成员归属，保留历史签到和题单。是否归档？', '归档拓展班', { type: 'warning' }) } catch { return } try { await api.archiveExtensionClass(row.extension_class_id); await load() } catch (e) { error.value = e.message || '归档失败' } }
async function openMembers(row) { selected.value = row; membersVisible.value = true }
function openLesson(row) { selected.value = row; dialogError.value = ''; Object.assign(lesson, { lessonTitle: '', remark: '', lessonDate: new Date().toLocaleDateString('sv-SE') }); lessonVisible.value = true }
async function saveLesson() { saving.value = true; dialogError.value = ''; try { await api.createExtensionLesson(selected.value.extension_class_id, lesson); lessonVisible.value = false; ElMessage.success('签到课已发布，学生可在拓展课空间签到'); await load() } catch (e) { dialogError.value = e.message || '发布失败' } finally { saving.value = false } }
async function refreshDashboard() {
  const row = selected.value
  if (!row) return
  dashboardLoading.value = true
  dialogError.value = ''
  try {
    dashboard.value = (await (row.legacy_flag ? api.getExtensionLegacy(row.extension_class_id) : api.getExtensionDashboard(row.extension_class_id))).data
    rosterIsCurrent.value = true
  } catch (e) {
    dialogError.value = e.message || '签到加载失败'
  } finally {
    dashboardLoading.value = false
  }
}
async function showDashboard(row) {
  selected.value = row
  dashboardVisible.value = true
  dashboard.value = null
  rosterIsCurrent.value = true
  absentVisible.value = false
  await refreshDashboard()
}
async function historyRoster(row) {
  dialogError.value = ''
  try {
    const res = await api.getExtensionRoster(selected.value.extension_class_id, row.lesson_id)
    const roster = Array.isArray(res.data) ? res.data : []
    // 历史课名单只读，补入按钮必须隐藏；清空 absentMembers 防止把历史课当成当前课操作。
    dashboard.value = { ...dashboard.value, currentLesson: row, roster, total: roster.length, checkedIn: roster.filter(s => s.checkin_time).length, absentMembers: [] }
    rosterIsCurrent.value = false
  } catch (e) {
    dialogError.value = e.message || '名单加载失败'
  }
}
function openAbsentDialog() {
  if (!dashboard.value?.currentLesson || !rosterIsCurrent.value) return
  if (!absentRows.value.length) {
    ElMessage.info('本班学生都已在当前课名单中')
    return
  }
  absentChosen.value = []
  absentError.value = ''
  absentVisible.value = true
}
function handleAbsentSelection(rows) {
  absentChosen.value = Array.isArray(rows) ? rows : []
}
async function submitAbsent() {
  const row = selected.value
  const lesson = dashboard.value?.currentLesson
  const payload = buildLessonMembersPayload(absentChosen.value.map(item => item.student_id))
  if (!row || !lesson || !payload.studentIds.length || absentSaving.value) return
  absentSaving.value = true
  absentError.value = ''
  try {
    const response = await api.addExtensionLessonMembers(row.extension_class_id, lesson.lesson_id, payload.studentIds)
    const added = readAddedCount(response)
    absentVisible.value = false
    if (added > 0) ElMessage.success(`已补入 ${added} 名学生到当前课`)
    else ElMessage.info('所选学生都已在当前课名单中')
    await refreshDashboard()
  } catch (error) {
    absentError.value = error?.message || '补入失败，请稍后重试'
  } finally {
    absentSaving.value = false
  }
}
function legacyPython(row) { router.push({ path: '/python-practice', query: { extensionClassId: selected.value.extension_class_id, legacyPlanId: row.plan_id } }) }
function python(row) { router.push({ path: '/python-practice', query: { extensionClassId: row.extension_class_id } }) }
function pythonAnalytics(row) { router.push({ path: '/python-practice', query: { extensionClassId: row.extension_class_id, analytics: '1' } }) }
onMounted(load)
</script>
<style scoped>
.extension-panel{--el-color-primary:#1f5fbf;border:1px solid #dce3ed;border-radius:4px;padding:14px;margin:12px 0;background:#fff}.panel-heading{display:flex;align-items:center;gap:10px;margin-bottom:10px}.panel-heading h3{margin:0 auto 0 0;font-size:16px;color:#1f5fbf}.panel-toggle{color:#409eff;font-size:13px;cursor:pointer;user-select:none;white-space:nowrap}.hint{font-size:13px;color:#606266}.extension-panel :deep(.el-button+.el-button){margin-left:8px}
.dashboard-heading{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:10px}
.dashboard-summary{margin:0;color:#303133;font-size:14px}
.dashboard-actions{display:flex;align-items:center;gap:8px}
.dashboard-note{margin:8px 0;color:#7a8699;font-size:12px;line-height:1.5}
.absent-dialog{display:flex;flex-direction:column;gap:10px}
</style>
