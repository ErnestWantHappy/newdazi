<template>
  <div class="app-container python-practice-page">
    <div class="page-heading">
      <div><h2>Python 练习题单</h2><p>像设计课程一样选班级、挑题目、发布；需要加练时再建一份普通题单。</p></div>
      <el-button v-if="canManage" type="primary" @click="openCreate">新建题单</el-button>
    </div>

    <el-card shadow="never" class="list-card">
      <el-table v-loading="loading" :data="plans" row-key="plan_id" empty-text="暂无练习题单">
        <el-table-column prop="plan_name" label="题单名称" min-width="190" />
        <el-table-column label="目标班级" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">{{ row.class_names || '尚未选择班级' }}</template>
        </el-table-column>
        <el-table-column prop="question_count" label="题数" width="72" align="center" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.plan_scope === 'legacy'" type="info">历史只读</el-tag>
            <el-tag v-else-if="row.version_status === 'DRAFT' && row.published_version_id" type="warning">有待发布修改</el-tag>
            <el-tag v-else-if="row.version_status === 'PUBLISHED'" type="success">已发布</el-tag>
            <el-tag v-else type="info">草稿</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canManage && row.plan_scope !== 'legacy'" link type="primary" @click="openDesigner(row)">设计题单</el-button>
            <el-button v-if="canViewAnalytics && row.published_version_id" link type="primary" @click="openAnalytics(row)">查看学情</el-button>
            <el-button v-if="canManage && row.plan_scope !== 'legacy'" link type="danger" @click="removePlan(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="createVisible" title="新建练习题单" width="620px">
      <el-form label-width="90px">
        <el-form-item label="题单名称"><el-input v-model="createForm.planName" maxlength="128" show-word-limit placeholder="例如：循环结构第 1 次练习" /></el-form-item>
        <el-form-item label="目标班级">
          <el-select v-model="createForm.classKeys" multiple filterable collapse-tags collapse-tags-tooltip placeholder="至少选择一个班级" style="width:100%">
            <el-option v-for="item in managedClasses" :key="classKey(item)" :value="classKey(item)" :label="classLabel(item)" :disabled="!canSelectClass(item,createForm.classKeys)" />
          </el-select>
          <div class="field-tip"><el-button link type="primary" @click="selectAllClasses(createForm)">选择全部管理班级</el-button>常规班与拓展班请分开建题单；拓展班只支持 Python 题。</div>
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="createVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="createPlan">创建并选题</el-button></template>
    </el-dialog>

    <el-drawer v-model="designerVisible" size="94%" :with-header="false" class="designer-drawer">
      <div v-if="currentPlan" class="designer-shell">
        <header class="designer-header">
          <div><el-button link @click="designerVisible=false">← 返回题单</el-button><strong>{{ currentPlan.plan_name }}</strong><el-tag v-if="currentPlan.version_status==='DRAFT'" type="warning">草稿版本</el-tag><el-tag v-else type="success">已发布</el-tag></div>
          <div><el-button @click="saveSettings">保存设置</el-button><el-button type="success" :loading="publishing" @click="publish">发布题单</el-button></div>
        </header>
        <section class="settings-bar">
          <el-input v-model="editForm.planName" maxlength="128" placeholder="题单名称" />
          <el-select v-model="editForm.classKeys" multiple filterable collapse-tags collapse-tags-tooltip placeholder="选择目标班级">
            <el-option v-for="item in managedClasses" :key="classKey(item)" :value="classKey(item)" :label="classLabel(item)" :disabled="!canSelectClass(item,editForm.classKeys)" />
          </el-select>
          <el-button @click="selectAllClasses(editForm)">全选管理班级</el-button>
          <span class="draft-tip">题库中修改 Python 题并保存后会实时同步到题单；增删题目或改班级后请点“发布题单”。</span>
        </section>

        <main class="designer-main">
          <section class="selected-pane">
            <div class="pane-title"><span>已选题目 <b>{{ selectedQuestions.length }}</b></span><el-button type="primary" plain :loading="recommending" @click="recommend">一键推荐 12 题</el-button></div>
            <el-scrollbar class="question-scroll">
              <div v-for="(item,index) in selectedQuestions" :key="item.question_id" class="selected-item">
                <span class="order">{{ index + 1 }}</span>
                <div class="selected-body">
                  <b>
                    <el-tag v-if="item.practical_mode==='DATA_LAB'||item.practicalMode==='DATA_LAB'" size="small" type="warning" style="margin-right:4px;">🧪 实验题</el-tag>
                    {{ item.question_title || item.question_content }}
                  </b>
                  <small>{{ item.knowledge_points || '未分类' }} · {{ difficultyLabel(item.difficulty) }}</small>
                </div>
                <div class="selected-actions">
                  <el-button v-if="item.practical_mode==='DATA_LAB'||item.practicalMode==='DATA_LAB'" link type="success" @click="openGradingDrawer(item)">批改作业</el-button>
                  <el-button link :disabled="index===0" @click="moveQuestion(index,-1)">上移</el-button>
                  <el-button link :disabled="index===selectedQuestions.length-1" @click="moveQuestion(index,1)">下移</el-button>
                  <el-button link type="danger" @click="removeQuestion(item)">移除</el-button>
                </div>
              </div>
              <el-empty v-if="!selectedQuestions.length" description="从右侧题库批量加入题目" />
            </el-scrollbar>
          </section>

          <section class="bank-pane">
            <div class="pane-title"><span>Python 题库</span><el-button type="primary" :disabled="!batchSelection.length" @click="batchAdd">加入所选（{{ batchSelection.length }}）</el-button></div>
            <el-form :inline="true" class="bank-filter" @submit.prevent>
              <el-form-item label="类型"><el-select v-model="questionQuery.practicalMode" style="width:150px" @change="questionQuery.pageNum=1;loadQuestionOptions()"><el-option label="Python 编程" value="PYTHON" /><el-option label="数据分析实验" value="DATA_LAB" /></el-select></el-form-item>
              <el-button v-if="questionQuery.practicalMode==='DATA_LAB'" v-hasPermi="['business:question:add']" @click="labEditor.open()">新建实验题</el-button>
              <el-form-item label="标题"><el-input v-model="questionQuery.questionContent" clearable placeholder="搜索标题或题面" @keyup.enter="loadQuestionOptions" /></el-form-item>
              <el-form-item label="知识点"><el-input v-model="questionQuery.knowledgePoints" clearable placeholder="例如：循环" @keyup.enter="loadQuestionOptions" /></el-form-item>
              <el-form-item label="出题人"><el-input v-model="questionQuery.createBy" clearable placeholder="教师姓名或账号" @keyup.enter="loadQuestionOptions" /></el-form-item>
              <el-form-item label="难度"><el-select v-model="questionQuery.difficulty" clearable style="width:110px"><el-option label="简单" value="SIMPLE" /><el-option label="中等" value="MEDIUM" /><el-option label="困难" value="HARD" /></el-select></el-form-item>
              <el-button type="primary" @click="loadQuestionOptions">查询</el-button>
            </el-form>
            <el-table ref="bankTable" v-loading="questionLoading" :data="questionOptions" row-key="questionId" height="calc(100vh - 330px)" @selection-change="batchSelection=$event">
              <el-table-column type="selection" width="44" :selectable="canSelectQuestion" />
              <el-table-column label="题目" min-width="170"><template #default="{ row }"><b>{{ row.programmingTitle || row.questionContent }}</b><div class="row-meta">ID {{ row.questionId }} · {{ row.knowledgePoints || '未分类' }}</div></template></el-table-column>
              <el-table-column label="正确答案 / 输入输出" min-width="230">
                <template #default="{ row }">
                  <div v-if="row.practicalMode==='PYTHON'" class="question-detail-cell">
                    <div class="detail-line">
                      <span class="detail-label">正确答案</span>
                      <pre v-if="row.answer" class="answer-snippet" @click="previewQuestion(row)">{{ row.answer }}</pre>
                      <span v-else class="detail-muted">尚未设置正确答案</span>
                    </div>
                    <div class="detail-line">
                      <span class="detail-label">输入</span>
                      <span class="detail-text">{{ row.inputDescription || '未填写输入说明' }}</span>
                    </div>
                    <div class="detail-line">
                      <span class="detail-label">输出</span>
                      <span class="detail-text">{{ row.outputDescription || '未填写输出说明' }}</span>
                    </div>
                  </div>
                  <span v-else class="detail-muted">按预览查看实验题配置</span>
                </template>
              </el-table-column>
              <el-table-column label="出题人" width="80" show-overflow-tooltip><template #default="{ row }">{{ row.nickName || row.createBy || '-' }}</template></el-table-column>
              <el-table-column label="难度" width="60"><template #default="{ row }">{{ difficultyLabel(row.difficulty) }}</template></el-table-column>
              <el-table-column label="验证" width="72"><template #default="{ row }"><el-tag size="small" :type="row.validationStatus==='VALID'?'success':'info'">{{ row.practicalMode==='DATA_LAB'?'教师评分':row.validationStatus==='VALID'?'已验证':'待验证' }}</el-tag></template></el-table-column>
              <el-table-column label="操作" width="120"><template #default="{ row }"><el-button link type="primary" @click="previewQuestion(row)">查看答案/样例</el-button><el-button v-if="row.practicalMode==='DATA_LAB'" v-hasPermi="['business:question:edit']" link @click="labEditor.open(row.questionId)">编辑</el-button></template></el-table-column>
            </el-table>
            <pagination v-show="questionTotal>0" :total="questionTotal" v-model:page="questionQuery.pageNum" v-model:limit="questionQuery.pageSize" @pagination="loadQuestionOptions" />
          </section>
        </main>
      </div>
    </el-drawer>

    <el-dialog v-model="previewVisible" title="实验题预览" width="780px" append-to-body>
      <template v-if="previewQuestionData?.practicalMode==='DATA_LAB'"><p>{{ previewConfig.description }}</p><p>{{ previewConfig.excelFileName }} · 满分 {{ previewConfig.maxScore }}</p><pre>{{ previewConfig.starterCode }}</pre></template>
    </el-dialog>
    <PythonQuestionPreviewDialog
      v-model="pythonPreviewVisible"
      :question="previewQuestionData"
      :can-read-answer="canPreviewPythonAnswer"
      :can-view-hidden-cases="canViewPythonHiddenCases"
    />

    <el-dialog v-model="classPickerVisible" title="选择班级查看学情" width="620px">
      <el-radio-group v-model="analyticsClassKey" class="class-picker"><el-radio-button v-for="item in analyticsClasses" :key="classKey(item)" :label="classKey(item)">{{ classLabel(item) }}</el-radio-button></el-radio-group>
      <template #footer><el-button @click="classPickerVisible=false">取消</el-button><el-button type="primary" :disabled="!analyticsClassKey" @click="loadAnalytics">查看学情</el-button></template>
    </el-dialog>

    <el-dialog v-model="analyticsPlanChooserVisible" title="选择要查看学情的 Python 题单" width="min(720px,94vw)">
      <el-table :data="analyticsPlanOptions" row-key="plan_id" @row-click="chooseAnalyticsPlan">
        <el-table-column prop="plan_name" label="题单" min-width="220" />
        <el-table-column prop="question_count" label="题数" width="72" align="center" />
        <el-table-column label="目标班级" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">{{ row.class_names || '未登记' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="100">
          <template #default="{ row }"><el-button link type="primary" @click.stop="chooseAnalyticsPlan(row)">查看学情</el-button></template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!analyticsPlanOptions.length" description="该拓展班还没有已发布的 Python 题单" />
    </el-dialog>

    <python-analytics-drawer
      v-model="analyticsVisible"
      :data="analyticsData"
      :loading="analyticsLoading"
      :title="analyticsDrawerTitle"
      :selected-class-label="analyticsSelectedClassLabel"
      :query-context="analyticsQueryContext"
    />

    <!-- 数据分析实验题批改抽屉 -->
    <el-drawer v-model="gradingVisible" title="实验作业批改" size="85%" append-to-body>
      <div v-loading="gradingLoading" class="grading-drawer-content">
        <div class="grading-header-bar">
          <strong>实验题目：{{ gradingQuestion?.question_title || gradingQuestion?.question_content }}</strong>
          <span style="color:#64748b; font-size:13px;">共 {{ submissionsList.length }} 份学生提交</span>
        </div>
        <div class="grading-layout">
          <!-- 左侧：学生提交列表 -->
          <div class="submission-list-panel">
            <el-table :data="submissionsList" highlight-current-row @current-change="onSelectSubmission" style="width:100%">
              <el-table-column prop="studentName" label="姓名" min-width="90" />
              <el-table-column prop="studentNumber" label="学号" min-width="105" />
              <el-table-column label="评分" width="80">
                <template #default="{ row }">
                  <el-tag v-if="row.score!==null && row.score!==undefined" type="success" size="small">{{ row.score }}分</el-tag>
                  <el-tag v-else type="info" size="small">未打分</el-tag>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <!-- 右侧：选中的学生提交详情及打分 -->
          <div v-if="selectedSub" class="submission-detail-panel">
            <div class="detail-top">
              <div>
                <b>{{ selectedSub.studentName }}（{{ selectedSub.studentNumber }}）</b>
                <span class="sub-time">提交时间: {{ selectedSub.submittedAt }}</span>
              </div>
              <div class="score-input-group">
                <el-input-number v-model="gradingScore" :min="0" :max="selectedSub.maxScore" size="small" placeholder="得分" />
                <el-input v-model="gradingComment" size="small" placeholder="教师评语（选填）" style="width:180px" />
                <el-button type="primary" size="small" :loading="savingScore" @click="saveScore">保存成绩</el-button>
              </div>
            </div>
            <el-tabs v-model="subDetailTab" class="sub-tabs">
              <el-tab-pane label="📊 成果图表" name="chart">
                <div v-if="selectedSub.chartImageUrl" class="sub-chart-display">
                  <DataLabChart :resource="selectedSub.chartImageUrl" />
                </div>
                <el-empty v-else description="该学生提交的代码未生成或未上传图表" />
              </el-tab-pane>
              <el-tab-pane label="</> 提交代码" name="code">
                <pre class="sub-code-box">{{ selectedSub.sourceCode || '（无代码）' }}</pre>
              </el-tab-pane>
              <el-tab-pane label="📝 文本输出" name="output">
                <pre class="sub-output-box">{{ selectedSub.outputText || '（无控制台输出）' }}</pre>
              </el-tab-pane>
            </el-tabs>
          </div>
          <div v-else class="submission-detail-empty">
            <el-empty description="请从左侧选择一名学生查看实验成果" />
          </div>
        </div>
      </div>
    </el-drawer>
    <DataLabEditor ref="labEditor" @saved="loadQuestionOptions" />
  </div>
