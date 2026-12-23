
<template>
  <div class="student-dashboard">
    <!-- 顶部导航栏 -->
    <header class="dashboard-header">
      <div class="dashboard-header__inner">
        <div class="header-left">
          <PlatformLogo
            :src="studentLogo"
            class="logo"
            data-brand-logo-target
            alt="信息科技学业测评平台 Logo"
          />
          <span class="platform-name">智慧课堂 - 学生端</span>
          <StudentSpaceSwitch v-if="showHeaderNav" space="regular" />
          <div v-if="showHeaderNav && hasGuideSheet" class="view-toggle" role="tablist" aria-label="课程内容切换">
            <el-button
              size="small"
              :type="activeLearningMode === 'daily' ? 'primary' : 'default'"
              :plain="activeLearningMode !== 'daily'"
              @click="switchToDailyCourse"
            >日常课程题目</el-button>
            <el-button
              size="small"
              :type="activeLearningMode === 'guide' ? 'primary' : 'default'"
              :plain="activeLearningMode !== 'guide'"
              @click="switchToGuideSheet"
            >电子导学单</el-button>
          </div>
        </div>
        <div class="header-right">
          <div class="header-actions">
            <template v-if="showHeaderNav">
              <el-button
                v-if="iotEnabled"
                type="success"
                link
                icon="Cpu"
                @click="$router.push({ path: '/student/iot', query: { lessonId } })"
                >物联实验</el-button
              >
              <el-button
                v-if="hasTextbook"
                type="primary"
                link
                icon="Reading"
                @click="openTextbook"
                >电子教材</el-button
              >
              <CompanionClassEntry
                v-if="!loading && !companionExamBlocked && !accessCheckFailed && activeLearningMode === 'daily' && hasLesson && hasTextbook && lessonId"
                scene="student"
                :lesson-id="lessonId"
              />
              <el-button
                type="warning"
                link
                icon="Cpu"
                @click="$router.push('/student/python-practice')"
                >Python 练习</el-button
              >
              <el-button
                type="info"
                link
                icon="Link"
                @click="studentToolVisible = true"
                >学生实验工具</el-button
              >
              <el-button
                type="primary"
                link
                icon="Timer"
                @click="handleCommand('history')"
                >历史成绩</el-button
              >
              <el-button type="primary" link @click="feedbackVisible = true">我的作答与反馈</el-button>
            </template>
            <student-seat-helper />
            <el-button
              v-if="showHeaderNav"
              type="danger"
              link
              icon="Edit"
              @click="handleCommand('wrong_book')"
              >我的错题</el-button
            >
          </div>
          <el-divider direction="vertical" class="header-divider" />
          <div v-if="!showHeaderNav" class="locked-user-bar">
            <div class="user-info is-locked">
              <el-avatar :size="36" shape="circle" icon="UserFilled" />
              <span class="user-name">{{
                studentInfo.studentName || userStore.nickName || "同学"
              }}</span>
            </div>
            <el-button type="danger" plain size="small" class="locked-logout-btn" @click="handleLockedLogout">退出登录</el-button>
          </div>
          <el-dropdown v-else trigger="click" @command="handleCommand">
            <div class="user-info">
              <el-avatar :size="36" shape="circle" icon="UserFilled" />
              <span class="user-name">{{
                studentInfo.studentName || "同学"
              }}</span>
              <el-icon><CaretBottom /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="!userStore.passwordChangeLocked && !seatGuardBlocked" command="password">修改密码</el-dropdown-item>
                <el-dropdown-item divided command="logout"
                  >退出登录</el-dropdown-item
                >
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
    </header>

    <!-- 学生实验工具面板：先本节课，后常驻；点击新标签页打开 -->
    <el-dialog
      v-model="studentToolVisible"
      title="学生实验工具"
      width="560px"
      append-to-body
      destroy-on-close
      class="student-tool-dialog"
    >
      <div v-if="!hasToolList" class="student-tool-empty">
        <el-empty description="当前没有可用的实验工具" :image-size="80" />
      </div>
      <template v-else>
        <div v-if="lessonTools.length" class="tool-group">
          <div class="tool-group-title">
            <el-icon><Collection /></el-icon> 本节课工具
          </div>
          <div class="tool-grid">
            <div v-for="tool in lessonTools" :key="'l' + tool.toolId" class="tool-item">
              <el-link type="primary" :href="lessonToolHref(tool.toolUrl)" :disabled="!lessonToolHref(tool.toolUrl)" target="_blank" rel="noopener noreferrer">
                <el-icon><Link /></el-icon>{{ tool.toolName || '未命名工具' }}
              </el-link>
              <span v-if="!lessonToolHref(tool.toolUrl)" style="color: var(--el-text-color-secondary); font-size: 12px">网址待完善，请联系老师</span>
            </div>
          </div>
        </div>
        <div v-if="residentTools.length" class="tool-group">
          <div class="tool-group-title">
            <el-icon><Star /></el-icon> 常驻工具
          </div>
          <div class="tool-grid">
            <div v-for="tool in residentTools" :key="'r' + tool.toolId" class="tool-item">
              <el-link type="primary" :href="tool.toolUrl" target="_blank" rel="noopener noreferrer">
                <el-icon><Link /></el-icon>{{ tool.toolName }}
              </el-link>
            </div>
          </div>
        </div>
      </template>
    </el-dialog>

    <!-- 加载中 -->
    <div v-if="loading && activeLearningMode === 'daily'" class="loading-container">
      <el-icon class="is-loading"><Loading /></el-icon>
      <p>正在加载课程内容...</p>
    </div>

    <el-result
      v-else-if="accessCheckFailed"
      icon="warning"
      title="暂时无法进入课程"
      sub-title="系统未能确认区域抽测状态，请检查网络后重试。为保证抽测优先级，当前不会加载日常课程。"
      class="access-error-state"
    >
      <template #extra>
        <el-button type="primary" :loading="loading" @click="fetchData">重新检查</el-button>
      </template>
    </el-result>

    <el-result
      v-else-if="seatGuardBlocked"
      icon="warning"
      title="当前账号与本节课确认的机位不一致"
      :sub-title="seatGuard.message || '本节课已开启机位保护。请使用本人账号和已确认的电脑，或联系任课教师。'"
      class="seat-guard-blocked"
    >
      <template #extra>
        <div class="seat-guard-compare">
          <span>当前电脑：{{ currentGuardSeatLabel }}</span>
          <span>本节授权：{{ authorizedGuardSeatLabel }}</span>
          <span v-if="seatGuard.currentLocalIp">内网 IP：{{ seatGuard.currentLocalIp }}</span>
        </div>
        <el-alert
          v-if="seatGuard.pendingRequest"
          type="info"
          :closable="false"
          show-icon
          :title="`换机申请已提交（${seatGuard.pendingRequest.seatName || '当前电脑'}），请等待任课教师确认`"
        />
        <template v-else>
          <el-input
            v-model="seatSwitchReason"
            maxlength="120"
            clearable
            placeholder="可填写换机原因，例如：原电脑黑屏（选填）"
            class="seat-switch-reason"
          />
          <el-button type="primary" :loading="seatSwitchSubmitting" @click="handleSeatSwitchRequest">
            向任课教师申请换机
          </el-button>
        </template>
        <div class="seat-guard-actions">
          <el-button @click="fetchData()">重新检查</el-button>
          <el-button @click="handleLockedLogout">退出登录</el-button>
        </div>
      </template>
    </el-result>

    <!-- 主内容区 -->
    <main v-else v-show="activeLearningMode === 'daily'" class="main-content">
      <returned-practical-tasks :tasks="returnedTasks.filter(task => task.lessonId === lessonId)" @open-flowchart="openReturnedFlowchart"
        @submitted="handleReturnedSubmission" />
      <!-- 课程信息Banner -->
      <div class="lesson-banner" v-if="hasLesson">
        <div class="banner-content">
          <div class="banner-left">
            <h1>{{ lessonTitle }}</h1>
            <p>
              <el-tag type="info" effect="dark">{{
                studentInfo.deptName
              }}</el-tag>
              <el-tag type="success" effect="dark"
                >{{ studentClassLabel }}</el-tag
              >
              <el-tag type="warning" effect="dark">{{
                studentInfo.studentName || "同学"
              }}</el-tag>
            </p>
          </div>
          <div class="banner-right">
            <div class="course-score-box">
              <div class="score-label">课程总分</div>
              <div class="score-value total score-num">{{ courseTotalScore }}</div>
            </div>
            <div class="score-divider"></div>
            <div class="course-score-box">
              <div class="score-label">我的得分</div>
              <div
                class="score-value my score-num"
                :class="{ pending: courseMyScore === null }"
              >
                {{ courseMyScore !== null ? courseMyScore : "待完成" }}
              </div>
            </div>
            <div class="score-rule-note" title="理论题提交后锁定，老师安排重做后按新提交计分；打字题与编程题取历史最高分；文件作品按当前版本计分">计分规则：理论按本次提交 · 打字编程取最高 · 文件计当前版本</div>
          </div>
        </div>
      </div>

      <!-- 无课程提示 -->
      <el-empty v-if="!hasLesson" description="暂无课程，请休息一下吧~" />

      <!-- 课堂考勤：展示课程名、签到状态、教师说明；不计作业分 -->
      <div v-else-if="lessonMode === 'attendance'" class="task-container attendance-panel">
        <el-card shadow="never" class="attendance-card">
          <div class="attendance-header">
            <el-tag type="warning" effect="dark">课堂考勤</el-tag>
            <h2 class="attendance-title">{{ lessonTitle }}</h2>
          </div>
          <p v-if="teacherNote" class="attendance-note">{{ teacherNote }}</p>
          <p v-else class="attendance-note muted">教师暂无额外说明，请完成签到即可。</p>
          <div class="attendance-status">
            <template v-if="checkedIn">
              <el-result icon="success" title="已签到" :sub-title="checkinTimeText">
              </el-result>
            </template>
            <template v-else>
              <el-button type="primary" size="large" :loading="checkinLoading" @click="handleStudentCheckin">
                立即签到
              </el-button>
              <p class="attendance-hint">签到不计作业分，不计入作业均分。</p>
            </template>
          </div>
        </el-card>
      </div>

      <div v-else class="task-container">
        <!-- 题目未开放提示：课程有题但老师未在课堂开启 -->
        <el-alert v-if="!theoryOpen && hasTheory && !practicalOpen && hasPractical" type="info" :closable="false" show-icon class="gate-tip"
          title="本课理论测试题与操作题暂未开放，请等老师在课堂开启后作答" />
        <el-alert v-else-if="!theoryOpen && hasTheory" type="info" :closable="false" show-icon class="gate-tip"
          title="本课理论测试题暂未开放，请等老师在课堂开启后作答" />
        <el-alert v-else-if="!practicalOpen && hasPractical" type="info" :closable="false" show-icon class="gate-tip"
          title="本课操作题暂未开放，请等老师在课堂开启后作答" />
        <el-card v-if="collaborationRooms.length" shadow="never" class="collaboration-card">
          <template #header><div class="card-header"><span>在线协作</span><el-tag type="success">{{ collaborationRooms.length === 1 && collaborationRooms[0].groupRoom ? '本组房间' : '我的协作' }}</el-tag></div></template>
          <div v-for="room in collaborationRooms" :key="room.roomId" class="collaboration-room-row">
            <div><strong>{{ room.roomTitle }}</strong><span class="collaboration-meta">{{ room.fileName }} · 第 {{ room.version }} 版</span><el-tag v-if="room.groupRoom" size="small" type="info" style="margin-left: 6px">本组</el-tag><el-tag v-else size="small" type="success" style="margin-left: 6px">全班</el-tag></div>
            <el-button type="primary" @click="openCollaboration(room)">进入房间</el-button>
          </div>
        </el-card>
        <!-- 空状态提示 -->
        <el-empty 
          v-if="typingQuestions.length === 0 && theoryQuestions.length === 0 && practicalQuestions.length === 0"
          description="本课程暂无练习题目" 
        />
        <!-- 1. 打字练习区域 -->
        <div v-if="typingQuestions.length > 0" class="section-block">
          <div class="section-title">
            <el-icon><Monitor /></el-icon> 打字练习
            <span class="section-score-info">
              总分: <span class="score-num">{{ typingTotalScore }}</span>分
              <template v-if="typingMyScore !== null">
                | 得分:
                <span class="section-score-value score-num">{{ typingMyScore }}分</span>
              </template>
            </span>
          </div>

          <div
            v-for="q in typingQuestions"
            :key="q.questionId"
            class="typing-panel"
          >
            <!-- 左侧数据栏 -->
            <div class="typing-stats">
              <div class="typing-stats-caption">练习统计</div>

              <div class="stat-item time">
                <label>剩余时间</label>
                <span
                  :class="{
                    warning: typingStates[q.questionId]?.timeLeft < 60,
                  }"
                >
                  {{ formatTime(typingStates[q.questionId]?.timeLeft || 0) }}
                </span>
              </div>
              <div class="stat-item">
                <label>总字数</label>
                <span>{{ q.wordCount || q.questionContent?.length || 0 }}</span>
              </div>
              <div class="stat-item">
                <label>完成字数</label>
                <span>{{
                  typingStates[q.questionId]?.completedCount || 0
                }}</span>
              </div>
              <div class="stat-item">
                <label>错误字数</label>
                <span class="error-text">{{
                  typingStates[q.questionId]?.errorCount || 0
                }}</span>
              </div>
              <div class="stat-item">
                <label>正确字数</label>
                <span class="success-text">{{
                  typingStates[q.questionId]?.correctCount || 0
                }}</span>
              </div>
              <div class="stat-item">
                <label>正确率</label>
                <span>{{ typingStates[q.questionId]?.accuracy || 100 }}%</span>
              </div>
              <div class="stat-item highlight">
                <label>打字速度</label>
                <span>{{ typingStates[q.questionId]?.speed || 0 }} 字/分</span>
              </div>
              <div class="stat-item">
                <label>完成率</label>
                <span>{{ typingStates[q.questionId]?.progress || 0 }}%</span>
              </div>

              <div v-if="typingStates[q.questionId]?.bestScore != null" class="typing-best-note">
                本轮最高：{{ typingStates[q.questionId].bestScore }}分
                <span v-if="typingStates[q.questionId].bestSpeed != null">
                  · 对应速度 {{ typingStates[q.questionId].bestSpeed }}字/分
                  · 正确率 {{ typingStates[q.questionId].bestAccuracy }}%
                  · 完成率 {{ typingStates[q.questionId].bestCompletion }}%
                </span>
              </div>
              <div
                v-if="typingStates[q.questionId]?.history"
                class="typing-history-note"
                :class="{
                  'is-baseline': typingStates[q.questionId].history.isBaseline,
                  'is-faster': !typingStates[q.questionId].history.isBaseline && typingStates[q.questionId].history.speedDelta > 0,
                  'is-slower': !typingStates[q.questionId].history.isBaseline && typingStates[q.questionId].history.speedDelta < 0
                }"
              >
                <template v-if="typingStates[q.questionId].history.isBaseline">
                  已建立个人基准：本次 {{ typingStates[q.questionId].history.currentSpeed }} 字/分，下次打字会自动对比。
                </template>
                <template v-else>
                  本次 {{ typingStates[q.questionId].history.currentSpeed }} 字/分
                  vs 历史最高 {{ typingStates[q.questionId].history.historicalBestSpeed }} 字/分
                  · {{ typingStates[q.questionId].history.speedDelta > 0
                    ? `更快 ${typingStates[q.questionId].history.speedDelta} 字/分`
                    : typingStates[q.questionId].history.speedDelta < 0
                      ? `慢 ${Math.abs(typingStates[q.questionId].history.speedDelta)} 字/分`
                      : '与历史最高持平' }}
                </template>
              </div>
              <div class="action-buttons">
              <!-- 开始/重新打字按钮 -->
                <el-button
                  v-if="!typingStates[q.questionId]?.started"
                  type="success"
                  class="action-btn"
                  @click="startTypingPractice(q.questionId)"
                >
                  开始练习
                </el-button>

                <el-button
                  v-else-if="typingStates[q.questionId]?.submitted"
                  type="warning"
                  class="action-btn"
                  @click="restartTyping(q.questionId)"
                >
                  重新打字
                </el-button>

                <!-- 提交按钮 -->
                <el-button
                  type="primary"
                  class="action-btn"
                  @click="submitTyping(q)"
                  :disabled="
                    !typingStates[q.questionId]?.started ||
                    typingStates[q.questionId]?.submitted ||
                    typingStates[q.questionId]?.submitting
                  "
                >
                  {{ typingStates[q.questionId]?.submitting ? "提交中..." : "提交打字成绩" }}
                </el-button>
              </div>

              <!-- 打字实时榜：放在提交按钮下方，随统计栏一起排版，不遮挡任何按钮或其他页面 -->
              <typing-rank-board
                v-if="typingRankEnabled"
                :lesson-id="lessonId"
                :question-id="q.questionId"
                :answer="answers[q.questionId] || ''"
                :running="Boolean(typingStates[q.questionId]?.started && !typingStates[q.questionId]?.submitted && !typingStates[q.questionId]?.pendingSubmit)"
                :report-ready="Boolean(typingRankReady[q.questionId])"
                :refresh-token="typingRankRefreshTokens[q.questionId] || 0"
              />
            </div>

            <!-- 右侧练习区 -->
            <div class="typing-area">
              <!-- 未开始提示 -->
              <div
                class="typing-status-bar"
                v-if="!typingStates[q.questionId]?.started"
              >
                <el-alert
                  title="请点击左侧「开始练习」按钮开始计时"
                  type="info"
                  :closable="false"
                  center
                  show-icon
                />
              </div>

              <!-- 掉线或到时恢复后的只读待补交提示 -->
              <div
                class="typing-status-bar"
                v-else-if="typingStates[q.questionId]?.pendingSubmit"
              >
                <el-alert
                  :title="`已恢复上次未提交的打字内容（共 ${(answers[q.questionId] || '').length} 字），请直接点击左侧「提交打字成绩」完成提交`"
                  type="warning"
                  :closable="false"
                  center
                  show-icon
                />
              </div>

              <!-- 已提交提示 -->
              <div
                class="typing-status-bar"
                v-else-if="typingStates[q.questionId]?.submitted"
              >
                <el-alert
                  :title="`成绩已提交！本轮最高: ${
                    typingStates[q.questionId]?.myScore || 0
                  }分`"
                  type="success"
                  :closable="false"
                  center
                  show-icon
                />
              </div>

              <!-- 原文展示区 -->
              <div class="original-text-box">
                <div class="box-label">
                  <span>文章段落：</span>
                  <button
                    type="button"
                    class="pinyin-toggle"
                    :aria-expanded="typingPinyin.isVisible(q.questionId) ? 'true' : 'false'"
                    :aria-controls="`typing-original-${q.questionId}`"
                    @mousedown.prevent
                    @click="typingPinyin.toggle(q)"
                  >
                    {{ typingPinyin.isVisible(q.questionId) ? "隐藏拼音" : "显示拼音" }}
                  </button>
                </div>
                <div
                  v-if="typingPinyin.isVisible(q.questionId) && typingPinyin.statusOf(q.questionId) === 'loading'"
                  class="pinyin-hint"
                  role="status"
                >
                  正在生成拼音…
                </div>
                <div
                  v-else-if="typingPinyin.isVisible(q.questionId) && typingPinyin.statusOf(q.questionId) === 'error'"
                  class="pinyin-hint pinyin-hint--error"
                  role="status"
                >
                  拼音暂时无法显示，原文可以继续练习。
                  <button
                    type="button"
                    class="pinyin-retry"
                    @mousedown.prevent
                    @click="typingPinyin.retry(q)"
                  >重试</button>
                </div>
                <div
                  :id="`typing-original-${q.questionId}`"
                  class="text-content"
                  @copy.prevent
                  @paste.prevent
                  @cut.prevent
                  @dragstart.prevent
                  @contextmenu.prevent
                >
                  <template v-if="typingPinyin.segmentsFor(q).length">
                    <template
                      v-for="(segment, segmentIndex) in typingPinyin.segmentsFor(q)"
                      :key="`${q.questionId}-${segmentIndex}`"
                    >
                      <ruby
                        v-if="segment.hasPinyin"
                        class="typing-ruby"
                        :class="getCharClass(q.questionId, segment.start)"
                      >
                        <span class="typing-ruby-base">{{ segment.origin }}</span>
                        <rt>{{ segment.pinyin }}</rt>
                      </ruby>
                      <template v-else>
                        <span
                          v-for="(char, charIndex) in segment.origin"
                          :key="`${segmentIndex}-${charIndex}`"
                          :class="getCharClass(q.questionId, segment.start + charIndex)"
                        >{{ char }}</span>
                      </template>
                    </template>
                  </template>
                  <template v-else>
                    <span
                      v-for="(char, idx) in q.questionContent || ''"
                      :key="idx"
                      :class="getCharClass(q.questionId, idx)"
                      >{{ char }}</span
                    >
                  </template>
                </div>
              </div>

              <!-- 输入框 -->
              <div class="input-box">
                <label>输入框：</label>
                <el-input
                  :ref="
                    (el) => {
                      if (el) inputRefs[q.questionId] = el;
                    }
                  "
                  v-model="answers[q.questionId]"
                  type="textarea"
                  :rows="6"
                  placeholder="在此输入上方文字...（禁止复制粘贴）"
                  resize="none"
                  class="typing-input"
                  @input="handleTypingInput(q.questionId, $event)"
                  @paste.prevent="handlePasteBlock"
                  @copy.prevent
                  @cut.prevent
                  @contextmenu.prevent
                  :disabled="
                    !typingStates[q.questionId]?.started ||
                    typingStates[q.questionId]?.submitted ||
                    typingStates[q.questionId]?.pendingSubmit
                  "
                />
              </div>
            </div>
          </div>
        </div>

        <!-- 2. 理论测试区域 -->
        <div v-if="theoryQuestions.length > 0" class="section-block">
          <div class="section-title">
            <el-icon><EditPen /></el-icon> 理论测试
            <span class="section-score-info">
              总分: <span class="score-num">{{ theoryTotalScore }}</span>分
              <template v-if="theorySubmitted">
                | 得分:
                <span class="section-score-value score-num">{{ theoryScore }}分</span>
              </template>
              <el-tag v-else-if="theoryRevision > 0" type="warning" size="small">待重做</el-tag>
            </span>
          </div>
          <div class="theory-grid">
            <template v-for="block in theoryDisplayBlocks" :key="block.key">
              <div v-if="block.isContext" class="context-group-card">
                <div class="context-group-header">
                  <el-tag type="primary" effect="plain" size="small">共用情境材料</el-tag>
                  <strong v-if="block.contextTitle" class="context-group-title">{{ block.contextTitle }}</strong>
                </div>
                <div v-if="block.contextContent" class="context-group-content">{{ block.contextContent }}</div>
                <QuestionMedia
                  v-if="block.contextMedia?.stem?.length"
                  :question="{ questionId: block.items[0].question.questionId, media: block.contextMedia }"
                  :context="{ lessonId }"
                />
                <div class="context-group-questions">
                  <el-card
                    v-for="item in block.items"
                    :key="item.question.questionId"
                    class="theory-card"
                    shadow="hover"
                  >
                    <template #header>
                      <div class="card-header">
                        <span class="badge">{{ getQuestionTypeLabel(item.question.questionType) }}</span>
                        <span class="header-right-info">
                          <template v-if="theorySubmitted && item.question.answer">
                            <span v-if="isQuestionAnswerCorrect(item.question, answers[item.question.questionId])" class="result-tag correct">
                              <el-icon><Check /></el-icon> 正确
                            </span>
                            <span v-else class="result-tag wrong">
                              <el-icon><Close /></el-icon> 错误
                            </span>
                          </template>
                          <span class="score">{{ item.question.questionScore }}分</span>
                        </span>
                      </div>
                    </template>
                    <div class="question-stem">
                      {{ item.index + 1 }}. {{ item.question.questionContent }}
                    </div>
                    <QuestionMedia :question="item.question" :context="{ lessonId }" />
                    <div v-if="item.question.questionType === 'choice'" class="options-group">
                      <div
                        v-for="opt in ['A', 'B', 'C', 'D']"
                        :key="opt"
                        class="option-radio"
                        :class="{ active: answers[item.question.questionId] === opt }"
                        role="radio" tabindex="0" :aria-checked="answers[item.question.questionId] === opt" :aria-disabled="theorySubmitted"
                        @keydown.enter.prevent="selectTheoryAnswer(item.question.questionId,opt)" @keydown.space.prevent="selectTheoryAnswer(item.question.questionId,opt)"
                        @click="selectTheoryAnswer(item.question.questionId, opt)"
                      >
                        <span class="opt-label">{{ opt }}</span>
                        <div class="choice-option-content"><span class="opt-text">{{ item.question['option'+opt] || (slotImages(item.question,opt).length ? '' : '未配置') }}</span><QuestionMedia :question="item.question" :slot="opt" :context="{ lessonId }" /></div>
                      </div>
                    </div>
                  </el-card>
                </div>
              </div>
              <el-card
                v-else
                class="theory-card"
                shadow="hover"
              >
                <template #header>
                  <div class="card-header">
                    <span class="badge">{{
                      getQuestionTypeLabel(block.question.questionType)
                    }}</span>
                    <span class="header-right-info">
                      <template v-if="theorySubmitted && block.question.answer">
                        <span v-if="isQuestionAnswerCorrect(block.question, answers[block.question.questionId])" class="result-tag correct">
                          <el-icon><Check /></el-icon> 正确
                        </span>
                        <span v-else class="result-tag wrong">
                          <el-icon><Close /></el-icon> 错误
                        </span>
                      </template>
                      <span class="score">{{ block.question.questionScore }}分</span>
                    </span>
                  </div>
                </template>

                <div class="question-stem">
                  {{ block.index + 1 }}. {{ block.question.questionContent }}
                </div>
                <QuestionMedia :question="block.question" :context="{ lessonId }" />

                <!-- 选择题 -->
                <div v-if="block.question.questionType === 'choice'" class="options-group">
                  <div
                    v-for="opt in ['A', 'B', 'C', 'D']"
                    :key="opt"
                    class="option-radio"
                    :class="{ active: answers[block.question.questionId] === opt }"
                    role="radio" tabindex="0" :aria-checked="answers[block.question.questionId] === opt" :aria-disabled="theorySubmitted"
                    @keydown.enter.prevent="selectTheoryAnswer(block.question.questionId,opt)" @keydown.space.prevent="selectTheoryAnswer(block.question.questionId,opt)"
                    @click="selectTheoryAnswer(block.question.questionId, opt)"
                  >
                    <span class="opt-label">{{ opt }}</span>
                    <div class="choice-option-content"><span class="opt-text">{{ block.question['option'+opt] || (slotImages(block.question,opt).length ? '' : '未配置') }}</span><QuestionMedia :question="block.question" :slot="opt" :context="{ lessonId }" /></div>
                  </div>
                </div>

                <!-- 判断题 -->
                <div
                  v-else-if="block.question.questionType === 'judgment'"
                  class="audit-group"
                >
                  <el-radio-group v-model="answers[block.question.questionId]" :disabled="theorySubmitted" @change="markQuestionWorking(block.question.questionId)">
                    <el-radio value="T" border>正确</el-radio>
                    <el-radio value="F" border>错误</el-radio>
                  </el-radio-group>
                </div>
              </el-card>
            </template>
          </div>
          <div class="submit-theory-bar">
            <el-button
              type="success"
              size="large"
              @click="submitTheory"
              :loading="theorySubmitting"
              :disabled="theorySubmitted"
            >
              {{ theorySubmitted ? "已提交" : "提交理论测试" }}
            </el-button>
          </div>
        </div>

        <!-- 3. 操作题区域 -->
        <div v-if="practicalQuestions.length > 0" class="section-block">
          <div class="section-title">
            <el-icon><FolderOpened /></el-icon> 操作题
            <span class="section-score-info" v-if="practicalQuestions.length > 1">
              总分: <span class="score-num">{{ practicalTotalScore }}</span>分
              <template v-if="practicalMyScore !== null">
                | 得分:
                <span class="section-score-value score-num"
                  >{{ practicalMyScore }}分</span
                >
              </template>
            </span>
          </div>
          <div class="practical-list">
            <el-card
              v-for="(q, index) in filePracticalQuestions"
              :key="q.questionId"
              class="practical-card"
              shadow="hover"
            >
              <template #header>
                <div class="card-header">
                  <span class="badge">操作题</span>
                  <span class="score-status">
                    <el-tag v-if="submittedAnswers[q.questionId]?.taskState === 'RETURNED'" type="warning">已退回，请修改后重新提交</el-tag>
                    <!-- 已提交且已批阅：显示分数 -->
                    <template
                      v-if="
                        practicalUploads[q.questionId] &&
                        practicalScores[q.questionId] !== null &&
                        practicalScores[q.questionId] !== undefined
                      "
                    >
                      <span class="scored score-num"
                        >{{ practicalScores[q.questionId] }}/{{
                          q.questionScore
                        }}分</span
                      >
                    </template>
                    <!-- 已提交但未批阅 -->
                    <template v-else-if="practicalUploads[q.questionId]">
                      <span class="pending">待批阅</span>
                    </template>
                    <!-- 未提交 -->
                    <template v-else>
                      <span class="not-submitted">{{ q.questionScore }}分</span>
                    </template>
                  </span>
                </div>
              </template>

              <!-- 题目描述 -->
              <div class="question-stem">
                <span v-if="filePracticalQuestions.length > 1">{{ index + 1 }}. </span>
                {{ q.questionContent }}
              </div>

              <!-- 评分标准展示 -->
              <div v-if="q.scoringItems && q.scoringItems.length > 0" class="scoring-standards" style="margin: 10px 0; padding: 10px; background: #fdf6ec; border-radius: 4px;">
                 <div style="font-weight: bold; color: #e6a23c; margin-bottom: 5px; font-size: 13px;">评分标准：</div>
                 <div v-for="(item, idx) in q.scoringItems" :key="item?.itemId || idx" style="font-size: 13px; color: #606266; line-height: 1.6;">
                    <template v-if="item">• {{ item.itemName }} <span style="color: #909399">({{ item.itemScore }}%)</span></template>
                 </div>
              </div>

              <!-- 素材文件下载 -->
              <div v-if="getStudentMaterials(q).length" class="material-section">
                <span class="material-label">素材文件：</span>
                <div class="material-files">
                  <div v-for="(material, materialIndex) in getStudentMaterials(q)" :key="material.materialId || materialIndex" class="material-file-row">
                    <span class="material-name">{{ material.originalFileName || getFileName(material.resourcePath) }}</span>
                    <el-button type="primary" size="small" icon="Download" @click="downloadMaterial(material.resourcePath, material.originalFileName)">下载</el-button>
                  </div>
                </div>
              </div>

              <!-- 作品上传区域 -->
              <div class="upload-section">
                <span class="upload-label">提交作品：</span>
                <el-upload
                  class="work-uploader"
                  :ref="el => setPracticalUploader(q.questionId, el)"
                  v-model:file-list="practicalFileLists[q.questionId]"
                  :disabled="!!submittingPracticalQuestionId"
                  :action="uploadUrl"
                  :data="{ lessonId, questionId: q.questionId }"
                  :headers="uploadHeaders"
                  :multiple="true"
                  :limit="getPracticalUploadLimit(q)"
                  :before-upload="(file) => beforePracticalUpload(q, file)"
                  :on-success="(res, file) => handleUploadSuccess(q.questionId, res, file)"
                  :on-error="(error, file) => handleUploadError(q.questionId, error, file)"
                  :on-exceed="() => handleUploadExceed(q)"
                  :show-file-list="false"
                  :accept="getPracticalAccept(q)"
                >
                  <el-button type="primary" icon="Upload" :disabled="!!submittingPracticalQuestionId" :loading="submittingPracticalQuestionId === q.questionId">
                    {{ practicalUploads[q.questionId] ? "重新提交作业" : "选择并提交作品" }}
                  </el-button>
                </el-upload>
                <span v-if="practicalScores[q.questionId] != null" class="upload-tip">可以自行重做。新作品提交成功前保留原作品和分数，成功后等待老师重新批改。</span>
                <p v-if="getPracticalAllowedExtensions(q).some(ext => ['html', 'htm', 'txt', 'py'].includes(ext))" class="upload-tip">网页请提交单个 HTML/HTM，CSS 和 JavaScript 写在文件内；TXT 按文字查看，PY 可查看源码和运行控制台程序。以上文件不超过 2 MiB，由老师人工评分。</p>
                <p v-if="getPracticalAllowedExtensions(q).some(ext => ['zip', 'rar', '7z'].includes(ext))" class="upload-tip">压缩包由老师下载查看；希望直接预览时，请优先提交本题允许的原文件。</p>

                <div v-if="getPracticalDrafts(q.questionId).length" class="practical-draft-list">
                  <div v-for="(draft, draftIndex) in getPracticalDrafts(q.questionId)" :key="draft.uploadToken" class="draft-file">
                    <span>{{ draftIndex + 1 }}. {{ draft.originalFileName }}（{{ formatPracticalFileSize(draft.fileSize) }}）</span>
                    <el-button link type="danger" :disabled="!!submittingPracticalQuestionId" @click="removePracticalDraft(q.questionId, draftIndex)">移除</el-button>
                  </div>
                  <el-button size="small" :disabled="!!submittingPracticalQuestionId || !!practicalUploadStates[q.questionId]?.pendingFileUids.size" @click="retryPracticalArtifact(q)">重试提交</el-button>
                  <span class="upload-tip">文件上传完成后会自动提交。非图片作品仅 1 个；图片可按顺序提交 1～{{ getPracticalUploadLimit(q) }} 张</span>
                </div>

                <!-- 新版本已提交，预览转换由服务器异步完成 -->
                <div
                  v-else-if="uploadingQuestionId === q.questionId"
                  class="uploading-status"
                >
                  <el-icon class="is-loading"><Loading /></el-icon>
                  <span>作品已上传，等待服务器转换...</span>
                </div>

                <!-- 已上传文件展示 -->
                <div v-else-if="practicalUploads[q.questionId]" class="uploaded-file">
                  <el-icon><Document /></el-icon>
                  <div class="uploaded-meta">
                    <span class="file-name">{{
                      getPracticalDisplayName(q.questionId)
                    }}</span>
                    <span v-if="getPracticalAttachments(q.questionId).length === 1">{{ formatPracticalFileSize(getPracticalAttachments(q.questionId)[0].fileSize) }}</span>
                    <span
                      class="preview-state"
                      :class="getPracticalPreviewClass(q.questionId)"
                    >
                      {{ getPracticalPreviewLabel(q.questionId) }}
                    </span>
                  </div>
                  <el-button-group v-if="getPracticalAttachments(q.questionId).length <= 1">
                    <el-button
                      type="primary"
                      size="small"
                      icon="View"
                      @click="previewWork(q.questionId)"
                      :disabled="!canPreviewPractical(q.questionId)"
                      >预览</el-button
                    >
                    <el-button
                      type="info"
                      size="small"
                      icon="Download"
                      @click="downloadSubmittedWork(q.questionId)"
                      >下载</el-button
                    >
                    <el-button
                      v-if="practicalScores[q.questionId] == null"
                      type="danger"
                      size="small"
                      icon="Delete"
                      :disabled="!!submittingPracticalQuestionId"
                      @click="deleteWork(q.questionId)"
                      >删除</el-button
                    >
                  </el-button-group>
                </div>
                <div v-if="getPracticalAttachments(q.questionId).length > 1" class="practical-attachment-list">
                  <div v-for="(attachment, attachmentIndex) in getPracticalAttachments(q.questionId)" :key="attachment.attachmentId || attachmentIndex" class="attachment-row">
                    <span>{{ attachmentIndex + 1 }}. {{ attachment.originalFileName || getFileName(attachment.resourcePath) }}（{{ formatPracticalFileSize(attachment.fileSize) }}）</span>
                    <el-button
                      link
                      type="primary"
                      :disabled="!canPreviewPractical(q.questionId, attachmentIndex)"
                      @click="previewWork(q.questionId, attachmentIndex)"
                    >预览</el-button>
                    <el-button link type="info" @click="downloadSubmittedWork(q.questionId, attachmentIndex)">下载</el-button>
                  </div>
                </div>
              </div>
            </el-card>
          </div>
          <div v-if="flowchartPracticalQuestions.length" class="flowchart-question-list">
            <el-card v-for="(q, index) in flowchartPracticalQuestions" :key="q.questionId" class="practical-card flowchart-card" shadow="hover">
              <template #header>
                <div class="card-header">
                  <span class="badge flowchart-badge">画程流程图</span>
                  <el-tag v-if="submittedAnswers[q.questionId]?.taskState === 'RETURNED'" type="warning">已退回，请修改后重新提交</el-tag>
                  <span class="score-status">
                    <span v-if="practicalScores[q.questionId] != null" class="scored score-num">{{ practicalScores[q.questionId] }}/{{ q.questionScore }}分</span>
                    <span v-else-if="practicalUploads[q.questionId]" class="pending">已提交 · 待批阅</span>
                    <span v-else class="not-submitted">{{ q.questionScore }}分</span>
                  </span>
                </div>
              </template>
              <div class="question-stem"><span v-if="flowchartPracticalQuestions.length > 1">{{ index + 1 }}. </span>{{ q.questionContent }}</div>
              <div class="flowchart-entry">
                <div>
                  <strong>在平台内直接完成</strong>
                  <p>拖动图形、连接箭头，系统会自动保存草稿；完成后请点击“完成并提交”。</p>
                </div>
                <el-button type="primary" size="large" @click="openFlowchart(q)">
                  {{ practicalUploads[q.questionId] ? (canUpdatePractical(q.questionId) ? '继续修改画程' : '查看画程作品') : '打开画程开始作答' }}
                </el-button>
              </div>
            </el-card>
          </div>
          <student-programming-question v-for="q in pythonPracticalQuestions" :key="q.questionId" :lesson-id="lessonId" :question="q" @completed="fetchData" />
        </div>
      </div>
    </main>

    <student-guide-sheet
      v-if="hasGuideSheet && activeLearningMode === 'guide'"
      ref="guideSheetRef"
      embedded
      :expected-binding-id="guideSheetBindingId"
      @switch-mode="activeLearningMode = 'daily'"
    />

    <!-- 修改密码弹窗 -->
    <el-dialog
      v-model="pwdDialogVisible"
      title="修改密码"
      width="400px"
      append-to-body
    >
      <el-form
        ref="pwdFormRef"
        :model="pwdForm"
        :rules="pwdRules"
        label-width="80px"
      >
        <el-form-item label="旧密码" prop="oldPassword">
          <el-input
            v-model="pwdForm.oldPassword"
            type="password"
            placeholder="请输入旧密码"
            show-password
          />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="pwdForm.newPassword"
            type="password"
            placeholder="请输入新密码"
            show-password
          />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input
            v-model="pwdForm.confirmPassword"
            type="password"
            placeholder="请确认新密码"
            show-password
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="pwdDialogVisible = false">取 消</el-button>
          <el-button type="primary" @click="submitPwd">确 定</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 历史成绩弹窗 -->
    <el-dialog v-model="historyDialogVisible" title="历史成绩单" width="800px">
      <div class="history-header">
        <el-select
          v-model="historyYear"
          placeholder="选择年份"
          @change="loadHistoryScores"
          style="width: 120px"
        >
          <el-option
            v-for="y in yearOptions"
            :key="y"
            :label="y + '年'"
            :value="y"
          />
        </el-select>
      </div>
      <el-table
        :data="historyList"
        v-loading="historyLoading"
        style="width: 100%"
      >
        <el-table-column prop="lessonTitle" label="课程名称" min-width="180" />
        <el-table-column label="总分/得分" width="120" align="center">
          <template #default="{ row }">
            <span
              :class="{ 'score-success': row.myScore >= row.totalScore * 0.6 }"
            >
              {{ row.myScore }}/{{ row.totalScore }}
            </span>
          </template>
        </el-table-column>
        <el-table-column
          prop="typingScore"
          label="打字"
          width="80"
          align="center"
        />
        <el-table-column
          prop="theoryScore"
          label="理论"
          width="80"
          align="center"
        />
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <span>{{ row.practicalScore }}</span>
            <small v-if="row.filePracticalScore || row.pythonPracticalScore || row.flowchartPracticalScore" class="practical-score-detail">
              文件 {{ row.filePracticalScore || '0/0' }} · Python {{ row.pythonPracticalScore || '0/0' }} · 画程 {{ row.flowchartPracticalScore || '0/0' }}
            </small>
          </template>
        </el-table-column>
        <el-table-column label="提交时间" width="160" align="center">
          <template #default="{ row }">
            {{ formatDateTime(row.submitTime) }}
          </template>
        </el-table-column>
      </el-table>
      <el-empty
        v-if="!historyLoading && historyList.length === 0"
        description="暂无成绩记录"
      />
    </el-dialog>

    <!-- 错题本弹窗 -->
    <el-dialog
      v-model="wrongDialogVisible"
      title="我的错题本"
      width="800px"
      append-to-body
    >
      <div class="wrong-book-header">
        <el-select
          v-model="selectedWrongLessonId"
          placeholder="选择课程"
          @change="loadWrongQuestions"
          style="width: 240px"
        >
          <el-option
            v-for="opt in wrongLessonOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
        <span class="wrong-stats" v-if="wrongList.length"
          >共 {{ wrongList.length }} 道错题</span
        >
      </div>

      <el-scrollbar height="60vh">
        <div
          v-if="wrongLoading"
          class="loading-wrapper"
          style="padding: 20px; text-align: center"
        >
          <el-icon class="is-loading"><Loading /></el-icon> 加载中...
        </div>
        <div v-else-if="wrongList.length === 0" class="empty-wrapper">
          <el-empty description="太棒了，没有错题！" />
        </div>
        <div v-else class="wrong-list">
          <el-card
            v-for="(q, idx) in wrongList"
            :key="q.questionId"
            class="wrong-card"
            shadow="hover"
          >
            <template #header>
              <div class="card-header">
                <span class="badge">{{
                  getQuestionTypeLabel(q.questionType)
                }}</span>
                <span class="score-info">本题 {{ q.questionScore }} 分</span>
              </div>
            </template>

            <div class="q-content">{{ idx + 1 }}. {{ q.questionContent }}</div>
            <QuestionMedia :question="q" :context="{ lessonId:q.lessonId }" />

            <!-- 可交互选项 -->
            <div v-if="q.questionType === 'choice'" class="options-interactive">
              <div
                class="opt-btn"
                :class="{
                  selected: wrongAnswers[q.questionId] === 'A',
                  'correct-result':
                    wrongSubmitted[q.questionId] && q.answer === 'A',
                  'wrong-result':
                    wrongSubmitted[q.questionId] &&
                    wrongAnswers[q.questionId] === 'A' &&
                    q.answer !== 'A',
                }"
                @click="selectWrongAnswer(q.questionId, 'A')"
              >
                <div class="choice-option-content">A. {{ q.optionA }}<QuestionMedia :question="q" slot="A" :context="{ lessonId:q.lessonId }" /></div>
              </div>
              <div
                class="opt-btn"
                :class="{
                  selected: wrongAnswers[q.questionId] === 'B',
                  'correct-result':
                    wrongSubmitted[q.questionId] && q.answer === 'B',
                  'wrong-result':
                    wrongSubmitted[q.questionId] &&
                    wrongAnswers[q.questionId] === 'B' &&
                    q.answer !== 'B',
                }"
                @click="selectWrongAnswer(q.questionId, 'B')"
              >
                <div class="choice-option-content">B. {{ q.optionB }}<QuestionMedia :question="q" slot="B" :context="{ lessonId:q.lessonId }" /></div>
              </div>
              <div
                class="opt-btn"
                :class="{
                  selected: wrongAnswers[q.questionId] === 'C',
                  'correct-result':
                    wrongSubmitted[q.questionId] && q.answer === 'C',
                  'wrong-result':
                    wrongSubmitted[q.questionId] &&
                    wrongAnswers[q.questionId] === 'C' &&
                    q.answer !== 'C',
                }"
                @click="selectWrongAnswer(q.questionId, 'C')"
              >
                <div class="choice-option-content">C. {{ q.optionC }}<QuestionMedia :question="q" slot="C" :context="{ lessonId:q.lessonId }" /></div>
              </div>
              <div
                class="opt-btn"
                :class="{
                  selected: wrongAnswers[q.questionId] === 'D',
                  'correct-result':
                    wrongSubmitted[q.questionId] && q.answer === 'D',
                  'wrong-result':
                    wrongSubmitted[q.questionId] &&
                    wrongAnswers[q.questionId] === 'D' &&
                    q.answer !== 'D',
                }"
                @click="selectWrongAnswer(q.questionId, 'D')"
              >
                <div class="choice-option-content">D. {{ q.optionD }}<QuestionMedia :question="q" slot="D" :context="{ lessonId:q.lessonId }" /></div>
              </div>
            </div>
            <div
              v-else-if="q.questionType === 'judgment'"
              class="options-interactive"
            >
              <div
                class="opt-btn"
                :class="{
                  selected: wrongAnswers[q.questionId] === 'T',
                  'correct-result':
                    wrongSubmitted[q.questionId] && isQuestionAnswerOption(q, 'T'),
                  'wrong-result':
                    wrongSubmitted[q.questionId] &&
                    wrongAnswers[q.questionId] === 'T' &&
                    !isQuestionAnswerOption(q, 'T'),
                }"
                @click="selectWrongAnswer(q.questionId, 'T', q.questionType)"
              >
                正确
              </div>
              <div
                class="opt-btn"
                :class="{
                  selected: wrongAnswers[q.questionId] === 'F',
                  'correct-result':
                    wrongSubmitted[q.questionId] && isQuestionAnswerOption(q, 'F'),
                  'wrong-result':
                    wrongSubmitted[q.questionId] &&
                    wrongAnswers[q.questionId] === 'F' &&
                    !isQuestionAnswerOption(q, 'F'),
                }"
                @click="selectWrongAnswer(q.questionId, 'F', q.questionType)"
              >
                错误
              </div>
            </div>

            <!-- 操作按钮区 -->
            <div class="action-area">
              <!-- 未提交状态 -->
              <el-button
                v-if="!wrongSubmitted[q.questionId]"
                type="primary"
                @click="submitWrongAnswer(q)"
                >提交答案</el-button
              >

              <!-- 提交后显示结果 -->
              <template v-if="wrongSubmitted[q.questionId]">
                <span
                  v-if="wrongResults[q.questionId] === 'correct'"
                  class="result-correct"
                >
                  <el-icon><CircleCheckFilled /></el-icon> 回答正确！
                </span>
                <span v-else class="result-wrong">
                  <el-icon><CircleCloseFilled /></el-icon> 回答错误
                  <el-button
                    type="warning"
                    size="small"
                    @click="retryWrongQuestion(q.questionId)"
                    style="margin-left: 10px"
                  >
                    再做一次
                  </el-button>
                </span>
              </template>
            </div>

            <!-- 解析区（仅正确后显示） -->
            <div
              v-if="wrongResults[q.questionId] === 'correct'"
              class="answer-analysis"
            >
              <div class="analysis-box">
                <div class="label">正确答案：{{ getQuestionAnswerLabel(q) }}</div>
                <div class="content">{{ q.analysis || "暂无解析" }}</div>
              </div>
            </div>
          </el-card>
        </div>
      </el-scrollbar>
    </el-dialog>

    <!-- PDF预览组件 -->
    <pdf-preview ref="pdfPreviewRef" />
    <student-feedback-dialog v-model="feedbackVisible" :lesson-id="lessonId" />
    <el-dialog v-model="textPreviewVisible" title="作品预览" width="90%" destroy-on-close>
      <practical-text-preview v-if="textPreviewAttachmentId" :attachment-id="textPreviewAttachmentId" />
    </el-dialog>
    <student-flowchart-dialog v-model="flowchartDialogVisible" :lesson-id="activeFlowchartLessonId"
      :question="activeFlowchartQuestion" @submitted="handleReturnedSubmission" />
  </div>
</template>

<script setup name="StudentIndex">
import QuestionMedia from '@/components/QuestionMedia/QuestionMedia.vue';
import { slotImages } from '@/utils/questionMedia';
import { applyGroupedRandomShuffle, groupTheoryQuestionsForDisplay } from '@/utils/questionGroupShuffle';
import StudentSpaceSwitch from "@/components/StudentSpaceSwitch"
import CompanionClassEntry from "@/components/StudyCompanion/ClassEntry.vue";
import TypingRankBoard from "@/components/TypingRankBoard/index.vue";
import PlatformLogo from "@/components/PlatformLogo/index.vue";
import studentLogo from "@/assets/logo/logo.png";
import { formatPracticalFileSize, practicalFileNameLimit } from '@/utils/practicalFileDisplay';
import { ref, computed, inject, onMounted, onUnmounted, onActivated, nextTick, watch } from "vue";
import useStudentSeatGuardStore from "@/store/modules/studentSeatGuard";
import { seatAssociationSignature, formatSeatDisplay } from "@/utils/studentSeatGuard";
import { createTypingPinyinController } from "./typingPinyin";
import {
  getCurrentLesson,
  requestClassroomSeatSwitch,
  getReturnedPractical,
  submitAnswers as submitAnswersApi,
  getHistoryScores,
  getWrongQuestions,
  studentCheckin,
  submitPracticalArtifact,
  deletePracticalArtifact,
  markClassroomTaskState,
} from "@/api/business/studentHome";
import { checkCurrentCountyExam } from "@/api/business/countyExam";
import { startTypingRank } from "@/api/business/typingRank";
import { updateUserPwd } from "@/api/system/user";
import useUserStore from "@/store/modules/user";
import { getToken } from "@/utils/auth";
import { isSessionExpiredError } from "@/utils/session";
import {
  clearTypingLocalDraft,
  loadTypingLocalDraft,
  parseServerSubmitTimeMs,
  resolveTypingDraftRestore,
  saveTypingLocalDraft,
} from "./typingLocalDraft";
import { notifyPracticalUploadSessionExpired } from "./practicalUploadAuth";
import { useRouter } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import { lessonToolHref } from '@/utils/lessonToolUrl';
import PdfPreview from "@/components/PdfPreview/index.vue";
import PracticalTextPreview from "@/components/PracticalTextPreview/index.vue";
import StudentFeedbackDialog from "@/components/StudentFeedbackDialog/index.vue";
import StudentSeatHelper from "@/components/SeatHelper/StudentSeatHelper.vue";
import StudentGuideSheet from "@/views/student/guideSheet/index.vue";
import StudentProgrammingQuestion from "@/components/StudentProgrammingQuestion/index.vue";
import StudentFlowchartDialog from "@/components/FlowchartEditor/StudentFlowchartDialog.vue";
import ReturnedPracticalTasks from "@/components/FlowchartEditor/ReturnedPracticalTasks.vue";
import { getStudentProgramming } from "@/api/business/programming";
import { questionTypeLabel } from "@/utils/questionType";
import Download from "@/plugins/download";
import { getCurrentCollaborationRooms } from "@/api/business/collaboration";

// PDF预览组件引用
const pdfPreviewRef = ref(null);
const textPreviewVisible = ref(false), textPreviewAttachmentId = ref(null);
const feedbackVisible = ref(false);

const router = useRouter();
const userStore = useUserStore();
const seatGuardStore = useStudentSeatGuardStore();
const seatHelperSession = inject("student-seat-helper", null);
const currentSeatSignature = computed(() => seatAssociationSignature(seatHelperSession?.status?.value));

const loading = ref(true);
const hasLesson = ref(false);
const lessonId = ref(null);
// 学生实验工具 + 题目开放开关状态
const studentToolVisible = ref(false);
const lessonTools = ref([]);
const residentTools = ref([]);
const hasToolList = computed(() => lessonTools.value.length > 0 || residentTools.value.length > 0);
const theoryOpen = ref(false);
const practicalOpen = ref(false);
const hasTheory = ref(false);
const hasPractical = ref(false);
const lessonTitle = ref("");
const lessonMode = ref("assessment");
const teacherNote = ref("");
const checkedIn = ref(false);
const checkinTime = ref(null);
const checkinLoading = ref(false);
const iotEnabled = ref(false);
// 本课绑定的电子教材：两个字段都到位才显示顶部入口，未绑定不打扰学生。
const textbookBookId = ref(null);
const textbookSectionKey = ref(null);
const hasTextbook = computed(() => Boolean(textbookBookId.value && textbookSectionKey.value));
const hasGuideSheet = ref(false);
const guideSheetBindingId = ref(null);
const activeLearningMode = ref("daily");
const guideSheetRef = ref(null);
const accessCheckFailed = ref(false);
const seatGuardBlocked = ref(false);
const seatGuard = ref({});
const seatSwitchReason = ref('');
const seatSwitchSubmitting = ref(false);
const headerLocked = computed(() => seatGuardBlocked.value || accessCheckFailed.value);
const showHeaderNav = computed(() => !headerLocked.value && !(loading.value && !hasLesson.value));
const currentGuardSeatLabel = computed(() => formatSeatDisplay(
  seatGuard.value?.currentRoomName,
  seatGuard.value?.currentSeatName,
  "尚未关联机位助手"
));
const authorizedGuardSeatLabel = computed(() => formatSeatDisplay(
  seatGuard.value?.authorizedRoomName,
  seatGuard.value?.authorizedSeatName,
  "教师尚未确认你的机位"
));
const companionExamBlocked = ref(true);
const allQuestions = ref([]);
const lessonConfig = ref({
  shuffleMode: 0,
  randomChoiceCount: 0,
  randomJudgmentCount: 0,
  randomContextCount: 0,
});
const studentInfo = ref({});
const studentClassLabel = computed(() => {
  const gradeName = studentInfo.value.gradeName || '未知年级'
  const classCode = studentInfo.value.classCode || ''
  const gradeLabel = gradeName === '已毕业' && studentInfo.value.entryYear
    ? `${studentInfo.value.entryYear}级（已毕业）`
    : gradeName
  return `${gradeLabel}${classCode}班`
})
const collaborationRooms = ref([]);

function openTextbook() {
  if (seatGuardBlocked.value || !hasTextbook.value) return;
  // 电子教材独立新开标签，学生保留当前作答页面，返回时不需要重新加载课堂。
  const target = router.resolve({
    path: `/student/textbook/read/${textbookBookId.value}`,
    query: { section: textbookSectionKey.value }
  }).href;
  window.open(target, '_blank', 'noopener');
}

function openCollaboration(room) {
  if (seatGuardBlocked.value) return;
  if (!room?.roomId) {
    ElMessage.error('协作房间 ID 无效，无法进入');
    return;
  }
  router.push(`/student/collaboration/${room.roomId}`);
}


const checkinTimeText = computed(() => {
  if (!checkinTime.value) return "签到成功";
  try {
    return `签到时间：${new Date(checkinTime.value).toLocaleString()}`;
  } catch (e) {
    return "签到成功";
  }
});

// 确定性随机：使用 seed 生成固定随机序列
function seededRandom(seed) {
  const x = Math.sin(seed) * 10000;
  return x - Math.floor(x);
}

function seededShuffle(array, seed) {
  const result = [...array];
  // 使用 Park-Miller 算法（Minimal Standard LCG）避免整数溢出
  const m = 2147483647; // 2^31 - 1 (梅森素数)
  const a = 16807;      // 乘数
  let s = Math.abs(seed) % m;
  if (s === 0) s = 1;   // 避免种子为0
  
  for (let i = result.length - 1; i > 0; i--) {
    s = (s * a) % m;
    const j = s % (i + 1);
    [result[i], result[j]] = [result[j], result[i]];
  }
  return result;
}

// 应用随机逻辑到题目列表
function applyRandomShuffle(questions, config, studentId, lessonIdVal) {
  const { shuffleMode, randomChoiceCount, randomJudgmentCount } = config;
  if (shuffleMode === 0) return questions; // 固定顺序
  
  // 生成唯一种子：studentId + lessonId
  const seed = (studentId || 0) * 10000 + (lessonIdVal || 0);
  // 分类
  const typing = questions.filter(q => q.questionType === 'typing');
  const practical = questions.filter(q => q.questionType === 'practical');
  let choice = questions.filter(q => q.questionType === 'choice');
  let judgment = questions.filter(q => q.questionType === 'judgment');
  
  // 对选择题和判断题应用随机
  choice = seededShuffle(choice, seed);
  judgment = seededShuffle(judgment, seed + 1);
  
  // 模式2：随机抽题
  if (shuffleMode === 2) {
    if (randomChoiceCount > 0 && randomChoiceCount < choice.length) {
      choice = choice.slice(0, randomChoiceCount);
    }
    if (randomJudgmentCount > 0 && randomJudgmentCount < judgment.length) {
      judgment = judgment.slice(0, randomJudgmentCount);
    }
  }
  
  // 合并：打字 > 操作 > 选择 > 判断
  return [...typing, ...practical, ...choice, ...judgment];
}
const answers = ref({});
const pwdDialogVisible = ref(false);
const pwdFormRef = ref(null);
const pwdForm = ref({
  oldPassword: "",
  newPassword: "",
  confirmPassword: "",
});
const pwdRules = {
  oldPassword: [{ required: true, message: "请输入旧密码", trigger: "blur" }],
  newPassword: [
    { required: true, message: "请输入新密码", trigger: "blur" },
    { min: 6, max: 20, message: "长度在 6 到 20 个字符", trigger: "blur" },
  ],
  confirmPassword: [
    { required: true, message: "请确认新密码", trigger: "blur" },
    {
      validator: (rule, value, callback) => {
        if (value !== pwdForm.value.newPassword) {
          callback(new Error("两次输入的密码不一致"));
        } else {
          callback();
        }
      },
      trigger: "blur",
    },
  ],
};

function submitPwd() {
  if (seatGuardBlocked.value) return;
  pwdFormRef.value.validate((valid) => {
    if (valid) {
      updateUserPwd(pwdForm.value.oldPassword, pwdForm.value.newPassword).then(
        (response) => {
          ElMessage.success("修改成功，请重新登录");
          pwdDialogVisible.value = false;
          userStore.logOut().then(() => {
            location.href = "/index";
          });
        }
      );
    }
  });
}

const inputRefs = ref({});

// 历史成绩状态
const historyDialogVisible = ref(false);
const historyYear = ref(new Date().getFullYear());
const historyList = ref([]);
const historyLoading = ref(false);
const yearOptions = computed(() => {
  const currentYear = new Date().getFullYear();
  return [currentYear, currentYear - 1, currentYear - 2];
});

// 错题本状态
const wrongDialogVisible = ref(false);
const wrongList = ref([]);
const wrongLoading = ref(false);
const selectedWrongLessonId = ref(null);
const wrongLessonOptions = ref([]);
// 交互式练习状态
const wrongAnswers = ref({}); // { questionId: 'A' } 用户选择的答案
const wrongSubmitted = ref({}); // { questionId: true } 是否已提交
const wrongResults = ref({}); // { questionId: 'correct'|'wrong' } 结果

function normalizeJudgmentAnswer(answer) {
  if (answer === null || answer === undefined) {
    return null;
  }

  const trimmed = String(answer).trim();
  if (!trimmed) {
    return null;
  }

  if (
    trimmed === "对" ||
    trimmed === "正确" ||
    trimmed === "T" ||
    trimmed === "1" ||
    trimmed.toLowerCase() === "true"
  ) {
    return "T";
  }

  if (
    trimmed === "错" ||
    trimmed === "错误" ||
    trimmed === "F" ||
    trimmed === "0" ||
    trimmed.toLowerCase() === "false"
  ) {
    return "F";
  }

  return trimmed.toUpperCase();
}

function normalizeQuestionAnswer(questionType, answer) {
  if (questionType === "judgment") {
    return normalizeJudgmentAnswer(answer);
  }
  return answer;
}

function isQuestionAnswerCorrect(question, userAnswer) {
  const normalizedUserAnswer = normalizeQuestionAnswer(
    question?.questionType,
    userAnswer
  );
  const normalizedStandardAnswer = normalizeQuestionAnswer(
    question?.questionType,
    question?.answer
  );

  if (normalizedUserAnswer === null || normalizedStandardAnswer === null) {
    return false;
  }

  return normalizedUserAnswer === normalizedStandardAnswer;
}

function isQuestionAnswerOption(question, option) {
  return isQuestionAnswerCorrect(question, option);
}

function getQuestionAnswerLabel(question) {
  const normalizedAnswer = normalizeQuestionAnswer(
    question?.questionType,
    question?.answer
  );

  if (question?.questionType === "judgment") {
    if (normalizedAnswer === "T") {
      return "正确";
    }
    if (normalizedAnswer === "F") {
      return "错误";
    }
  }

  return question?.answer ?? "";
}

// 加载错题
async function loadWrongQuestions() {
  wrongLoading.value = true;
  // 重置练习状态
  wrongAnswers.value = {};
  wrongSubmitted.value = {};
  wrongResults.value = {};
  try {
    const res = await getWrongQuestions(selectedWrongLessonId.value);
    let list = [];
    if (Array.isArray(res)) {
      list = res;
    } else if (res && Array.isArray(res.data)) {
      list = res.data;
    }
    wrongList.value = list;
  } catch (err) {
    console.error("Failed to load wrong questions:", err);
    wrongList.value = [];
  } finally {
    wrongLoading.value = false;
  }
}

// 打开错题本
function openWrongBook() {
  if (seatGuardBlocked.value) return;
  wrongDialogVisible.value = true;
  // 默认选中当前课程
  if (lessonId.value) {
    selectedWrongLessonId.value = lessonId.value;
    loadLessonOptions();
  } else {
    selectedWrongLessonId.value = null;
    loadLessonOptions();
  }
  loadWrongQuestions();
}

async function loadLessonOptions() {
  let options = [{ label: "所有课程", value: null }];
  if (lessonId.value) {
    options.push({
      label: "(当前) " + lessonTitle.value,
      value: lessonId.value,
    });
  }
  try {
    const res = await getHistoryScores(new Date().getFullYear());
    let hList = [];
    if (Array.isArray(res)) hList = res;
    else if (res && Array.isArray(res.data)) hList = res.data;
    hList.forEach((h) => {
      if (h.lessonId !== lessonId.value) {
        options.push({ label: h.lessonTitle, value: h.lessonId });
      }
    });
  } catch (e) {
    console.error(e);
  }
  wrongLessonOptions.value = options;
}

// 选择答案
function selectWrongAnswer(questionId, answer, questionType = null) {
  // 如果已提交且正确，不允许修改
  if (
    wrongSubmitted.value[questionId] &&
    wrongResults.value[questionId] === "correct"
  ) {
    return;
  }
  wrongAnswers.value[questionId] = normalizeQuestionAnswer(questionType, answer);
  // 如果之前提交错误，现在重新选择，清除提交状态
  if (wrongSubmitted.value[questionId]) {
    wrongSubmitted.value[questionId] = false;
    wrongResults.value[questionId] = null;
  }
}

// 提交单题答案
function submitWrongAnswer(question) {
  const questionId = question.questionId;
  const userAnswer = wrongAnswers.value[questionId];
  if (!userAnswer) {
    ElMessage.warning("请先选择答案");
    return;
  }
  wrongSubmitted.value[questionId] = true;
  if (isQuestionAnswerCorrect(question, userAnswer)) {
    wrongResults.value[questionId] = "correct";
    ElMessage.success("回答正确！");
  } else {
    wrongResults.value[questionId] = "wrong";
    ElMessage.error("回答错误，请再试一次");
  }
}

// 重做
function retryWrongQuestion(questionId) {
  wrongAnswers.value[questionId] = null;
  wrongSubmitted.value[questionId] = false;
  wrongResults.value[questionId] = null;
}

// 打字题状态管理
const typingStates = ref({});
const timerIntervals = {};
const typingRankEnabled = ref(false);
const typingRankReady = ref({});
const typingRankRefreshTokens = ref({});
const typingRankStartSeq = {};
function bumpTypingRankRefresh(qid) {
  typingRankRefreshTokens.value[qid] = (typingRankRefreshTokens.value[qid] || 0) + 1;
}
// 拼音提示按题目独立保存，仅存在于当前页面内存；不写入答案、localStorage 或服务器。
const typingPinyin = createTypingPinyinController();

// 理论测试得分状态
const theoryScore = ref(null); // null表示未提交
const theorySubmitted = ref(false);
const theoryRevision = ref(0);
const typingRevision = ref(0);
const theorySubmitting = ref(false);

// 分类题目
const typingQuestions = computed(() =>
  allQuestions.value.filter((q) => q.questionType === "typing")
);

// 切换课程或重新进入页面时回到默认隐藏；同一页面内重新打字不清除该题显示状态。
watch(lessonId, () => {
  typingPinyin.reset();
  typingRankEnabled.value = false;
  typingRankReady.value = {};
  typingRankRefreshTokens.value = {};
}, { flush: "sync" });
onActivated(() => typingPinyin.reset());
// 只在题目正文变化时重算已展开题目的注音；答案和计时变化不会触发。
watch(
  () => typingQuestions.value.map((q) => `${q.questionId}\u0000${q.questionContent || ""}`),
  () => typingQuestions.value.forEach((q) => typingPinyin.sync(q))
);

// 理论题：老师课堂上开启后才显示（老师未开启时不渲染作答区）
const theoryQuestions = computed(() =>
  theoryOpen.value
    ? allQuestions.value.filter((q) =>
        ["choice", "judgment"].includes(q.questionType)
      )
    : []
);
const theoryDisplayBlocks = computed(() => groupTheoryQuestionsForDisplay(theoryQuestions.value));

// 理论测试总分
const theoryTotalScore = computed(() => {
  return theoryQuestions.value.reduce(
    (sum, q) => sum + (q.questionScore || 0),
    0
  );
});

// 操作题：老师课堂上开启后才显示（老师未开启时不渲染作答区）
const practicalQuestions = computed(() =>
  allQuestions.value.filter((q) => q.questionType === "practical"
    && (practicalOpen.value || submittedAnswers.value[q.questionId]?.taskState === 'RETURNED'))
);
// 兼容历史接口的下划线字段和不同大小写，避免 Python 题误回退到文件上传。
function isPythonPracticalQuestion(question) {
  const mode = question?.practicalMode ?? question?.practical_mode;
  return String(mode || "").trim().toUpperCase() === "PYTHON";
}

function isFlowchartPracticalQuestion(question) {
  const mode = question?.practicalMode ?? question?.practical_mode;
  return String(mode || "").trim().toUpperCase() === "FLOWCHART";
}

// 兼容历史 DTO 漏传 practicalMode 的情况：仅对作答方式为空的操作题回查平台后端。
// 普通文件题的回查会被后端拒绝，仍按文件上传处理，不会误显示为编程题。
async function resolveMissingPracticalModes(questions, currentLessonId) {
  const pending = (questions || []).filter(
    (question) => question?.questionType === "practical" && !String(question?.practicalMode ?? question?.practical_mode ?? "").trim()
  );
  await Promise.all(pending.map(async (question) => {
    try {
      const result = await getStudentProgramming(currentLessonId, question.questionId);
      if (String(result?.data?.config?.languageCode || "").toLowerCase() === "python") {
        question.practicalMode = "PYTHON";
      }
    } catch (error) {
      // 无 Python 配置或没有权限时保留 FILE 回退，不影响普通操作题作答。
    }
  }));
}
const pythonPracticalQuestions = computed(() =>
  practicalQuestions.value.filter(isPythonPracticalQuestion)
);
const flowchartPracticalQuestions = computed(() =>
  practicalQuestions.value.filter(isFlowchartPracticalQuestion)
);
const filePracticalQuestions = computed(() =>
  practicalQuestions.value.filter((q) => !isPythonPracticalQuestion(q) && !isFlowchartPracticalQuestion(q))
);
const flowchartDialogVisible = ref(false);
const activeFlowchartQuestion = ref(null);
const activeFlowchartLessonId = ref(null);
const returnedTasks = ref([]);

async function fetchReturnedTasks() {
  try {
    const response = await getReturnedPractical();
    returnedTasks.value = response.data || [];
  } catch (_) {
    returnedTasks.value = [];
  }
}

function openReturnedFlowchart(task) {
  activeFlowchartLessonId.value = task.lessonId;
  activeFlowchartQuestion.value = task;
  flowchartDialogVisible.value = true;
}

function handleReturnedSubmission() {
  fetchReturnedTasks();
  fetchData({ silent: true });
}

function openFlowchart(question) {
  markQuestionWorking(question.questionId);
  activeFlowchartLessonId.value = lessonId.value;
  activeFlowchartQuestion.value = question;
  flowchartDialogVisible.value = true;
}
const practicalUploads = ref({}); // { questionId: uploadedFilePath }
const practicalScores = ref({}); // { questionId: score | null } - null表示未批阅
const practicalPreviewStatuses = ref({}); // { questionId: previewStatus }
const practicalPreviewPaths = ref({}); // { questionId: previewPath }
const practicalArtifacts = ref({}); // { questionId: 当前不可变作品版本 }
const practicalDrafts = ref({}); // { questionId: 暂存文件凭证[] }
const practicalUploadStates = ref({});
const practicalFileLists = ref({});
const practicalUploaderRefs = new Map();
let practicalUploadEpoch = 0;
function setPracticalUploader(questionId, el) {
  if (el) practicalUploaderRefs.set(questionId, el);
  else practicalUploaderRefs.delete(questionId);
}
function resetPracticalUploads() {
  practicalUploadEpoch++;
  practicalUploaderRefs.forEach(el => { el.abort(); el.clearFiles(); });
  practicalAutoCommitTimers.forEach(clearTimeout);
  practicalAutoCommitTimers.clear();
  Object.keys(practicalPollingTimers).forEach(clearPracticalPolling);
  uploadingQuestionId.value = null;
  practicalDrafts.value = {};
  practicalFileLists.value = {};
  practicalUploadStates.value = {};
  submittingPracticalQuestionId.value = null;
}
watch(lessonId, resetPracticalUploads, { flush: 'sync' });
const practicalAutoCommitTimers = new Map();
const submittedAnswers = ref({}); // 学生已提交的答案 { questionId: { answer, score, previewStatus, previewPath } }
const uploadingQuestionId = ref(null); // 正在上传/转换的题目ID（用于显示loading）
const submittingPracticalQuestionId = ref(null);
const practicalPollingTimers = {};
const enteredTaskIds = new Set();
const workingTaskIds = new Set();

function reportTaskState(questionId, taskState) {
  if (!lessonId.value || !questionId) return Promise.resolve();
  return markClassroomTaskState({ lessonId: lessonId.value, questionId, taskState }).catch(() => undefined);
}

function markQuestionEntered(questionId) {
  if (enteredTaskIds.has(questionId) || submittedAnswers.value[questionId]) return;
  enteredTaskIds.add(questionId);
  reportTaskState(questionId, 'ENTERED');
}

function markQuestionWorking(questionId) {
  // 进页不再对每题打 ENTERED；学生真正开始作答时补记进入并上报作答中。
  markQuestionEntered(questionId);
  if (workingTaskIds.has(questionId) || submittedAnswers.value[questionId]) return;
  workingTaskIds.add(questionId);
  reportTaskState(questionId, 'WORKING');
}

function selectTheoryAnswer(questionId, answer) {
  if (theorySubmitted.value) return;
  answers.value[questionId] = answer;
  markQuestionWorking(questionId);
}

// 操作题总分
const practicalTotalScore = computed(() => {
  return practicalQuestions.value.reduce(
    (sum, q) => sum + (q.questionScore || 0),
    0
  );
});

// 打字题总分
const typingTotalScore = computed(() => {
  return typingQuestions.value.reduce(
    (sum, q) => sum + (q.questionScore || 0),
    0
  );
});

// 课程总分（所有题目分值之和）
const courseTotalScore = computed(() => {
  return allQuestions.value.reduce((sum, q) => sum + (q.questionScore || 0), 0);
});

// 我的得分（已提交题目的得分之和）
const courseMyScore = computed(() => {
  let total = 0;
  let hasAnyScore = false;

  // 打字题得分
  typingQuestions.value.forEach((q) => {
    const state = typingStates.value[q.questionId];
    if (state?.bestScore != null) {
      total += state.bestScore;
      hasAnyScore = true;
    }
  });

  // 理论测试得分
  if (theorySubmitted.value && theoryScore.value !== null) {
    total += theoryScore.value;
    hasAnyScore = true;
  }

  // 操作题得分（已批阅的）
  practicalQuestions.value.forEach((q) => {
    const score = isPythonPracticalQuestion(q)
      ? submittedAnswers.value[q.questionId]?.score
      : practicalScores.value[q.questionId];
    if (score !== null && score !== undefined) {
      total += score;
      hasAnyScore = true;
    }
  });

  return hasAnyScore ? total : null;
});

// 操作题我的得分
const practicalMyScore = computed(() => {
  let total = 0;
  let hasAnyScore = false;
  practicalQuestions.value.forEach((q) => {
    const score = isPythonPracticalQuestion(q)
      ? submittedAnswers.value[q.questionId]?.score
      : practicalScores.value[q.questionId];
    if (score !== null && score !== undefined) {
      total += score;
      hasAnyScore = true;
    }
  });
  return hasAnyScore ? total : null;
});

// 打字题我的得分
const typingMyScore = computed(() => {
  let total = 0;
  let hasAnyScore = false;
  typingQuestions.value.forEach((q) => {
    const state = typingStates.value[q.questionId];
    if (state?.bestScore != null) {
      total += state.bestScore;
      hasAnyScore = true;
    }
  });
  return hasAnyScore ? total : null;
});

// 上传配置
const uploadUrl = import.meta.env.VITE_APP_BASE_API + "/business/student-home/practical-upload";
const uploadHeaders = computed(() => {
  const token = getToken() || userStore.token;
  return token ? { Authorization: "Bearer " + token } : {};
});

function clearLockedPageState() {
  pwdDialogVisible.value = false;
  historyDialogVisible.value = false;
  wrongDialogVisible.value = false;
  feedbackVisible.value = false;
  studentToolVisible.value = false;
  flowchartDialogVisible.value = false;
  textPreviewVisible.value = false;
  activeLearningMode.value = "daily";
  hasGuideSheet.value = false;
  guideSheetBindingId.value = null;
  iotEnabled.value = false;
  textbookBookId.value = null;
  textbookSectionKey.value = null;
  lessonTools.value = [];
  residentTools.value = [];
  collaborationRooms.value = [];
  returnedTasks.value = [];
  typingRankEnabled.value = false;
  typingRankReady.value = {};
}

function handleLockedLogout() {
  userStore.logOut().then(() => {
    router.replace("/login");
  });
}

// 加载数据（silent=静默轮询：不触发整屏 loading，失败时保留现有页面状态）
let lessonFetchSequence = 0;
async function fetchData(opts = {}) {
  const sequence = ++lessonFetchSequence;
  const silent = opts && opts.silent === true;
  if (!silent) {
    loading.value = true;
  }
  accessCheckFailed.value = false;
  try {
    // 区域抽测检查失败时停止加载日常课程，避免网络异常导致优先级失效。
    const countyExamRes = await checkCurrentCountyExam();
    if (sequence !== lessonFetchSequence) return;
    if (countyExamRes.data?.hasExam && !countyExamRes.data?.ended) {
      companionExamBlocked.value = true;
      router.replace("/student/county-exam");
      return;
    }
    const res = await getCurrentLesson();
    if (sequence !== lessonFetchSequence) return;
    if (res.blockedByCountyExam) {
      companionExamBlocked.value = true;
      router.replace("/student/county-exam");
      return;
    }
    if (res.seatGuardBlocked) {
      clearLockedPageState();
      companionExamBlocked.value = false;
      hasLesson.value = true;
      seatGuardBlocked.value = true;
      seatGuard.value = res.seatGuard || {};
      seatGuardStore.syncFromLesson(res, userStore.id);
      lessonId.value = res.lessonId || null;
      lessonTitle.value = res.lessonTitle || "";
      lessonMode.value = res.lessonMode === "attendance" ? "attendance" : "assessment";
      studentInfo.value = res.studentInfo || {};
      allQuestions.value = [];
      submittedAnswers.value = {};
      hasTheory.value = false;
      hasPractical.value = false;
      theoryOpen.value = false;
      practicalOpen.value = false;
      return;
    }
    // 静默轮询只刷新课程闸门，避免每分钟重复打协作当前/历史。
    if (!silent) {
      try {
        const collaborationRes = await getCurrentCollaborationRooms();
        collaborationRooms.value = collaborationRes.data || collaborationRes || [];
      } catch (collaborationError) {
        collaborationRooms.value = [];
      }
    }
    if (res.hasLesson) await resolveMissingPracticalModes(res.questions || [], res.lessonId);
    if (sequence !== lessonFetchSequence) return;
    companionExamBlocked.value = false;
    hasLesson.value = res.hasLesson || false;
    seatGuardBlocked.value = false;
    seatGuard.value = {};
    seatGuardStore.syncFromLesson(res, userStore.id);
    hasGuideSheet.value = false;
    guideSheetBindingId.value = null;
    lessonMode.value = "assessment";
    teacherNote.value = "";
    checkedIn.value = false;
    checkinTime.value = null;
    iotEnabled.value = false;
    textbookBookId.value = null;
    textbookSectionKey.value = null;
    if (res.hasLesson) {
      const theoryChanged = Number(res.theoryRevision || 0) !== theoryRevision.value || lessonId.value !== res.lessonId;
      const typingChanged = Number(res.typingRevision || 0) !== typingRevision.value || lessonId.value !== res.lessonId;
      if (typingChanged) {
        const hadLoadedLesson = lessonId.value !== null && lessonId.value !== undefined;
        typingRankReady.value = {};
        for (const q of allQuestions.value) {
          if (q.questionType !== 'typing') continue;
          clearInterval(timerIntervals[q.questionId]);
          delete timerIntervals[q.questionId];
          clearTypingDraftTimer(q.questionId);
          if (hadLoadedLesson) {
            clearTypingLocalDraft(getTypingDraftOwnerId(), lessonId.value, q.questionId);
          }
          delete typingStates.value[q.questionId];
          delete answers.value[q.questionId];
        }
      }
      typingRevision.value = Number(res.typingRevision || 0);
      if (theoryChanged) {
        // 清掉旧轮理论选项，保留同课打字和操作题的本地状态。
        for (const q of allQuestions.value) {
          if (q.questionType === 'choice' || q.questionType === 'judgment') delete answers.value[q.questionId];
        }
      }
      theoryRevision.value = Number(res.theoryRevision || 0);
      lessonId.value = res.lessonId;
      lessonTitle.value = res.lessonTitle;
      lessonMode.value = res.lessonMode === "attendance" ? "attendance" : "assessment";
      teacherNote.value = res.teacherNote || "";
      checkedIn.value = Boolean(res.checkedIn);
      checkinTime.value = res.checkinTime || null;
      // 课程级物联网开关：只有教师开启后才显示「物联实验」入口。
      iotEnabled.value = Boolean(res.iotEnabled);
      textbookBookId.value = res.textbookBookId || null;
      textbookSectionKey.value = res.textbookSectionKey || null;
      guideSheetBindingId.value = res.guideSheetBindingId || res.guideSheetBinding?.bindingId || null;
      hasGuideSheet.value = Boolean(res.guideSheetEnabled && guideSheetBindingId.value);
      
      // 保存课程随机配置
      lessonConfig.value = {
        shuffleMode: res.shuffleMode ?? 0,
        randomChoiceCount: res.randomChoiceCount ?? 0,
        randomJudgmentCount: res.randomJudgmentCount ?? 0,
        randomContextCount: res.randomContextCount ?? 0,
      };
      
      // 应用随机逻辑
      const rawQuestions = res.questions || [];
      
      const studentId = res.studentInfo?.studentId || 0;
      allQuestions.value = applyGroupedRandomShuffle(
        rawQuestions, 
        lessonConfig.value, 
        studentId, 
        res.lessonId
      );
      
      studentInfo.value = res.studentInfo || {};
      submittedAnswers.value = res.submittedAnswers || {};
      // 学生实验工具与题目开放开关（班级x当前课程，推进默认开放）
      lessonTools.value = res.studentTools?.lessonTools || [];
      residentTools.value = res.studentTools?.residentTools || [];
      theoryOpen.value = Boolean(res.theoryOpen);
      practicalOpen.value = Boolean(res.practicalOpen);
      hasTheory.value = Boolean(res.hasTheory);
      hasPractical.value = Boolean(res.hasPractical);
      initTypingStates();
      initPracticalStates(); // 初始化操作题状态
      initTheoryState(); // 初始化理论测试状态（检查是否已提交）
      typingRankEnabled.value = res.typingRankEnabled !== false;
      if (typingChanged) {
        typingQuestions.value.forEach((q) => bumpTypingRankRefresh(q.questionId));
      }
    } else {
      typingRankEnabled.value = false;
      typingRankReady.value = {};
    }
  } catch (err) {
    if (sequence !== lessonFetchSequence) return;
    // 静默轮询失败不清空现有状态，下个周期再试；避免一次网络抖动抹掉整页课程
    if (silent) {
      return;
    }
    // 抽测状态无法确认时保持关闭，禁止回落到日常课程。
    accessCheckFailed.value = true;
    hasLesson.value = false;
    typingRankEnabled.value = false;
    typingRankReady.value = {};
    hasGuideSheet.value = false;
    guideSheetBindingId.value = null;
    lessonMode.value = "assessment";
    teacherNote.value = "";
    checkedIn.value = false;
    checkinTime.value = null;
    iotEnabled.value = false;
    textbookBookId.value = null;
    textbookSectionKey.value = null;
    allQuestions.value = [];
    lessonTools.value = [];
    residentTools.value = [];
    theoryOpen.value = false;
    practicalOpen.value = false;
    hasTheory.value = false;
    hasPractical.value = false;
    activeLearningMode.value = 'daily';
  } finally {
    if (sequence === lessonFetchSequence) loading.value = false;
  }
}

async function handleStudentCheckin() {
  if (!lessonId.value || checkinLoading.value) return;
  checkinLoading.value = true;
  try {
    const res = await studentCheckin(lessonId.value);
    checkedIn.value = true;
    checkinTime.value = res.checkinTime || new Date().toISOString();
    ElMessage.success(res.msg || "签到成功");
  } catch (e) {
    // request 拦截器通常已提示
  } finally {
    checkinLoading.value = false;
  }
}

async function handleSeatSwitchRequest() {
  if (!lessonId.value || seatSwitchSubmitting.value) return;
  seatSwitchSubmitting.value = true;
  try {
    const response = await requestClassroomSeatSwitch(lessonId.value, seatSwitchReason.value);
    const request = response?.data?.request;
    if (request) {
      seatGuard.value = { ...seatGuard.value, pendingRequest: request };
    }
    seatSwitchReason.value = '';
    ElMessage.success(response?.data?.message || '换机申请已提交，请等待任课教师确认');
  } catch {
    // 统一请求层已提示原因。
  } finally {
    seatSwitchSubmitting.value = false;
  }
}

// 初始化操作题状态（加载已提交的作品）
function initPracticalStates() {
  [...filePracticalQuestions.value, ...flowchartPracticalQuestions.value].forEach((q) => {
    syncPracticalSubmission(q.questionId, submittedAnswers.value[q.questionId]);
  });
}

function syncPracticalSubmission(questionId, submitted) {
  if (submitted && submitted.answer) {
    practicalUploads.value[questionId] = submitted.answer;
    practicalScores.value[questionId] = submitted.score;
    practicalPreviewPaths.value[questionId] = submitted.previewPath || "";
    practicalPreviewStatuses.value[questionId] = submitted.previewStatus || (submitted.previewPath ? "success" : "");
    practicalArtifacts.value[questionId] = submitted.artifact || null;
  } else {
    delete practicalUploads.value[questionId];
    delete practicalScores.value[questionId];
    delete practicalPreviewStatuses.value[questionId];
    delete practicalPreviewPaths.value[questionId];
    delete practicalArtifacts.value[questionId];
  }
}

function clearPracticalPolling(questionId) {
  if (practicalPollingTimers[questionId]) {
    clearTimeout(practicalPollingTimers[questionId]);
    delete practicalPollingTimers[questionId];
  }
}

async function refreshPracticalSubmission(questionId) {
  const epoch = practicalUploadEpoch;
  const requestedLesson = lessonId.value;
  const res = await getCurrentLesson();
  if (epoch !== practicalUploadEpoch || requestedLesson !== lessonId.value || String(res.lessonId) !== String(requestedLesson)) return null;
  const latestAnswers = res.submittedAnswers || {};
  submittedAnswers.value = latestAnswers;
  const submitted = latestAnswers[questionId];
  syncPracticalSubmission(questionId, submitted);
  return submitted;
}

function schedulePracticalPreviewPolling(questionId, attempt = 0) {
  clearPracticalPolling(questionId);
  const epoch = practicalUploadEpoch;
  practicalPollingTimers[questionId] = setTimeout(async () => {
    if (epoch !== practicalUploadEpoch) return;
    try {
      const submitted = await refreshPracticalSubmission(questionId);
      if (epoch !== practicalUploadEpoch) return;
      const previewStatus = submitted?.previewStatus || "";
      if (previewStatus === "success" || submitted?.previewPath) {
        uploadingQuestionId.value = null;
        ElMessage.success("转换完成，可以预览了");
        clearPracticalPolling(questionId);
        return;
      }
      if (previewStatus === "failed") {
        uploadingQuestionId.value = null;
        ElMessage.warning("作品已上传，预览暂不可用，请先下载原文件查看");
        clearPracticalPolling(questionId);
        return;
      }
      if (attempt >= 9) {
        uploadingQuestionId.value = null;
        ElMessage.info("作品已上传，服务器仍在转换预览，稍后刷新页面即可查看最新状态");
        clearPracticalPolling(questionId);
        return;
      }
      schedulePracticalPreviewPolling(questionId, attempt + 1);
    } catch (error) {
      if (epoch !== practicalUploadEpoch) return;
      uploadingQuestionId.value = null;
      clearPracticalPolling(questionId);
      ElMessage.warning("已上传作品，但刷新转换状态失败，请稍后查看");
    }
  }, 2000);
}

// 初始化理论测试状态（检查是否已提交）
function initTheoryState() {
  theorySubmitted.value = false;
  theoryScore.value = null;
  // 检查是否有任何理论题已提交
  let hasSubmitted = false;
  let totalScore = 0;

  theoryQuestions.value.forEach((q) => {
    const submitted = submittedAnswers.value[q.questionId];
    if (submitted) {
      hasSubmitted = true;
      totalScore += submitted.score || 0;
      // 恢复已提交的答案到界面
      if (submitted.answer) {
        answers.value[q.questionId] = normalizeQuestionAnswer(
          q.questionType,
          submitted.answer
        );
      }
    }
  });

  if (hasSubmitted) {
    theorySubmitted.value = true;
    theoryScore.value = totalScore;
  }
}

const typingDraftTimers = {};

function getTypingDraftOwnerId() {
  return (
    userStore.id ||
    studentInfo.value?.userId ||
    (studentInfo.value?.studentId ? `stu-${studentInfo.value.studentId}` : "")
  );
}

function clearTypingDraftTimer(qid) {
  if (typingDraftTimers[qid]) {
    clearTimeout(typingDraftTimers[qid]);
    delete typingDraftTimers[qid];
  }
}

function saveTypingDraftState(qid, overrides = {}) {
  const state = typingStates.value[qid];
  const ownerId = getTypingDraftOwnerId();
  if (!state || !ownerId || !lessonId.value || !state.started || state.submitted) return;
  const text = answers.value[qid] || "";
  const pendingSubmit = overrides.pendingSubmit ?? Boolean(state.pendingSubmit);
  if (!text && !pendingSubmit) return;
  const durationLimit = Number(state.durationLimit || 600);
  const elapsedSeconds = Math.min(durationLimit, Math.max(0, durationLimit - Number(state.timeLeft || 0)));
  saveTypingLocalDraft({
    ownerUserId: ownerId,
    lessonId: lessonId.value,
    questionId: qid,
    typingRevision: typingRevision.value,
    text,
    elapsedSeconds,
    durationLimit,
    pendingSubmit,
    isRetry: Boolean(state.isRetry),
    baselineServerSubmitTimeMs: Number(state.baselineServerSubmitTimeMs || 0),
    restoreCount: Number(state.restoreCount || 0),
    totalGraceSeconds: Number(state.totalGraceSeconds || 0),
    allowElapsedReset: overrides.allowElapsedReset === true,
  });
}

function scheduleTypingDraftSave(qid) {
  clearTypingDraftTimer(qid);
  const text = answers.value[qid] || "";
  // 首个字符立刻落盘，后续连续敲击做短节流，避免卡顿与丢字。
  if (text.length <= 1) {
    saveTypingDraftState(qid);
    return;
  }
  typingDraftTimers[qid] = setTimeout(() => {
    delete typingDraftTimers[qid];
    saveTypingDraftState(qid);
  }, 500);
}

function flushAllTypingDrafts() {
  Object.keys(typingStates.value || {}).forEach((qid) => {
    clearTypingDraftTimer(qid);
    saveTypingDraftState(Number(qid) || qid);
  });
}

function initTypingStates() {
  let restoredPending = false;
  let restoredActive = false;
  typingQuestions.value.forEach((q) => {
    // 同一课程静默刷新时，正在作答的状态和计时器必须保持同一个对象。
    const activeState = typingStates.value[q.questionId];
    if (activeState?.started && !activeState.submitted) return;
    // 检查是否已提交过答案
    const submitted = submittedAnswers.value[q.questionId];
    const hasSubmitted = !!submitted;
    const completedCount = submitted?.answer?.length || 0;
    const correctCount = (submitted?.answer || '').split('').reduce(
      (count, char, index) => count + Number(char === q.questionContent?.[index]), 0);
    const durationLimit = (q.typingDuration || 10) * 60;
    const serverSubmitTimeMs = typeof parseServerSubmitTimeMs === 'function' ? parseServerSubmitTimeMs(submitted) : 0;

    typingStates.value[q.questionId] = {
      started: hasSubmitted, // 如果已提交，则标记为已开始，显示"重新打字"按钮
      finished: hasSubmitted,
      submitted: hasSubmitted,
      pendingSubmit: false,
      isRetry: false,
      baselineServerSubmitTimeMs: serverSubmitTimeMs,
      restoreCount: 0,
      totalGraceSeconds: 0,
      startTime: 0,
      timeLeft: hasSubmitted ? 0 : durationLimit,
      durationLimit,
      completedCount,
      errorCount: completedCount - correctCount,
      correctCount,
      accuracy: submitted?.accuracyRate ?? 100,
      speed: submitted?.typingSpeed ?? 0,
      progress: submitted?.completionRate ?? 0,
      submitting: false,
      myScore: hasSubmitted ? (submitted.score || 0) : 0,
      bestScore: hasSubmitted ? (submitted.score || 0) : null,
      bestSpeed: submitted?.typingSpeed ?? null,
      bestAccuracy: submitted?.accuracyRate ?? null,
      bestCompletion: submitted?.completionRate ?? null,
      history: null,
    };

    // 如果已提交，恢复之前的文本；本页已经打过内容的输入框必须保留。
    // 服务端打字答案按“历史最佳”保存并返回，重打低分时返回的是更短的旧答案，
    // 静默刷新若直接覆盖，学生看到的就是“打了一行突然被删掉半行”。
    if (hasSubmitted && submitted.answer) {
      if (!answers.value[q.questionId]) {
        answers.value[q.questionId] = submitted.answer;
      }
      // 已提交记录读取服务端保存的统计，不能拿题目时长重新推算历史速度。
    } else {
      answers.value[q.questionId] = "";
    }

    const ownerId = typeof getTypingDraftOwnerId === 'function' ? getTypingDraftOwnerId() : "";
    const draft = (ownerId && typeof loadTypingLocalDraft === 'function')
      ? loadTypingLocalDraft({
          ownerUserId: ownerId,
          lessonId: lessonId.value,
          questionId: q.questionId,
          typingRevision: typingRevision.value,
        })
      : null;

    if (draft && typeof resolveTypingDraftRestore === 'function') {
      const decision = resolveTypingDraftRestore({
        draft,
        hasSubmitted,
        serverSubmitTimeMs,
        durationLimit,
      });
      if (decision.action === 'clear') {
        if (typeof clearTypingLocalDraft === 'function') {
          clearTypingLocalDraft(ownerId, lessonId.value, q.questionId);
        }
      } else if (decision.action === 'restore_pending_submit' || decision.action === 'restore_active') {
        const state = typingStates.value[q.questionId];
        state.started = true;
        state.finished = false;
        state.submitted = false;
        state.pendingSubmit = decision.action === 'restore_pending_submit';
        state.isRetry = Boolean(decision.isRetry && hasSubmitted);
        state.baselineServerSubmitTimeMs = Number(decision.baselineServerSubmitTimeMs || serverSubmitTimeMs || 0);
        state.restoreCount = Number(decision.restoreCount || 0);
        state.totalGraceSeconds = Number(decision.totalGraceSeconds || 0);
        state.timeLeft = decision.timeLeft;
        state.startTime = Date.now();
        answers.value[q.questionId] = decision.text;
        updateTypingStats(q.questionId, decision.text);
        if (typeof saveTypingDraftState === 'function') {
          saveTypingDraftState(q.questionId, { pendingSubmit: state.pendingSubmit });
        }
        if (state.pendingSubmit) {
          restoredPending = true;
        } else {
          startTypingTimer(q.questionId);
          restoredActive = true;
        }
      }
    }
  });
  if (restoredPending && ElMessage?.warning) {
    ElMessage.warning("已自动恢复上次未提交的打字内容，请点击「提交打字成绩」完成提交");
  } else if (restoredActive && ElMessage?.info) {
    ElMessage.info("已自动恢复上次未提交的打字草稿，可继续打字");
  }
}

// ================== 打字逻辑 ==================

function startTypingTimer(qid) {
  const state = typingStates.value[qid];
  if (!state || state.submitted || state.pendingSubmit) return;
  if (timerIntervals[qid]) {
    clearInterval(timerIntervals[qid]);
  }
  timerIntervals[qid] = setInterval(() => {
    if (state.timeLeft > 0) {
      state.timeLeft--;
      updateTypingStats(qid, answers.value[qid] || "");
      const elapsed = state.durationLimit - state.timeLeft;
      if (elapsed % 5 === 0 && typeof saveTypingDraftState === 'function') {
        saveTypingDraftState(qid);
      }
    } else {
      // 时间到，自动提交
      autoSubmitTyping(qid);
    }
  }, 1000);
}

// 点击"开始练习"按钮
function startTypingPractice(qid) {
  markQuestionWorking(qid);
  const state = typingStates.value[qid];
  if (!state || state.started) return;

  state.started = true;
  state.startTime = Date.now();

  // 实时榜按本轮开始时间计算进度；等待开始接口重置基准后再开启本轮实时上报，避免带入上一轮计时。
  if (typeof typingRankReady !== "undefined") typingRankReady.value[qid] = false;
  if (typeof startTypingRank === "function") {
    const rankSeq = (typingRankStartSeq[qid] = (typingRankStartSeq[qid] || 0) + 1);
    startTypingRank({ lessonId: lessonId.value, questionId: qid })
      .then((res) => {
        if (typingRankStartSeq[qid] !== rankSeq) return;
        if (res?.data?.enabled === false) {
          typingRankEnabled.value = false;
          return;
        }
        typingRankEnabled.value = true;
        if (state.started && !state.submitted) {
          typingRankReady.value[qid] = true;
        }
        bumpTypingRankRefresh(qid);
      })
      .catch(() => {
        // 偶发网络抖动不销毁排行榜；保持仅拉取榜单快照，待下一轮或交卷刷新。
      });
  }

  // 聚焦输入框
  nextTick(() => {
    const inputEl = inputRefs.value[qid];
    if (inputEl) inputEl.focus();
  });

  // 开始倒计时
  startTypingTimer(qid);
}

// 点击"重新打字"按钮
function restartTyping(qid) {
  const state = typingStates.value[qid];
  const question = allQuestions.value.find((q) => q.questionId === qid);
  if (!state || !question) return;

  // 清除旧计时器与旧轮次草稿
  if (timerIntervals[qid]) {
    clearInterval(timerIntervals[qid]);
  }
  if (typeof clearTypingDraftTimer === 'function') {
    clearTypingDraftTimer(qid);
  }
  if (typeof clearTypingLocalDraft === 'function' && typeof getTypingDraftOwnerId === 'function') {
    clearTypingLocalDraft(getTypingDraftOwnerId(), lessonId.value, qid);
  }

  // 重置状态
  state.started = false;
  state.finished = false;
  state.submitted = false;
  state.pendingSubmit = false;
  state.isRetry = state.bestScore != null;
  state.baselineServerSubmitTimeMs = typeof parseServerSubmitTimeMs === 'function'
    ? parseServerSubmitTimeMs(submittedAnswers.value[qid])
    : 0;
  state.restoreCount = 0;
  state.totalGraceSeconds = 0;
  state.timeLeft = (question.typingDuration || 10) * 60;
  state.durationLimit = state.timeLeft;
  state.completedCount = 0;
  state.errorCount = 0;
  state.correctCount = 0;
  state.accuracy = 100;
  state.speed = 0;
  state.progress = 0;
  state.submitting = false;
  // 只重置本次练习；已保存的本轮最高分继续计入课程总分。

  // 清空输入
  answers.value[qid] = "";
  
  // 自动开始
  startTypingPractice(qid);
}

// 禁止粘贴，提示用户
function handlePasteBlock() {
  ElMessage.warning("打字练习禁止使用粘贴功能，请手动输入");
}

function handleTypingInput(qid, val) {
  const state = typingStates.value[qid];
  if (!state?.started || state.submitted || state.pendingSubmit) return;
  markQuestionWorking(qid);
  updateTypingStats(qid, val);
  if (typeof scheduleTypingDraftSave === 'function') {
    scheduleTypingDraftSave(qid);
  }

  // 检测是否打完所有字
  const question = allQuestions.value.find((q) => q.questionId === qid);
  const original = question?.questionContent || "";

  // 原文取不到时不能按“长度达标”自动交卷，否则会把空内容或半截内容直接交出去。
  if (original.length > 0 && val.length >= original.length) {
    // 打完了，自动提交
    autoSubmitTyping(qid);
  }
}

function updateTypingStats(qid, inputVal) {
  const state = typingStates.value[qid];
  if (!state) return;

  const question = allQuestions.value.find((q) => q.questionId === qid);
  const original = question?.questionContent || "";

  let correct = 0;
  let error = 0;

  for (let i = 0; i < inputVal.length; i++) {
    if (i >= original.length) break;
    if (inputVal[i] === original[i]) {
      correct++;
    } else {
      error++;
    }
  }

  state.completedCount = inputVal.length;
  state.correctCount = correct;
  state.errorCount = error;
  state.accuracy =
    inputVal.length > 0 ? ((correct / inputVal.length) * 100).toFixed(1) : 100;

  const timeElapsed = state.durationLimit - state.timeLeft;
  const minutes = timeElapsed > 0 ? timeElapsed / 60 : 1 / 60;
  state.speed = (correct / minutes).toFixed(1);
  state.progress =
    original.length > 0 ? ((correct / original.length) * 100).toFixed(1) : 0;
}

// 自动提交（打完或时间到）
function autoSubmitTyping(qid) {
  const state = typingStates.value[qid];
  if (!state || state.submitted || state.submitting) return;

  state.submitting = true;

  // 停止计时并先落盘待补交草稿，防止交卷遇 401 或网络中断丢字。
  if (timerIntervals[qid]) {
    clearInterval(timerIntervals[qid]);
  }
  if (typeof clearTypingDraftTimer === 'function') {
    clearTypingDraftTimer(qid);
  }
  state.finished = true;
  if (typeof saveTypingDraftState === 'function') {
    saveTypingDraftState(qid, { pendingSubmit: true });
  }

  // 提交到后端
  const question = allQuestions.value.find((q) => q.questionId === qid);
  const submitData = { [qid]: answers.value[qid] };

  // 计算实际耗时（秒）
  // 必须使用 state.durationLimit（秒单位），而非 question.typingDuration（分钟单位）
  const durationLimit = state.durationLimit;
  let timeSpent = 0;

  if (
    durationLimit > 0 &&
    state.timeLeft !== undefined &&
    state.timeLeft >= 0
  ) {
    timeSpent = durationLimit - state.timeLeft; // 例如：300 - 253 = 47秒
  } else {
    timeSpent = 1; // 兜底
  }

  // 边界检查
  if (timeSpent > durationLimit) timeSpent = durationLimit;
  if (timeSpent < 1) timeSpent = 1;

  const submitTimes = { [qid]: timeSpent };
  const submittingLessonId = lessonId.value;
  const submittingRevision = typingRevision.value;
  const submittingOwnerId = typeof getTypingDraftOwnerId === 'function' ? getTypingDraftOwnerId() : "";

  // 打字详情统计
  const typingStats = {
    [qid]: {
      typingSpeed: Math.round(parseFloat(state.speed) || 0), // 字符/分钟
      accuracyRate: parseFloat(state.accuracy) || 0, // 正确率 %
      completionRate: parseFloat(state.progress) || 0, // 完成率 %
    },
  };

  submitAnswersApi({
    lessonId: lessonId.value,
    answers: submitData,
    answerTimes: submitTimes,
    typingStats: typingStats, // 新增：打字详情
    typingRevision: typingRevision.value,
  })
    .then((res) => {
      // 教师重置轮次或切课后，旧请求的迟到响应不能恢复旧分。
      if (lessonId.value !== submittingLessonId || typingRevision.value !== submittingRevision
          || typingStates.value[qid] !== state) return;
      state.submitted = true;
      state.submitting = false;
      state.pendingSubmit = false;
      if (typeof clearTypingLocalDraft === 'function' && submittingOwnerId) {
        clearTypingLocalDraft(submittingOwnerId, submittingLessonId, qid);
      }
      const best = res.typingResults?.[qid];
      state.myScore = Number(best?.score ?? res.totalScore ?? 0);
      state.bestScore = state.myScore;
      if (best) {
        state.bestSpeed = best.typingSpeed;
        state.bestAccuracy = best.accuracyRate;
        state.bestCompletion = best.completionRate;
        state.history = best.typingHistory || null;
        submittedAnswers.value[qid] = best;
      }
      if (typeof typingRankReady !== "undefined") typingRankReady.value[qid] = false;
      if (typeof bumpTypingRankRefresh === "function") bumpTypingRankRefresh(qid);
      const historyDelta = Number(state.history?.speedDelta)
      if (state.history?.isBaseline) {
        ElMessage.success(`打字成绩已提交！已建立个人基准：${state.history.currentSpeed} 字/分`);
      } else if (Number.isFinite(historyDelta) && historyDelta > 0) {
        ElMessage.success(`打字成绩已提交！比历史最高更快 ${historyDelta} 字/分`);
      } else {
        ElMessage.success(`打字成绩已提交！本轮最高: ${state.bestScore}分`);
      }
    })
    .catch((error) => {
      state.submitting = false;
      state.finished = false;
      if (String(error?.message || error).includes('打字重做')) {
        if (typeof clearTypingLocalDraft === 'function' && submittingOwnerId) {
          clearTypingLocalDraft(submittingOwnerId, submittingLessonId, qid);
        }
        fetchData();
        return;
      }
      state.pendingSubmit = true;
      if (typeof saveTypingDraftState === 'function') {
        saveTypingDraftState(qid, { pendingSubmit: true });
      }
      if (typeof isSessionExpiredError === 'function' && isSessionExpiredError(error)) {
        ElMessage.warning("登录状态已失效，当前打字内容已暂存在本机，请重新登录后点击提交");
        return;
      }
      ElMessage.error("提交失败，内容已暂存本机，请手动点击提交按钮重试");
    });
}

// 手动点击提交
function submitTyping(q) {
  const state = typingStates.value[q.questionId];
  if (!state?.started) {
    ElMessage.warning("请先点击开始练习");
    return;
  }
  if (state.submitted) {
    ElMessage.info("成绩已提交，如需重新打字请点击「重新打字」");
    return;
  }
  if (state.submitting) {
    ElMessage.info("成绩正在提交，请稍候");
    return;
  }

  ElMessageBox.confirm("确定提交当前打字成绩吗？", "提示", { type: "info" })
    .then(() => {
      autoSubmitTyping(q.questionId);
    })
    .catch(() => {});
}

function getCharClass(qid, idx) {
  const inputVal = answers.value[qid] || "";
  const question = allQuestions.value.find((q) => q.questionId === qid);
  const original = question?.questionContent || "";

  if (idx >= inputVal.length) {
    const state = typingStates.value[qid];
    if (idx === inputVal.length && state?.started && !state?.submitted) {
      return "char-pending char-current";
    }
    return "char-pending";
  }
  if (inputVal[idx] === original[idx]) return "char-correct";
  return "char-error";
}

// ================== 理论测试逻辑 ==================

function submitTheory() {
  if (theorySubmitting.value) return;
  // 检查是否已经提交过
  if (theorySubmitted.value) {
    ElMessage.warning("理论测试已提交，不可重复提交");
    return;
  }

  const theoryQuestionMap = new Map(
    theoryQuestions.value.map((q) => [q.questionId, q])
  );
  const ids = theoryQuestions.value.map((q) => q.questionId);
  const submitData = {};
  const submittedLessonId = lessonId.value;
  const submittedRevision = theoryRevision.value;
  let answeredCount = 0;

  ids.forEach((id) => {
    submitData[id] = '';
    if (answers.value[id]) {
      const question = theoryQuestionMap.get(id);
      submitData[id] = normalizeQuestionAnswer(
        question?.questionType,
        answers.value[id]
      );
      answeredCount++;
    }
  });

  if (answeredCount === 0) {
    ElMessage.warning("请至少完成一道题目");
    return;
  }

  theorySubmitting.value = true;
  ElMessageBox.confirm(
    `已完成 ${answeredCount}/${theoryQuestions.value.length} 道题目，确定提交吗？`,
    "提示",
    { type: "warning" }
  ).then(() => {
    if (submittedLessonId !== lessonId.value || submittedRevision !== theoryRevision.value) {
      ElMessage.warning('测试已更新，请重新作答');
      return;
    }
    return submitAnswersApi({
      lessonId: submittedLessonId,
      theoryRevision: submittedRevision,
      answers: submitData,
    }).then((res) => {
      if (submittedLessonId !== lessonId.value || submittedRevision !== theoryRevision.value) return;
      // 交卷成功后，忽略交卷前发起的查询，防止旧响应恢复未提交状态。
      lessonFetchSequence++;
      loading.value = false;
      theoryScore.value = res.totalScore || 0;
      theorySubmitted.value = true;
      ElMessage.success(
        `提交成功！理论测试得分: ${res.totalScore}/${theoryTotalScore.value}`
      );
    });
  }).catch((error) => {
    if (error === 'cancel' || error === 'close') return;
    if (isSessionExpiredError(error)) {
      ElMessage.warning("登录状态已失效，请重新登录后再提交理论测试");
      return;
    }
    fetchData({ silent: true });
  }).finally(() => { theorySubmitting.value = false; });
}

// ================== 公共逻辑 ==================

function formatTime(seconds) {
  const min = Math.floor(seconds / 60);
  const sec = seconds % 60;
  return `${min}分${sec.toString().padStart(2, "0")}秒`;
}

// ================== 操作题逻辑 ==================

// 获取文件名
function getFileName(filePath) {
  if (!filePath) return "";
  return filePath.split("/").pop();
}

// 下载素材文件
function downloadMaterial(filePath, originalFileName) {
  if (!filePath) return;
  Download.resource(filePath, `课堂题目素材_${originalFileName || getFileName(filePath)}`);
}

function getPracticalAllowedExtensions(question) {
  const configured = String(question?.practicalAllowedExtensions || "").toLowerCase()
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);
  return configured.length
    ? configured
    : ["doc", "docx", "pdf", "ppt", "pptx", "xls", "xlsx", "jpg", "jpeg", "png"];
}

function canUpdatePractical(questionId) {
  return practicalScores.value[questionId] == null || submittedAnswers.value[questionId]?.taskState === 'RETURNED';
}

function getStudentMaterials(question) {
  if (Array.isArray(question?.practicalMaterials) && question.practicalMaterials.length) {
    return question.practicalMaterials;
  }
  return question?.filePath ? [{ resourcePath: question.filePath }] : [];
}

function getPracticalAccept(question) {
  return getPracticalAllowedExtensions(question).map((item) => `.${item}`).join(",");
}

function getPracticalUploadLimit(question) {
  return Math.min(Math.max(Number(question?.practicalImageMaxCount || 10), 1), 10);
}

function beforePracticalUpload(question, file) {
  if (submittingPracticalQuestionId.value) return false;
  if (String(file?.name || '').length > practicalFileNameLimit) {
    ElMessage.error(`文件名不能超过${practicalFileNameLimit}个字符（含扩展名），请缩短文件名后重新上传`);
    return false;
  }
  markQuestionWorking(question.questionId);
  const extension = String(file?.name || "").split(".").pop().toLowerCase();
  if (!getPracticalAllowedExtensions(question).includes(extension)) {
    ElMessage.error(`当前题目不允许上传 .${extension || "未知"} 文件`);
    return false;
  }
  if (['txt', 'html', 'htm', 'py'].includes(extension) && file.size > 2 * 1024 * 1024) {
    ElMessage.error("文本、网页和 Python 文件不能超过 2 MiB");
    return false;
  }
  if (file.size > 50 * 1024 * 1024) {
    ElMessage.error("单个文件不能超过 50MB");
    return false;
  }
  const state = practicalUploadStates.value[question.questionId] || { pendingFileUids: new Set(), failed: false };
  if (!state.pendingFileUids.size) state.failed = false;
  state.pendingFileUids.add(file.uid);
  practicalUploadStates.value[question.questionId] = state;
  clearPracticalAutoCommit(question.questionId);
  return true;
}

function getPracticalDrafts(questionId) {
  return practicalDrafts.value[questionId] || [];
}

function removePracticalDraft(questionId, index) {
  const drafts = [...getPracticalDrafts(questionId)];
  const [removed] = drafts.splice(index, 1);
  practicalFileLists.value[questionId] = (practicalFileLists.value[questionId] || []).filter(file => file.uid !== removed?.uid);
  practicalDrafts.value[questionId] = drafts;
}

function clearPracticalAutoCommit(questionId) {
  const timer = practicalAutoCommitTimers.get(questionId);
  if (timer) {
    clearTimeout(timer);
    practicalAutoCommitTimers.delete(questionId);
  }
}

function schedulePracticalAutoCommit(question) {
  const questionId = question.questionId;
  clearPracticalAutoCommit(questionId);
  // 同一次选择多张图片时，等待全部上传回调结束后再合并为一个作品版本。
  practicalAutoCommitTimers.set(questionId, setTimeout(() => {
    practicalAutoCommitTimers.delete(questionId);
    const state = practicalUploadStates.value[questionId];
    if (submittingPracticalQuestionId.value) { schedulePracticalAutoCommit(question); return; }
    if (!state?.pendingFileUids.size && !state?.failed) {
      commitPracticalArtifact(question).catch((error) => {
        if (isSessionExpiredError(error)) {
          ElMessage.warning("登录状态已失效，请重新登录后再提交作品");
          return;
        }
        ElMessage.error("作品提交失败，请重新选择文件后再试");
      });
    }
  }, 200));
}

// 上传成功后立即提交，避免学生再做一次重复的“确认提交”操作。
function handleUploadSuccess(questionId, res, file) {
  const state = practicalUploadStates.value[questionId];
  if (!state?.pendingFileUids.has(file?.uid)) return;
  state.pendingFileUids.delete(file.uid);
  if (res.code === 200) {
    practicalDrafts.value[questionId] = [
      ...getPracticalDrafts(questionId),
      {
        uid: file.uid,
        uploadToken: res.uploadToken,
        originalFileName: res.newFileName || file?.name || getFileName(res.fileName),
        fileKind: res.fileKind,
        fileExtension: res.fileExtension,
        fileSize: res.fileSize,
      },
    ];
    schedulePracticalAutoCommit({ questionId });
  } else {
    if (state) state.failed = true;
    practicalFileLists.value[questionId] = (practicalFileLists.value[questionId] || []).filter(item => item.uid !== file.uid);
    if (notifyPracticalUploadSessionExpired(res)) {
      ElMessage.warning("登录状态已失效，请重新登录后再上传作品");
    } else {
      ElMessage.error(res.msg || "上传失败");
    }
  }
}

async function retryPracticalArtifact(question) {
  try { await commitPracticalArtifact(question); }
  catch (error) {
    if (isSessionExpiredError(error)) {
      ElMessage.warning("登录状态已失效，请重新登录后重试提交作品");
      return;
    }
    ElMessage.error('作品提交失败，文件已保留，请稍后重试');
  }
}

async function commitPracticalArtifact(question) {
  const questionId = question.questionId;
  const drafts = getPracticalDrafts(questionId);
  if (!drafts.length || submittingPracticalQuestionId.value || practicalUploadStates.value[questionId]?.pendingFileUids.size) return;
  const epoch = practicalUploadEpoch;
  const submittedLesson = lessonId.value;
  const active = () => epoch === practicalUploadEpoch && submittedLesson === lessonId.value;
  submittingPracticalQuestionId.value = questionId;
  try {
    if (practicalScores.value[questionId] != null) {
      try {
        await ElMessageBox.confirm(
          '新作品提交成功后，原分数将清除，等待老师重新批改；取消或提交失败会保留原作品和分数。',
          '重新提交作业', { type: 'warning', confirmButtonText: '提交新作品', cancelButtonText: '保留原作业' }
        );
      } catch (action) {
        if (action === 'cancel' || action === 'close') return;
        throw action;
      }
      if (!active()) return;
    }
    const result = await submitPracticalArtifact({
      lessonId: lessonId.value,
      questionId,
      expectedVersionId: practicalArtifacts.value[questionId]?.versionId || null,
      uploadTokens: drafts.map((item) => item.uploadToken),
    });
    if (!active()) return;
    // 提交已成功即清除页面旧分；预览或后续刷新失败不能把旧分留在新作品上。
    const artifact = result.data;
    const primary = artifact?.attachments?.[0];
    const current = {
      ...submittedAnswers.value[questionId], score: null, taskState: 'SUBMITTED',
      artifact, answer: primary?.resourcePath,
      previewStatus: primary?.previewStatus, previewPath: primary?.previewPath,
    };
    submittedAnswers.value[questionId] = current;
    syncPracticalSubmission(questionId, current);
    const submittedUids = new Set(drafts.map(item => item.uid));
    practicalDrafts.value[questionId] = getPracticalDrafts(questionId).filter(item => !submittedUids.has(item.uid));
    practicalFileLists.value[questionId] = (practicalFileLists.value[questionId] || []).filter(item => !submittedUids.has(item.uid));
    uploadingQuestionId.value = questionId;
    let submitted;
    try {
      submitted = await refreshPracticalSubmission(questionId);
    } catch {
      if (active()) {
        uploadingQuestionId.value = null;
        ElMessage.warning('新作品已提交，等待老师重新批改；状态刷新失败，请稍后刷新页面查看。');
        schedulePracticalPreviewPolling(questionId);
      }
      return;
    }
    if (!active()) return;
    const previewStatus = submitted?.previewStatus || "";
    if (previewStatus === "unsupported") {
      uploadingQuestionId.value = null;
      ElMessage.success("作品提交成功，压缩包可下载查看");
    } else if (previewStatus === "success" || submitted?.previewPath) {
      uploadingQuestionId.value = null;
      ElMessage.success("作品提交成功，可以直接预览");
    } else {
      ElMessage.success("作品提交成功，预览正在后台生成");
      schedulePracticalPreviewPolling(questionId);
    }
  } finally {
    if (active()) submittingPracticalQuestionId.value = null;
  }
}

function handleUploadError(questionId, error, file) {
  const state = practicalUploadStates.value[questionId];
  if (!state?.pendingFileUids.has(file?.uid)) return;
  if (state) {
    state.pendingFileUids.delete(file.uid);
    state.failed = true;
  }
  practicalFileLists.value[questionId] = (practicalFileLists.value[questionId] || []).filter(item => item.uid !== file.uid);
  if (notifyPracticalUploadSessionExpired(error)) {
    ElMessage.warning("登录状态已失效，请重新登录后再上传作品");
  } else {
    ElMessage.error("上传失败，请重试");
  }
}

function handleUploadExceed(question) {
  ElMessage.warning(`图片作品最多 ${getPracticalUploadLimit(question)} 张，Office/PDF 只能选择 1 个`);
}

function getPracticalAttachments(questionId) {
  const attachments = practicalArtifacts.value[questionId]?.attachments;
  if (Array.isArray(attachments) && attachments.length) return attachments;
  const resourcePath = practicalUploads.value[questionId];
  return resourcePath ? [{ resourcePath, previewPath: practicalPreviewPaths.value[questionId], previewStatus: practicalPreviewStatuses.value[questionId] }] : [];
}

function getPracticalDisplayName(questionId) {
  const attachments = getPracticalAttachments(questionId);
  if (attachments.length > 1) return `${attachments.length} 个文件（图片组）`;
  return attachments[0]?.originalFileName || getFileName(attachments[0]?.resourcePath);
}

function getPracticalPreviewLabel(questionId) {
  // C3：交卷成功与预览成功解耦的文案
  const status = practicalPreviewStatuses.value[questionId];
  if (getPracticalAttachments(questionId).some(isPracticalAttachmentPreviewable)) return "可预览";
  if (status === "success") return "可预览";
  if (status === "pending") return "已交卷·预览排队";
  if (status === "converting") return "已交卷·预览转换中";
  if (status === "failed") return "已交卷·预览暂不可用";
  if (status === "unsupported") return "已交卷·下载查看";
  return "待处理";
}

function getPracticalPreviewClass(questionId) {
  const status = practicalPreviewStatuses.value[questionId];
  if (getPracticalAttachments(questionId).some(isPracticalAttachmentPreviewable)) return "success";
  if (status === "success") return "success";
  if (status === "pending" || status === "converting") return "pending";
  if (status === "failed") return "failed";
  return "";
}

function isPracticalAttachmentPreviewable(attachment) {
  if (!attachment) return false;
  // 历史图片可能没有旧 previewPath，但图片源文件本身就是可预览资源。
  if (attachment.fileKind === "IMAGE") return !!attachment.resourcePath;
  if (["TEXT", "HTML"].includes(attachment.fileKind)) return !!attachment.attachmentId;
  return !!attachment.previewPath && attachment.previewStatus !== "failed";
}

function canPreviewPractical(questionId, attachmentIndex = 0) {
  const attachment = getPracticalAttachments(questionId)[attachmentIndex];
  return isPracticalAttachmentPreviewable(attachment);
}

function downloadSubmittedWork(questionId, attachmentIndex = 0) {
  const attachment = getPracticalAttachments(questionId)[attachmentIndex];
  const filePath = attachment?.resourcePath;
  if (!filePath) return;
  if (attachment?.attachmentId) {
    Download.zip(`/business/practical-attachment/${attachment.attachmentId}/download`, attachment.originalFileName || '作品附件');
    return;
  }
  Download.resource(filePath, `学生操作题作品_${attachment?.originalFileName || getFileName(filePath)}`);
}

// 预览作品（使用PDF预览组件，借助后端LibreOffice转换）
function previewWork(questionId, attachmentIndex = 0) {
  const attachment = getPracticalAttachments(questionId)[attachmentIndex];
  const filePath = attachment?.resourcePath;
  if (!filePath) return;
  if (["TEXT", "HTML"].includes(attachment?.fileKind)) {
    textPreviewAttachmentId.value = attachment.attachmentId;
    textPreviewVisible.value = true;
    return;
  }
  const baseUrl = import.meta.env.VITE_APP_BASE_API;
  const previewStatus = attachment?.previewStatus || practicalPreviewStatuses.value[questionId];
  const previewPath = attachment?.previewPath || practicalPreviewPaths.value[questionId];

  // 使用后端专用的预览接口，解决特殊字符文件名导致的404问题
  // 接口地址: /common/resource/view?resource=xxx
  const previewApi = `${baseUrl}/common/resource/view?resource=`;

  if (attachment?.fileKind === "IMAGE" && filePath) {
    window.open(previewApi + encodeURIComponent(filePath), "_blank", "noopener,noreferrer");
    return;
  }
  if (previewStatus === "success" && previewPath) {
    const resourceUrl = previewApi + encodeURIComponent(previewPath);
    pdfPreviewRef.value?.open(resourceUrl);
    return;
  }

  if (previewStatus === "pending" || previewStatus === "converting") {
    ElMessage.info(
      previewStatus === "pending"
        ? "交卷已成功，预览排队中，请稍候再试或先下载原文件"
        : "交卷已成功，预览转换中，请稍候再试或先下载原文件"
    );
    return;
  }

  ElMessage.warning("交卷已成功，预览暂不可用，请下载原文件查看");
}

// 删除已上传作品
function deleteWork(questionId) {
  ElMessageBox.confirm("确定删除已上传的作品吗？删除后需重新上传", "提示", {
    type: "warning",
  }).then(() => {
    deletePracticalArtifact({
      lessonId: lessonId.value,
      questionId,
      expectedVersionId: practicalArtifacts.value[questionId]?.versionId || null,
    }).then(() => {
      clearPracticalPolling(questionId);
      delete practicalUploads.value[questionId];
      delete practicalScores.value[questionId];
      delete practicalPreviewStatuses.value[questionId];
      delete practicalPreviewPaths.value[questionId];
      delete practicalArtifacts.value[questionId];
      ElMessage.success("已删除");
    });
  });
}

function getQuestionTypeLabel(type) {
  return questionTypeLabel(type);
}

function handleCommand(cmd) {
  if (seatGuardBlocked.value && cmd !== "logout") return;
  if (cmd === "logout") {
    ElMessageBox.confirm("确定注销并退出系统吗？", "提示").then(() => {
      userStore.logOut().then(() => {
        location.href = "/index";
      });
    });
  } else if (cmd === "password") {
    pwdDialogVisible.value = true;
  } else if (cmd === "history") {
    historyDialogVisible.value = true;
    loadHistoryScores();
  } else if (cmd === "wrong_book") {
    openWrongBook();
  }
}

// 加载历史成绩
async function loadHistoryScores() {
  if (seatGuardBlocked.value) return;
  historyLoading.value = true;
  try {
    const res = await getHistoryScores(historyYear.value);
    // 兼容可能的数据结构：可能是直接数组，也可能是 {code, data}
    let list = [];
    if (Array.isArray(res)) {
      list = res;
    } else if (res && Array.isArray(res.data)) {
      list = res.data;
    }
    historyList.value = list;
  } catch (err) {
    console.error("Failed to load history:", err);
    historyList.value = [];
  } finally {
    historyLoading.value = false;
  }
}

// 格式化日期时间
function formatDateTime(dateStr) {
  if (!dateStr) return "-";
  const date = new Date(dateStr);
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  const h = String(date.getHours()).padStart(2, "0");
  const min = String(date.getMinutes()).padStart(2, "0");
  return `${y}-${m}-${d} ${h}:${min}`;
}

function switchToGuideSheet() {
  if (seatGuardBlocked.value) return;
  if (hasGuideSheet.value) activeLearningMode.value = 'guide';
}

async function switchToDailyCourse() {
  const canLeave = await guideSheetRef.value?.ensureCanLeave?.()
  if (canLeave !== false) activeLearningMode.value = 'daily'
}

// 防误关：还有没交的作答或正在进行的打字题时，先落盘打字草稿并触发关闭/刷新二次确认
const beforeUnloadHandler = (e) => {
  flushAllTypingDrafts();
  const hasPendingAnswer = Object.values(answers.value || {}).some(
    (v) => v !== null && v !== undefined && v !== ""
  );
  const hasRunningTyping = Object.values(typingStates.value || {}).some(
    (s) => s && s.started && !s.submitted
  );
  if (hasPendingAnswer || hasRunningTyping) {
    e.preventDefault();
    e.returnValue = "";
  }
};

function handleVisibilityDraftFlush() {
  if (document.visibilityState === "hidden") {
    flushAllTypingDrafts();
  }
}

// 老师开启题目后学生端自动出现：页面可见时每 60 秒静默重拉一次课程数据
let gatePollTimer = null;
// 是否有进行中的打字作答（已开始未提交）；此时刷新会重置计时与进度，必须跳过
function hasActiveTypingSession() {
  return Object.values(typingStates.value).some(
    (s) => s && s.started && !s.submitted
  );
}
function scheduleGatePoll() {
  if (gatePollTimer) clearTimeout(gatePollTimer);
  gatePollTimer = setTimeout(async () => {
    if (document.visibilityState === "visible" && !hasActiveTypingSession()) {
      try {
        await fetchData({ silent: true });
      } catch (e) {
        // 静默失败，下个周期再试
      }
    }
    scheduleGatePoll();
  }, 60000);
}

let seatGuardRefreshPending = false;
async function handleSeatGuardBlocked(event) {
  const wasBlocked = seatGuardBlocked.value;
  seatGuardBlocked.value = true;
  clearLockedPageState();
  seatGuardStore.markBlocked(event?.detail, userStore.id);
  if (wasBlocked || seatGuardRefreshPending) return;
  seatGuardRefreshPending = true;
  try {
    await fetchData({ silent: true });
  } catch (e) {
    // 拦截页刷新失败时退回轮询兜底
  } finally {
    seatGuardRefreshPending = false;
  }
}

watch(currentSeatSignature, (next, prev) => {
  if (next && next !== prev && seatGuardBlocked.value) {
    fetchData({ silent: true });
  }
});

onMounted(() => {
  window.addEventListener("beforeunload", beforeUnloadHandler);
  window.addEventListener("seat-guard-blocked", handleSeatGuardBlocked);
  document.addEventListener("visibilitychange", handleVisibilityDraftFlush);
  fetchData();
  fetchReturnedTasks();
  scheduleGatePoll();
});

onUnmounted(() => {
  flushAllTypingDrafts();
  resetPracticalUploads();
  window.removeEventListener("beforeunload", beforeUnloadHandler);
  window.removeEventListener("seat-guard-blocked", handleSeatGuardBlocked);
  document.removeEventListener("visibilitychange", handleVisibilityDraftFlush);
  if (gatePollTimer) clearTimeout(gatePollTimer);
  Object.keys(typingDraftTimers).forEach((qid) => clearTypingDraftTimer(qid));
  Object.values(timerIntervals).forEach((i) => clearInterval(i));
  Object.values(practicalPollingTimers).forEach((i) => clearTimeout(i));
  practicalAutoCommitTimers.forEach((timer) => clearTimeout(timer));
  practicalAutoCommitTimers.clear();
});
</script>

<style lang="scss" scoped>
.choice-option-content{flex:1;min-width:0;width:100%;text-align:left}.option-radio:focus-visible{outline:2px solid #409eff;outline-offset:2px}
.student-dashboard {
  background-color: #f5f7fa;
  height: 100vh;
  overflow-y: scroll;
  scrollbar-gutter: stable;
  scrollbar-width: auto;
  scrollbar-color: #64748b #e2e8f0;
  display: flex;
  flex-direction: column;

  > * { flex-shrink: 0; }

  &::-webkit-scrollbar { width: 16px; }
  &::-webkit-scrollbar-track { background: #e2e8f0; }
  &::-webkit-scrollbar-thumb {
    background: #64748b;
    border: 3px solid #e2e8f0;
    border-radius: 8px;
  }
  &::-webkit-scrollbar-thumb:hover { background: #334155; }
}

.dashboard-header {
  height: 64px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.05);
  padding: 0 32px;
  position: sticky;
  top: 0;
  z-index: 2000;
}

.dashboard-header__inner {
  width: 100%;
  max-width: 1200px;
  height: 100%;
  margin: 0 auto;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}
.view-toggle {
  display: flex;
  align-items: center;
  margin-left: 4px;
}
.view-toggle .el-button {
  margin-left: 0;
  border-radius: 0;
}
.view-toggle .el-button:first-child {
  border-radius: 4px 0 0 4px;
}
.view-toggle .el-button:last-child {
  border-radius: 0 4px 4px 0;
}
.logo {
  width: 32px;
  height: 32px;
}
.platform-name {
  font-size: 18px;
  font-weight: bold;
  color: #333;
}

.header-right .user-info {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 6px 12px;
  border-radius: 20px;
  transition: background 0.2s;
}
.header-right .user-info:hover {
  background: #f0f2f5;
}
.locked-user-bar {
  display: flex;
  align-items: center;
  gap: 8px;
}
.header-right .user-info.is-locked {
  cursor: default;
}
.header-right .user-info.is-locked:hover {
  background: transparent;
}
.locked-logout-btn {
  flex-shrink: 0;
}
.user-name {
  font-weight: 500;
  font-size: 14px;
}

.loading-container {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #909399;
}

.main-content {
  flex: 1;
  padding: 24px;
  max-width: 1200px;
  margin: 0 auto;
  width: 100%;
  box-sizing: border-box;
}

.attendance-panel {
  max-width: 720px;
  margin: 0 auto;
}
.attendance-card {
  border-radius: 12px;
}
.attendance-header {
  text-align: center;
  margin-bottom: 12px;
}
.attendance-title {
  margin: 12px 0 0;
  font-size: 24px;
  color: #1f2d3d;
}
.attendance-note {
  text-align: center;
  color: #303133;
  line-height: 1.6;
  margin: 8px 0 20px;
}
.attendance-note.muted {
  color: #909399;
}
.attendance-status {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding-bottom: 12px;
}
.attendance-hint {
  margin: 0;
  font-size: 13px;
  color: #909399;
}
.lesson-banner {
  margin-bottom: 24px;
}
.lesson-banner h1 {
  margin: 0 0 12px 0;
  font-size: 28px;
  color: #1f2d3d;
}

.banner-content {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.banner-left {
  flex: 1;
}
.banner-right {
  display: flex;
  align-items: center;
  gap: 16px;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  padding: 16px 24px;
  border-radius: 12px;
  color: #fff;
}
.course-score-box {
  text-align: center;
}
.course-score-box .score-label {
  font-size: 12px;
  opacity: 0.8;
  margin-bottom: 4px;
}
.course-score-box .score-value {
  font-size: 28px;
  font-weight: bold;
}
.course-score-box .score-value.total {
  color: #fff;
}
.course-score-box .score-value.my {
  color: #ffd700;
}
.course-score-box .score-value.pending {
  font-size: 14px;
  color: rgba(255, 255, 255, 0.7);
}
.score-divider {
  width: 1px;
  height: 40px;
  background: rgba(255, 255, 255, 0.3);
}

.section-block {
  margin-bottom: 40px;
}

.collaboration-card {
  margin-bottom: 20px;
}
.collaboration-room-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid #ebeef5;
}
.collaboration-room-row:last-child {
  border-bottom: 0;
}
.collaboration-meta {
  display: block;
  margin-top: 4px;
  color: #909399;
  font-size: 12px;
}

.section-title {
  font-size: 20px;
  font-weight: bold;
  color: #303133;
  margin-bottom: 20px;
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 统一的区域分数信息样式 */
.section-score-info {
  margin-left: auto;
  font-size: 14px;
  font-weight: normal;
  color: #606266;
}
.section-score-value {
  color: #67c23a;
  font-weight: bold;
}

/* 打字面板 */
.typing-panel {
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.05);
  display: flex;
  overflow: hidden;
  min-height: 520px;
  margin-bottom: 20px;
}

.typing-stats {
  width: 200px;
  background: #f8f9fa;
  border-right: 1px solid #ebeef5;
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.typing-stats-caption {
  font-size: 12px;
  color: #909399;
}

.typing-best-note {
  padding-top: 10px;
  border-top: 1px solid #ebeef5;
  font-size: 12px;
  line-height: 1.7;
  color: #529b2e;
}

.typing-history-note {
  padding: 8px 10px;
  border-radius: 6px;
  background: #f4f4f5;
  color: #606266;
  font-size: 12px;
  line-height: 1.7;
}

.typing-history-note.is-baseline {
  background: #ecf5ff;
  color: #409eff;
}

.typing-history-note.is-faster {
  background: #f0f9eb;
  color: #529b2e;
  font-weight: 600;
}

.typing-history-note.is-slower {
  background: #fdf6ec;
  color: #e6a23c;
}

/* 分数显示 */
.score-display {
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  border-radius: 8px;
  padding: 16px;
  color: #fff;
  text-align: center;
}
.score-item {
  margin-bottom: 8px;
}
.score-item:last-child {
  margin-bottom: 0;
}
.score-item label {
  display: block;
  font-size: 12px;
  opacity: 0.8;
  margin-bottom: 4px;
}
.total-score {
  font-size: 24px;
  font-weight: bold;
}
.my-score {
  font-size: 20px;
  font-weight: bold;
  color: #ffd700;
}

.stat-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
  color: #606266;
}
.stat-item label {
  color: #909399;
}
.stat-item span {
  font-weight: bold;
  color: #303133;
}
.stat-item.time span {
  font-size: 15px;
  color: #f56c6c;
}
.stat-item.highlight {
  background: #e6f7ff;
  padding: 8px;
  border-radius: 4px;
  margin: 4px -8px;
}
.stat-item.highlight span {
  color: #1890ff;
}

.stat-line {
  height: 1px;
  background: #ebeef5;
  margin: 10px 0;
}
.action-buttons {
  margin-top: 12px;
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.action-btn {
  width: 100%;
  margin: 0 !important;
}
.error-text {
  color: #f56c6c !important;
}
.success-text {
  color: #67c23a !important;
}

.typing-area {
  flex: 1;
  padding: 24px;
  display: flex;
  flex-direction: column;
  background-color: #fcfcfc;
}

.typing-status-bar {
  margin-bottom: 16px;
}

.original-text-box {
  flex: 1;
  background: #fff;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  padding: 16px;
  margin-bottom: 16px;
  overflow-y: auto;
}
.box-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-weight: bold;
  color: #909399;
  margin-bottom: 12px;
  font-size: 13px;
}
.pinyin-toggle {
  flex-shrink: 0;
  padding: 2px 0 2px 8px;
  border: 0;
  background: transparent;
  color: #409eff;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.6;
  cursor: pointer;
}
.pinyin-toggle:hover {
  color: #66b1ff;
  text-decoration: underline;
}
.pinyin-toggle:focus-visible,
.pinyin-retry:focus-visible {
  border-radius: 4px;
  outline: 2px solid #409eff;
  outline-offset: 2px;
}
.pinyin-hint {
  margin: -6px 0 8px;
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}
.pinyin-hint--error {
  color: #b26a00;
}
.pinyin-retry {
  padding: 0 4px;
  border: 0;
  background: transparent;
  color: #409eff;
  font-family: inherit;
  font-size: 12px;
  text-decoration: underline;
  cursor: pointer;
}
.typing-ruby {
  ruby-position: over;
  border-radius: 4px;
}
.text-content rt {
  color: #4b5563;
  font-family: "Microsoft YaHei", sans-serif;
  font-size: 1em;
  font-weight: normal;
  letter-spacing: 0;
  line-height: 1.5;
  padding-inline: 2px;
  border-radius: 4px 4px 0 0;
}

/* 共用文字起点和排字宽度，避免边框或滚动条改变断行位置。 */
.text-content,
.typing-input :deep(textarea) {
  box-sizing: border-box;
  width: 100%;
  padding: 5px 15px;
  border: 0;
  overflow-y: auto;
  scrollbar-gutter: stable;
  font-family: Consolas, "Courier New", monospace, "Microsoft YaHei";
  font-size: 18px;
  line-height: 2;
  letter-spacing: 1px;
  white-space: pre-wrap;
  word-break: break-all;
  overflow-wrap: normal;
}

.text-content {
  color: #c00;
  /* 防止学生选中、复制、拖拽原文 */
  user-select: none;
  -webkit-user-select: none;
  -moz-user-select: none;
  -ms-user-select: none;
  pointer-events: none;
}

.char-pending {
  color: #111827;
}
.char-current {
  color: #1d4ed8;
  background: #dbeafe;
  box-shadow: inset 0 -2px 0 #2563eb;
  border-radius: 2px;
}
.char-correct {
  color: #0d7a38;
  background: #dcfce7;
  border-radius: 2px;
}
.char-error {
  color: #c62828;
  background: #fee2e2;
  box-shadow: inset 0 -2px 0 #ef4444;
  border-radius: 2px;
}
.text-content .typing-ruby.char-pending rt {
  color: #4b5563;
  background: transparent;
}
.text-content .typing-ruby.char-current rt {
  color: #1d4ed8;
  background: #dbeafe;
}
.text-content .typing-ruby.char-correct rt {
  color: #15803d;
  background: #dcfce7;
}
.text-content .typing-ruby.char-error rt {
  color: #dc2626;
  background: #fee2e2;
}

.input-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
  /* 补偿 .original-text-box 的 padding(16px) + border(1px) = 17px，确保宽度一致 */
  padding: 0 17px;
}
.input-box label {
  font-weight: bold;
  color: #303133;
}

.typing-input :deep(textarea) {
  color: #000;
  -webkit-text-fill-color: #000;
}

/* 理论测试 */
.theory-score-info {
  margin-left: auto;
  font-size: 14px;
  font-weight: normal;
  color: #606266;
}
.theory-score-value {
  color: #67c23a;
  font-weight: bold;
  font-size: 16px;
}

.theory-grid {
  display: grid;
  gap: 20px;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  margin-bottom: 20px;
}

.theory-card {
  border-radius: 8px;
  transition: border-color 0.3s;
}
.theory-card:hover {
  border-color: #409eff;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.badge {
  background: #ecf5ff;
  color: #409eff;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
}
.score {
  color: #e6a23c;
  font-weight: bold;
}

.question-stem {
  font-size: 15px;
  color: #303133;
  margin: 12px 0 20px 0;
  line-height: 1.5;
  font-weight: 500;
}

.options-group {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.option-radio {
  display: flex;
  align-items: center;
  padding: 10px 14px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  cursor: pointer;
  transition: all 0.2s;
}
.option-radio:hover {
  background: #f5f7fa;
}
.option-radio.active {
  border-color: #409eff;
  background: #ecf5ff;
  color: #409eff;
}
.opt-label {
  font-weight: bold;
  margin-right: 10px;
}

.header-right-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.result-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: bold;
}
.result-tag.correct {
  background: #f0f9eb;
  color: #67c23a;
}
.result-tag.wrong {
  background: #fef0f0;
  color: #f56c6c;
}

/* 判断题禁用状态下保持选中高亮 - 增强选择器权重 */
.audit-group :deep(.el-radio.is-disabled.is-checked .el-radio__inner) {
  background-color: #409eff !important;
  border-color: #409eff !important;
}
.audit-group :deep(.el-radio.is-disabled.is-checked .el-radio__label) {
  color: #409eff !important;
}
.audit-group :deep(.el-radio.is-disabled.is-bordered.is-checked) {
  border-color: #409eff !important;
  background-color: #ecf5ff !important;
}
.audit-group :deep(.el-radio.is-disabled.is-bordered.is-checked::after) {
  display: none !important; /* 移除可能存在的禁用遮罩 */
}

.submit-theory-bar {
  text-align: center;
  margin-top: 20px;
}

/* 操作题样式 */
.practical-list {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.practical-card {
  border-radius: 8px;
}

.flowchart-question-list { display: grid; gap: 14px; margin-bottom: 16px; }
.flowchart-card { border-color: #b9def0; }
.flowchart-badge { background: linear-gradient(135deg, #1597bb, #36b37e); color: #fff; }
.flowchart-entry { display: flex; align-items: center; justify-content: space-between; gap: 20px; padding: 16px; margin-top: 12px; border-radius: 12px; background: linear-gradient(135deg, #ecf8ff, #f0f9eb); }
.flowchart-entry strong { color: #24526d; font-size: 16px; }
.flowchart-entry p { margin: 6px 0 0; color: #61788b; font-size: 13px; }
@media (max-width: 760px) { .flowchart-entry { align-items: stretch; flex-direction: column; } }

.material-section {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 16px 0;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 4px;
}

.material-label,
.upload-label {
  font-weight: 500;
  color: #606266;
}

.material-name {
  color: #409eff;
  flex: 1;
}

.material-files {
  flex: 1;
}

.material-file-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0;
}

.upload-section {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 16px;
}

.practical-draft-list,
.practical-attachment-list {
  min-width: 360px;
  padding: 10px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  background: #fafafa;
}

.draft-file,
.attachment-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
}

.upload-tip {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}

.uploaded-file {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  background: #f0f9eb;
  border: 1px solid #c2e7b0;
  border-radius: 4px;
}

.uploaded-file .el-icon {
  font-size: 20px;
  color: #67c23a;
}

.file-name {
  color: #67c23a;
  font-weight: 500;
}

.uploaded-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.preview-state {
  font-size: 12px;
  color: #909399;
}

.preview-state.success {
  color: #67c23a;
}

.preview-state.pending {
  color: #e6a23c;
}

.preview-state.failed {
  color: #f56c6c;
}

/* 上传/转换中状态 */
.uploading-status {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  background: #e6f7ff;
  border: 1px solid #91d5ff;
  border-radius: 4px;
  color: #1890ff;
}
.uploading-status .el-icon {
  font-size: 18px;
}

/* 批阅状态样式 */
.score-status {
  font-weight: bold;
}
.score-status .scored {
  color: #67c23a;
}
.score-status .pending {
  color: #e6a23c;
  font-size: 12px;
  background: #fdf6ec;
  padding: 2px 8px;
  border-radius: 4px;
}
.score-status .not-submitted {
  color: #909399;
}

/* 历史成绩弹窗 */
.history-header {
  margin-bottom: 16px;
}
.score-success {
  color: #67c23a;
  font-weight: bold;
}

.header-right {
  display: flex;
  align-items: center;
}
.header-actions {
  display: flex;
  align-items: center;
  margin-right: 16px;
}
.header-divider {
  margin-right: 16px;
  height: 20px;
}
</style>

<style scoped>
.seat-guard-blocked {
  max-width: 720px;
  margin: 48px auto;
  padding: 24px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 8px 28px rgba(31, 45, 61, 0.08);
}
.seat-guard-compare {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px 24px;
  margin-bottom: 18px;
  color: #606266;
  font-size: 14px;
}
.seat-switch-reason {
  max-width: 420px;
  margin: 18px auto 12px;
}
.seat-guard-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
  margin-top: 16px;
}
</style>
/* 学生实验工具面板（对话框挂 body，需全局样式） */
.gate-tip {
  margin-bottom: 14px;
}
.student-tool-dialog .tool-group {
  margin-bottom: 16px;
}
.student-tool-dialog .tool-group:last-child {
  margin-bottom: 0;
}
.student-tool-dialog .tool-group-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  font-size: 14px;
  color: #303133;
  margin-bottom: 8px;
}
.student-tool-dialog .tool-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px 12px;
}
.student-tool-dialog .tool-item {
  padding: 6px 10px;
  background: #f5f7fa;
  border-radius: 6px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.student-tool-dialog .tool-item .el-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
}
.student-tool-dialog .student-tool-empty {
  padding: 10px 0;
}
@media (max-width: 600px) {
  .student-tool-dialog .tool-grid {
    grid-template-columns: 1fr;
  }
}

<style lang="scss" scoped>
/* 错题本相关 */
.wrong-book-header {
  margin-bottom: 20px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.wrong-stats {
  font-size: 14px;
  color: #909399;
}
.wrong-card {
  margin-bottom: 20px;

  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    .badge {
      background: #f0f2f5;
      padding: 2px 8px;
      border-radius: 4px;
      color: #606266;
    }
  }
}
.options-view {
  margin: 15px 0;
  .opt-item {
    padding: 8px 12px;
    margin-bottom: 8px;
    border-radius: 4px;
    border: 1px solid #e4e7ed;
    background: #fff;

    &.correct-opt {
      background-color: #f0f9eb;
      border-color: #67c23a;
      color: #67c23a;
      font-weight: bold;
    }

    &.wrong-opt {
      background-color: #fef0f0;
      border-color: #f56c6c;
      color: #f56c6c;
    }
  }
}
.answer-analysis {
  background: #fbfbfb;
  padding: 15px;
  border-radius: 4px;
  margin-top: 15px;

  .my-answer {
    margin-bottom: 10px;
    font-weight: bold;
    .wrong-text {
      color: #f56c6c;
    }
    .correct-text {
      color: #67c23a;
    }
  }

  .analysis-box {
    .label {
      font-weight: bold;
      margin-bottom: 5px;
      color: #303133;
    }
    .content {
      color: #606266;
      line-height: 1.6;
    }
  }
}

/* 交互式选项样式 */
.options-interactive {
  margin: 15px 0;

  .opt-btn {
    padding: 12px 16px;
    margin-bottom: 10px;
    border-radius: 8px;
    border: 2px solid #e4e7ed;
    background: #fff;
    cursor: pointer;
    transition: all 0.2s ease;

    &:hover {
      border-color: #409eff;
      background: #ecf5ff;
    }

    &.selected {
      border-color: #409eff;
      background: #ecf5ff;
      font-weight: bold;
    }

    &.correct-result {
      border-color: #67c23a !important;
      background: #f0f9eb !important;
      color: #67c23a;
      font-weight: bold;
    }

    &.wrong-result {
      border-color: #f56c6c !important;
      background: #fef0f0 !important;
      color: #f56c6c;
      text-decoration: line-through;
    }
  }
}

.action-area {
  margin-top: 20px;
  padding-top: 15px;
  border-top: 1px dashed #e4e7ed;
}

.result-correct {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #67c23a;
  font-weight: bold;
  font-size: 16px;
}

.result-wrong {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #f56c6c;
  font-weight: bold;
  font-size: 16px;
}

@media (max-width: 768px) {
  .dashboard-header {
    height: auto;
    min-height: 64px;
    padding: 8px 12px;
  }
  .dashboard-header__inner {
    flex-wrap: wrap;
    gap: 8px;
  }
  .header-left {
    width: 100%;
    min-width: 0;
    gap: 8px;
  }
  .logo {
    width: 28px;
    height: 28px;
  }
  .platform-name {
    overflow: hidden;
    max-width: 96px;
    font-size: 14px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .view-toggle {
    margin-left: auto;
  }
  .view-toggle :deep(.el-button) {
    padding-right: 9px;
    padding-left: 9px;
  }
  .header-right {
    display: flex;
    width: 100%;
    align-items: center;
    justify-content: flex-end;
    border-top: 1px solid #edf0f2;
    padding-top: 6px;
  }
  .header-actions {
    display: flex;
    min-width: 0;
  }
  .header-actions :deep(.el-button) {
    margin-left: 8px;
  }
  .header-divider {
    margin: 0 8px;
  }
  .header-right .user-info {
    padding: 4px;
  }
  .user-name {
    display: none;
  }
  .main-content {
    padding: 12px;
  }
  .banner-content {
    align-items: stretch;
    flex-direction: column;
    gap: 12px;
  }
  .lesson-banner h1 {
    font-size: 22px;
  }
  /* 窄屏把统计栏移到原文上方，避免原文列过窄导致拼音和汉字挤在一起。 */
  .typing-panel {
    flex-direction: column;
  }
  .typing-stats {
    width: 100%;
    border-right: none;
    border-bottom: 1px solid #ebeef5;
  }
  .typing-area {
    padding: 16px;
  }
}

@media (max-width: 420px) {
  .header-right{flex-wrap:wrap;justify-content:flex-start;gap:8px}
  .header-actions{flex-wrap:wrap;gap:6px;flex:1 1 100%}
  .header-actions :deep(.el-button){margin-left:0}
  .banner-right{flex-wrap:wrap;gap:12px}
  .course-score-box{flex:1;min-width:90px}
  .score-rule-note{flex:1 1 100%;font-size:12px;line-height:1.7}
  .platform-name {
    display: none;
  }
  .view-toggle :deep(.el-button) {
    font-size: 12px;
  }
}
.context-group-card {
  grid-column: 1 / -1;
  background: #f5f8ff;
  border: 1px solid #d5e4ff;
  border-radius: 12px;
  padding: 16px;
}
.context-group-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.context-group-title {
  font-size: 15px;
  color: #1f2d3d;
}
.context-group-content {
  white-space: pre-wrap;
  font-size: 14px;
  line-height: 1.7;
  color: #303133;
  margin-bottom: 10px;
}
.context-group-questions {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
  margin-top: 12px;
}
</style>
