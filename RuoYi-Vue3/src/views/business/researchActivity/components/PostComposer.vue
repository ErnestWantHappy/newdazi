<template>
  <el-dialog :model-value="modelValue" :title="dialogTitle" width="min(900px, 96vw)" destroy-on-close @close="close">
    <el-form ref="formRef" :model="isResource ? resourceForm : form" :rules="rules" :validate-on-rule-change="false" :scroll-into-view-options="SCROLL_TO_FIELD" label-width="100px">
      <ResourceFields v-if="isResource" v-model="resourceForm" />
      <el-form-item v-else label="正文" prop="contentHtml"><ResearchRichEditor v-model="form.contentHtml" :min-height="280" /></el-form-item>
      <el-form-item label="附件"><AttachmentFields :resources="post?.resources || []" @change="attachments = $event" /></el-form-item>
    </el-form>
    <template #footer><el-button @click="close">取消</el-button><el-button type="primary" :loading="submitting" @click="submit">保存{{ postTypeName }}</el-button></template>
  </el-dialog>
</template>

<script setup>
import { ElMessage } from 'element-plus'
import { saveResearchAttachmentPost } from '@/api/business/researchActivity.js'
import AttachmentFields from './AttachmentFields.vue'
import ResearchRichEditor from './ResearchRichEditor.vue'
import ResourceFields from './ResourceFields.vue'
import { createResourceForm, normalizeResourcePayload, validateLinks } from '../utils/resourceForm.js'

// 类型由入口决定：新建时父组件传入 COMMENT/MOMENT/RESOURCE，编辑时取 post.postType；弹窗内不再切换，
// 否则教师会以为三个选项卡能一次分别保存，且切类型时正文在界面上“消失”。
const props = defineProps({
  modelValue: Boolean, topicId: { type: [Number, String], required: true }, post: { type: Object, default: null },
  postType: { type: String, default: 'COMMENT', validator: value => ['COMMENT', 'MOMENT', 'RESOURCE'].includes(value) }
})
const emit = defineEmits(['update:modelValue', 'saved'])
const formRef = ref()
const submitting = ref(false)
const attachments = ref({ retainedResourceIds: [], files: [] })
const form = reactive({ contentHtml: '' })
const resourceForm = ref(createResourceForm())
const activeType = computed(() => props.post?.postType || props.postType)
const isResource = computed(() => activeType.value === 'RESOURCE')
const postTypeName = computed(() => ({ COMMENT: '课堂反思', MOMENT: '活动纪实', RESOURCE: '课程资源' })[activeType.value] || '内容')
const dialogTitle = computed(() => `${props.post?.postId ? '编辑' : '发布'}${postTypeName.value}`)
const SCROLL_TO_FIELD = { scrollMode: 'if-needed', block: 'center', behavior: 'smooth' }
// 先判断原 HTML 是否含图片/表格，再剥标签查文字；否则纯图正文会被误判为空
const htmlFilled = value => /<img\b|<table\b/i.test(String(value || '')) || /\S/.test(String(value || '').replace(/<[^>]*>/g, ' '))
const filledHtml = message => (_rule, value, callback) => callback(htmlFilled(value) ? undefined : new Error(message))
const chosen = message => (_rule, value, callback) => callback(value != null && String(value).trim() ? undefined : new Error(message))
const commentRules = { contentHtml: [{ validator: filledHtml('请输入正文'), trigger: 'change' }] }
// 必填项与后端 ResearchResourcePostSaveRequest 一致；课次类型为“第几课”时后端还要求课次号大于 0，一并前置拦截
const resourceRules = {
  schoolType: [{ validator: chosen('请选择学段'), trigger: 'change' }],
  grade: [{ validator: chosen('请选择年级'), trigger: 'change' }],
  semester: [{ validator: chosen('请选择学期'), trigger: 'change' }],
  lessonKind: [{ validator: chosen('请选择课次类型'), trigger: 'change' }],
  lessonNo: [{ validator: (_rule, value, callback) => callback(Number(value) > 0 ? undefined : new Error('请输入大于0的课次')), trigger: 'change' }],
  courseTitle: [{ validator: chosen('请输入课程标题'), trigger: 'blur' }],
  contentHtml: [{ validator: filledHtml('请输入课后反思与资源说明'), trigger: 'change' }]
}
const FIELD_ORDER = ['schoolType', 'grade', 'semester', 'lessonKind', 'lessonNo', 'courseTitle', 'contentHtml']
const rules = computed(() => isResource.value ? resourceRules : commentRules)

watch(() => props.modelValue, open => {
  if (!open) return
  form.contentHtml = props.post?.contentHtml || ''
  resourceForm.value = createResourceForm(props.post || {})
  attachments.value = { retainedResourceIds: (props.post?.resources || []).filter(item => item.resourceType === 'F').map(item => item.resourceId), files: [] }
})
// 富文本编辑器不会触发表单项的 change 校验，输入后手动清掉旧错误，避免填了内容仍标红
watch([() => form.contentHtml, () => resourceForm.value.contentHtml], () => formRef.value?.clearValidate('contentHtml'))

function close() { emit('update:modelValue', false) }
// 按表单顺序定位第一个未填项：滚动到可见位置并提示，不发起保存请求
function reportInvalid(invalid) {
  const prop = FIELD_ORDER.find(key => invalid[key]) || Object.keys(invalid)[0]
  const [error] = [].concat(invalid[prop] || [])
  formRef.value?.scrollToField(prop)
  if (error) ElMessage.error(typeof error === 'string' ? error : error.message)
}
async function submit() {
  try { await formRef.value.validate() }
  catch (invalid) { return reportInvalid(invalid) }
  submitting.value = true
  try {
    const course = isResource.value ? normalizeResourcePayload(resourceForm.value) : null
    if (course) {
      const linkError = validateLinks(course.links)
      if (linkError) throw new Error(linkError)
      if (!attachments.value.files.length && !attachments.value.retainedResourceIds.length && !course.links.length) throw new Error('请上传附件或添加云盘链接')
    }
    await saveResearchAttachmentPost(props.topicId, props.post?.postId, {
      postType: activeType.value, contentHtml: course ? course.contentHtml : form.contentHtml,
      course, retainedResourceIds: attachments.value.retainedResourceIds
    }, attachments.value.files)
    ElMessage.success(`${postTypeName.value}${props.post?.postId ? '已更新' : '已发布'}`)
    emit('saved'); close()
  } catch (error) {
    if (!error?.response) ElMessage.error(error?.message || '请检查表单')
  } finally { submitting.value = false }
}
</script>
