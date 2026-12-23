<template>
  <div class="app-container grading-page" ref="gradingPageRef">
    <!-- 顶部控制栏 -->
    <div class="grading-header" v-show="!isFullscreen || (selectedClassCode && (deadlineStatus || deadlineLoadError))">
      <!-- 折叠开关常驻：收起后仍要能看到当前选了哪门课/哪个班，否则老师会失去上下文。 -->
      <div class="header-collapse-bar" v-show="!isFullscreen">
        <div class="collapse-summary" v-show="headerCollapsed">
          <span class="collapse-title">{{ selectedLessonTitle }}</span>
          <span v-if="selectedClassCode" class="collapse-class">{{ selectedClassCode }}班</span>
          <span v-if="selectedQuestion" class="collapse-question">{{ selectedQuestion.questionContent }}{{ selectedQuestion.historical ? '（历史题）' : '' }}</span>
        </div>
        <span v-show="!headerCollapsed" class="collapse-hint">筛选与进度</span>
        <el-button link type="primary" class="collapse-toggle" @click="toggleHeaderCollapsed">
          <el-icon><component :is="headerCollapsed ? ArrowDown : ArrowUp" /></el-icon>
          {{ headerCollapsed ? '展开筛选与进度' : '收起筛选与进度' }}
        </el-button>
      </div>
      <div class="grading-toolbar" v-show="!isFullscreen && !headerCollapsed">
       <div class="left-filters">
        <span class="filter-label">课程：</span>
        <el-select v-model="selectedLessonId" placeholder="请选择课程" @change="onLessonChange" :disabled="submitting" style="width: 200px">
          <el-option-group v-for="group in gradeGroups" :key="group.entryYear" :label="group.entryYear + '级 ' + group.gradeName">
            <el-option v-for="l in group.lessons" :key="l.lessonId" :label="l.lessonTitle" :value="l.lessonId" />
          </el-option-group>
        </el-select>
        
        <span class="filter-label" style="margin-left: 16px">班级：</span>
        <el-select v-model="selectedClassCode" placeholder="请选择班级" @change="onClassChange" :disabled="submitting || !selectedLessonId || classes.length === 0" style="width: 180px">
          <el-option v-for="c in classes" :key="c.classCode" :value="c.classCode">
            <div class="class-option" :class="getClassOptionClass(c)">
              <span>{{ c.classCode }}班</span>
              <span v-if="c.practicalUngraded > 0" class="ungraded-badge">{{ c.practicalUngraded }}人未批</span>
              <span v-else-if="c.practicalSubmitted > 0" class="graded-badge">✓</span>
              <span v-else class="no-submit-badge">暂无提交</span>
            </div>
          </el-option>
        </el-select>
        
        <!-- 无班级提示 -->
        <el-tag v-if="selectedLessonId && classes.length === 0 && !loading" type="warning" style="margin-left: 8px">
          暂无学生提交作业
        </el-tag>
        
        <span class="filter-label" style="margin-left: 16px">操作题：</span>

        <!-- 只有一道操作题时直接显示题目名称 -->
        <span v-if="questions.length === 1" class="single-question-name" style="font-weight: 500; color: #303133; max-width: 280px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; display: inline-block; vertical-align: middle; line-height: 32px; height: 32px; padding: 0 11px; border: 1px solid #dcdfe6; border-radius: 4px; background: #f5f7fa;">
          {{ questions[0].questionContent }}{{ questions[0].historical ? '（历史题）' : '' }}
        </span>
        <!-- 多道操作题时显示下拉框 -->
        <el-select v-else v-model="selectedQuestionId" placeholder="请选择操作题" @change="onQuestionChange" :disabled="submitting || !selectedClassCode" style="width: 280px">
          <el-option v-for="q in questions" :key="q.questionId" :label="questionOptionLabel(q)" :value="q.questionId" />
        </el-select>
       </div>
      
      <div class="right-actions">
        <el-button v-if="isCurrentFile" plain :disabled="!currentEntryYear || !selectedClassCode" @click="paperImportVisible = true">导入纸质作业</el-button>
        <el-button v-if="isCurrentFile" plain :disabled="!currentEntryYear || !selectedClassCode" @click="classInsightVisible = true">AI 学情分析</el-button>
        <el-button v-if="isCurrentPython" type="success" plain :loading="batchAdoptLoading" :disabled="!canBatchAdoptSystemScores" @click="batchAdoptSystemScores">批量采用系统分</el-button>
        <el-button v-if="!isCurrentPython" plain @click="openAiConfig">AI 设置</el-button>
        <el-button
          v-if="isCurrentFile"
          type="success"
          plain
          :loading="aiStarting"
          :disabled="!canStartAiJob"
          @click="openAiJobDialog"
        >
          批量生成 AI 建议
        </el-button>
        <el-button v-if="isCurrentFile && aiJob" type="primary" plain :loading="aiBatchApplying"
          :disabled="!canBatchApplyAiSuggestions" @click="applyAiSuggestionsInBatch">
          批量采用 AI 建议
        </el-button>
        <el-tag v-if="isCurrentFile && aiJob" :type="aiJobTagType">{{ aiJobStatusText }}</el-tag>
        <el-button v-if="isCurrentFile && aiJob" link type="primary" @click="openAiJobDetail">AI 处理详情</el-button>
        <el-button v-if="isCurrentFile && ['PENDING','RUNNING'].includes(aiJob?.jobStatus)" link type="warning" @click="controlAiJob('pause')">暂停</el-button>
        <el-button v-if="isCurrentFile && aiJob?.jobStatus === 'PAUSED' && aiJobBatchAdoptAllowed" link type="success" @click="controlAiJob('resume')">继续</el-button>
        <el-tag v-if="isCurrentFile && aiJob?.jobStatus === 'PAUSED' && !aiJobBatchAdoptAllowed" type="danger">旧任务缺参考答案，请取消后重建</el-tag>
        <el-button v-if="isCurrentFile && ['PENDING','RUNNING','PAUSED'].includes(aiJob?.jobStatus)" link type="danger" @click="controlAiJob('cancel')">取消</el-button>
        <el-button v-if="isCurrentFile && ['FAILED','PARTIAL_FAILED'].includes(aiJob?.jobStatus)" link type="warning" @click="controlAiJob('retry')">重试失败项</el-button>
        <el-button
          v-if="isCurrentFile"
          type="warning"
          plain
          :loading="retryLoading"
          :disabled="!canRetryFailedPreviews"
          @click="handleRetryFailedPreviews"
        >
          重新转换本班异常文件
        </el-button>
        <el-button type="primary" plain @click="toggleFullscreen">
           <el-icon><FullScreen /></el-icon> {{ isFullscreen ? '退出全屏' : '全屏批改' }}
        </el-button>
       </div>
      </div>

      <div
        v-if="selectedClassCode && deadlineStatus && (!headerCollapsed || isFullscreen)"
        class="deadline-status-panel"
        :class="`is-${String(deadlineStatus.statusCode || '').toLowerCase()}`"
      >
      <div class="deadline-panel-head">
        <div class="deadline-summary">
          <strong>批改进度</strong>
          <el-tag v-if="questions.length > 1" type="info" size="small">整课口径</el-tag>
          <el-tag :type="deadlineStatusMeta(deadlineStatus.statusCode).type">
            {{ deadlineStatusMeta(deadlineStatus.statusCode).label }}
          </el-tag>
          <span title="含打字、理论等本课全部题型的作答人数；下方“本操作题已交”仅统计当前所选操作题">已有答题（本课全题型）：{{ deadlineStatus.answeredStudentCount }}/{{ deadlineStatus.totalStudentCount }}</span>
          <span title="本课有效操作作品提交人数达到班级人数一半后，整班起算批改期限；同一学生只计一次">已交操作作品：{{ deadlineStatus.practicalSubmittedStudentCount ?? '—' }}/{{ deadlineStatus.totalStudentCount }}</span>
          <span title="本课全部操作题的有内容答案份数，一名学生可有多份">本课操作题应批/已批/未批（份）：{{ deadlineStatus.dueCount }}/{{ deadlineStatus.gradedCount }}/{{ deadlineStatus.ungradedCount }}</span>
          <span v-if="questions.length > 1" class="current-question-progress">当前题已批 {{ gradedCount }}/{{ submittedCount }}（仅统计所选操作题，多操作题课程请逐题切换批改）</span>
        </div>
        <strong>{{ formatDeadlineRemaining(deadlineStatus) }}</strong>
      </div>
      <el-alert
        v-if="!deadlineStatus.canGrade"
        title="已逾期，操作题批改已锁定"
        description="已有成绩和学生提交仍可查看；如需继续批改，请联系教研员调整截止时间。"
        type="error"
        :closable="false"
        show-icon
      />
      <div class="deadline-panel-bottom">
        <div class="deadline-panel-grid">
          <span>触发：{{ formatDeadlineTime(deadlineStatus.triggerTime) }}</span>
          <span>截止：{{ formatDeadlineTime(deadlineStatus.currentDeadlineTime) }}</span>
        </div>
        <el-progress
          class="deadline-progress"
          :percentage="deadlineStatus.dueCount ? Math.round(deadlineStatus.gradedCount * 100 / deadlineStatus.dueCount) : 0"
          :status="deadlineStatus.statusCode === 'COMPLETED' ? 'success' : undefined"
        />
      </div>
      </div>
      <el-alert v-if="selectedClassCode && deadlineLoadError" type="warning" :closable="false" show-icon title="批改期限读取失败，暂不能提交评分">
        <el-button link type="primary" @click="loadDeadlineStatus">重新读取</el-button>
      </el-alert>
    </div>

    <div v-if="isCurrentFile && visibleDuplicateGroups.length" class="duplicate-alert-panel">
      <div class="duplicate-alert-title">
        <strong>发现相同作业文件（{{ visibleDuplicateGroups.length }} 组）</strong>
        <span>只作核查线索，不自动认定抄袭或扣分；点击学生姓名可直接打开对应作品。</span>
      </div>
      <div v-for="group in visibleDuplicateGroups" :key="group.sha256" class="duplicate-row">
        <div class="duplicate-summary">
          <span class="duplicate-file">{{ group.fileName || '未命名文件' }}</span>
          <span class="duplicate-students">
            <el-button
              v-for="student in group.students"
              :key="student.studentId"
              link
              type="primary"
              @click="openDuplicateStudent(student)"
            >{{ student.studentName || '未命名学生' }}</el-button>
          </span>
        </div>
        <el-button size="small" plain @click="acknowledgeDuplicate(group)">标记已核实</el-button>
      </div>
    </div>
    <el-alert
      v-if="isCurrentFile && duplicateLoadError"
      class="duplicate-load-alert"
      type="warning"
      :closable="false"
      show-icon
      title="相同文件提示暂时加载失败，不影响正常批改。"
    >
      <el-button link type="primary" @click="loadDuplicates">重新检查</el-button>
    </el-alert>

    <!-- 主工作区 -->
    <div ref="gradingMainRef" class="grading-main" v-loading="loading">
      <!-- 左侧：学生列表 -->
      <div class="student-list-panel">
         <div class="panel-title">
            <span>学生列表</span>
             <span class="grading-stats" v-if="selectedClassCode">
               本操作题已交: <b class="score-num">{{ submittedCount }}</b> / <span class="score-num">{{ currentClassTotalStudents }}</span>
               <span>，未交 {{ currentClassTotalStudents - submittedCount }}</span>
               <span style="margin: 0 6px; color: #dcdfe6">|</span>
               {{ isCurrentPython ? '已判分' : '已批' }}: <b class="score-num">{{ gradedCount }}</b> / <span class="score-num">{{ submittedCount }}</span>
            </span>
         </div>
         <div class="student-list-scroll">
            <!-- 网络抖动时保留已加载名单和正在批改的学生，只给可见的重试入口，不把整页清空 -->
            <div v-if="loadFailed" class="submissions-load-failed">
               <span>名单加载失败，已保留当前批改内容</span>
               <el-button link type="primary" :loading="loading" @click="loadSubmissions()">重新加载</el-button>
            </div>
            <div
               v-for="(s, index) in submissions" 
               :key="s.studentId" 
               class="student-item"
               :class="{ 
                  'active': currentStudent?.studentId === s.studentId, 
                  'graded': s.submitted && s.score != null,
                  'not-submitted': !s.submitted
               }"
               @click="handleStudentClick(s, index)"
            >
               <div class="s-info">
                   <div class="s-name" :style="s.remark ? { color: '#E6A23C' } : {}">{{ s.studentName }}</div>
                   <div class="s-remark" v-if="s.remark">{{ s.remark }}</div>
                   <div class="s-no">{{ s.studentNo }}</div>
                   <div v-if="s.submitted && isCurrentFile" class="s-no">{{ s.studentAnswer?.includes('/student-answer-artifact/teacher-paper/') ? '纸质扫描' : '学生电子提交' }}</div>
                   <div
                     v-if="s.submitted"
                     class="s-preview-status"
                     :class="getPreviewStatusClass(effectivePreviewStatus(s))"
                   >
                     {{ getPreviewStatusText(s) }}
                   </div>
               </div>
               <div class="s-status task-state-returned" v-if="s.taskState === 'RETURNED'">已退回</div>
               <div class="s-status" v-else-if="!s.submitted && s.answerId != null" style="color: #E6A23C">白卷</div>
               <div class="s-status" v-else-if="!s.submitted" :class="taskStateClass(s.taskState)">未提交</div>
               <div class="s-status score-num" v-else-if="s.score != null">{{ s.score }}分</div>
               <div v-if="!isCurrentPython && aiResultFor(s)?.resultStatus === 'SUCCESS'" class="s-ai">AI {{ aiResultFor(s).suggestedScore }}分</div>
            </div>
            <el-empty v-if="submissions.length === 0" description="暂无学生" :image-size="60" />
         </div>
      </div>

      <!-- 中间：预览区 -->
      <div class="preview-panel">
         <el-empty
           v-if="selectedClassCode && !loading && submittedCount === 0"
           description="当前操作题暂无学生提交；左侧未交学生不能进入批改"
         />
         <div v-else-if="currentStudent" class="preview-content">
             <flowchart-grading-panel v-if="isCurrentFlowchart" :key="`${selectedLessonId}-${selectedQuestionId}-${currentStudent.answerId || currentStudent.studentId}-${currentStudent.flowchartSubmissionId || ''}`" :lesson-id="selectedLessonId"
               :question-id="selectedQuestionId" :student-id="currentStudent.studentId"
               :version-no="currentStudent.versionNo"
               :ai-suggestion="currentAiSuggestion" :ai-summary="currentAiSummary"
               @apply-suggestion="applyFlowchartSuggestion" />
             <teacher-python-submission-preview
               v-else-if="isCurrentPython"
               :key="`${selectedQuestionId}-${currentStudent.answerId || currentStudent.studentId}`"
               :student="currentStudent"
               :question="selectedQuestion"
               :lesson-id="selectedLessonId"
             />
             <template v-else>
             <div class="preview-header">
                 <div class="header-info">
                    <span class="student-label">{{ currentStudent.studentName }} 的提交作品</span>
                    <span v-if="currentAttachment" class="file-name">📄 {{ currentAttachment.originalFileName || getFileName(currentAttachment.resourcePath) }}（{{ formatPracticalFileSize(currentAttachment.fileSize) }}）</span>
                 </div>
                 <el-button v-if="currentAttachment" link type="primary" @click="downloadCurrentAttachment">下载当前文件</el-button>
             </div>
             <div v-if="currentAttachments.length > 1" class="attachment-tabs">
                <el-button
                  v-for="(attachment, attachmentIndex) in currentAttachments"
                  :key="attachment.attachmentId || attachmentIndex"
                  size="small"
                  :type="attachmentIndex === currentAttachmentIndex ? 'primary' : 'default'"
                  @click="selectAttachment(attachmentIndex)"
                >
                  {{ attachmentIndex + 1 }}. {{ attachment.originalFileName || getFileName(attachment.resourcePath) }}（{{ formatPracticalFileSize(attachment.fileSize) }}）
                </el-button>
             </div>
             <el-alert v-if="['TEXT', 'HTML', 'ARCHIVE'].includes(currentAttachment?.fileKind)" title="此格式由老师人工评分，本期不支持 AI 批改，不会参与 AI 评分队列。" type="info" :closable="false" />
             <practical-text-preview v-if="['TEXT', 'HTML'].includes(currentAttachment?.fileKind)" :attachment-id="currentAttachment.attachmentId" allow-python-run />
             <!-- TEXT/HTML 已由文本预览组件接管；其余格式才走页图/图片/PDF 链，
                  否则两条链各自独立求值，会让「未提交文件」空状态和预览同时出现并挤掉预览高度。 -->
             <template v-else>
             <el-alert v-if="currentAttachment?.fileKind === 'ARCHIVE'" title="压缩包已提交，请下载后查看并手动评分。" description="平台不解压压缩包，也不对其中的文件进行 AI 批改。" type="info" :closable="false" />
             <div v-if="currentNormalizedPages.length && previewUrl" class="page-view-switch">
                <el-radio-group v-model="preferPdfOriginal" size="small">
                   <el-radio-button :value="false">页图</el-radio-button>
                   <el-radio-button :value="true">PDF 原图</el-radio-button>
                </el-radio-group>
                <span class="page-view-hint">细节（如连线）看不清时切到 PDF 原图</span>
             </div>
             <div v-if="currentNormalizedPages.length && !showPdfOriginal" class="normalized-page-strip">
                <img
                  v-for="(pagePath, pageIndex) in currentNormalizedPages"
                  :key="pagePath"
                  :src="getPreviewUrl(pagePath)"
                  :alt="`作品第 ${pageIndex + 1} 页`"
                  class="normalized-page"
                />
             </div>
             <img
                v-else-if="currentAttachment?.fileKind === 'IMAGE'"
                :src="getPreviewUrl(currentAttachment.resourcePath)"
                class="image-frame"
                alt="学生提交图片"
             />
             <iframe 
                v-else-if="previewUrl"
                :src="previewUrl" 
                class="pdf-frame" 
                frameborder="0"
             ></iframe>
             <el-alert
                v-else-if="currentPreviewStatus === 'pending'"
                title="作品已交卷，预览排队中"
                description="交卷已成功；预览转换与批改评分互不阻断，可先下载源文件。"
                type="info"
                :closable="false"
                show-icon
             />
             <el-alert
                v-else-if="currentPreviewStatus === 'converting'"
                title="预览转换中"
                description="交卷已成功，正在生成 PDF 预览，请稍候或下载源文件批改。"
                type="info"
                :closable="false"
                show-icon
             />
             <el-alert
                v-else-if="currentPreviewStatus === 'failed'"
                title="预览失败（交卷仍有效）"
                :description="(currentAttachment?.previewErrorMessage || currentStudent.previewErrorMessage || '转换失败') + '。可下载源文件批改，或使用「重新转换本班异常文件」。'"
                type="warning"
                :closable="false"
                show-icon
             />
             <el-empty v-else description="该生未提交文件或文件不可预览" />
             </template>
             </template>
         </div>
         <el-empty v-else description="请从左侧选择一名学生开始批改" />
      </div>

      <!-- 右侧：打分面板 -->
      <div class="scoring-panel" v-if="currentStudent">
         <div class="score-card">
            <el-alert v-if="gradingSnapshotStale" type="warning" :closable="false" show-icon title="当前答卷或成绩已更新，请重新加载后批改">
              <el-button link type="primary" :disabled="submitting || loading" @click="reloadCurrentSubmission">重新加载当前答卷</el-button>
            </el-alert>
            <el-empty v-if="!currentStudent.submitted" description="当前题暂无作品内容，暂不能评分" />
            <template v-else>
            <div class="card-title">批改打分</div>
            
            <div class="question-info">
                <div class="q-score">满分：{{ currentStudent.maxScore }} 分</div>
                <!-- P0-A: 按提交绑定快照批改；旧提交用旧标准，新提交用最新标准 -->
                <div class="rubric-version-tag" v-if="rubricVersionLabel">
                   <el-tag size="small" type="info">{{ rubricVersionLabel }}</el-tag>
                </div>
            </div>

            <div v-if="isCurrentPython" class="python-system-card">
               <div class="python-system-head">
                  <strong>系统判题</strong>
                  <el-tag size="small" :type="pythonStatusTagType(currentStudent.systemStatusCode)">
                     {{ pythonStatusLabel(currentStudent.systemStatusCode) }}
                  </el-tag>
               </div>
               <div class="python-system-score">
                  <span class="score-num">{{ currentStudent.systemScore == null ? '--' : currentStudent.systemScore }}</span>
                  <span>/ {{ currentStudent.maxScore }} 分</span>
               </div>
               <div class="python-system-meta" v-if="currentStudent.systemTotalCaseCount != null">
                  通过用例 {{ currentStudent.systemPassedCaseCount ?? 0 }} / {{ currentStudent.systemTotalCaseCount }}
               </div>
               <div class="python-system-meta" v-if="currentStudent.systemJudgedAt">
                  判题时间 {{ currentStudent.systemJudgedAt }}
               </div>
               <div v-if="currentStudent.systemStatusMessage" class="python-system-message">
                  {{ currentStudent.systemStatusMessage }}
               </div>
               <el-alert v-if="currentStudent.systemScore == null" title="暂无系统判题分，可由教师直接评分。" type="info" :closable="false" show-icon />
            </div>
            <el-alert
              v-if="currentStudent.systemScore != null && currentStudent.score == null"
              title="系统判题分仅供参考，尚未写入正式成绩；可五星打分、数字打分或批量采用系统分。"
              type="info"
              :closable="false"
              show-icon
            />

            <div v-if="!isCurrentPython && currentAiSuggestion" class="ai-suggestion-card">
               <div class="ai-suggestion-head">
                  <strong>AI 建议：{{ currentAiSuggestion.suggestedScore }} 分</strong>
                  <el-tag size="small" type="warning">仅供教师复核</el-tag>
               </div>
               <div v-if="currentAiSummary" class="ai-summary">{{ currentAiSummary }}</div>
               <el-alert v-if="requiresPaperReview(currentAiSuggestion)" title="逐空证据待核对，可由教师确认后批量采用" type="warning" :closable="false" />
               <div v-if="currentAiItemDetails.length" class="ai-item-details">
                  <div v-for="item in currentAiItemDetails" :key="item.itemId" class="ai-item-detail">
                     <span>{{ item.itemName }}</span>
                     <strong>{{ item.score }} / {{ item.maxScore }} 分</strong>
                     <small v-if="item.reason">{{ item.reason }}</small>
                  </div>
               </div>
               <div class="ai-confidence">置信度：{{ formatConfidence(currentAiSuggestion.confidence) }}</div>
               <el-tag v-if="['APPLIED', 'APPLIED_OVERWRITE'].includes(currentAiSuggestion.applyStatus)" size="small" type="success">
                 {{ currentAiSuggestion.applyStatus === 'APPLIED_OVERWRITE' ? '已覆盖正式成绩' : '已写入正式成绩' }}
               </el-tag>
               <el-button size="small" type="success" plain @click="applyAiSuggestion">采用到评分框</el-button>
            </div>
            <el-alert
              v-else-if="!isCurrentPython && currentAiResult?.resultStatus === 'FAILED'"
              :title="currentAiResult.errorMessage || '该份 AI 建议生成失败'"
              type="warning"
              :closable="false"
            />
            
            <!-- 主设置：按整题给分，或按评分项逐项给分；决定是否生成成绩明细，故置于最前 -->
            <el-segmented
               v-if="scoringItems.length > 0"
               v-model="useItemScoring"
               class="scoring-mode-switch"
               :options="[
                  { label: '直接打分', value: false },
                  { label: '分项评分', value: true }
               ]"
               block
               :disabled="submitting || !deadlineStatus?.canGrade"
               @change="onScoringModeChange"
            />
            <!-- 直接打分模式 -->
            <div class="score-input-area" v-if="!useItemScoring">
                <div class="score-input-head">
                   <span class="input-label">得分</span>
                   <el-segmented
                      v-model="starInputEnabled"
                      class="input-mode-switch"
                      size="small"
                      :options="[
                         { label: '数字', value: false },
                         { label: '五星', value: true }
                      ]"
                      :disabled="submitting || !deadlineStatus?.canGrade"
                      @change="onStarModeChange"
                   />
                </div>
                <el-input-number
                   v-if="!starInputEnabled"
                   v-model="currentScore"
                   :disabled="submitting || !deadlineStatus?.canGrade"
                   :min="0"
                   :max="currentStudent.maxScore"
                   :precision="0"
                   controls-position="right"
                   size="large"
                   class="score-input-number"
                   ref="scoreInputRef"
                   @change="onOverallNumericChange"
                   @keyup.enter="submitScore"
                />
                <div class="star-rating-helper" v-else>
                   <div class="star-rating-row">
                      <el-rate
                         :model-value="overallStarCount"
                         :disabled="submitting || !deadlineStatus?.canGrade"
                         clearable
                         @change="onOverallRateChange"
                      />
                      <el-button link class="star-clear-btn" :disabled="submitting || !deadlineStatus?.canGrade" @click="clearOverallScore">清空</el-button>
                   </div>
                   <span class="star-hint">{{ starSelectionText(currentStudent.maxScore, overallStarCount) }}</span>
                </div>
            </div>
            
            <!-- 分项评分模式 -->
            <div class="item-scoring-area" v-else>
                  <div class="score-input-head">
                     <span class="input-label">分项得分</span>
                     <el-segmented
                        v-model="starInputEnabled"
                        class="input-mode-switch"
                        size="small"
                        :options="[
                           { label: '数字', value: false },
                           { label: '五星', value: true }
                        ]"
                        :disabled="submitting || !deadlineStatus?.canGrade"
                        @change="onStarModeChange"
                     />
                  </div>
                  <div v-for="(item, index) in scoringItems" :key="item.itemId" class="item-row">
                     <span class="item-name">{{ item.itemName }}</span>
                     <div class="item-input">
                         <el-rate
                            v-if="starInputEnabled"
                            class="item-star-rate"
                            :model-value="itemStarCounts[item.itemId] || 0"
                            :disabled="submitting || !deadlineStatus?.canGrade"
                            clearable
                            @change="val => onItemRateChange(item, val)"
                         />
                        <el-input-number
                           v-else
                           :ref="el => setItemInputRef(el, index)"
                           v-model="itemScores[item.itemId]"
                           :disabled="submitting || !deadlineStatus?.canGrade"
                           :min="0"
                           :max="item.maxScore"
                           :precision="0"
                           size="small"
                            @change="() => onItemNumericChange(item)"
                           @keydown.enter="onItemEnter(index)"
                        />
                         <span class="item-max">/ {{ item.maxScore }} 分</span>
                         <el-button v-if="starInputEnabled" link class="star-clear-btn" :disabled="submitting || !deadlineStatus?.canGrade" @click="clearItemScore(item)">清空</el-button>
                     </div>
                  </div>
                  <div class="item-total">
                     分项合计: <span class="total-score score-num">{{ itemTotalScore }}</span> / <span class="score-num">{{ currentQuestionScore }}</span> 分
                  </div>
            </div>
            
            <el-alert v-if="currentStudent.taskState === 'RETURNED'" title="已退回，保留原成绩，等待学生重新提交后再批改。" type="warning" :closable="false" />
            <el-button type="primary" size="large" class="submit-btn" :loading="submitting" :disabled="submitting || loading || gradingSnapshotStale || currentStudent.taskState === 'RETURNED' || !deadlineStatus?.canGrade" @click="submitScore">
               提交并下一位 (Enter)
            </el-button>
            <el-button v-if="currentStudent.canReturn" type="warning" plain :disabled="submitting || loading || gradingSnapshotStale || !deadlineStatus?.canGrade" @click="returnCurrentTask">
               退回重交
            </el-button>
            </template>
            <div class="nav-actions">
               <el-button @click="prevStudent" :disabled="submitting || currentIndex <= 0">上一位 (Alt+↑)</el-button>
               <el-button @click="nextStudent" :disabled="submitting || currentIndex >= submissions.length - 1">下一位 (Alt+↓)</el-button>
            </div>
         </div>
      </div>
    </div>

    <el-dialog v-model="aiConfigVisible" title="AI 辅助批改设置" :width="isAdmin ? '720px' : '520px'" append-to-body>
      <el-alert
        title="API Key 只在后端加密保存，页面不会再次显示明文；AI 建议不会自动写入正式成绩。"
        type="info" :closable="false" show-icon style="margin-bottom: 16px"
      />
      <el-alert
        v-if="aiConfig && !aiConfig.masterKeyConfigured"
        title="服务器尚未配置 PRACTICAL_AI_MASTER_KEY，暂不能保存教师 Key。"
        type="error" :closable="false" style="margin-bottom: 16px"
      />
      <el-form label-width="100px">
        <el-form-item label="模型厂商">
          <el-select v-model="aiConfigForm.providerCode" style="width: 100%" @change="onAiProviderChange">
            <el-option label="阿里云百炼 · 通义千问" value="QWEN" />
            <el-option label="DeepSeek" value="DEEPSEEK" />
            <el-option label="火山方舟 · 豆包" value="DOUBAO" />
          </el-select>
        </el-form-item>
        <el-form-item label="视觉模型">
          <el-select v-model="aiConfigForm.modelName" style="width: 100%">
            <el-option v-for="option in availableAiModels" :key="option.modelName"
              :label="option.modelName" :value="option.modelName" />
          </el-select>
        </el-form-item>
        <el-form-item label="参考费用">
          <div v-if="currentModelPrice" class="ai-price-note">
            <div v-if="currentModelPrice.inputPricePerThousand != null && currentModelPrice.outputPricePerThousand != null">
              输入 {{ formatUnitPrice(currentModelPrice.inputPricePerThousand * 1000) }} 元/百万 Token，
              输出 {{ formatUnitPrice(currentModelPrice.outputPricePerThousand * 1000) }} 元/百万 Token
            </div>
            <div v-else>参考单价待确认</div>
            <div v-if="currentModelPrice.estimatedCostPerGradingYuan != null">
              按{{ currentModelPrice.usageEstimateSource === 'MODEL_HISTORY' ? `同模型 ${currentModelPrice.sampleCount} 份历史平均用量` : '参考用量' }}，
              每份约 {{ formatUnitPrice(currentModelPrice.estimatedCostPerGradingYuan) }} 元。
            </div>
            <small>{{ currentModelPrice.priceNote || '参考价格待管理员维护' }}；实际以所选厂商账单为准。</small>
          </div>
          <span v-else class="ai-price-empty">当前模型暂无参考价；免费额度请在厂商账户核实</span>
        </el-form-item>
        <el-form-item label="API Key">
          <div class="ai-key-field">
            <el-input v-model="aiConfigForm.apiKey" type="password" show-password autocomplete="new-password"
              :placeholder="selectedSavedProvider ? `已保存 ${selectedSavedProvider.apiKeyHint}；留空复用，输入新 Key 可替换` : '首次使用该厂商，请输入 API Key'" />
            <el-link
              class="ai-key-apply-link"
              type="primary"
              :underline="false"
              :href="aiProviderLinks[aiConfigForm.providerCode]"
              target="_blank"
              rel="noopener noreferrer"
            >
              前往所选厂商申请 API Key
            </el-link>
          </div>
        </el-form-item>
      </el-form>
      <div v-if="isAdmin" class="ai-price-admin">
        <div class="ai-price-admin-title">管理员参考价维护 <small>单位：元/千 token；免费额度以厂商账户为准</small></div>
        <el-table :data="editableModelPrices" size="small" border>
          <el-table-column prop="displayName" label="模型" min-width="130" />
          <el-table-column prop="providerCode" label="厂商" width="100" />
          <el-table-column label="输入价" width="125">
            <template #default="scope"><el-input-number v-model="scope.row.inputPricePerThousand" :min="0" :max="100" :precision="6" :step="0.0001" controls-position="right" /></template>
          </el-table-column>
          <el-table-column label="输出价" width="125">
            <template #default="scope"><el-input-number v-model="scope.row.outputPricePerThousand" :min="0" :max="100" :precision="6" :step="0.0001" controls-position="right" /></template>
          </el-table-column>
          <el-table-column label="状态" width="115">
            <template #default="scope">
              <el-select v-model="scope.row.priceStatus">
                <el-option label="待确认" value="TO_CONFIRM" />
                <el-option label="参考价" value="REFERENCE" />
                <el-option label="已确认" value="CONFIRMED" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80" align="center">
            <template #default="scope"><el-button link type="primary" :loading="aiPriceSaving === scope.row.modelName" @click="saveModelPrice(scope.row)">保存</el-button></template>
          </el-table-column>
        </el-table>
      </div>
      <template #footer>
        <el-button v-if="selectedSavedProvider" type="danger" plain @click="removeSelectedAiProvider">删除所选厂商 Key</el-button>
        <el-button v-if="aiConfig?.savedProviders?.length" type="danger" plain @click="removeAiConfig">删除全部配置</el-button>
        <el-button v-if="aiConfig?.configured" :loading="aiTesting" @click="testSavedAiConfig">测试连通性</el-button>
        <el-button @click="aiConfigVisible = false">取消</el-button>
        <el-button type="primary" :loading="aiConfigSaving" :disabled="!aiConfig?.masterKeyConfigured" @click="submitAiConfig">加密保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="aiJobDialogVisible" title="开始 AI 批改" width="620px" append-to-body>
      <el-alert title="请先确认批改范围。AI 会对照空白起始材料和教师参考答案，先生成建议，不会在此步骤写入正式成绩。"
        type="info" :closable="false" show-icon style="margin-bottom: 16px" />
      <div v-loading="aiPreflightLoading">
        <div class="ai-preflight-counts" v-if="aiPreflight">
          已提交 {{ aiPreflight.submittedCount }} 人，已人工批改 {{ aiPreflight.gradedCount }} 人，
          未批 {{ aiPreflight.ungradedCount }} 人，可供 AI 识别 {{ aiPreflight.readyCount }} 人。
        </div>
        <el-radio-group v-model="aiScopeMode" class="ai-scope-options">
          <el-radio value="UNGRADED_ONLY">
            仅批改剩余未批学生（推荐，预计 {{ aiPreflight?.readyUngradedCount || 0 }} 人）
          </el-radio>
          <el-radio value="ALL_SUBMITTED">
            全班重新生成建议（只作对照，不覆盖已有人工成绩）
          </el-radio>
        </el-radio-group>
        <div v-if="!isCurrentFlowchart" class="ai-reference-row">
          <div>
            <strong>教师参考答案（AI 批改必填）</strong>
            <div class="ai-reference-name" :class="{ 'is-missing': !aiPreflight?.referenceReady }">
              {{ aiPreflight?.referenceFileName || '尚未上传' }}
            </div>
            <small>支持 Word、PDF、PPT、Excel、JPG、JPEG、PNG，单文件不超过 50 MiB。</small>
          </div>
          <el-upload :show-file-list="false" :http-request="uploadAiReference" :accept="aiReferenceAccept">
            <el-button type="primary" plain :loading="aiReferenceUploading">
              {{ aiPreflight?.referenceReady ? '替换参考答案' : '上传参考答案' }}
            </el-button>
          </el-upload>
        </div>
        <el-alert v-if="!isCurrentFlowchart && aiPreflight && !aiPreflight.referenceReady" title="请先上传教师参考答案，才能开始 AI 批改。"
          type="warning" :closable="false" style="margin-top: 12px" />
        <div v-if="isCurrentFlowchart" class="ai-starter-note">流程图课程标准答案图会自动生成并作为对照，学生作品图片为主要评分依据，结构检查结果仅供参考。</div>
        <div v-else class="ai-starter-note">空白起始材料：{{ aiPreflight?.starterCount || 0 }} 个；没有起始材料时，AI 仍会按题干与参考答案评分。</div>
        <el-alert v-if="!isCurrentFlowchart" title="TXT、HTML/HTM 和压缩包不支持 AI 批改，会跳过并保留原成绩；请人工评分。" type="info" :closable="false" style="margin-top: 12px" />
      </div>
      <template #footer>
        <el-button @click="aiJobDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="aiStarting"
          :disabled="(!isCurrentFlowchart && !aiPreflight?.referenceReady) || selectedAiScopeCount <= 0" @click="startAiJob">
          确认生成建议
        </el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="aiDetailVisible" title="AI 批改处理详情" size="660px" append-to-body>
      <el-alert
        v-if="aiProgress?.stalled"
        title="任务较长时间没有新心跳，可能正在等待模型或文件转换"
        description="已完成建议不会丢失。可先查看下方当前阶段与错误记录；服务重启后会自动从未完成作品接续。"
        type="warning"
        :closable="false"
        show-icon
        class="ai-detail-alert"
      />
      <div class="ai-detail-summary">
        <div><strong>{{ aiProgress?.completedCount || 0 }}</strong><span>已结束</span></div>
        <div><strong>{{ aiProgress?.processingCount || 0 }}</strong><span>处理中</span></div>
        <div><strong>{{ aiProgress?.waitingCount || 0 }}</strong><span>等待中</span></div>
        <div><strong>{{ formatDuration((aiProgress?.averageDurationMs || 0) / 1000) }}</strong><span>平均每份</span></div>
        <div><strong>{{ formatTokenCount(aiUsage?.totalTokens) }}</strong><span>消耗 token</span></div>
        <div><strong>{{ formatEstimatedCost(aiUsage?.estimatedCostYuan) }}</strong><span>预计费用</span></div>
      </div>
      <p class="ai-usage-disclaimer">{{ aiUsage?.disclaimer || '估算值，实际以所选厂商账单为准' }}</p>
      <el-progress :percentage="aiCompletionPercentage" :status="aiJob?.jobStatus === 'COMPLETED' ? 'success' : undefined" />
      <div class="ai-current-stage">
        <div><span>当前处理：</span><strong>{{ aiCurrentStudentName }}</strong></div>
        <div><span>当前阶段：</span>{{ aiStageText(aiProgress?.currentStage || aiPreparationStage) }}</div>
        <div><span>已运行：</span>{{ formatDuration(aiProgress?.elapsedSeconds) }}</div>
        <div><span>预计剩余：</span>{{ formatEta(aiProgress?.estimatedRemainingSeconds) }}</div>
        <div><span>最近心跳：</span>{{ formatAiTime(aiProgress?.heartbeatTime) }}</div>
      </div>

      <h4 class="ai-detail-title">逐份处理状态</h4>
      <el-table :data="aiDetailRows" size="small" max-height="330" stripe empty-text="暂无处理记录">
        <el-table-column prop="sequence" label="#" width="48" />
        <el-table-column prop="studentName" label="学生" min-width="100" show-overflow-tooltip />
        <el-table-column label="状态" width="92">
          <template #default="scope">
            <el-tag size="small" :type="aiResultTagType(scope.row.resultStatus)">
              {{ aiResultStatusText(scope.row.resultStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="阶段" min-width="130">
          <template #default="scope">{{ aiStageText(scope.row.processingStage) }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="82">
          <template #default="scope">{{ formatDuration((scope.row.durationMs || 0) / 1000) }}</template>
        </el-table-column>
        <el-table-column prop="errorMessage" label="说明" min-width="160" show-overflow-tooltip />
      </el-table>

      <h4 class="ai-detail-title">安全处理日志</h4>
      <div class="ai-event-list" v-loading="aiEventsLoading">
        <div v-for="item in aiEvents" :key="item.eventId" class="ai-event-item" :class="`is-${String(item.eventLevel || '').toLowerCase()}`">
          <span class="ai-event-time">{{ formatAiTime(item.createTime) }}</span>
          <el-tag size="small" :type="item.eventLevel === 'ERROR' ? 'danger' : item.eventLevel === 'WARN' ? 'warning' : 'info'">
            {{ aiStageText(item.eventStage) }}
          </el-tag>
          <span>{{ aiEventStudentName(item) }}{{ item.eventMessage }}</span>
        </div>
        <el-empty v-if="!aiEventsLoading && !aiEvents.length" description="暂无日志" :image-size="55" />
      </div>
      <p class="ai-detail-privacy">为保护数据安全，这里不会显示 API Key、完整提示词、模型原始输出或后台异常堆栈。</p>
    </el-drawer>

    <!-- 键盘快捷键提示常驻浮标 -->
    <div class="shortcut-tip-badge" title="批改快捷键：Alt+↑ 上一位，Alt+↓ 下一位，Enter 提交">
      <el-icon><InfoFilled /></el-icon>
      <span>快捷键：Alt+↑ 上一位 · Alt+↓ 下一位 · Enter 提交</span>
    </div>
    <!-- 路由切换动画要求页面保留单一根节点，抽屉也必须放在根节点内。 -->
    <PaperImportDrawer v-if="paperImportVisible" :scope="paperScope" @close="paperImportVisible = false" @imported="loadSubmissions" />
    <PracticalInsightDrawer v-if="classInsightVisible" :scope="paperScope" @close="classInsightVisible = false" />
  </div>
</template>

<script setup name="TeacherGrading">
import { formatPracticalFileSize } from '@/utils/practicalFileDisplay';
import { ref, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue';
import { useRoute } from 'vue-router';
import { getDashboardData } from '@/api/business/teacher';
import { getClassesByLesson, getPracticalQuestions, getPracticalSubmissions, getPracticalDuplicates, acknowledgePracticalDuplicate, retryFailedPreviews, getPracticalDeadlineStatus, gradeSubmission, returnClassroomTask, adoptPythonSystemScores } from '@/api/business/teacherGrading';
import { getScoringItems, getScoringDetails } from '@/api/business/scoringItem';  // P6
import { getAiConfig, saveAiConfig, deleteAiConfig, deleteAiProviderKey, testAiConfig, createAiJob, getAiJob, getAiJobEvents,
    getAiPreflight, getLatestAiJob, uploadAiReferenceAnswer, batchApplyAiSuggestions,
    pauseAiJob, resumeAiJob, cancelAiJob, retryFailedAiJob, getAiModelPrices, updateAiModelPrice } from '@/api/business/practicalAiGrading';
import { ElMessage, ElMessageBox } from 'element-plus';
import { FullScreen, ArrowUp, ArrowDown } from '@element-plus/icons-vue';
import { deadlineStatusMeta, formatDeadlineRemaining, formatDeadlineTime } from '@/utils/practicalDeadline';
import useUserStore from '@/store/modules/user';
import FlowchartGradingPanel from '@/components/FlowchartEditor/FlowchartGradingPanel.vue';
import websocketClient from '@/plugins/websocket';
import PaperImportDrawer from './components/PaperImportDrawer.vue';
import PracticalInsightDrawer from './components/PracticalInsightDrawer.vue';
import PracticalTextPreview from '@/components/PracticalTextPreview/index.vue';
import TeacherPythonSubmissionPreview from '@/components/TeacherPythonSubmissionPreview/index.vue';
import Download from '@/plugins/download';

const route = useRoute();
const userStore = useUserStore();
const loading = ref(false);
// 名单加载失败标记：失败时只提示并保留页面，不让一次网络抖动清掉已录入的分数
const loadFailed = ref(false);
let submissionsRequestSeq = 0;
let lessonContextRequestSeq = 0;
let classContextRequestSeq = 0;
const STUCK_PREVIEW_TIMEOUT_MS = 10 * 60 * 1000;
const gradeGroups = ref([]);
const lessons = ref([]);
const classes = ref([]);        // P3.5: 班级列表
const questions = ref([]);
const submissions = ref([]);
const duplicateGroups = ref([]);
const duplicateLoadError = ref(false);
let duplicateRequestSeq = 0;

const selectedLessonId = ref(null);
const selectedClassCode = ref(null);  // P3.5: 选中的班级
const selectedQuestionId = ref(null);
const selectedQuestion = computed(() => questions.value.find(item =>
    String(item.questionId) === String(selectedQuestionId.value)) || null);
const isCurrentFlowchart = computed(() => String(selectedQuestion.value?.practicalMode || '').toUpperCase() === 'FLOWCHART');
const isCurrentPython = computed(() => String(selectedQuestion.value?.practicalMode || '').toUpperCase() === 'PYTHON');
const isCurrentFile = computed(() => !!selectedQuestion.value && String(selectedQuestion.value.practicalMode || 'FILE').toUpperCase() === 'FILE');
const visibleDuplicateGroups = computed(() => duplicateGroups.value.filter(group => !group.acknowledged));
// AI 配置只在文件题批改时按需加载，Python 题不触发可选权限请求。
watch(isCurrentFile, (value) => {
  if (value && !aiConfig.value) loadAiConfigStatus().catch(() => {});
});
const paperImportVisible = ref(false);
const classInsightVisible = ref(false);
const paperScope = computed(() => ({ lessonId: selectedLessonId.value, questionId: selectedQuestionId.value,
    entryYear: String(currentEntryYear.value), classCode: String(selectedClassCode.value),
    lessonTitle: selectedLessonTitle.value, questionTitle: selectedQuestion.value?.questionContent || '' }));
const deadlineStatus = ref(null);
const deadlineLoadError = ref(false);
let deadlineRequestSeq = 0;

const selectedLessonTitle = computed(() => {
    for (const group of gradeGroups.value) {
        const lesson = group.lessons?.find(item => item.lessonId === selectedLessonId.value);
        if (lesson) return lesson.lessonTitle;
    }
    return '当前课程';
});

const currentStudent = ref(null);
const gradingSnapshotStale = ref(false);
const currentIndex = ref(-1);
const currentScore = ref(undefined);
const previewUrl = ref('');
// 教师主动选择看矢量 PDF 原图（默认关闭，保持原有页图行为不变）
const preferPdfOriginal = ref(false);
const currentAttachmentIndex = ref(0);
const retryLoading = ref(false);
const batchAdoptLoading = ref(false);
const submitting = ref(false);
const canBatchAdoptSystemScores = computed(() => Boolean(
    isCurrentPython.value && selectedClassCode.value && selectedQuestionId.value
    && deadlineStatus.value?.canGrade && !loading.value && !submitting.value
));
const aiConfigVisible = ref(false);
const aiConfigSaving = ref(false);
const aiTesting = ref(false);
const aiStarting = ref(false);
const aiJobDialogVisible = ref(false);
const aiPreflightLoading = ref(false);
const aiReferenceUploading = ref(false);
const aiBatchApplying = ref(false);
const aiPreflight = ref(null);
const aiScopeMode = ref('UNGRADED_ONLY');
const aiJobBatchAdoptAllowed = ref(false);
const aiReferenceAccept = '.doc,.docx,.pdf,.ppt,.pptx,.xls,.xlsx,.jpg,.jpeg,.png';
const aiConfig = ref(null);
const aiConfigForm = ref({ apiKey: '', providerCode: 'QWEN', modelName: 'qwen3.8-max' });
const aiProviderLinks = {
    QWEN: 'https://bailian.console.aliyun.com/?apiKey=1&tab=model',
    DEEPSEEK: 'https://platform.deepseek.com/api_keys',
    DOUBAO: 'https://console.volcengine.com/ark'
};
const aiModelPrices = ref([]);
const aiPriceSaving = ref('');
const aiJob = ref(null);
const aiProgress = ref(null);
const aiUsage = ref(null);
const aiDetailVisible = ref(false);
const aiEventsLoading = ref(false);
const aiEvents = ref([]);
const aiResultsByAnswer = ref({});
let aiPollTimer = null;
let scoringItemsRequestId = 0;
let scoringDetailsRequestId = 0;

const isFullscreen = ref(false);
const gradingPageRef = ref(null);
// 小屏批改时把筛选和进度收起来给预览让位；偏好记本地，默认展开。
// 全屏批改不折叠：全屏本身就是为了看作品，进度面板仍需可见。
const headerCollapsed = ref(localStorage.getItem('grading-header-collapsed') === '1');
function toggleHeaderCollapsed() {
  headerCollapsed.value = !headerCollapsed.value;
  localStorage.setItem('grading-header-collapsed', headerCollapsed.value ? '1' : '0');
}
// 数字/五星二选一：默认键盘数字（批量批改快），偏好记本地
const starInputEnabled = ref(localStorage.getItem('grading-star-mode') === '1');
function onStarModeChange(value) {
  localStorage.setItem('grading-star-mode', value ? '1' : '0');
}
// P6: 分项评分相关状态
const scoringItems = ref([]);      // 评分项列表
const itemScores = ref({});        // 各评分项得分 { itemId: score }
const useItemScoring = ref(false); // 是否使用分项评分
// 按课程和操作题记住本次批改会话的模式，切换学生时不重复选择。
const scoringModeByQuestion = ref({});
const gradingInputMode = ref('NUMERIC');
const overallStarCount = ref(0);
const itemStarCounts = ref({});

function scoringModeKey(lessonId = selectedLessonId.value,
    classCode = selectedClassCode.value, questionId = selectedQuestionId.value) {
    return `${lessonId}:${classCode || ''}:${questionId}`;
}

// P0-A: 批改页标注“作品 vN · 评分依据 vM（提交时）”；流程图提交 ID 与文件版本分属不同字段，必须按题型取值，否则流程图下标签恒空。历史未回填版本的数据不显示，避免误导
const rubricVersionLabel = computed(() => {
    const student = currentStudent.value;
    const versionId = String(student?.practicalMode || '').toUpperCase() === 'FLOWCHART'
        ? student?.flowchartSubmissionId : student?.practicalVersionId;
    if (!student?.submitted || versionId == null || versionId === '') return '';
    const parts = [];
    if (student.versionNo != null) parts.push(`作品 v${student.versionNo}`);
    if (student.rubricSnapshotVersion != null) parts.push(`评分依据 v${student.rubricSnapshotVersion}（提交时）`);
    return parts.join(' · ');
});

const currentAttachments = computed(() => {
    if (isCurrentPython.value) return [];
    const attachments = currentStudent.value?.attachments;
    if (Array.isArray(attachments) && attachments.length) return attachments;
    if (!currentStudent.value?.studentAnswer) return [];
    return [{
        resourcePath: currentStudent.value.studentAnswer,
        previewPath: currentStudent.value.previewPath,
        previewStatus: currentStudent.value.previewStatus,
        previewErrorMessage: currentStudent.value.previewErrorMessage
    }];
});

const currentAttachment = computed(() => currentAttachments.value[currentAttachmentIndex.value] || null);
const currentNormalizedPages = computed(() => Array.isArray(currentAttachment.value?.normalizedPages)
    ? currentAttachment.value.normalizedPages : []);
// 仅有 PDF 时才允许切换；没有 PDF 就退回页图，避免出现空白预览
const showPdfOriginal = computed(() => preferPdfOriginal.value && !!previewUrl.value);
const currentPreviewStatus = computed(() => currentAttachment.value?.previewStatus || currentStudent.value?.previewStatus || '');
const currentAiResult = computed(() => aiResultFor(currentStudent.value));
const isAdmin = computed(() => userStore.roles.includes('admin'));
const editableModelPrices = computed(() => aiModelPrices.value.filter(item =>
    (aiConfig.value?.modelOptions || []).some(option => option.providerCode === item.providerCode
        && option.modelName === item.modelName)));
const availableAiModels = computed(() => (aiConfig.value?.modelOptions || [])
    .filter(item => item.providerCode === aiConfigForm.value.providerCode));
const selectedSavedProvider = computed(() => (aiConfig.value?.savedProviders || [])
    .find(item => item.providerCode === aiConfigForm.value.providerCode));
const currentModelPrice = computed(() => aiModelPrices.value.find(item => item.providerCode === aiConfigForm.value.providerCode
    && item.modelName === aiConfigForm.value.modelName)
    || (aiConfig.value?.modelPrice?.providerCode === aiConfigForm.value.providerCode
        && aiConfig.value.modelPrice.modelName === aiConfigForm.value.modelName ? aiConfig.value.modelPrice : null));

function onAiProviderChange() {
    aiConfigForm.value.modelName = selectedSavedProvider.value?.modelName || availableAiModels.value[0]?.modelName || '';
    aiConfigForm.value.apiKey = '';
}
const currentAiSuggestion = computed(() => currentAiResult.value?.resultStatus === 'SUCCESS' ? currentAiResult.value : null);
const currentAiSummary = computed(() => {
    if (!currentAiSuggestion.value?.evidenceJson) return '';
    try { return JSON.parse(currentAiSuggestion.value.evidenceJson)?.overallComment || ''; } catch (e) { return ''; }
});
const currentAiItemDetails = computed(() => {
    if (!currentAiSuggestion.value) return [];
    try {
        const details = JSON.parse(currentAiSuggestion.value.scoringDetailsJson || '[]');
        const evidence = JSON.parse(currentAiSuggestion.value.evidenceJson || '{}');
        const reasons = new Map((evidence.rubricResults || []).map(item => [Number(item.rubricItemId), item.reason || '']));
        const recognized = new Map((evidence.paperRecognition?.items || []).map(item => [Number(item.rubricItemId),
            (item.parts || []).map(part => `${part.label}：${part.status === 'blank' ? '未作答' : part.status === 'uncertain' ? `字迹待核对（${part.text || '无法辨认'}）` : part.text}`).join('；')]));
        return details.map(detail => {
            const item = scoringItems.value.find(candidate => Number(candidate.itemId) === Number(detail.itemId));
            return {
                itemId: detail.itemId,
                itemName: item?.itemName || `评分项 ${detail.itemId}`,
                score: detail.score,
                maxScore: item?.maxScore ?? '--',
                reason: [recognized.get(Number(detail.itemId)), reasons.get(Number(detail.itemId))].filter(Boolean).join('。')
            };
        });
    } catch (e) { return []; }
});
const selectedAiScopeCount = computed(() => aiScopeMode.value === 'ALL_SUBMITTED'
    ? (aiPreflight.value?.readyCount || 0) : (aiPreflight.value?.readyUngradedCount || 0));
const batchApplicableCount = computed(() => submissions.value.filter(student =>
    student.submitted && student.score == null && aiResultFor(student)?.resultStatus === 'SUCCESS'
).length);
const batchOverwriteExistingCount = computed(() => submissions.value.filter(student =>
    student.submitted && student.score != null && aiResultFor(student)?.resultStatus === 'SUCCESS'
).length);
const batchAdoptableCount = computed(() => batchApplicableCount.value + batchOverwriteExistingCount.value);
const batchReviewCount = computed(() => submissions.value.filter(student =>
    student.submitted && aiResultFor(student)?.resultStatus === 'SUCCESS'
    && requiresPaperReview(aiResultFor(student))
).length);
const canBatchApplyAiSuggestions = computed(() => Boolean(aiJobBatchAdoptAllowed.value
    && ['COMPLETED', 'PARTIAL_FAILED'].includes(aiJob.value?.jobStatus)
    && batchAdoptableCount.value > 0 && deadlineStatus.value?.canGrade));
const canStartAiJob = computed(() => Boolean(
    aiConfig.value?.configured && aiConfig.value?.masterKeyConfigured
    && selectedLessonId.value && selectedQuestionId.value && selectedClassCode.value
    && submittedCount.value > 0 && deadlineStatus.value?.canGrade
    && !['PENDING', 'RUNNING', 'PAUSED', 'CANCEL_REQUESTED'].includes(aiJob.value?.jobStatus)
));
const aiJobHasPartialFailure = computed(() => Boolean(
    aiJob.value && Number(aiJob.value.failedCount || 0) > 0
    && (Number(aiJob.value.successCount || 0) > 0
      || Number(aiProgress.value?.completedCount || 0) > Number(aiJob.value.failedCount || 0))
));
const aiJobTagType = computed(() => ['COMPLETED'].includes(aiJob.value?.jobStatus) ? 'success'
    : aiJobHasPartialFailure.value || aiJob.value?.jobStatus === 'PARTIAL_FAILED' ? 'warning'
    : ['FAILED'].includes(aiJob.value?.jobStatus) ? 'danger'
    : aiJob.value?.jobStatus === 'PAUSED' ? 'warning' : 'info');
const aiJobStatusText = computed(() => {
    if (!aiJob.value) return '';
    const labels = { PENDING: 'AI 排队中', RUNNING: 'AI 批改中', COMPLETED: 'AI 建议已完成',
        PARTIAL_FAILED: 'AI 部分失败', FAILED: 'AI 任务失败', PAUSED: 'AI 已暂停',
        CANCEL_REQUESTED: 'AI 正在取消', CANCELLED: 'AI 已取消' };
    const success = Number(aiJob.value.successCount || 0);
    const failed = Number(aiJob.value.failedCount || 0);
    const done = aiProgress.value?.completedCount ?? (success + failed);
    const total = Number(aiJob.value.totalCount || 0);
    const label = aiJobHasPartialFailure.value ? 'AI 部分失败' : (labels[aiJob.value.jobStatus] || aiJob.value.jobStatus);
    const progress = `${done}/${total}`;
    return failed > 0 ? `${label} ${failed}项失败（${progress}）` : `${label} ${progress}`;
});
const aiCompletionPercentage = computed(() => {
    const total = Number(aiJob.value?.totalCount || 0);
    return total ? Math.min(100, Math.round(Number(aiProgress.value?.completedCount || 0) * 100 / total)) : 0;
});
const aiPreparationStage = computed(() => aiProgress.value?.preparationStatus === 'PREPARING'
    ? 'PREPARING_REFERENCE' : aiJob.value?.jobStatus === 'PENDING' ? 'QUEUED' : 'WAITING');
const aiCurrentStudentName = computed(() => {
    const answerId = aiProgress.value?.currentAnswerId;
    if (!answerId) return aiProgress.value?.preparationStatus === 'PREPARING' ? '公共参考材料' : '暂无';
    return submissions.value.find(item => Number(item.answerId) === Number(answerId))?.studentName || '当前作品';
});
const aiDetailRows = computed(() => Object.values(aiResultsByAnswer.value)
    .sort((a, b) => Number(a.resultId) - Number(b.resultId))
    .map((item, index) => ({
        ...item,
        sequence: index + 1,
        studentName: submissions.value.find(student => Number(student.answerId) === Number(item.answerId))?.studentName || '未知学生'
    })));

// P6.1: 计算当前题目在课程中的设定的总分
const currentQuestionScore = computed(() => {
    if (!selectedQuestionId.value) return 100;
    const q = questions.value.find(item => item.questionId === selectedQuestionId.value);
    // 如果没有找到或未设置分数，默认100
    // 注意：biz_lesson_question 中字段是 questionScore
    return q ? (q.questionScore ?? 100) : 100;
});

// 分项上限由服务端统一分配，前端只汇总教师输入值。
const itemTotalScore = computed(() => {
    let total = 0;
    for (const key in itemScores.value) {
        total += itemScores.value[key] || 0;
    }
    return total;
});

// 课堂状态以 REST 全量结果为准；WebSocket 只用于触发提前刷新。
let unsubTaskState = null;
let classroomStateTimer = null;
let realtimeRefreshTimer = null;

function syncClassroomSocket() {
    const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
    if (!classInfo || !selectedLessonId.value) return;
    const deptId = userStore.deptId;
    const entryYear = classInfo.entryYear || '';
    const classCode = selectedClassCode.value;
    if (deptId && entryYear && classCode) {
        websocketClient.connectClassroom(deptId, entryYear, classCode, selectedLessonId.value);
    }
}

function initGradingWebSocket() {
    if (unsubTaskState) unsubTaskState();
    unsubTaskState = websocketClient.on('TASK_STATE_UPDATE', (payload) => {
        if (!payload || !payload.lessonId) return;
        if (String(payload.lessonId) !== String(selectedLessonId.value)) return;
        if (String(payload.questionId) !== String(selectedQuestionId.value)) return;
        const targetStudent = submissions.value.find(s => String(s.studentId) === String(payload.studentId));
        if (targetStudent) {
            const incomingVersion = Number(payload.stateVersion || 0);
            const currentVersion = Number(targetStudent.stateVersion || 0);
            if (incomingVersion <= currentVersion) return;
            targetStudent.taskState = payload.taskState;
            targetStudent.stateVersion = incomingVersion;
        }
        scheduleRealtimeRefresh();
    });
}

function scheduleRealtimeRefresh() {
    if (realtimeRefreshTimer) clearTimeout(realtimeRefreshTimer);
    realtimeRefreshTimer = setTimeout(() => {
        realtimeRefreshTimer = null;
        if (document.visibilityState === 'visible') loadSubmissions({ silent: true });
    }, 250);
}

function startClassroomStateCalibration() {
    if (classroomStateTimer) clearInterval(classroomStateTimer);
    classroomStateTimer = setInterval(() => {
        if (document.visibilityState === 'visible' && selectedLessonId.value && selectedQuestionId.value && selectedClassCode.value) loadSubmissions({ silent: true });
    }, 10000);
}

function taskStateLabel(state) {
    return ({ NOT_ENTERED: '未进入', ENTERED: '已进入', WORKING: '作答中',
        SUBMITTED: '已提交', GRADED: '已批改', RETURNED: '已退回' })[state] || '未进入';
}

function taskStateClass(state) {
    return `task-state-${String(state || 'NOT_ENTERED').toLowerCase()}`;
}

function pythonStatusLabel(status) {
    return ({
        ACCEPTED: '全部通过',
        PARTIAL: '部分通过',
        WRONG_ANSWER: '答案错误',
        SYNTAX_ERROR: '语法错误',
        RUNTIME_ERROR: '运行错误',
        TIME_LIMIT: '运行超时',
        MEMORY_LIMIT: '内存超限',
        SERVICE_ERROR: '判题服务异常',
        WAITING: '等待判题',
        JUDGING: '判题中',
        CANCELLED: '已取消'
    })[String(status || '').toUpperCase()] || '暂无判题结果';
}

function pythonStatusTagType(status) {
    const value = String(status || '').toUpperCase();
    if (value === 'ACCEPTED') return 'success';
    if (value === 'PARTIAL') return 'warning';
    if (['SERVICE_ERROR', 'WAITING', 'JUDGING', 'CANCELLED'].includes(value)) return 'info';
    return value ? 'danger' : 'info';
}

// 初始化加载课程数据
onMounted(() => {
  fetchDashboardData();
  initGradingWebSocket();
  startClassroomStateCalibration();
  document.addEventListener('keydown', handleGlobalKeydown);
  document.addEventListener('fullscreenchange', handleFullscreenChange);
  
  // 检查URL参数
  const queryLessonId = route.query.lessonId;
  if (queryLessonId) {
    selectedLessonId.value = parseInt(queryLessonId);
    onLessonChange(selectedLessonId.value);
  }
});

onBeforeUnmount(() => {
  if (unsubTaskState) unsubTaskState();
  if (classroomStateTimer) clearInterval(classroomStateTimer);
  if (realtimeRefreshTimer) clearTimeout(realtimeRefreshTimer);
  websocketClient.disconnect();
  document.removeEventListener('keydown', handleGlobalKeydown);
  document.removeEventListener('fullscreenchange', handleFullscreenChange);
});

function handleGlobalKeydown(e) {
  if (submitting.value || paperImportVisible.value || classInsightVisible.value) return;
  const isInputTarget = ['INPUT', 'TEXTAREA'].includes(e.target?.tagName) || e.target?.isContentEditable;

  // 1. Alt + ArrowUp 或 PageUp 或非输入框按 K：上一位
  if ((e.altKey && e.key === 'ArrowUp') || e.key === 'PageUp' || (!isInputTarget && (e.key === 'k' || e.key === 'K'))) {
    e.preventDefault();
    prevStudent();
    return;
  }

  // 2. Alt + ArrowDown 或 PageDown 或非输入框按 J：下一位
  if ((e.altKey && e.key === 'ArrowDown') || e.key === 'PageDown' || (!isInputTarget && (e.key === 'j' || e.key === 'J'))) {
    e.preventDefault();
    nextStudent();
    return;
  }
}

function handleFullscreenChange() {
  isFullscreen.value = !!document.fullscreenElement;
}

onBeforeUnmount(() => {
  stopAiPolling();
  scoringItemsRequestId++;
  scoringDetailsRequestId++;
  document.removeEventListener('keydown', handleGlobalKeydown);
  document.removeEventListener('fullscreenchange', handleFullscreenChange);
});

function fetchDashboardData() {
  getDashboardData().then(res => {
    gradeGroups.value = res.data;
  });
}

// 根据班级批改状态返回样式类
function getClassOptionClass(classItem) {
  if (classItem.practicalUngraded > 0) {
    return 'has-ungraded';
  } else if (classItem.practicalSubmitted > 0) {
    return 'all-graded';
  }
  return 'no-submit';
}

// P3.5: 选择课程后加载班级列表
async function onLessonChange(val) {
  const contextSeq = ++lessonContextRequestSeq;
  submissionsRequestSeq++;
  duplicateRequestSeq++;
  duplicateGroups.value = [];
  duplicateLoadError.value = false;
  loading.value = false;
  resetAiJobView();
  selectedClassCode.value = null;
  selectedQuestionId.value = null;
  classes.value = [];
  questions.value = [];
  submissions.value = [];
  currentStudent.value = null;
  
  if (val) {
    getClassesByLesson(val).then(res => {
        if (contextSeq !== lessonContextRequestSeq || String(val) !== String(selectedLessonId.value)) return;
        classes.value = res.data;
        
        // 检查URL参数中的 classCode，自动选中
        const queryClassCode = route.query.classCode;
        if (queryClassCode && classes.value.some(c => c.classCode === queryClassCode)) {
            selectedClassCode.value = queryClassCode;
            onClassChange(selectedClassCode.value);
        } else if (classes.value.length === 1) {
            // 如果只有一个班级，自动选中
            selectedClassCode.value = classes.value[0].classCode;
            onClassChange(selectedClassCode.value);
        }
    });
  }
}

// P3.5: 选择班级后加载操作题提交记录
async function onClassChange(val) {
    if (!val) return;
    const contextSeq = ++classContextRequestSeq;
    const classInfo = classes.value.find(item => String(item.classCode) === String(val));
    const entryYear = classInfo?.entryYear || '';
    const lessonId = selectedLessonId.value;
    selectedQuestionId.value = null;
    questions.value = [];
    submissions.value = [];
    currentStudent.value = null;
    resetAiJobView();
    loadDeadlineStatus();
    if (!lessonId || !entryYear) return;
    try {
        const questionsRes = await getPracticalQuestions(lessonId, entryYear, val);
        if (contextSeq !== classContextRequestSeq
            || String(lessonId) !== String(selectedLessonId.value)
            || String(val) !== String(selectedClassCode.value)) return;
        questions.value = questionsRes.data || [];
        selectedQuestionId.value = questions.value[0]?.questionId || null;
        if (selectedQuestionId.value) {
            loadSubmissions();
            loadScoringItems();
        }
    } catch {
        if (contextSeq === classContextRequestSeq) {
            ElMessage.error('加载本班题目失败，请重新选择班级');
        }
    }
}

function onQuestionChange(val) {
    if (val && selectedClassCode.value) {
        resetAiJobView();
        loadSubmissions();
        // P6: 加载评分项
        loadScoringItems();
    }
}

function loadDuplicates() {
  if (!selectedLessonId.value || !selectedQuestionId.value || !selectedClassCode.value || !isCurrentFile.value) {
    duplicateRequestSeq++;
    duplicateGroups.value = [];
    duplicateLoadError.value = false;
    return Promise.resolve();
  }
  const requestId = ++duplicateRequestSeq;
  duplicateLoadError.value = false;
  return getPracticalDuplicates(
    selectedLessonId.value,
    selectedQuestionId.value,
    selectedClassCode.value,
    String(currentEntryYear.value || '')
  ).then(res => {
    if (requestId !== duplicateRequestSeq) return;
    duplicateGroups.value = res.data || [];
  }).catch(() => {
    if (requestId !== duplicateRequestSeq) return;
    duplicateLoadError.value = true;
  });
}

function openDuplicateStudent(student) {
  const index = submissions.value.findIndex(row => String(row.studentId) === String(student.studentId));
  if (index < 0) return;
  handleStudentClick(submissions.value[index], index);
}

async function acknowledgeDuplicate(group) {
  try {
    await ElMessageBox.confirm(
      `确认已核查“${group.fileName || '该文件'}”在 ${group.studentCount} 名学生中的相同情况？该组提示会从当前班级隐藏，不会修改成绩。`,
      '标记相同文件已核实',
      { type: 'info', confirmButtonText: '标记已核实' }
    );
  } catch {
    return;
  }
  try {
    await acknowledgePracticalDuplicate({
      lessonId: selectedLessonId.value,
      questionId: selectedQuestionId.value,
      classCode: selectedClassCode.value,
      entryYear: String(currentEntryYear.value || ''),
      sha256: group.sha256
    });
    await loadDuplicates();
    ElMessage.success('已记录核查结果');
  } catch {
    // 统一请求层已提示。
  }
}

// P6: 加载评分项
function loadScoringItems(practicalVersionId = currentStudent.value?.practicalVersionId) {
    if (!selectedLessonId.value || !selectedQuestionId.value) return Promise.resolve();
    if (isCurrentFlowchart.value || isCurrentPython.value) {
        scoringItems.value = [];
        itemScores.value = {};
        itemStarCounts.value = {};
        overallStarCount.value = 0;
        gradingInputMode.value = 'NUMERIC';
        useItemScoring.value = false;
        return Promise.resolve();
    }
    const lessonId = selectedLessonId.value;
    const questionId = selectedQuestionId.value;
    const requestId = ++scoringItemsRequestId;
    return getScoringItems(
        lessonId, questionId, practicalVersionId, currentEntryYear.value, selectedClassCode.value
    ).then(res => {
        if (requestId !== scoringItemsRequestId
            || lessonId !== selectedLessonId.value
            || questionId !== selectedQuestionId.value
            || practicalVersionId !== currentStudent.value?.practicalVersionId) {
            return;
        }
        scoringItems.value = res.data || [];
        // 重置分项得分
        itemScores.value = {};
        itemStarCounts.value = {};
        scoringItems.value.forEach(item => {
            itemScores.value[item.itemId] = 0;
            itemStarCounts.value[item.itemId] = 0;
        });
        const modeKey = scoringModeKey(lessonId, selectedClassCode.value, questionId);
        // 首次进入沿用原有默认值；教师手动切换后，同题其他学生沿用该模式。
        useItemScoring.value = Object.prototype.hasOwnProperty.call(scoringModeByQuestion.value, modeKey)
            ? scoringModeByQuestion.value[modeKey]
            : scoringItems.value.length > 0;
    });
}

function questionOptionLabel(question) {
    return `${question.questionContent || ''}${question.historical ? '（历史题）' : ''}`;
}

// P6: 评分模式切换
function onScoringModeChange(useItem) {
    if (selectedLessonId.value && selectedQuestionId.value) {
        scoringModeByQuestion.value[scoringModeKey()] = !!useItem;
    }
    gradingInputMode.value = 'NUMERIC';
    overallStarCount.value = 0;
    if (useItem) {
        // 切换到分项评分时，重置分项得分
        scoringItems.value.forEach(item => {
            itemScores.value[item.itemId] = 0;
            itemStarCounts.value[item.itemId] = 0;
        });
    }
}

// P1-B: 五星辅助打分逻辑
function calculateStarScore(maxScore, stars) {
    const max = Number(maxScore || 0);
    const count = Number(stars || 0);
    return max > 0 ? Math.round(max * count / 5) : 0;
}

function starSelectionText(maxScore, stars) {
  // 未选星时显示满分静态提示，不再出现“五星辅助评分”文案；悬浮 title 已移除，不再频繁跳动
  return stars ? `${stars} 星 = ${calculateStarScore(maxScore, stars)} 分` : `满分 ${Number(maxScore || 0)} 分`;
}

function onOverallRateChange(stars) {
    const max = currentStudent.value?.maxScore;
    if (!max || max <= 0) return;
    overallStarCount.value = Number(stars || 0);
    gradingInputMode.value = 'STAR_TOTAL';
    currentScore.value = calculateStarScore(max, overallStarCount.value);
}

function clearOverallScore() {
    overallStarCount.value = 0;
    gradingInputMode.value = 'STAR_TOTAL';
    currentScore.value = 0;
}

function onOverallNumericChange() {
    overallStarCount.value = 0;
    gradingInputMode.value = 'NUMERIC';
}

function onItemRateChange(item, stars) {
    if (!item?.maxScore || item.maxScore <= 0) return;
    itemStarCounts.value[item.itemId] = Number(stars || 0);
    itemScores.value[item.itemId] = calculateStarScore(item.maxScore, itemStarCounts.value[item.itemId]);
    gradingInputMode.value = 'STAR_ITEM';
}

function clearItemScore(item) {
    itemStarCounts.value[item.itemId] = 0;
    itemScores.value[item.itemId] = 0;
    gradingInputMode.value = 'STAR_ITEM';
}

function onItemNumericChange(item) {
    itemStarCounts.value[item.itemId] = 0;
    gradingInputMode.value = 'NUMERIC';
}

// P6: 评分项输入框引用数组
const itemInputRefs = ref([]);
const scoreInputRef = ref(null);
const gradingMainRef = ref(null);

// P6: 设置评分项输入框引用
function setItemInputRef(el, index) {
    if (el) {
        itemInputRefs.value[index] = el;
    }
}

// 自动聚焦只能选中评分框，不能把整个三栏工作区一起滚走。
function focusScoreInput(input) {
    if (!input) return;
    try {
        input.focus({ preventScroll: true });
    } catch (e) {
        input.focus();
    }
    input.select();
    if (gradingMainRef.value) {
        gradingMainRef.value.scrollTop = 0;
        gradingMainRef.value.scrollLeft = 0;
    }
}

// P6: 回车切换下一项或提交
function onItemEnter(index) {
    if (submitting.value) return;
    if (index < scoringItems.value.length - 1) {
        // 还有下一项，聚焦下一个输入框
        nextTick(() => {
            const nextInput = itemInputRefs.value[index + 1];
            if (nextInput && nextInput.$el) {
                const input = nextInput.$el.querySelector('input');
                if (input) {
                    focusScoreInput(input);
                }
            }
        });
    } else {
        // 最后一项，提交并切换到下一个学生
        submitScore();
    }
}

// P6: 聚焦第一个评分项输入框
function focusFirstItem() {
    nextTick(() => {
        // 增加延时确保 itemInputRefs 已更新
        setTimeout(() => {
            if (itemInputRefs.value.length > 0 && itemInputRefs.value[0]) {
                const input = itemInputRefs.value[0].$el?.querySelector('input');
                if (input) {
                    focusScoreInput(input);
                }
            }
        }, 50);
    });
}

// 加载提交记录
function loadSubmissions(options = {}) {
    if (submitting.value) return;
    if (!selectedLessonId.value || !selectedQuestionId.value || !selectedClassCode.value) return;
    const silent = options.silent === true;
    if (silent && loading.value) return;
    
    // P5: 获取当前班级的entryYear
    const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
    const entryYear = classInfo?.entryYear || '';
    const requestId = ++submissionsRequestSeq;
    
    if (!silent) loading.value = true;
    if (!silent) loadDuplicates();
    // 每次真正发起加载都先清掉上一次的失败提示，避免按钮一直显示“重新加载”
    if (!silent) loadFailed.value = false;
    return getPracticalSubmissions(selectedLessonId.value, selectedQuestionId.value, selectedClassCode.value, entryYear).then(res => {
        if (requestId !== submissionsRequestSeq) return;
        loadFailed.value = false;
        submissions.value = [...(res.data || [])].sort((left, right) => {
            const submittedDiff = Number(Boolean(right.submitted)) - Number(Boolean(left.submitted));
            if (submittedDiff !== 0) return submittedDiff;
            const leftNo = Number(left.studentNo);
            const rightNo = Number(right.studentNo);
            if (Number.isFinite(leftNo) && Number.isFinite(rightNo)) return leftNo - rightNo;
            return String(left.studentNo || '').localeCompare(String(right.studentNo || ''), 'zh-CN');
        });
        if (!silent) loading.value = false;
        restoreLatestAiJob();
        syncClassroomSocket();
        // 以响应到达时的选择为准，不能把教师拉回请求发出时的学生。
        const selectedStudent = currentStudent.value;
        const preservedStudent = selectedStudent != null
            ? submissions.value.find(s => s.studentId === selectedStudent.studentId)
            : null;
        const nextStudent = preservedStudent || submissions.value.find(s => s.submitted);
        if (silent && selectedStudent) {
            // 名单可以更新，正在批改的作品、成绩基线和输入必须保持同一快照。
            // 批量采用系统分后，服务端成绩变化是预期结果，不能因此提示“成绩已更新”。
            const acceptSnapshot = options.acceptServerSnapshot === true && preservedStudent != null;
            gradingSnapshotStale.value = acceptSnapshot
                ? false
                : !sameGradingSnapshot(selectedStudent, preservedStudent);
            currentIndex.value = submissions.value.findIndex(s => s.studentId === selectedStudent.studentId);
            if (!gradingSnapshotStale.value) {
                currentStudent.value = preservedStudent;
                if (acceptSnapshot) {
                    currentScore.value = preservedStudent.score != null ? preservedStudent.score : null;
                    overallStarCount.value = 0;
                    itemStarCounts.value = {};
                }
                refreshSelectedAttachmentPreview();
            }
            return;
        }
        if (nextStudent) {
            const idx = submissions.value.findIndex(s => s.studentId === nextStudent.studentId);
            selectStudent(nextStudent, idx);
            return;
        }
        currentStudent.value = null;
        currentIndex.value = -1;
        currentScore.value = undefined;
        previewUrl.value = '';
    }).catch(() => {
        if (requestId !== submissionsRequestSeq) return;
        if (!silent) loading.value = false;
        // 失败只标记并在左侧显示重试入口；已加载的名单、当前学生和已录入分数全部保留。
        loadFailed.value = true;
        if (!silent) ElMessage.error('加载学生提交记录失败，请点击重新加载');
    });
}

function sameGradingSnapshot(previous, latest) {
    if (!previous || !latest) return false;
    return ['answerId', 'practicalVersionId', 'flowchartSubmissionId', 'rubricSnapshotId',
        'submitTime', 'studentAnswer', 'systemSourceCode', 'score', 'maxScore', 'submitted',
        'systemSubmissionId', 'systemScore', 'systemStatusCode', 'systemJudgedAt']
        .every(key => (previous[key] ?? null) === (latest[key] ?? null));
}

async function reloadCurrentSubmission() {
    await loadSubmissions();
}

async function batchAdoptSystemScores() {
    if (!canBatchAdoptSystemScores.value) return;
    const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
    const entryYear = classInfo?.entryYear || currentEntryYear.value;
    try {
        await ElMessageBox.confirm(
            '将当前班级所有已提交 Python 学生的成绩更新为系统判题最高分；已经人工修改的分数也会被覆盖。是否继续？',
            '批量采用系统分',
            { type: 'warning', confirmButtonText: '确认采用', cancelButtonText: '取消', appendTo: dialogAppendTo() }
        );
    } catch (_) {
        return;
    }
    batchAdoptLoading.value = true;
    try {
        const res = await adoptPythonSystemScores({
            lessonId: selectedLessonId.value,
            questionId: selectedQuestionId.value,
            classCode: selectedClassCode.value,
            entryYear: String(entryYear || ''),
            // 页面快照只用于并发保护：有人改分或学生重交后，不能用旧列表覆盖新事实。
            expectedSnapshots: submissions.value
                .filter(student => student.submitted)
                .map(student => ({
                    studentId: student.studentId,
                    answerId: student.answerId ?? null,
                    score: student.score ?? null,
                    studentAnswer: student.studentAnswer ?? null,
                    practicalVersionId: student.practicalVersionId ?? null,
                    systemSubmissionId: student.systemSubmissionId ?? null,
                    systemScore: student.systemScore ?? null
                }))
        });
        const data = res.data || {};
        const skipped = Number(data.skippedCount || 0);
        const adopted = Number(data.adoptedCount || 0);
        const skippedStudents = Array.isArray(data.skippedStudents) ? data.skippedStudents : [];
        if (skipped > 0 && skippedStudents.length > 0) {
            // 只报数字教师不知道该补谁；跳过的人必须点名，并说明为什么要单独处理。
            const lines = skippedStudents.map(item =>
                `· ${item.studentName || item.studentNo || item.studentId}：${item.reason || '需单独核对'}`
            );
            await ElMessageBox.alert(
                `<div>已采用系统分 <b>${adopted}</b> 人，以下 <b>${skipped}</b> 人未采用，请单独核对手动批改：</div><div style="margin-top:8px;max-height:260px;overflow:auto;line-height:1.8">${lines.join('<br/>')}</div>`,
                '批量采用系统分',
                { dangerouslyUseHTMLString: true, confirmButtonText: '知道了', appendTo: dialogAppendTo() }
            ).catch(() => {});
        } else {
            ElMessage.success(`已采用系统分 ${adopted} 人${skipped ? `，跳过 ${skipped} 人` : ''}`);
        }
        await loadSubmissions({ silent: true, acceptServerSnapshot: true });
        await loadDeadlineStatus();
    } catch (_) {
        // 统一请求拦截器已经展示具体错误，这里保留当前批改状态。
    } finally {
        batchAdoptLoading.value = false;
    }
}

const gradedCount = computed(() => submissions.value.filter(s => s.submitted && s.score != null).length);

// 已提交学生数量
const submittedCount = computed(() => submissions.value.filter(s => s.submitted).length);
function isUnconvertibleError(errorMessage) {
    if (!errorMessage) return false;
    const text = String(errorMessage);
    return text.includes('该文件无法转换为预览') || text.includes('文件内容异常，已隔离');
}

function isRecoverablePreview(student) {
    if (!student?.submitted) return false;
    const attachments = Array.isArray(student.attachments) ? student.attachments : [];
    if (attachments.length) {
        return attachments.some(attachment => {
            if (!attachment || attachment.normalizedStatus === 'unsupported') return false;
            if (isUnconvertibleError(attachment.previewErrorMessage)
                    || isUnconvertibleError(attachment.normalizedErrorMessage)) {
                return false;
            }
            if (attachment.normalizedStatus === 'failed') return true;
            if (attachment.fileKind === 'OFFICE' && attachment.previewStatus === 'failed') return true;
            const now = Date.now();
            if (attachment.normalizedStatus === 'converting' || attachment.normalizedStatus === 'pending') {
                const referenceTime = attachment.normalizedLastRetryTime || attachment.updateTime || student.submitTime;
                if (referenceTime && now - new Date(referenceTime).getTime() >= STUCK_PREVIEW_TIMEOUT_MS) {
                    return true;
                }
            }
            if (attachment.fileKind === 'OFFICE'
                    && (attachment.previewStatus === 'converting' || attachment.previewStatus === 'pending')) {
                const previewRef = attachment.previewLastRetryTime || attachment.updateTime || student.submitTime;
                if (previewRef && now - new Date(previewRef).getTime() >= STUCK_PREVIEW_TIMEOUT_MS) {
                    return true;
                }
            }
            return false;
        });
    }
    if (student.previewPath) return false;
    if (isUnconvertibleError(student.previewErrorMessage)) return false;
    const answerPath = (student.studentAnswer || '').toLowerCase();
    const isWordFile = answerPath.endsWith('.docx') || answerPath.endsWith('.doc');
    if (!isWordFile) return false;
    if (student.previewStatus === 'failed') return true;
    if (student.previewStatus !== 'pending' && student.previewStatus !== 'converting') return false;
    const referenceTime = student.previewLastRetryTime || student.submitTime;
    if (!referenceTime) return false;
    return Date.now() - new Date(referenceTime).getTime() >= STUCK_PREVIEW_TIMEOUT_MS;
}

const failedSubmissionCount = computed(() => submissions.value.filter(
    isRecoverablePreview
).length);
const canRetryFailedPreviews = computed(() => Boolean(
    selectedLessonId.value && selectedQuestionId.value && selectedClassCode.value && failedSubmissionCount.value > 0
));

// P4: 获取当前选中班级的学生总人数
const currentClassTotalStudents = computed(() => {
    return submissions.value.length;
});

// P3: 获取当前选中课程的年级名称
const currentGradeName = computed(() => {
    if (!selectedLessonId.value || !gradeGroups.value.length) return '';
    for (const group of gradeGroups.value) {
        const found = group.lessons?.find(l => l.lessonId === selectedLessonId.value);
        if (found) {
            return group.gradeName;
        }
    }
    return '';
});

const currentEntryYear = computed(() => {
    if (!selectedClassCode.value || !classes.value.length) return '';
    const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
    return classInfo?.entryYear || '';
});

function getFileUrl(path) {
    if (!path) return '';
    return import.meta.env.VITE_APP_BASE_API + '/common/download/resource?resource=' + encodeURIComponent(path);
}

function loadAiConfigStatus() {
    return getAiConfig().then(res => {
        aiConfig.value = res.data || {};
        aiConfigForm.value.providerCode = aiConfig.value.providerCode || 'QWEN';
        aiConfigForm.value.modelName = aiConfig.value.modelName || 'qwen3.8-max';
    });
}

function loadAiModelPrices() {
    return getAiModelPrices().then(res => {
        aiModelPrices.value = Array.isArray(res.data) ? res.data : [];
    });
}

async function openAiConfig() {
    await loadAiConfigStatus();
    await loadAiModelPrices();
    aiConfigForm.value.apiKey = '';
    aiConfigVisible.value = true;
}

async function saveModelPrice(row) {
    aiPriceSaving.value = row.modelName;
    try {
        await updateAiModelPrice(row.modelName, row);
        ElMessage.success(`${row.displayName} 参考价已更新`);
        await loadAiConfigStatus();
        await loadAiModelPrices();
    } finally {
        aiPriceSaving.value = '';
    }
}

async function submitAiConfig() {
    if (!aiConfigForm.value.apiKey.trim() && !selectedSavedProvider.value) {
        ElMessage.warning('该厂商首次配置请输入 API Key');
        return;
    }
    aiConfigSaving.value = true;
    try {
        await saveAiConfig(aiConfigForm.value);
        ElMessage.success('AI 配置已保存');
        aiConfigVisible.value = false;
        aiConfigForm.value.apiKey = '';
        await loadAiConfigStatus();
    } finally {
        aiConfigSaving.value = false;
    }
}

async function removeAiConfig() {
    await ElMessageBox.confirm('将删除全部厂商 Key，相关未完成任务也无法继续，确定删除吗？', '删除全部 AI 配置', { type: 'warning', appendTo: dialogAppendTo() });
    await deleteAiConfig();
    ElMessage.success('AI 配置已删除');
    aiConfigVisible.value = false;
    await loadAiConfigStatus();
}

async function testSavedAiConfig() {
    aiTesting.value = true;
    try {
        await testAiConfig();
        ElMessage.success('API Key、网络和视觉模型连通正常');
    } finally {
        aiTesting.value = false;
    }
}

function aiScopeParams() {
    return {
        lessonId: selectedLessonId.value,
        questionId: selectedQuestionId.value,
        entryYear: currentEntryYear.value,
        classCode: selectedClassCode.value
    };
}

async function openAiJobDialog() {
    aiScopeMode.value = 'UNGRADED_ONLY';
    aiJobDialogVisible.value = true;
    await loadAiPreflight();
}

async function loadAiPreflight() {
    aiPreflightLoading.value = true;
    try {
        const res = await getAiPreflight(aiScopeParams());
        aiPreflight.value = res.data || {};
    } finally {
        aiPreflightLoading.value = false;
    }
}

async function uploadAiReference(options) {
    aiReferenceUploading.value = true;
    try {
        const formData = new FormData();
        formData.append('file', options.file);
        for (const [key, value] of Object.entries(aiScopeParams())) formData.append(key, value);
        await uploadAiReferenceAnswer(formData);
        ElMessage.success('教师参考答案已保存');
        await loadAiPreflight();
        options.onSuccess?.();
    } catch (error) {
        options.onError?.(error);
    } finally {
        aiReferenceUploading.value = false;
    }
}

async function startAiJob() {
    aiStarting.value = true;
    try {
        const res = await createAiJob({
            ...aiScopeParams(),
            scopeMode: aiScopeMode.value
        });
        aiJob.value = res.data;
        aiProgress.value = null;
        aiJobBatchAdoptAllowed.value = true;
        aiResultsByAnswer.value = {};
        aiJobDialogVisible.value = false;
        ElMessage.success('AI 批改任务已进入后台队列');
        pollAiJob();
    } finally {
        aiStarting.value = false;
    }
}

async function pollAiJob() {
    stopAiPolling();
    if (!aiJob.value?.jobId) return;
    try {
        const res = await getAiJob(aiJob.value.jobId);
        aiJob.value = res.data?.job || aiJob.value;
        aiProgress.value = res.data?.progress || aiProgress.value;
        aiUsage.value = res.data?.usage || aiUsage.value;
        aiJobBatchAdoptAllowed.value = Boolean(res.data?.batchAdoptAllowed);
        const mapped = {};
        for (const result of (res.data?.results || [])) mapped[result.answerId] = result;
        aiResultsByAnswer.value = mapped;
        if (aiDetailVisible.value) loadAiEvents();
        if (['PENDING', 'RUNNING', 'CANCEL_REQUESTED'].includes(aiJob.value.jobStatus)) {
            aiPollTimer = window.setTimeout(pollAiJob, 2000);
        }
    } catch (e) {
        aiPollTimer = window.setTimeout(pollAiJob, 4000);
    }
}

async function restoreLatestAiJob() {
    if (!isCurrentFile.value) {
        resetAiJobView();
        return;
    }
    if (!selectedLessonId.value || !selectedQuestionId.value || !selectedClassCode.value) return;
    const scope = aiScopeParams();
    try {
        const res = await getLatestAiJob(scope);
        if (scope.lessonId !== selectedLessonId.value || scope.questionId !== selectedQuestionId.value
            || scope.classCode !== selectedClassCode.value) return;
        const detail = res.data;
        if (!detail?.job) return;
        aiJob.value = detail.job;
        aiProgress.value = detail.progress || null;
        aiUsage.value = detail.usage || null;
        aiJobBatchAdoptAllowed.value = Boolean(detail.batchAdoptAllowed);
        const mapped = {};
        for (const result of (detail.results || [])) mapped[result.answerId] = result;
        aiResultsByAnswer.value = mapped;
        if (['PENDING', 'RUNNING', 'CANCEL_REQUESTED'].includes(aiJob.value.jobStatus)) pollAiJob();
    } catch (e) {
        // 恢复任务失败不阻断教师人工批改。
    }
}

async function applyAiSuggestionsInBatch() {
    if (!canBatchApplyAiSuggestions.value) return;
    let applyMode = 'FILL_UNGRADED';
    try {
        await ElMessageBox.confirm(
            `成功建议共 ${batchAdoptableCount.value} 份：未评分 ${batchApplicableCount.value} 份，已有正式成绩 ${batchOverwriteExistingCount.value} 份。${batchReviewCount.value ? `其中 ${batchReviewCount.value} 份包含待核对的逐空证据，确认后也将按所选方式采用。` : ''}请选择采用方式。`,
            '选择批量采用方式',
            {
                type: 'warning',
                confirmButtonText: `仅补未评分（${batchApplicableCount.value}）`,
                cancelButtonText: `覆盖已有评分（${batchOverwriteExistingCount.value}）`,
                distinguishCancelAndClose: true,
                appendTo: dialogAppendTo(),
                closeOnClickModal: false
            }
        );
    } catch (action) {
        if (action !== 'cancel') return;
        if (batchOverwriteExistingCount.value === 0) {
            ElMessage.info('当前没有可覆盖的已有正式成绩');
            return;
        }
        try {
            await ElMessageBox.confirm(
                `本次将用 AI 建议覆盖 ${batchOverwriteExistingCount.value} 份已有正式成绩，并补齐 ${batchApplicableCount.value} 份未评分成绩。系统会逐份保留覆盖前后的审计记录。`,
                '确认覆盖已有正式成绩',
                {
                    type: 'error',
                    confirmButtonText: `确认覆盖 ${batchOverwriteExistingCount.value} 份`,
                    cancelButtonText: '返回',
                    closeOnClickModal: false,
                    appendTo: dialogAppendTo()
                }
            );
            applyMode = 'OVERWRITE_ALL';
        } catch (e) { return; }
    }
    aiBatchApplying.value = true;
    try {
        const res = await batchApplyAiSuggestions(aiJob.value.jobId, applyMode);
        const summary = res.data || {};
        if (!Number(summary.appliedCount)) {
            ElMessage.warning(`本次未写入任何成绩：已有成绩 ${summary.skippedManualCount || 0} 人，版本变化 ${summary.skippedVersionCount || 0} 人，已采用过 ${summary.skippedAppliedCount || 0} 人，待核对跳过 ${summary.skippedReviewCount || 0} 人，失败 ${summary.failedCount || 0} 人。请刷新后核对任务状态。`);
        } else if (applyMode === 'OVERWRITE_ALL') {
            ElMessage.success(`已采用 ${summary.appliedCount || 0} 人：覆盖已有成绩 ${summary.overwrittenCount || 0} 人，补齐未评分 ${summary.filledUngradedCount || 0} 人；版本变化 ${summary.skippedVersionCount || 0} 人，已采用过 ${summary.skippedAppliedCount || 0} 人，失败 ${summary.failedCount || 0} 人`);
        } else {
            ElMessage.success(`已补齐未评分 ${summary.filledUngradedCount || 0} 人；跳过已有成绩 ${summary.skippedManualCount || 0} 人，版本变化 ${summary.skippedVersionCount || 0} 人，已采用过 ${summary.skippedAppliedCount || 0} 人，失败 ${summary.failedCount || 0} 人`);
        }
        await loadSubmissions();
        await loadDeadlineStatus();
        await pollAiJob();
    } finally {
        aiBatchApplying.value = false;
    }
}

async function controlAiJob(action) {
    if (!aiJob.value?.jobId) return;
    const calls = { pause: pauseAiJob, resume: resumeAiJob, cancel: cancelAiJob, retry: retryFailedAiJob };
    await calls[action](aiJob.value.jobId);
    ElMessage.success({ pause: '任务已暂停', resume: '任务已继续', cancel: '已请求取消任务', retry: '失败作品已重新入队' }[action]);
    pollAiJob();
}

function stopAiPolling() {
    if (aiPollTimer) window.clearTimeout(aiPollTimer);
    aiPollTimer = null;
}

function resetAiJobView() {
    stopAiPolling();
    aiJob.value = null;
    aiProgress.value = null;
    aiUsage.value = null;
    aiDetailVisible.value = false;
    aiEvents.value = [];
    aiResultsByAnswer.value = {};
    aiJobBatchAdoptAllowed.value = false;
    aiPreflight.value = null;
}

async function openAiJobDetail() {
    if (!aiJob.value?.jobId) return;
    aiDetailVisible.value = true;
    await Promise.all([pollAiJob(), loadAiEvents()]);
}

async function loadAiEvents() {
    if (!aiJob.value?.jobId || aiEventsLoading.value) return;
    aiEventsLoading.value = true;
    try {
        const res = await getAiJobEvents(aiJob.value.jobId);
        aiEvents.value = Array.isArray(res.data) ? [...res.data].reverse() : [];
    } finally {
        aiEventsLoading.value = false;
    }
}

function aiStageText(value) {
    const labels = {
        QUEUED: '等待执行', WAITING: '等待处理', JOB_STARTED: '任务启动',
        PREPARING_REFERENCE: '准备参考材料', REFERENCE_READY: '参考材料就绪',
        PREPARING_STUDENT: '准备学生作品', REQUESTING_MODEL: '等待视觉模型',
        VALIDATING_RESULT: '校验并保存', COMPLETED: '处理完成', FAILED: '处理失败',
        PARTIAL_FAILED: '部分失败', PAUSED: '已暂停', RESUMED: '已继续',
        CANCEL_REQUESTED: '正在取消', CANCELLED: '已取消', RETRY_QUEUED: '失败项重试',
        AUTO_RECOVERED: '自动接续', JOB_FAILED: '任务失败', LEGACY_MIGRATED: '历史任务'
    };
    return labels[value] || value || '等待处理';
}

function aiResultStatusText(value) {
    return { PENDING: '等待', PROCESSING: '处理中', SUCCESS: '成功', FAILED: '失败', CANCELLED: '已取消' }[value] || value;
}

function aiResultTagType(value) {
    return value === 'SUCCESS' ? 'success' : value === 'FAILED' ? 'danger'
        : value === 'CANCELLED' ? 'info' : value === 'PROCESSING' ? 'warning' : 'info';
}

function aiEventStudentName(event) {
    if (!event?.resultId) return '';
    const row = aiDetailRows.value.find(item => Number(item.resultId) === Number(event.resultId));
    return row ? `${row.studentName}：` : '';
}

function formatDuration(seconds) {
    const value = Math.max(0, Math.round(Number(seconds) || 0));
    if (!value) return '--';
    if (value < 60) return `${value}秒`;
    const minutes = Math.floor(value / 60);
    const remain = value % 60;
    return remain ? `${minutes}分${remain}秒` : `${minutes}分钟`;
}

function formatUnitPrice(value) {
    if (value == null) return '待确认';
    const number = Number(value);
    return Number.isFinite(number) ? number.toFixed(6).replace(/0+$/, '').replace(/\.$/, '') : '--';
}

function formatTokenCount(value) {
    const number = Number(value || 0);
    return Number.isFinite(number) ? Math.round(number).toLocaleString('zh-CN') : '0';
}

function formatEstimatedCost(value) {
    if (value == null) return '待确认';
    return `${formatUnitPrice(value)} 元`;
}

function downloadCurrentAttachment() {
    const attachment = currentAttachment.value;
    if (attachment?.attachmentId) Download.zip(`/business/practical-attachment/${attachment.attachmentId}/download`, attachment.originalFileName || '作品附件');
    else if (attachment?.resourcePath) Download.resource(attachment.resourcePath, attachment.originalFileName);
}

async function removeSelectedAiProvider() {
    const providerCode = aiConfigForm.value.providerCode;
    await ElMessageBox.confirm(`删除 ${providerCode} 的 Key 后，使用该厂商的未完成任务将失败，确定删除吗？`, '删除厂商 Key', { type: 'warning', appendTo: dialogAppendTo() });
    await deleteAiProviderKey(providerCode);
    ElMessage.success('所选厂商 Key 已删除');
    await loadAiConfigStatus();
}


function requiresPaperReview(result) {
    if (!result?.evidenceJson) return false;
    try {
        const evidence = JSON.parse(result.evidenceJson);
        return Boolean(evidence.paperRecognition && evidence.needsHumanReview !== false);
    } catch (e) { return true; }
}

function formatEta(seconds) {
    const value = Number(seconds);
    return Number.isFinite(value) && value >= 0 ? formatDuration(value) : '完成首份后估算';
}

function formatAiTime(value) {
    if (!value) return '--';
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false });
}

function aiResultFor(student) {
    const result = student?.answerId ? aiResultsByAnswer.value[student.answerId] : null;
    const studentVersionId = String(student?.practicalMode || '').toUpperCase() === 'FLOWCHART'
        ? student?.flowchartSubmissionId : student?.practicalVersionId;
    return result && studentVersionId != null && result.practicalVersionId != null
        && String(result.practicalVersionId) === String(studentVersionId) ? result : null;
}

function formatConfidence(value) {
    const numeric = Number(value);
    return Number.isFinite(numeric) ? `${Math.round(numeric * 100)}%` : '--';
}

function applyAiSuggestion() {
    const suggestion = currentAiSuggestion.value;
    if (!suggestion) return;
    currentScore.value = suggestion.suggestedScore;
    if (!scoringItems.value.length) useItemScoring.value = false;
    try {
        const details = JSON.parse(suggestion.scoringDetailsJson || '[]');
        if (Array.isArray(details) && details.length && scoringItems.value.length) {
            const next = {};
            for (const item of scoringItems.value) next[item.itemId] = 0;
            for (const detail of details) if (Object.prototype.hasOwnProperty.call(next, detail.itemId)) next[detail.itemId] = detail.score;
            itemScores.value = next;
            useItemScoring.value = true;
        }
        ElMessage.success('AI 建议已填入评分框，请教师复核后提交');
    } catch (e) {
        useItemScoring.value = false;
        ElMessage.warning('已填入 AI 总分，分项建议格式异常，请人工核对');
    }
}

async function loadDeadlineStatus() {
    const requestId = ++deadlineRequestSeq;
    deadlineLoadError.value = false;
    deadlineStatus.value = null;
    if (!selectedLessonId.value || !selectedClassCode.value) {
        deadlineStatus.value = null;
        return;
    }
    const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
    try {
        const res = await getPracticalDeadlineStatus(
            selectedLessonId.value, classInfo?.entryYear || '', selectedClassCode.value);
        if (requestId !== deadlineRequestSeq) return;
        deadlineStatus.value = res.data || null;
        deadlineLoadError.value = !res.data;
    } catch (e) {
        if (requestId !== deadlineRequestSeq) return;
        deadlineStatus.value = null;
        deadlineLoadError.value = true;
    }
}

// P2: 从文件路径中提取文件名
function getFileName(path) {
    if (!path) return '';
    const parts = path.split('/');
    return parts[parts.length - 1] || path;
}

function getPreviewUrl(relativePath) {
    if (!relativePath) return '';
    // 使用 common/resource/view 接口进行预览
    return import.meta.env.VITE_APP_BASE_API + "/common/resource/view?resource=" + encodeURIComponent(relativePath);
}

function selectStudent(student, index) {
    if (submitting.value && currentStudent.value?.answerId !== student?.answerId) {
        return;
    }
    scoringDetailsRequestId++;
    currentStudent.value = student;
    gradingSnapshotStale.value = false;
    currentIndex.value = index;
    currentAttachmentIndex.value = 0;
    preferPdfOriginal.value = false;
    currentScore.value = student.score != null ? student.score : null; // 默认为空，方便直接输入
    gradingInputMode.value = 'NUMERIC';
    overallStarCount.value = 0;
    itemStarCounts.value = {};
    const scoringItemsPromise = loadScoringItems(student.practicalVersionId)
    
    // 生成预览URL
    refreshSelectedAttachmentPreview();
    
    // P6: 加载已保存的分项得分（如果学生已被批改）
    if (student.answerId && student.score != null) {
        scoringItemsPromise.then(() => {
            if (currentStudent.value?.answerId === student.answerId) {
                loadScoringDetailsForStudent(student.answerId);
            }
        });
    }
    
    // 聚焦输入框 (根据评分模式选择对应输入框)
    nextTick(() => {
        setTimeout(() => {
            if (useItemScoring.value && scoringItems.value.length > 0) {
                // 分项评分模式：聚焦第一个评分项输入框
                focusFirstItem();
            } else if (scoreInputRef.value) {
                // 直接打分模式：聚焦总分输入框
                const input = scoreInputRef.value.$el?.querySelector('input');
                focusScoreInput(input);
            }
        }, 100); // 增加延时确保DOM更新完成
    });
}

// P6: 加载学生已保存的分项得分
function loadScoringDetailsForStudent(answerId) {
    const requestId = ++scoringDetailsRequestId;
    getScoringDetails(answerId).then(res => {
        if (requestId !== scoringDetailsRequestId || currentStudent.value?.answerId !== answerId) {
            return;
        }
        const details = res.data || [];
        // 先重置为0
        scoringItems.value.forEach(item => {
            itemScores.value[item.itemId] = 0;
        });
        // 填充已保存的分数
        details.forEach(detail => {
            if (itemScores.value.hasOwnProperty(detail.itemId)) {
                itemScores.value[detail.itemId] = detail.score || 0;
                const item = scoringItems.value.find(candidate => candidate.itemId === detail.itemId);
                const inferred = inferUniqueStarCount(item?.maxScore, detail.score);
                if (inferred != null) itemStarCounts.value[detail.itemId] = inferred;
            }
        });
    }).catch(() => {
        // 如果加载失败，保持0
    });
}

function inferUniqueStarCount(maxScore, score) {
    const target = Number(score);
    if (!Number.isFinite(target)) return null;
    const matches = [];
    for (let stars = 0; stars <= 5; stars += 1) {
        if (calculateStarScore(maxScore, stars) === target) matches.push(stars);
    }
    return matches.length === 1 ? matches[0] : null;
}

function handleStudentClick(student, index) {
    // 空答题行不代表已交作品，查看名单和导航不应开放后端禁止的评分。
    if (!student?.submitted && student?.answerId == null) {
        ElMessage.info(`${student?.studentName || '该学生'}尚未提交当前操作题，暂时不能批改`);
    }
    if (!student?.submitted && student?.answerId != null) {
        ElMessage.info(`${student?.studentName || '该学生'}尚无作品内容，暂不能评分`);
    }
    selectStudent(student, index);
}

function applyFlowchartSuggestion(score) {
    const maxScore = Number(currentStudent.value?.maxScore || 0);
    currentScore.value = Math.min(maxScore, Math.max(0, Number(score || 0)));
    ElMessage.success('建议分已填入评分框，请教师复核后提交');
}

function selectAttachment(index) {
    currentAttachmentIndex.value = index;
    refreshSelectedAttachmentPreview();
}

function refreshSelectedAttachmentPreview() {
    const attachment = currentAttachment.value;
    previewUrl.value = attachment?.fileKind !== 'IMAGE'
        && attachment?.previewPath
        && attachment?.previewStatus === 'success'
        ? getPreviewUrl(attachment.previewPath)
        : '';
}

async function submitScore() {
    if (!currentStudent.value || submitting.value || loading.value) return;
    if (gradingSnapshotStale.value) {
        ElMessage.warning('当前答卷或成绩已更新，请先重新加载当前答卷');
        return;
    }
    if (!currentStudent.value.submitted) return;
    if (currentStudent.value.answerId == null
        && (!isCurrentPython.value || currentStudent.value.systemSubmissionId == null)) {
        ElMessage.warning('当前答卷尚未生成可批改记录，请刷新后重试');
        return;
    }
    if (!deadlineStatus.value) {
        ElMessage.warning('尚未取得批改期限，请重新读取后再提交');
        return;
    }
    if (!deadlineStatus.value?.canGrade) {
        ElMessage.error('已逾期，操作题批改已锁定；如需继续批改，请联系教研员调整截止时间');
        return;
    }
    
    // P6: 如果使用分项评分，计算总分
    let finalScore = currentScore.value;
    let scoringDetails = null;
    const requestMode = useItemScoring.value
        ? (gradingInputMode.value === 'STAR_ITEM' ? 'STAR_ITEM' : 'NUMERIC')
        : (gradingInputMode.value === 'STAR_TOTAL' ? 'STAR_TOTAL' : 'NUMERIC');
    
    if (useItemScoring.value && scoringItems.value.length > 0) {
        // 使用分项评分
        finalScore = itemTotalScore.value;
        scoringDetails = scoringItems.value.map(item => ({
            itemId: item.itemId,
            score: itemScores.value[item.itemId] || 0,
            starCount: requestMode === 'STAR_ITEM' ? (itemStarCounts.value[item.itemId] || 0) : null
        }));
    }
    
    // P1: 分数校验
    const maxScore = currentStudent.value.maxScore || 0;
    if (finalScore == null || !Number.isFinite(Number(finalScore))) {
        ElMessage.warning('请输入有效分数');
        return;
    }
    if (finalScore < 0) {
        ElMessage.warning('分数不能为负数');
        return;
    }
    if (finalScore > maxScore) {
        ElMessage.warning(`分数不能超过满分 ${maxScore} 分`);
        return;
    }
    
    // P6: 构造请求数据
    const targetStudent = currentStudent.value;
    const targetAnswerId = targetStudent.answerId;
    const expectedScore = targetStudent.score ?? null;
    const requestData = {
        answerId: targetAnswerId,
        score: finalScore,
        expectedScore,
        expectedAnswer: isCurrentPython.value
            ? (targetStudent.systemSourceCode ?? targetStudent.studentAnswer)
            : targetStudent.studentAnswer,
        systemSubmissionId: isCurrentPython.value ? (targetStudent.systemSubmissionId || null) : null,
        practicalVersionId: targetStudent.practicalVersionId || null,
        rubricSnapshotId: targetStudent.rubricSnapshotId || null,
        mode: requestMode,
        starCount: requestMode === 'STAR_TOTAL' ? overallStarCount.value : null,
        submitTime: targetStudent.submitTime,
        scoringDetails: scoringDetails
    };

    let shouldAdvance = false;
    submitting.value = true;
    // 提交前的列表响应即使稍后到达，也不能覆盖刚保存的成绩。
    submissionsRequestSeq++;
    try {
        await gradeSubmission(requestData);
        ElMessage.success('批改保存成功');

        const wasUngraded = expectedScore == null;
        const targetItem = submissions.value.find(item => item.studentId === targetStudent.studentId);
        if (targetItem) targetItem.score = finalScore;
        if (currentStudent.value?.studentId === targetStudent.studentId) {
            currentStudent.value.score = finalScore;
        }

        if (wasUngraded && selectedClassCode.value) {
            const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
            if (classInfo && classInfo.practicalUngraded > 0) {
                classInfo.practicalUngraded--;
            }
        }
        loadDeadlineStatus();
        shouldAdvance = currentStudent.value?.studentId === targetStudent.studentId;
    } catch (error) {
        // 统一请求封装已经展示错误信息，此处只负责阻止失败后跳转。
        shouldAdvance = false;
    } finally {
        submitting.value = false;
    }

    if (shouldAdvance) {
        await nextSubmittedStudent();
    }
    // 仍停在刚保存的学生时，新成绩/新答题记录就是本次保存结果，应直接采纳。
    loadSubmissions({ silent: true, acceptServerSnapshot: currentStudent.value?.studentId === targetStudent.studentId });
}

async function returnCurrentTask() {
    if (!currentStudent.value || currentStudent.value.score == null || currentStudent.value.taskState === 'RETURNED' || submitting.value || loading.value || gradingSnapshotStale.value || !deadlineStatus.value?.canGrade) return;
    // 确认框和网络请求期间可能切换学生，退回目标必须使用点击时的快照。
    const target = { ...currentStudent.value };
    const lessonId = selectedLessonId.value;
    const questionId = selectedQuestionId.value;
    const classCode = selectedClassCode.value;
    const classInfo = classes.value.find(c => c.classCode === selectedClassCode.value);
    if (!classInfo?.entryYear) {
        ElMessage.error('当前班级届别缺失，请刷新后重试');
        return;
    }
    submitting.value = true;
    ++submissionsRequestSeq;
    try {
        await ElMessageBox.confirm(
            `确定将 ${target.studentName} 的当前作品退回重交吗？原作品和成绩会保留用于审计。`,
            '退回重交', { type: 'warning', appendTo: dialogAppendTo() }
        );
        await returnClassroomTask({
            lessonId,
            questionId,
            studentId: target.studentId,
            entryYear: classInfo.entryYear,
            classCode,
            expectedScore: target.score,
            expectedAnswer: target.studentAnswer
        });
        if (selectedLessonId.value === lessonId && selectedQuestionId.value === questionId && selectedClassCode.value === classCode) {
            if (currentStudent.value?.answerId === target.answerId) currentStudent.value.taskState = 'RETURNED';
            const row = submissions.value.find(item => item.answerId === target.answerId);
            if (row) row.taskState = 'RETURNED';
        }
        ElMessage.success({ message: '已退回，等待学生重新提交', appendTo: dialogAppendTo() });
    } catch (error) {
        // Element Plus 取消确认使用 cancel/close，接口失败必须明确反馈给教师。
        if (error !== 'cancel' && error !== 'close') {
            ElMessage.error({ message: error?.msg || error?.message || '退回失败，请刷新后重试', appendTo: dialogAppendTo() });
        }
    } finally {
        submitting.value = false;
    }
}

function getPreviewStatusText(student) {
    if (!student?.submitted) return '';
    const primary = Array.isArray(student.attachments) && student.attachments.length ? student.attachments[0] : null;
    const status = effectivePreviewStatus(student);
    const errMsg = primary?.previewErrorMessage || primary?.normalizedErrorMessage || student.previewErrorMessage;
    if (status === 'success') return '可预览';
    if (status === 'pending') return '待转换';
    if (status === 'converting') return '转换中';
    if (status === 'failed') {
        if (isUnconvertibleError(errMsg)) return '文件无法转换';
        const retryCount = primary?.previewRetryCount ?? primary?.normalizedRetryCount ?? student.previewRetryCount ?? 0;
        return retryCount > 0 ? `转换失败，已重试${retryCount}次` : '转换失败';
    }
    return primary?.previewPath || student.previewPath ? '可预览' : '已提交';
}

function effectivePreviewStatus(student) {
    if (!student?.submitted) return '';
    const primary = Array.isArray(student.attachments) && student.attachments.length ? student.attachments[0] : null;
    if (primary) {
        if (primary.previewStatus === 'failed' || primary.normalizedStatus === 'failed') return 'failed';
        return primary.previewStatus || primary.normalizedStatus || student.previewStatus || '';
    }
    return student.previewStatus || '';
}

function getPreviewStatusClass(status) {
    if (status === 'success') return 'is-success';
    if (status === 'pending' || status === 'converting') return 'is-pending';
    if (status === 'failed') return 'is-failed';
    return '';
}

async function handleRetryFailedPreviews() {
    if (!canRetryFailedPreviews.value) return;

    try {
        await ElMessageBox.confirm(
            `当前班级有 ${failedSubmissionCount.value} 份失败或卡住的文件，确定重新转换吗？`,
            '重新转换确认',
            {
                type: 'warning',
                confirmButtonText: '开始重转',
                cancelButtonText: '取消',
                appendTo: dialogAppendTo()
            }
        );
    } catch {
        return;
    }

    retryLoading.value = true;
    try {
        const res = await retryFailedPreviews({
            lessonId: selectedLessonId.value,
            questionId: selectedQuestionId.value,
            classCode: selectedClassCode.value,
            entryYear: currentEntryYear.value
        });
        const data = res?.data || {};
        const matchedCount = data.matchedCount || 0;
        const triggeredCount = data.triggeredCount || 0;
        const skippedCount = data.skippedCount || 0;
        const skippedUnconvertibleCount = data.skippedUnconvertibleCount || 0;

        if (matchedCount === 0 && skippedUnconvertibleCount > 0) {
            ElMessage.warning(`当前班级有 ${skippedUnconvertibleCount} 份作品文件本身无法转换，请下载原文件或请学生重新导出`);
        } else if (matchedCount === 0) {
            ElMessage.info('当前班级暂无异常文件需要重转');
        } else {
            const unconvTip = skippedUnconvertibleCount > 0
                ? `；另有 ${skippedUnconvertibleCount} 份无法转换的异常文件已跳过`
                : '';
            ElMessage.success(`已触发 ${triggeredCount} 条重转任务，跳过 ${skippedCount} 条${unconvTip}`);
        }
        loadSubmissions();
    } catch (error) {
        ElMessage.error(error?.message || '重新转换失败，请稍后再试');
    } finally {
        retryLoading.value = false;
    }
}

// P6: 跳转到下一个已提交的学生 (P1: 优先跳转未批改)
async function nextSubmittedStudent() {
    // 1. 优先寻找尚未批改(分数为空)的已提交学生
    // 从当前位置向后找
    for (let i = currentIndex.value + 1; i < submissions.value.length; i++) {
        if (submissions.value[i].submitted && submissions.value[i].score == null) {
            selectStudent(submissions.value[i], i);
            autoFocusItem();
            return;
        }
    }
    // 从头向当前位置找
    for (let i = 0; i < currentIndex.value; i++) {
        if (submissions.value[i].submitted && submissions.value[i].score == null) {
            selectStudent(submissions.value[i], i);
            autoFocusItem();
            return;
        }
    }
    
    // 2. 如果都批改了，则寻找下一个已提交的学生(无论是否批改)
    for (let i = currentIndex.value + 1; i < submissions.value.length; i++) {
        if (submissions.value[i].submitted) {
            selectStudent(submissions.value[i], i);
            autoFocusItem();
            return;
        }
    }
    
    // 3. 当前操作题已批完：多操作题课程按课程内顺序提示切换到下一道操作题，避免教师漏批其他题
    if (questions.value.length > 1) {
        const currentIdx = questions.value.findIndex(q => q.questionId === selectedQuestionId.value);
        const nextQuestion = questions.value[(currentIdx + 1) % questions.value.length];
        if (nextQuestion) {
            try {
                await ElMessageBox.confirm(
                    '当前操作题已全部批改完成，课程还有其他操作题。是否切换到下一道操作题继续批改？',
                    '切换操作题',
                    { confirmButtonText: '切换下一题', cancelButtonText: '留在本题', type: 'info', appendTo: dialogAppendTo() }
                );
                selectedQuestionId.value = nextQuestion.questionId;
                onQuestionChange(nextQuestion.questionId);
                return;
            } catch {
                // 用户选择留在本题，不做切换
            }
        }
    }
    ElMessage.info('本题已批改完成，已到最后一位提交学生');
    // 如果是全屏状态，自动退出
    if (isFullscreen.value) {
        toggleFullscreen();
    }
}

function prevStudent() {
    if (submitting.value) return;
    if (currentIndex.value > 0) {
        selectStudent(submissions.value[currentIndex.value - 1], currentIndex.value - 1);
    }
}

function nextStudent() {
    if (submitting.value) return;
    if (currentIndex.value < submissions.value.length - 1) {
        selectStudent(submissions.value[currentIndex.value + 1], currentIndex.value + 1);
    } else {
        ElMessage.info('已经是最后一位了');
    }
}

// 原生全屏时只有全屏元素内部会被渲染，Element Plus 弹窗默认挂 body 会导致确认按钮看不见。
// 全屏时把弹窗挂到全屏元素内部；非全屏返回 undefined，保持默认挂 body 的原行为。
function dialogAppendTo() {
    return document.fullscreenElement || undefined;
}

// 全屏处理
function toggleFullscreen() {
    if (!document.fullscreenElement) {
        gradingPageRef.value.requestFullscreen();
        isFullscreen.value = true;
    } else {
        document.exitFullscreen();
        isFullscreen.value = false;
    }
}

function autoFocusItem() {
    if (useItemScoring.value && scoringItems.value.length > 0) {
        focusFirstItem();
    }
}

</script>

<style lang="scss" scoped>
.ai-key-field {
  width: 100%;
}

.ai-key-apply-link {
  margin-top: 8px;
  font-size: 13px;
}

.ai-price-note {
  width: 100%;
  padding: 10px 12px;
  color: #606266;
  line-height: 1.7;
  border-radius: 6px;
  background: #f5f7fa;

  small { color: #909399; }
}

.ai-price-empty { color: #909399; }

.ai-price-admin {
  margin-top: 4px;
  padding-top: 14px;
  border-top: 1px solid #ebeef5;

  :deep(.el-input-number) { width: 100%; }
}

.ai-price-admin-title {
  margin-bottom: 10px;
  color: #303133;
  font-weight: 600;

  small { margin-left: 8px; color: #909399; font-weight: normal; }
}

.ai-preflight-counts,
.ai-starter-note {
  color: #606266;
  line-height: 1.7;
}

.ai-scope-options {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
  margin: 16px 0;
}

.ai-reference-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 20px;
  padding: 14px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #fafafa;
}

.ai-reference-name {
  margin: 6px 0;
  color: #67c23a;
  word-break: break-all;

  &.is-missing { color: #f56c6c; }
}

.ai-starter-note { margin-top: 12px; font-size: 13px; }

.ai-detail-alert { margin-bottom: 16px; }

.ai-detail-summary {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin-bottom: 14px;

  > div {
    padding: 12px 8px;
    text-align: center;
    border: 1px solid #ebeef5;
    border-radius: 6px;
    background: #fafafa;
  }

  strong { display: block; color: #409eff; font-size: 20px; }
  span { color: #909399; font-size: 12px; }
}

.ai-usage-disclaimer {
  margin: -4px 0 12px;
  color: #909399;
  text-align: right;
  font-size: 12px;
}

.ai-current-stage {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 20px;
  margin: 14px 0 18px;
  padding: 12px;
  color: #303133;
  font-size: 13px;
  border-radius: 6px;
  background: #f4f7fb;

  span { color: #909399; }
}

.ai-detail-title { margin: 20px 0 10px; color: #303133; }

.ai-event-list {
  max-height: 280px;
  overflow: auto;
  border: 1px solid #ebeef5;
  border-radius: 6px;
}

.ai-event-item {
  display: grid;
  grid-template-columns: 145px 100px minmax(0, 1fr);
  align-items: center;
  gap: 8px;
  padding: 9px 10px;
  border-bottom: 1px solid #f0f2f5;
  color: #606266;
  font-size: 12px;

  &:last-child { border-bottom: 0; }
  &.is-error { background: #fef0f0; }
  &.is-warn { background: #fdf6ec; }
}

.ai-event-time { color: #909399; }
.ai-detail-privacy { color: #909399; font-size: 12px; line-height: 1.6; }

.grading-page {
  height: calc(100vh - 84px);
  display: flex;
  flex-direction: column;
  background-color: #f0f2f5;
  
  &.is-fullscreen {
     position: fixed;
     top: 0;
     left: 0;
     width: 100vw;
     height: 100vh;
     z-index: 9999;
     background: #fff;
     padding: 20px;
  }
}

.deadline-status-panel {
  width: 100%;
  margin-top: 12px;
  padding: 12px 0 0 12px;
  border-top: 1px solid #ebeef5;
  border-left: 5px solid #409eff;
  box-sizing: border-box;
}

.deadline-status-panel.is-overdue {
  border-left-color: #f56c6c;
  background: linear-gradient(90deg, #fef0f0 0, rgba(254, 240, 240, 0) 45%);
}

.deadline-status-panel.is-due_soon {
  border-left-color: #e6a23c;
}

.deadline-status-panel.is-reopened {
  border-left-color: #9b59b6;
}

.deadline-panel-head,
.deadline-summary,
.deadline-panel-bottom,
.deadline-panel-grid {
  display: flex;
  align-items: center;
  gap: 12px;
}

.deadline-panel-head {
  justify-content: space-between;
  margin-bottom: 6px;
  flex-wrap: wrap;
}

.current-question-progress {
  color: #909399;
  font-size: 12px;
}

.deadline-panel-grid {
  flex: 0 0 auto;
  flex-wrap: wrap;
  color: #606266;
  font-size: 13px;
  margin-top: 6px;
}

.deadline-panel-bottom {
  gap: 18px;
}

.deadline-progress {
  flex: 1;
  min-width: 180px;
  margin-top: 6px;
}

.grading-header {
  background: #fff;
  padding: 15px 20px;
  border-radius: 4px;
  margin-bottom: 10px;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  box-shadow: 0 1px 4px rgba(0,0,0,0.05);

  // 收起后只剩这一行，把「当前选的哪门课/哪个班/哪道题」留在原位，
  // 避免老师收起筛选后失去上下文。
  .header-collapse-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    min-width: 0;

    .collapse-summary {
      display: flex;
      align-items: center;
      gap: 10px;
      min-width: 0;
      font-size: 13px;
      color: #606266;
    }

    .collapse-title { font-weight: bold; color: #303133; }
    .collapse-class { color: #409EFF; }

    .collapse-question {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      max-width: 360px;
    }

    .collapse-hint {
      font-size: 13px;
      color: #303133;
      font-weight: bold;
    }

    .collapse-toggle { flex: none; }
  }

  .grading-toolbar {
    width: 100%;
    display: flex;
    flex-direction: column;
    align-items: stretch;
    gap: 10px;
  }

  .left-filters {
    width: 100%;
    min-width: 0;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px 10px;
  }

  .right-actions {
    width: 100%;
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-start;
    align-items: center;
    gap: 8px;
    padding-top: 2px;
    border-top: 1px solid #f0f2f5;
  }
  
  .filter-label {
    font-weight: bold;
    color: #606266;
    margin-right: 0;
  }
  
  .stats {
    display: inline-block;
    margin-right: 20px;
    color: #909399;
    .highlight {
      color: #67c23a;
      font-weight: bold;
      font-size: 18px;
    }
  }
}

.grading-main {
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 10px;
  overflow: hidden;
}

.student-list-panel {
  width: 250px;
  min-height: 0;
  background: #fff;
  border-radius: 4px;
  display: flex;
  flex-direction: column;
  box-shadow: 0 1px 4px rgba(0,0,0,0.05);
  
  .panel-title {
    padding: 15px;
    border-bottom: 1px solid #EBEEF5;
    font-weight: bold;
    background: #FAFAFA;
    display: flex;
    justify-content: space-between;
    align-items: center;
    
    .grading-stats {
       font-size: 13px;
       font-weight: normal;
       color: #909399;
       
       b {
          color: #67c23a;
          font-weight: bold;
       }
    }
  }
  
  .student-list-scroll {
    flex: 1;
    overflow-y: auto;
  }

  .submissions-load-failed {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 8px 12px;
    font-size: 12px;
    color: #E6A23C;
    background: #fdf6ec;
    border-bottom: 1px solid #faecd8;
  }
  
  .student-item {
    padding: 12px 15px;
    border-bottom: 1px solid #f5f7fa;
    cursor: pointer;
    display: flex;
    justify-content: space-between;
    align-items: center;
    transition: all 0.2s;
    
    &:hover {
      background: #f5f7fa;
    }
    
    &.active {
      background: #ecf5ff;
      border-left: 3px solid #409EFF;
      
      .s-name { color: #409EFF; font-weight: bold; }
    }
    
    .s-info {
       .s-name { font-size: 14px; color: #303133; }
       .s-remark { font-size: 11px; color: #E6A23C; margin-top: 2px; }
       .s-no { font-size: 12px; color: #909399; }
       .s-preview-status {
          font-size: 11px;
          margin-top: 4px;
          color: #909399;

          &.is-success {
             color: #67c23a;
          }

          &.is-pending {
             color: #409eff;
          }

          &.is-failed {
             color: #e6a23c;
          }
       }
    }
    
    .s-status {
       font-size: 14px;
       font-weight: bold;
       color: #67c23a;
       &.ungrad {
          color: #909399;
          font-weight: normal;
          font-size: 12px;
       }
       &.task-state-entered { color: #409eff; }
       &.task-state-working { color: #e6a23c; }
       &.task-state-returned { color: #f56c6c; }
    }
    
    // P5: 未提交学生灰显样式
    &.not-submitted {
       background: #f9f9fa;
       cursor: not-allowed;
       opacity: 0.7;
       
       &:hover {
          background: #f9f9fa;
       }
       
       .s-name { color: #909399 !important; }
       .s-status { color: #c0c4cc; font-weight: normal; }
    }
  }
}

.preview-panel {
  flex: 1;
  min-width: 0;
  min-height: 0;
  background: #fff;
  border-radius: 4px;
  display: flex;
  flex-direction: column;
  box-shadow: 0 1px 4px rgba(0,0,0,0.05);
  
  .preview-content {
     flex: 1;
     min-height: 0;
     display: flex;
     flex-direction: column;
     overflow: hidden;
  }

  // 工具栏不能被长页图挤小，否则滚动区底部会超出工作区并被裁掉。
  .preview-header, .attachment-tabs, .page-view-switch {
     flex-shrink: 0;
  }
  
  .preview-header {
     padding: 10px 15px;
     background: #FAFAFA;
     border-bottom: 1px solid #EBEEF5;
     display: flex;
     justify-content: space-between;
     align-items: center;
     
     .header-info {
        display: flex;
        flex-direction: column;
        gap: 4px;
     }
     .student-label {
        font-weight: bold;
        font-size: 14px;
        color: #303133;
     }
     .file-name {
        font-size: 12px;
        color: #909399;
        font-weight: normal;
     }
     
     .download-link {
        color: #409EFF;
        text-decoration: none;
        font-size: 13px;
        &:hover { text-decoration: underline; }
     }
  }
  
  .pdf-frame {
     flex: 1;
     width: 100%;
     height: 0; /* flex grow will handle height */
  }

  .image-frame {
     flex: 1;
     width: 100%;
     height: 0;
     object-fit: contain;
     background: #f5f7fa;
  }

  .normalized-page-strip {
     flex: 1;
     min-height: 0;
     overflow: auto;
     padding: 14px;
     background: #e9edf2;
  }

  .normalized-page {
     display: block;
     max-width: 100%;
     margin: 0 auto 14px;
     background: #fff;
     box-shadow: 0 2px 10px rgba(0, 0, 0, 0.16);
  }

  .attachment-tabs {
     display: flex;
     flex-wrap: wrap;
     gap: 6px;
     padding: 8px 12px;
     border-bottom: 1px solid #ebeef5;
     background: #fff;
  }

  .page-view-switch {
     display: flex;
     align-items: center;
     gap: 10px;
     padding: 6px 12px;
     border-bottom: 1px solid #ebeef5;
     background: #fff;
  }

  .page-view-hint {
     font-size: 12px;
     color: #909399;
  }
}

.scoring-panel {
  width: 300px;
  flex-shrink: 0;
  box-sizing: border-box;
  min-height: 0;
  overflow-y: auto;
  background: #fff;
  border-radius: 4px;
  box-shadow: 0 1px 4px rgba(0,0,0,0.05);
  padding: 20px;
  
  .card-title {
    font-size: 18px;
    font-weight: bold;
    margin-bottom: 20px;
    padding-left: 10px;
    border-left: 4px solid #409EFF;
  }
  
  .question-info {
     margin-bottom: 16px;
     background: #f4f4f5;
     padding: 15px;
     border-radius: 4px;
     
     .q-score {
        font-size: 16px;
        color: #606266;
     }
  }

  .ai-suggestion-card {
     margin-bottom: 16px;
     padding: 12px;
     border: 1px solid #b3e19d;
     border-radius: 6px;
     background: #f0f9eb;

     .ai-suggestion-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
     .ai-summary { margin: 8px 0; color: #606266; line-height: 1.5; font-size: 13px; }
     .ai-item-details { margin: 8px 0; border-top: 1px dashed #b3e19d; }
     .ai-item-detail {
        display: grid;
        grid-template-columns: minmax(0, 1fr) auto;
        gap: 4px 8px;
        padding: 7px 0;
        border-bottom: 1px dashed #d9ecff;

        small { grid-column: 1 / -1; color: #606266; line-height: 1.4; }
     }
     .ai-confidence { margin: 6px 0 10px; color: #909399; font-size: 12px; }
  }
  
  // 打分区与上方信息卡左对齐，块间距统一为 16px，避免控件居中后与卡片边缘错位
  .score-input-area {
     margin-bottom: 16px;
  }
  
  .score-input-head {
     display: flex;
     align-items: center;
     justify-content: space-between;
     gap: 8px;
     margin-bottom: 10px;
     
     .input-label {
        font-size: 16px;
        font-weight: 600;
        color: #303133;
     }
  }
  
  // 输入框撑满面板，右侧增减按钮保留，教师可直接输入 0 分，无需额外的清零按钮
  .score-input-number {
     width: 100%;
  }
  
  .submit-btn {
     width: 100%;
     margin-bottom: 20px;
  }
  
  .nav-actions {
     display: flex;
     justify-content: space-between;
     button { flex: 1; margin: 0 5px; }
  }
  
  // 主设置：整题给分或按评分项给分，撑满面板宽度
  .scoring-mode-switch {
     margin-bottom: 16px;
  }
  
  // 输入方式只是个人习惯，用小号分段弱化，与“得分”标题同一行
  .input-mode-switch {
     flex-shrink: 0;
  }
  
  // 分项评分区域
  .item-scoring-area {
     margin-bottom: 16px;
     
     .item-row {
        display: flex;
           flex-direction: column;
        align-items: flex-start;
        padding: 10px 0;
        border-bottom: 1px dashed #ebeef5;
        
        .item-name {
           font-size: 14px;
           color: #303133;
        }
        .item-input {
           display: flex;
           width: 100%;
           flex-wrap: wrap;
           align-items: center;
           gap: 5px;
           
           .item-max {
              font-size: 12px;
              color: #909399;
           }
        }
     }
     
     .item-total {
        margin-top: 15px;
        font-size: 16px;
        color: #409EFF;
        
        strong {
           font-size: 22px;
           font-weight: bold;
        }
     }
  }
  
  // 班级选项样式
  .class-option {
    display: flex;
    justify-content: space-between;
    align-items: center;
    width: 100%;
    
    .ungraded-badge {
      background: #F56C6C;
      color: #fff;
      padding: 2px 6px;
      border-radius: 10px;
      font-size: 11px;
      margin-left: 8px;
    }
    
    .graded-badge {
      color: #67C23A;
      font-weight: bold;
      margin-left: 8px;
    }
    
    .no-submit-badge {
      color: #909399;
      font-size: 12px;
      margin-left: 8px;
    }
  }
}

.s-ai {
  margin-top: 3px;
  color: #67c23a;
  font-size: 11px;
  white-space: nowrap;
}

.star-rating-helper {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  margin-top: 10px;
  padding: 10px 12px;
  background: #f5f7fa;
  border-radius: 6px;

  .star-hint {
    font-size: 12px;
    color: #909399;
  }
}

.star-rating-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
}

// 五星模式下保留低对比度的“清空”，避免像原“0 分/清零”那样被误触
.star-clear-btn {
  font-size: 12px;
  color: #909399;
}

.item-star-rate {
  flex: 0 0 100%;
  margin-right: 6px;
}

// 悬浮星标会放大，但命中区域必须保持固定，避免第五颗星在边界反复触发进出。
.star-rating-helper :deep(.el-rate), .item-star-rate {
  white-space: nowrap;
}
.star-rating-helper :deep(.el-rate__icon), .item-star-rate :deep(.el-rate__icon) {
  transform: none;
  transition: none;
}

.shortcut-tip-badge {
  position: fixed;
  bottom: 16px;
  right: 24px;
  background: rgba(48, 49, 51, 0.85);
  color: #fff;
  padding: 6px 14px;
  border-radius: 20px;
  font-size: 12px;
  display: flex;
  align-items: center;
  gap: 6px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.18);
  backdrop-filter: blur(4px);
  z-index: 99;
  user-select: none;
  transition: opacity 0.2s, transform 0.2s;
  opacity: 0.85;

  &:hover {
    opacity: 1;
    transform: translateY(-2px);
  }
}
.python-system-card {
  margin: 12px 0;
  padding: 12px;
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
}
.python-system-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  color: #303133;
  font-size: 14px;
}
.python-system-score {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin-top: 8px;
  color: #606266;
}
.python-system-score .score-num {
  color: #303133;
  font-size: 24px;
  line-height: 1;
}
.python-system-meta,
.python-system-message {
  margin-top: 6px;
  color: #606266;
  font-size: 12px;
}
.python-system-message { color: #909399; }

/* 窄屏改为纵向工作流：先选学生、再看作品、最后打分。
   三栏并排会把代码和评分压成不可操作的窄条，页面本身允许纵向滚动。 */
@media (max-width: 900px) {
  .grading-page {
    height: auto;
    min-height: calc(100vh - 84px);
  }

  .grading-header {
    padding: 12px;
    margin-bottom: 8px;
  }

  .grading-header .header-collapse-bar {
    align-items: flex-start;
  }

  .grading-header .header-collapse-bar .collapse-summary {
    flex-wrap: wrap;
    gap: 4px 8px;
  }

  .grading-header .header-collapse-bar .collapse-question {
    max-width: 100%;
    white-space: normal;
  }

  .grading-header .left-filters > .el-select,
  .grading-header .single-question-name {
    width: 100% !important;
    max-width: 100%;
  }

  .grading-header .filter-label {
    flex: 0 0 100%;
  }

  .deadline-status-panel {
    padding-right: 12px;
  }

  .deadline-panel-head,
  .deadline-summary {
    align-items: flex-start;
    flex-direction: column;
  }

  .deadline-summary {
    flex-wrap: wrap;
    gap: 4px;
  }

  .deadline-panel-bottom {
    align-items: stretch;
    flex-direction: column;
  }

  .deadline-progress {
    min-width: 0;
    width: 100%;
  }

  .grading-main {
    flex-direction: column;
    gap: 8px;
    overflow: visible;
  }

  .student-list-panel {
    width: 100%;
    height: 220px;
    flex: none;
  }

  .student-list-panel .panel-title {
    align-items: flex-start;
    flex-wrap: wrap;
    gap: 4px 8px;
    padding: 10px 12px;
  }

  .student-list-panel .panel-title .grading-stats {
    font-size: 12px;
    line-height: 1.5;
  }

  .preview-panel {
    width: 100%;
    min-height: 520px;
    flex: none;
  }

  .scoring-panel {
    width: 100%;
    flex: none;
    overflow: visible;
    padding: 14px;
  }

  .shortcut-tip-badge {
    display: none;
  }
}
</style>

<style scoped>
.duplicate-alert-panel {
  margin: 10px 0 12px;
  padding: 12px 14px;
  border: 1px solid #f3d19e;
  border-radius: 8px;
  background: #fdf6ec;
}
.duplicate-alert-title {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 8px 14px;
  margin-bottom: 8px;
  color: #7c4a03;
  font-size: 13px;
}
.duplicate-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-top: 1px dashed #f0d5ad;
}
.duplicate-summary {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  min-width: 0;
}
.duplicate-file {
  color: #606266;
  font-size: 13px;
  word-break: break-all;
}
.duplicate-students {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 2px 6px;
}
.duplicate-load-alert {
  margin: 0 0 10px;
}
</style>