</template>

<script setup>
import DataLabChart from '@/components/DataLabExperiment/Chart.vue'
import DataLabEditor from '@/components/DataLabExperiment/Editor.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listQuestion } from '@/api/business/question'
import { useRoute, useRouter } from 'vue-router'
import PythonAnalyticsDrawer from './components/PythonAnalyticsDrawer.vue'
import PythonQuestionPreviewDialog from '@/views/business/question/components/PythonQuestionPreviewDialog.vue'
import { canManagePythonQuestion, canReadPythonReferenceAnswer } from '@/utils/pythonVisibility'
const extensionRoute = useRoute()
const router = useRouter()
import { addTeacherQuestions, createTeacherPlan, deleteTeacherPlan, getTeacherAnalytics, getTeacherManagedClasses, getTeacherPlan, getTeacherPlans, publishTeacherPlan, recommendTeacherQuestions, removeTeacherQuestion, reorderTeacherQuestions, updateTeacherPlan } from '@/api/business/pythonPractice'
import { getDataLabConfig, getDataLabSubmissions, scoreDataLabSubmission } from '@/api/business/dataLab'
import useUserStore from '@/store/modules/user'

const userStore=useUserStore(), canManage=computed(()=>userStore.roles.includes('admin')||userStore.roles.includes('teacher')), canViewAnalytics=computed(()=>canManage.value||userStore.roles.includes('researcher'))
const plans=ref([]),loading=ref(false),managedClasses=ref([]),createVisible=ref(false),designerVisible=ref(false),saving=ref(false),publishing=ref(false),recommending=ref(false)
const currentPlan=ref(null),createForm=reactive({planName:'',classKeys:[]}),editForm=reactive({planName:'',classKeys:[]})
const questionOptions=ref([]),questionTotal=ref(0),questionLoading=ref(false),batchSelection=ref([]),bankTable=ref(null)
const labEditor=ref(null)
const questionQuery=reactive({pageNum:1,pageSize:20,questionType:'practical',practicalMode:'PYTHON',validationStatus:'VALID',difficulty:'',questionContent:'',knowledgePoints:'',createBy:''})
const previewVisible=ref(false),pythonPreviewVisible=ref(false),previewQuestionData=ref(null),previewConfig=ref({})
const classPickerVisible=ref(false),analyticsVisible=ref(false),analyticsLoading=ref(false),analyticsPlan=ref(null),analyticsClasses=ref([]),analyticsClassKey=ref(''),analyticsData=ref({})
const analyticsPlanChooserVisible=ref(false),analyticsPlanOptions=ref([]),analyticsSelectedClassLabel=ref(''),analyticsQueryContext=ref({})
const analyticsClearOnce=ref(false)
const analyticsDrawerTitle=computed(()=>{
  const plan=analyticsData.value?.plan||{}
  return plan.extensionClassName ? `${plan.planName||analyticsPlan.value?.plan_name||'题单'} · ${plan.extensionClassName}` : (plan.planName||analyticsPlan.value?.plan_name||'题单')
})
const selectedQuestions=computed(()=>currentPlan.value?.questions||[]), selectedIds=computed(()=>new Set(selectedQuestions.value.map(i=>Number(i.question_id))))
const canPreviewPythonAnswer=computed(()=>canReadPythonReferenceAnswer(
  previewQuestionData.value, userStore.id, userStore.roles, userStore.permissions
))
const canViewPythonHiddenCases=computed(()=>canManagePythonQuestion(
  previewQuestionData.value, userStore.id, userStore.roles, userStore.permissions
))

// 批改抽屉状态
const gradingVisible=ref(false),gradingLoading=ref(false),gradingQuestion=ref(null),submissionsList=ref([]),selectedSub=ref(null),subDetailTab=ref('chart'),gradingScore=ref(100),gradingComment=ref(''),savingScore=ref(false)

async function loadPlans(){loading.value=true;try{plans.value=((await getTeacherPlans()).data||[]).filter(p=>!extensionRoute.query.extensionClassId || String(p.extension_class_id)===String(extensionRoute.query.extensionClassId))}finally{loading.value=false}}
function canSelectClass(item,keys){
  if(keys.includes(classKey(item)))return true
  const selected=managedClasses.value.filter(c=>keys.includes(classKey(c)))
  if(!selected.length)return true
  if(item.extension_class_id)return false
  return selected.every(c=>!c.extension_class_id)
}
function classKey(item){return `${item.entry_year??item.entryYear}::${item.class_code??item.classCode}`}
function classObject(key){const [entryYear,classCode]=String(key).split('::');return{entryYear,classCode}}
function classLabel(item){return `${item.class_label??item.classLabel??`${item.entry_year??item.entryYear}级${item.class_code??item.classCode}班`}${item.student_count!=null?`（${item.student_count}人）`:''}`}
function selectedClassObjects(keys){return(keys||[]).map(classObject)}
function selectAllClasses(target){target.classKeys=managedClasses.value.filter(c=>!c.extension_class_id).map(classKey)}
function difficultyLabel(v){return v==='SIMPLE'?'简单':v==='HARD'?'困难':'中等'}
function openCreate(){Object.assign(createForm,{planName:'',classKeys:managedClasses.value.filter(c=>String(c.extension_class_id)===String(extensionRoute.query.extensionClassId)).map(classKey)});createVisible.value=true}
async function createPlan(){if(!createForm.planName.trim()||!createForm.classKeys.length)return ElMessage.warning('请填写题单名称并选择班级');saving.value=true;try{const res=await createTeacherPlan({planName:createForm.planName.trim(),classes:selectedClassObjects(createForm.classKeys)});createVisible.value=false;await loadPlans();await openDesigner({plan_id:res.data.planId});ElMessage.success('题单已创建，请从右侧选择题目')}finally{saving.value=false}}
async function openDesigner(row){currentPlan.value=(await getTeacherPlan(row.plan_id)).data||{};Object.assign(editForm,{planName:currentPlan.value.plan_name,classKeys:(currentPlan.value.classes||[]).map(classKey)});designerVisible.value=true;await loadQuestionOptions()}
async function refreshPlan(){if(!currentPlan.value)return;currentPlan.value=(await getTeacherPlan(currentPlan.value.plan_id)).data||{};Object.assign(editForm,{planName:currentPlan.value.plan_name,classKeys:(currentPlan.value.classes||[]).map(classKey)})}
async function saveSettings(){if(!editForm.planName.trim()||!editForm.classKeys.length)return ElMessage.warning('题单名称和目标班级不能为空');currentPlan.value=(await updateTeacherPlan(currentPlan.value.plan_id,{planName:editForm.planName.trim(),classes:selectedClassObjects(editForm.classKeys)})).data;ElMessage.success('题单设置已保存为草稿');await loadPlans()}
async function removePlan(row){try{await ElMessageBox.confirm(`确定永久删除“${row.plan_name}”吗？该题单的学生练习记录也会一并删除，删除后不可恢复。`,'永久删除题单',{type:'warning',confirmButtonText:'永久删除',cancelButtonText:'取消'});await deleteTeacherPlan(row.plan_id);ElMessage.success('题单已永久删除');await loadPlans()}catch(e){if(e!=='cancel')throw e}}
async function loadQuestionOptions(){questionLoading.value=true;try{const res=await listQuestion({...questionQuery,validationStatus:questionQuery.practicalMode==='PYTHON'?'VALID':undefined});questionOptions.value=res.rows||res.data?.rows||[];questionTotal.value=res.total||res.data?.total||questionOptions.value.length}finally{questionLoading.value=false}}
function canSelectQuestion(row){return (row.practicalMode==='DATA_LAB'||row.validationStatus==='VALID')&&!selectedIds.value.has(Number(row.questionId))}
async function batchAdd(){const ids=batchSelection.value.filter(canSelectQuestion).map(i=>Number(i.questionId));if(!ids.length)return;await addTeacherQuestions(currentPlan.value.plan_version_id,ids);await refreshPlan();bankTable.value?.clearSelection();ElMessage.success(`已加入 ${ids.length} 道题`)}
async function recommend(){try{await ElMessageBox.confirm('将按难度和知识点加入最多 12 道 V2 系统题，之后仍可调整顺序或移除。','一键推荐',{type:'info'});recommending.value=true;const res=await recommendTeacherQuestions(currentPlan.value.plan_version_id,12);await refreshPlan();ElMessage.success(`已推荐 ${res.data?.recommendedCount||0} 道题`)}catch(e){if(e!=='cancel')throw e}finally{recommending.value=false}}
async function removeQuestion(item){
  try{
    await ElMessageBox.confirm(
      '移除后需重新发布才生效：重新发布前学情仍按旧版本统计；重新发布后学情按新版本统计，学生历史提交、进度和测试点结果仍保留在库中，不会被删除。',
      `移除第 ${selectedQuestions.value.findIndex(q=>q.question_id===item.question_id)+1} 题`,
      {type:'warning',confirmButtonText:'确认移除',cancelButtonText:'取消'}
    )
  }catch(e){return}
  await removeTeacherQuestion(currentPlan.value.plan_version_id,item.question_id)
  await refreshPlan()
  ElMessage.success('题目已从当前题单移除，历史学习记录仍保留')
}
async function moveQuestion(index,delta){const target=index+delta;if(target<0||target>=selectedQuestions.value.length)return;const ids=selectedQuestions.value.map(i=>Number(i.question_id));[ids[index],ids[target]]=[ids[target],ids[index]];await reorderTeacherQuestions(currentPlan.value.plan_version_id,ids);await refreshPlan()}
async function publish(){if(!selectedQuestions.value.length||!editForm.classKeys.length)return ElMessage.warning('请先选择班级和题目');publishing.value=true;try{await saveSettings();await publishTeacherPlan(currentPlan.value.plan_id,currentPlan.value.plan_version_id);await refreshPlan();await loadPlans();ElMessage.success('题单已发布，目标班级学生现在可以看到')}finally{publishing.value=false}}

async function previewQuestion(row){
  previewQuestionData.value=row
  if(row.practicalMode==='DATA_LAB'){
    const cfgRes=await getDataLabConfig(row.questionId)
    previewConfig.value=cfgRes.data||{}
    previewVisible.value=true
    return
  }
  pythonPreviewVisible.value=true
}

let gradingRequest = 0
async function openGradingDrawer(item){
  const request = ++gradingRequest
  gradingQuestion.value=item
  gradingLoading.value=true
  selectedSub.value=null
  submissionsList.value=[]
  gradingVisible.value=true
  try{
    const qId = item.question_id || item.questionId
    const res=await getDataLabSubmissions({
      questionId: qId,
      sourceType: 'BASE_VERSION',
      sourceId: currentPlan.value?.published_version_id || currentPlan.value?.plan_version_id
    })
    if (request !== gradingRequest) return
    submissionsList.value=res.data||[]
    if(submissionsList.value.length){
      onSelectSubmission(submissionsList.value[0])
    }
  }catch(e){
    if (request === gradingRequest) ElMessage.error('加载学生实验提交列表失败')
  }finally{
    if (request === gradingRequest) gradingLoading.value=false
  }
}

function onSelectSubmission(row){
  if(!row)return
  selectedSub.value=row
  gradingScore.value=row.score!=null?row.score:row.maxScore
  gradingComment.value=row.scoreComment||''
}

function formatChartUrl(url) {
  if (!url) return ''
  if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('data:')) {
    return url
  }
  if (url.startsWith('/profile/')) {
    return import.meta.env.VITE_APP_BASE_API + '/common/resource/view?resource=' + encodeURIComponent(url)
  }
  return import.meta.env.VITE_APP_BASE_API + url
}

async function saveScore(){
  if(!selectedSub.value)return
  const submission = selectedSub.value
  const score = gradingScore.value
  const scoreComment = gradingComment.value
  savingScore.value=true
  try{
    await scoreDataLabSubmission(submission.submissionId,{ score, scoreComment, revision: submission.revision })
    submission.score=score
    submission.scoreComment=scoreComment
    ElMessage.success('评分保存成功！')
  }catch(e){
    ElMessage.error('评分保存失败: '+(e.message||'网络异常'))
    await openGradingDrawer(gradingQuestion.value)
  }finally{
    savingScore.value=false
  }
}

async function openAnalytics(row, options={}){
  const detail=(await getTeacherPlan(row.plan_id)).data||{}
  analyticsPlan.value={...row,...detail}
  analyticsClasses.value=detail.publishedClasses||[]
  analyticsClassKey.value=''
  analyticsClearOnce.value=Boolean(options.clearOnceQuery)
  if(!analyticsClasses.value.length){
    ElMessage.info('该题单的发布版本还没有目标班级')
    return
  }
  if(analyticsClasses.value.length===1){
    analyticsClassKey.value=classKey(analyticsClasses.value[0])
    await loadAnalytics()
    return
  }
  classPickerVisible.value=true
}
async function loadAnalytics(){
  const cls=classObject(analyticsClassKey.value)
  if(!cls.entryYear||!cls.classCode)return ElMessage.warning('请选择目标班级')
  classPickerVisible.value=false
  analyticsLoading.value=true
  analyticsVisible.value=true
  analyticsQueryContext.value={
    planVersionId:analyticsPlan.value.published_version_id,
    entryYear:cls.entryYear,
    classCode:cls.classCode
  }
  analyticsSelectedClassLabel.value=classLabel(analyticsClasses.value.find(item=>classKey(item)===analyticsClassKey.value)||{})
  try{
    analyticsData.value=(await getTeacherAnalytics(analyticsQueryContext.value)).data||{}
    if(analyticsClearOnce.value){
      analyticsClearOnce.value=false
      clearAnalyticsOnceQuery()
    }
  }catch(e){
    analyticsVisible.value=false
    throw e
  }finally{
    analyticsLoading.value=false
  }
}
function clearAnalyticsOnceQuery(){
  const query={...extensionRoute.query}
  delete query.analytics
  delete query.legacyPlanId
  router.replace({path:extensionRoute.path,query})
}
async function chooseAnalyticsPlan(row){
  if(!row?.published_version_id)return ElMessage.info('该题单还没有发布版本')
  analyticsPlanChooserVisible.value=false
  await openAnalytics(row,{clearOnceQuery:true})
}
async function openAnalyticsFromRoute(){
  const candidates=plans.value.filter(plan=>plan.published_version_id)
  if(!candidates.length){
    ElMessage.info('该拓展班还没有已发布的 Python 题单')
    clearAnalyticsOnceQuery()
    return
  }
  if(candidates.length>1){
    analyticsPlanOptions.value=candidates
    analyticsPlanChooserVisible.value=true
    return
  }
  await openAnalytics(candidates[0],{clearOnceQuery:true})
}
onMounted(async()=>{
  await Promise.all([
    loadPlans(),
    getTeacherManagedClasses()
      .then(r=>{managedClasses.value=r.data||[]})
      .catch(()=>{
        managedClasses.value=[]
        ElMessage.warning('班级列表暂时无法加载，题单和学情仍可继续查看')
      })
  ])
  if(extensionRoute.query.legacyPlanId){
    const plan=plans.value.find(p=>String(p.plan_id)===String(extensionRoute.query.legacyPlanId))
    if(plan?.published_version_id)await openAnalytics(plan)
    else ElMessage.info('该历史题单尚无发布版本')
  }else if(String(extensionRoute.query.analytics)==='1'&&extensionRoute.query.extensionClassId){
    await openAnalyticsFromRoute()
  }
})
</script>

<style scoped>
.page-heading{display:flex;align-items:flex-start;justify-content:space-between;margin-bottom:12px}.page-heading h2{margin:0 0 6px}.page-heading p{margin:0;color:#7d8590}.list-card{border-radius:8px}.field-tip{margin-top:6px;color:#909399;font-size:12px}.designer-shell{height:100vh;display:flex;flex-direction:column;background:#f5f7fa}.designer-header{height:62px;padding:0 20px;display:flex;align-items:center;justify-content:space-between;background:#fff;border-bottom:1px solid #e5e7eb}.designer-header>div{display:flex;align-items:center;gap:12px}.settings-bar{display:grid;grid-template-columns:minmax(220px,1fr) minmax(360px,2fr) auto minmax(220px,1fr);gap:12px;align-items:center;padding:14px 20px;background:#fff}.draft-tip{color:#909399;font-size:12px}.designer-main{display:grid;grid-template-columns:minmax(400px,42%) minmax(520px,58%);gap:12px;padding:12px;min-height:0;flex:1}.selected-pane,.bank-pane{display:flex;flex-direction:column;min-height:0;background:#fff;border:1px solid #e4e7ed;border-radius:8px}.pane-title{height:54px;display:flex;align-items:center;justify-content:space-between;padding:0 16px;border-bottom:1px solid #ebeef5}.question-scroll{flex:1}.selected-item{display:flex;align-items:center;gap:10px;padding:12px 14px;border-bottom:1px solid #eef0f2}.order{width:28px;height:28px;display:grid;place-items:center;border-radius:50%;background:#ecf5ff;color:#337ecc}.selected-body{min-width:0;flex:1}.selected-body b,.selected-body small{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.selected-body small,.row-meta,.preview-meta{margin-top:5px;color:#909399;font-size:12px}.selected-actions{white-space:nowrap}.bank-filter{padding:12px 14px 0}.statement{white-space:pre-wrap;line-height:1.8;margin:16px 0}.class-picker{display:flex;flex-wrap:wrap;gap:10px}.summary-grid{display:grid;grid-template-columns:repeat(5,1fr);gap:12px;margin-bottom:18px}.summary-grid>div{padding:18px;border:1px solid #e4e7ed;border-radius:8px;background:#fafbfc}.summary-grid b,.summary-grid span{display:block}.summary-grid b{font-size:26px;color:#337ecc}.summary-grid span{margin-top:6px;color:#7d8590}
.question-detail-cell{display:flex;flex-direction:column;gap:6px;min-width:0}.detail-line{display:flex;gap:6px;align-items:flex-start;min-width:0;line-height:1.5}.detail-label{flex:0 0 56px;color:#606266;font-weight:600}.detail-text{flex:1;min-width:0;color:#475569;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}.detail-muted{color:#909399;font-size:12px}.answer-snippet{flex:1;min-width:0;max-height:64px;margin:0;padding:4px 6px;overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere;background:#f5f7fa;border-radius:4px;color:#334155;font-family:Consolas,monospace;font-size:12px;line-height:1.45;cursor:pointer}

/* 批改抽屉样式 */
.grading-drawer-content{height:100%;display:flex;flex-direction:column}.grading-header-bar{padding:12px 20px;border-bottom:1px solid #e2e8f0;display:flex;justify-content:space-between;align-items:center;background:#f8fafc}.grading-layout{flex:1;display:grid;grid-template-columns:300px 1fr;overflow:hidden}.submission-list-panel{border-right:1px solid #e2e8f0;overflow-y:auto}.submission-detail-panel{padding:16px 20px;display:flex;flex-direction:column;overflow:hidden}.detail-top{display:flex;justify-content:space-between;align-items:center;padding-bottom:12px;border-bottom:1px solid #e2e8f0;margin-bottom:12px}.sub-time{margin-left:12px;color:#94a3b8;font-size:12px}.score-input-group{display:flex;align-items:center;gap:8px}.sub-tabs{flex:1;overflow:hidden;display:flex;flex-direction:column}.sub-tabs :deep(.el-tabs__content){flex:1;overflow:auto}.sub-chart-display{display:flex;justify-content:center;align-items:center;padding:16px;background:#f8fafc;border-radius:6px;min-height:300px}.sub-code-box{background:#1e293b;color:#f8fafc;padding:14px;border-radius:6px;font-family:Consolas,monospace;white-space:pre-wrap;line-height:1.5;margin:0;max-height:500px;overflow:auto}.sub-output-box{background:#f1f5f9;color:#334155;padding:14px;border-radius:6px;font-family:Consolas,monospace;white-space:pre-wrap;line-height:1.5;margin:0;max-height:400px;overflow:auto}.submission-detail-empty{display:flex;align-items:center;justify-content:center;height:100%}

@media(max-width:1100px){.settings-bar{grid-template-columns:1fr 1fr}.designer-main{grid-template-columns:1fr}.selected-pane{min-height:420px}.draft-tip{display:none}}@media(max-width:700px){.page-heading{flex-direction:column;gap:12px}.summary-grid{grid-template-columns:repeat(2,1fr)}}
</style>
