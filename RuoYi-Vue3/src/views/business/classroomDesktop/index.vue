<template>
  <div class="app-container classroom-desktop">
    <!-- 顶部主工具栏与控制中心 -->
    <div class="desktop-toolbar">
      <div class="title-section">
        <div class="main-title-row">
          <h2 class="page-title">{{ lessonTitle || `${entryYear}级${classCode}班` }} · 课堂监控</h2>
          <el-tag v-if="historical" type="warning" effect="dark" size="small" class="history-tag">历史只读</el-tag>
          <el-tooltip content="终端连接与作答进度独立统计；即使学生临时离线，卡片亦保留常用机位记忆。" placement="bottom">
            <el-icon class="title-tip-icon"><InfoFilled /></el-icon>
          </el-tooltip>
        </div>
      </div>

      <div class="toolbar-actions">
        <CompanionClassEntry
          v-if="lessonId && entryYear && classCode && !historical && !loading && !error"
          scene="classroom"
          :lesson-id="lessonId"
          :entry-year="entryYear"
          :class-code="classCode"
        />
        <!-- 课堂题目状态发令胶囊 -->
        <div v-if="lessonId && (hasTheory || hasPractical)" class="gate-status-capsule">
          <el-popover
            placement="bottom-start"
            :width="260"
            trigger="click"
            popper-class="gate-popover"
          >
            <template #reference>
              <div
                class="gate-pill-badge"
                :class="isAllGateOpen ? 'is-all-open' : 'is-part-closed'"
                title="调整理论或操作题对学生的可见性"
              >
                <span class="gate-status-dot" />
                <span class="gate-status-text">
                  {{ isAllGateOpen ? '题目开放中' : '部分题目锁定' }}
                </span>
                <el-icon class="gate-status-arrow"><ArrowDown /></el-icon>
              </div>
            </template>
            <div class="gate-popover-content">
              <div class="gate-popover-header">
                <strong>课堂发令</strong>
              </div>
              <div v-if="hasTheory" class="gate-popover-row">
                <span class="row-title">理论题</span>
                <el-switch
                  v-model="gateTheoryOpen"
                  :disabled="historical"
                  size="small"
                  :loading="gateSaving === 'theory'"
                  active-text="开"
                  inactive-text="关"
                  inline-prompt
                  @change="(val) => handleGateToggle('theory', val)"
                />
              </div>
              <div v-if="hasPractical" class="gate-popover-row">
                <span class="row-title">操作题</span>
                <el-switch
                  v-model="gatePracticalOpen"
                  :disabled="historical"
                  size="small"
                  :loading="gateSaving === 'practical'"
                  active-text="开"
                  inactive-text="关"
                  inline-prompt
                  @change="(val) => handleGateToggle('practical', val)"
                />
              </div>
            </div>
          </el-popover>
        </div>

        <el-divider v-if="lessonId && (hasTheory || hasPractical)" direction="vertical" class="toolbar-divider" />

        <!-- 每排人数调节（紧凑下拉） -->
        <div class="columns-controller">
          <span class="ctrl-label">
            <el-icon><Grid /></el-icon>
            每排:
          </span>
          <el-select
            v-model="columnsCount"
            size="small"
            style="width: 82px"
            @change="handleColumnsChange"
          >
            <el-option v-for="preset in [4, 6, 8, 10, 12]" :key="preset" :label="`${preset}人`" :value="preset" />
          </el-select>
        </div>

        <el-divider direction="vertical" class="toolbar-divider" />

        <!-- 视图与功能按钮组 -->
        <div class="view-controls">
          <!-- 课堂控制集合菜单（全班重做、调座、设置分组） -->
          <el-dropdown trigger="click" @command="handleClassroomCommand">
            <el-button type="primary" plain size="small" class="ctrl-btn">
              <el-icon><Operation /></el-icon> 课堂控制 <el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="lessonId && !historical && hasTyping" command="typing">
                  ⚡ 发起全班打字重测
                </el-dropdown-item>
                <el-dropdown-item v-if="lessonId && !historical && hasTheory" command="theory" style="color: #F56C6C;">
                  ⚠️ 发起全班理论重做
                </el-dropdown-item>
                <el-dropdown-item :divided="lessonId && !historical && (hasTyping || hasTheory)" command="layout">
                  {{ layoutMode ? '退出调座模式' : '🪑 调整座位排布' }}
                </el-dropdown-item>
                <el-dropdown-item command="group">
                  👥 设置班级分组
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>

          <el-button type="success" plain size="small" :icon="DataAnalysis" @click="goToClassScore">
            成绩报表
          </el-button>
          <el-switch v-model="showGroups" active-text="分组视图" class="group-switch" size="small" />
          <el-switch
            v-if="lessonId && !historical && hasTyping"
            v-model="typingRankEnabled"
            active-text="打字榜"
            class="typing-rank-switch"
            size="small"
            :loading="typingRankSaving"
            @change="handleTypingRankToggle"
          />
          <el-button size="small" :icon="Refresh" :loading="loading" @click="() => load(false)">刷新</el-button>
        </div>
      </div>
    </div>

    <!-- 顶部状态栏：机位管理与全班看板横向融合 -->
    <div class="classroom-top-banner">
      <classroom-seat-panel
        ref="seatPanel"
        :lesson-id="lessonId"
        :entry-year="entryYear"
        :class-code="classCode"
        :historical="historical"
        @updated="updateSeatObservations"
      />
      <classroom-seat-guard-panel
        :lesson-id="lessonId"
        :entry-year="entryYear"
        :class-code="classCode"
        :historical="historical"
      />
      <div v-if="students.length > 0" class="classroom-summary-bar">
        <div class="summary-item total">
          <span class="summary-label">全班</span>
          <span class="summary-num">{{ students.length }}人</span>
        </div>
        <div class="summary-item online">
          <span class="summary-dot is-online" />
          <span class="summary-label">连接</span>
          <span class="summary-num">{{ onlineStudentCount }}</span>
        </div>
        <div class="summary-item offline">
          <span class="summary-dot is-offline" />
          <span class="summary-label">未连</span>
          <span class="summary-num">{{ students.length - onlineStudentCount }}</span>
        </div>
        <div v-if="lessonId" class="summary-item progress">
          <span class="summary-label">已提交</span>
          <span class="summary-num">{{ submittedStudentCount }}</span>
        </div>
        <div v-if="absentStudentCount > 0" class="summary-item absent">
          <span class="summary-label">请假</span>
          <span class="summary-num">{{ absentStudentCount }}</span>
        </div>
      </div>
    </div>

    <!-- 异常与空状态 -->
    <el-alert v-if="error" type="warning" :closable="false" :title="error" show-icon class="mb12" />
    <el-empty v-if="!loading && !students.length" description="当前班级暂无学生数据" />

    <!-- 核心学生流式展示区（Flex 响应式流式布局） -->
    <div v-loading="loading" class="student-monitor-container">
      <!-- 模式一：分组流式展示 -->
      <template v-if="showGroups">
        <section v-for="group in groupedStudents" :key="group.key" class="group-cluster-box">
          <div class="group-cluster-header">
            <div class="group-cluster-title">
              <span class="group-indicator-color" :style="{ backgroundColor: group.color || '#409EFF' }" />
              <strong class="group-name-text">{{ group.name }}</strong>
              <el-tag size="small" type="info" effect="plain" class="group-count-tag">{{ group.students.length }} 人</el-tag>
            </div>
            <div v-if="group.leaderName" class="group-cluster-leader-chip">
              <span class="leader-icon">👑</span>
              <span class="leader-text">本组组长：<strong>{{ group.leaderName }}</strong></span>
            </div>
          </div>

          <!-- 组内卡片 Flex 流式包裹器 -->
          <div class="flex-fluid-grid">
            <div
              v-for="student in group.students"
              :key="student.studentId"
              class="fluid-card-wrapper"
              :style="cardFluidStyle"
            >
              <div
                class="student-card-item"
                :class="[
                  student.online ? 'is-connected' : 'is-disconnected',
                  { 'is-leader': student.leaderStudentId === student.studentId },
                  { 'is-absent': student.performance?.isAbsent },
                  cardDensityClass
                ]"
                :draggable="layoutMode"
                @dragstart="dragStart(student)"
                @dragover.prevent
                @drop="drop(student)"
              >
                <!-- 组长金色角标 -->
                <div v-if="student.leaderStudentId === student.studentId" class="card-leader-ribbon" title="组长">
                  👑 组长
                </div>

                <!-- 默认常驻区：机位号、在线状态灯、姓名、IP与常驻备注 -->
                <div class="card-main-visual">
                  <div class="card-top-bar">
                <div class="student-identity" :title="getStudentIdentityTitle(student)">
                      <span
                        class="presence-beacon"
                        :class="student.online ? 'beacon-online' : 'beacon-offline'"
                        :title="student.online ? '终端已连接' : '未连接'"
                      />
                      <span class="student-no-badge" :class="{ 'is-offline': !student.online }">
                        {{ getStudentNumber(student) }}
                      </span>
                      <strong class="student-name" :class="practicalNameClass(student)" :title="student.studentName">
                        {{ student.studentName }}
                      </strong>
                    </div>
                  </div>
                  <div v-if="getStudentMetaItems(student).length" class="student-card-meta" :title="getStudentIdentityTitle(student)">
                    <span v-for="item in getStudentMetaItems(student)" :key="item" class="student-meta-text">
                      {{ item }}
                    </span>
                  </div>

                  <!-- 作答总状态胶囊 -->
                  <div v-if="lessonId" class="card-task-capsule">
                    <el-tag size="small" :type="taskTagType(student.taskState)" effect="plain" class="task-state-tag">
                      {{ taskLabel(student.taskState) }}
                    </el-tag>
                    <span v-if="student.totalQuestionCount > 0" class="task-progress-text">
                      {{ student.startedQuestionCount || 0 }}/{{ student.totalQuestionCount }} 题
                    </span>
                  </div>

                  <!-- 【关键要求】：备注一开始就要显示的！常驻备注与机位异常标签 -->
                  <div v-if="hasCardRemarks(student)" class="card-permanent-remarks">
                    <span v-if="getSeatAlertText(student)" class="remark-pill is-seat-alert" :title="seatObservationTitle(student.studentId)">
                      ⚠️ {{ getSeatAlertText(student) }}
                    </span>
                    <el-button v-if="!historical && canUpdateSeat(student)" link type="warning" size="small" @click.stop="seatPanel?.confirmStudent(student.studentId)">更新为当前机位</el-button>
                    <span v-if="student.remark" class="remark-pill is-student-note" :title="student.remark">
                      📌 {{ student.remark }}
                    </span>
                    <span v-if="student.performance?.isAbsent" class="remark-pill is-absent-note">
                      🏖️ 请假
                    </span>
                  </div>
                </div>

                <!-- 鼠标悬浮展开浮层（Hover 时秒现指标与快捷操作） -->
                <div class="card-hover-overlay">
                  <!-- 多维度成绩微指标矩阵 -->
                  <div class="card-metrics-matrix">
                    <div v-if="hasTyping" class="metric-pill typing" title="打字成绩">
                      <span class="pill-icon">⚡</span>
                      <span class="pill-title">打字</span>
                      <span class="pill-value">{{ scoreLabel(student.typing?.score) }}分</span>
                      <span class="pill-sub">({{ scoreLabel(student.typing?.speed) }}字/分)</span>
                    </div>
                    <div v-if="hasTheory" class="metric-pill theory" title="理论成绩">
                      <span class="pill-icon">📝</span>
                      <span class="pill-title">理论</span>
                      <span class="pill-value">{{ scoreLabel(student.theory?.score) }}分</span>
                      <span class="pill-sub">({{ scoreLabel(student.theory?.accuracy) }}%)</span>
                    </div>
                    <div v-if="hasPractical" class="metric-pill practical" title="操作题成绩">
                      <span class="pill-icon">💻</span>
                      <span class="pill-title">操作</span>
                      <span class="pill-value">{{ practicalShortLabel(student.practical) }}</span>
                    </div>
                    <div class="metric-pill performance" title="课堂表现分">
                      <span class="pill-icon">⭐</span>
                      <span class="pill-title">表现</span>
                      <span class="pill-value" :class="{ 'has-score': student.performance?.score !== 0 }">
                        {{ student.performance?.score > 0 ? `+${student.performance.score}` : (student.performance?.score || 0) }}分
                      </span>
                    </div>
                  </div>

                  <!-- 卡片底部快捷操作（Hover 展现） -->
                  <div class="card-footer-actions">
                    <el-button size="small" type="primary" plain class="action-mini-btn" @click.stop="openPerformance(student)">
                      表现
                    </el-button>
                    <el-dropdown
                      v-if="lessonId && !historical && (hasTheory || hasTyping)"
                      trigger="click"
                      @command="(cmd) => handleSingleStudentRedo(student, cmd)"
                    >
                      <el-button size="small" type="warning" plain class="action-mini-btn" :disabled="classRedoSaving">
                        重做 <el-icon class="el-icon--right"><ArrowDown /></el-icon>
                      </el-button>
                      <template #dropdown>
                        <el-dropdown-menu>
                          <el-dropdown-item v-if="hasTyping" command="typing">重新打字</el-dropdown-item>
                          <el-dropdown-item v-if="hasTheory" command="theory">重做理论</el-dropdown-item>
                        </el-dropdown-menu>
                      </template>
                    </el-dropdown>
                    <el-button
                      size="small"
                      :type="student.performance?.isAbsent ? 'warning' : 'info'"
                      plain
                      class="action-mini-btn"
                      @click.stop="toggleAbsent(student)"
                    >
                      {{ student.performance?.isAbsent ? '销假' : '请假' }}
                    </el-button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>
      </template>

      <!-- 模式二：普通全班流式展示 -->
      <template v-else>
        <div class="flex-fluid-grid">
            <div
              v-for="student in orderedStudents"
              :key="student.studentId"
              class="fluid-card-wrapper"
              :style="cardFluidStyle"
            >
              <div
                class="student-card-item"
                :class="[
                  student.online ? 'is-connected' : 'is-disconnected',
                  { 'is-leader': student.leaderStudentId === student.studentId },
                  { 'is-absent': student.performance?.isAbsent },
                  cardDensityClass
                ]"
                :draggable="layoutMode"
                @dragstart="dragStart(student)"
                @dragover.prevent
                @drop="drop(student)"
              >
                <!-- 组长金色角标 -->
                <div v-if="student.leaderStudentId === student.studentId" class="card-leader-ribbon" title="组长">
                  👑 组长
                </div>

                <!-- 默认常驻区：机位号、在线状态灯、姓名、IP与常驻备注 -->
                <div class="card-main-visual">
                  <div class="card-top-bar">
                    <div class="student-identity" :title="getStudentIdentityTitle(student)">
                      <span
                        class="presence-beacon"
                        :class="student.online ? 'beacon-online' : 'beacon-offline'"
                        :title="student.online ? '终端已连接' : '未连接'"
                      />
                      <span class="student-no-badge" :class="{ 'is-offline': !student.online }">
                        {{ getStudentNumber(student) }}
                      </span>
                      <strong class="student-name" :class="practicalNameClass(student)" :title="student.studentName">
                        {{ student.studentName }}
                      </strong>
                    </div>
                  </div>
                  <div v-if="getStudentMetaItems(student).length" class="student-card-meta" :title="getStudentIdentityTitle(student)">
                    <span v-for="item in getStudentMetaItems(student)" :key="item" class="student-meta-text">
                      {{ item }}
                    </span>
                  </div>

                  <!-- 作答总状态胶囊 -->
                  <div v-if="lessonId" class="card-task-capsule">
                    <el-tag size="small" :type="taskTagType(student.taskState)" effect="plain" class="task-state-tag">
                      {{ taskLabel(student.taskState) }}
                    </el-tag>
                    <span v-if="student.totalQuestionCount > 0" class="task-progress-text">
                      {{ student.startedQuestionCount || 0 }}/{{ student.totalQuestionCount }} 题
                    </span>
                  </div>

                  <!-- 【关键要求】：备注一开始就要显示的！常驻备注与机位异常标签 -->
                  <div v-if="hasCardRemarks(student)" class="card-permanent-remarks">
                    <span v-if="getSeatAlertText(student)" class="remark-pill is-seat-alert" :title="seatObservationTitle(student.studentId)">
                      ⚠️ {{ getSeatAlertText(student) }}
                    </span>
                    <el-button v-if="!historical && canUpdateSeat(student)" link type="warning" size="small" @click.stop="seatPanel?.confirmStudent(student.studentId)">更新为当前机位</el-button>
                    <span v-if="student.remark" class="remark-pill is-student-note" :title="student.remark">
                      📌 {{ student.remark }}
                    </span>
                    <span v-if="student.performance?.isAbsent" class="remark-pill is-absent-note">
                      🏖️ 请假
                    </span>
                  </div>
                </div>

                <!-- 鼠标悬浮展开浮层（Hover 时秒现指标与快捷操作） -->
                <div class="card-hover-overlay">
                  <!-- 多维度成绩微指标矩阵 -->
                  <div class="card-metrics-matrix">
                    <div v-if="hasTyping" class="metric-pill typing" title="打字成绩">
                      <span class="pill-icon">⚡</span>
                      <span class="pill-title">打字</span>
                      <span class="pill-value">{{ scoreLabel(student.typing?.score) }}分</span>
                      <span class="pill-sub">({{ scoreLabel(student.typing?.speed) }}字/分)</span>
                    </div>
                    <div v-if="hasTheory" class="metric-pill theory" title="理论成绩">
                      <span class="pill-icon">📝</span>
                      <span class="pill-title">理论</span>
                      <span class="pill-value">{{ scoreLabel(student.theory?.score) }}分</span>
                      <span class="pill-sub">({{ scoreLabel(student.theory?.accuracy) }}%)</span>
                    </div>
                    <div v-if="hasPractical" class="metric-pill practical" title="操作题成绩">
                      <span class="pill-icon">💻</span>
                      <span class="pill-title">操作</span>
                      <span class="pill-value">{{ practicalShortLabel(student.practical) }}</span>
                    </div>
                    <div class="metric-pill performance" title="课堂表现分">
                      <span class="pill-icon">⭐</span>
                      <span class="pill-title">表现</span>
                      <span class="pill-value" :class="{ 'has-score': student.performance?.score !== 0 }">
                        {{ student.performance?.score > 0 ? `+${student.performance.score}` : (student.performance?.score || 0) }}分
                      </span>
                    </div>
                  </div>

                  <!-- 卡片底部快捷操作（Hover 展现） -->
                  <div class="card-footer-actions">
                    <el-button size="small" type="primary" plain class="action-mini-btn" @click.stop="openPerformance(student)">
                      表现
                    </el-button>
                    <el-dropdown
                      v-if="lessonId && !historical && (hasTheory || hasTyping)"
                      trigger="click"
                      @command="(cmd) => handleSingleStudentRedo(student, cmd)"
                    >
                      <el-button size="small" type="warning" plain class="action-mini-btn" :disabled="classRedoSaving">
                        重做 <el-icon class="el-icon--right"><ArrowDown /></el-icon>
                      </el-button>
                      <template #dropdown>
                        <el-dropdown-menu>
                          <el-dropdown-item v-if="hasTyping" command="typing">重新打字</el-dropdown-item>
                          <el-dropdown-item v-if="hasTheory" command="theory">重做理论</el-dropdown-item>
                        </el-dropdown-menu>
                      </template>
                    </el-dropdown>
                    <el-button
                      size="small"
                      :type="student.performance?.isAbsent ? 'warning' : 'info'"
                      plain
                      class="action-mini-btn"
                      @click.stop="toggleAbsent(student)"
                    >
                      {{ student.performance?.isAbsent ? '销假' : '请假' }}
                    </el-button>
                  </div>
                </div>
              </div>
            </div>
        </div>
      </template>
    </div>

    <!-- 座位调整保存浮动底栏 -->
    <div v-if="layoutMode" class="layout-footer-bar">
      <div class="footer-tip">
        <el-icon><Operation /></el-icon>
        <span>已进入座位调整模式：按住同学卡片拖动可调换顺序，每排按当前设置的 {{ columnsCount }} 人排列。调整完成后请保存。</span>
      </div>
      <div class="footer-btns">
        <el-button size="small" @click="layoutMode = false">取消退出</el-button>
        <el-button type="primary" size="small" @click="saveLayout">保存当前布局与列数</el-button>
      </div>
    </div>

    <!-- “设置分组”弹窗（最后一列明确显示组长） -->
    <el-dialog
      v-model="groupDialogVisible"
      title="班级固定分组设置"
      width="min(1080px, 96vw)"
      destroy-on-close
      class="custom-group-dialog"
    >
      <el-alert
        title="本班固定分组保存后在所有课程和学生桌面中共用；默认每组4人，与在线协作分组独立。"
        type="info"
        :closable="false"
        show-icon
        class="mb12"
      />

      <!-- 分组生成配置栏 -->
      <div class="group-generate-toolbar">
        <div class="form-item">
          <span class="item-label">方案名称：</span>
          <el-input v-model="groupForm.schemeName" placeholder="例如：机房4人座位分组" style="width: 200px" maxlength="100" />
        </div>
        <div class="form-item">
          <span class="item-label">自动方式：</span>
          <el-select v-model="groupForm.splitMode" style="width: 150px">
            <el-option label="按每组人数" value="SIZE" />
            <el-option label="按小组组数" value="COUNT" />
          </el-select>
        </div>
        <div v-if="groupForm.splitMode === 'SIZE'" class="form-item">
          <span class="item-label">每组人数：</span>
          <el-input-number
            v-model="groupForm.membersPerGroup"
            :min="1"
            :max="students.length || 1"
            controls-position="right"
            style="width: 110px"
          />
        </div>
        <div v-else class="form-item">
          <span class="item-label">分成组数：</span>
          <el-input-number
            v-model="groupForm.groupCount"
            :min="1"
            :max="students.length || 1"
            controls-position="right"
            style="width: 110px"
          />
        </div>
        <div class="form-item">
          <span class="item-label">规则模式：</span>
          <el-select v-model="groupForm.mode" style="width: 130px">
            <el-option label="按学号连续" value="RANGE" />
            <el-option label="按学号交错" value="INTERLEAVE" />
          </el-select>
        </div>
        <el-button type="primary" :loading="groupLoading" @click="generateGroups">
          重新自动生成预览
        </el-button>
      </div>

      <el-empty v-if="!groupForm.groups.length" description="请先点击自动生成分组，或选择已有方案" />

      <div v-if="groupForm.groups.length" class="group-unassigned-pool">
        <div class="pool-head">
          <span class="pool-title">未分配到小组</span>
          <el-tag :type="unassignedStudents.length ? 'warning' : 'success'" size="small" effect="plain">
            {{ unassignedStudents.length }} 人
          </el-tag>
          <span class="pool-tip">可从上方小组名单中手动选择，或删组后重新分配</span>
        </div>
        <div class="pool-chips">
          <span v-if="!unassignedStudents.length" class="pool-empty">当前全部学生都已分配</span>
          <span
            v-for="student in unassignedStudents"
            :key="`unassigned-${student.studentId}`"
            class="member-clickable-chip unassigned-chip"
          >
            {{ student.studentNo }} {{ student.studentName }}
          </span>
        </div>
      </div>

      <!-- 分组结构化表格：第3列（最后一列）明确标识为“👑 组长专属列” -->
      <div v-if="groupForm.groups.length > 0" class="group-table-box">
        <!-- 表头 -->
        <div class="group-table-header">
          <div class="th-col th-name">分组编号与名称</div>
          <div class="th-col th-members">本组成员选择与名单</div>
          <div class="th-col th-leader">👑 组长（最后一列明确指定）</div>
          <div class="th-col th-action">操作</div>
        </div>

        <!-- 表格行列表 -->
        <div class="group-table-body">
          <div
            v-for="(group, index) in groupForm.groups"
            :key="group.key || index"
            class="group-table-row"
          >
            <!-- 第一列：分组序号与名称 -->
            <div class="td-col td-name">
              <span class="group-seq-badge">第 {{ index + 1 }} 组</span>
              <el-input
                v-model="group.groupName"
                placeholder="分组名称"
                maxlength="50"
                size="small"
                class="group-name-input"
              />
              <span class="member-count-hint">{{ (group.studentIds || []).length }} 人</span>
            </div>

            <!-- 第二列：成员选择与名单 -->
            <div class="td-col td-members">
              <el-select
                v-model="group.studentIds"
                multiple
                filterable
                collapse-tags
                collapse-tags-tooltip
                placeholder="搜索并选择本组学生"
                size="small"
                class="group-member-multiselect"
                @change="() => handleGroupMembersChange(group)"
              >
                <el-option
                  v-for="student in students"
                  :key="student.studentId"
                  :label="`${student.studentNo} ${student.studentName}`"
                  :value="student.studentId"
                />
              </el-select>

              <!-- 成员微标签预览（可直接点击设为组长） -->
              <div class="members-chip-cloud">
                <span v-if="!group.studentIds.length" class="empty-member-text">暂无成员</span>
                <span
                  v-for="sid in group.studentIds"
                  :key="sid"
                  class="member-clickable-chip"
                  :class="{ 'is-current-leader': Number(group.leaderStudentId) === Number(sid) }"
                  title="点击可直接将该同学设为组长"
                  @click="group.leaderStudentId = Number(sid)"
                >
                  <span v-if="Number(group.leaderStudentId) === Number(sid)" class="chip-crown">👑</span>
                  {{ studentLabel(sid) }}
                </span>
              </div>
            </div>

            <!-- 第三列（最后一列）：组长明确标识与选择 -->
            <div class="td-col td-leader">
              <div class="leader-cell-card">
                <div class="leader-select-wrapper">
                  <el-select
                    v-model="group.leaderStudentId"
                    clearable
                    placeholder="请选择指定组长"
                    size="small"
                    class="leader-select-input"
                  >
                    <el-option
                      v-for="studentId in group.studentIds"
                      :key="studentId"
                      :label="studentLabel(studentId)"
                      :value="Number(studentId)"
                    />
                  </el-select>
                </div>

                <!-- 明确高亮显示当前组长身份 -->
                <div v-if="group.leaderStudentId" class="leader-designated-banner">
                  <span class="crown-glow">👑</span>
                  <span class="designated-text">组长：<strong>{{ studentLabel(group.leaderStudentId) }}</strong></span>
                </div>
                <div v-else class="leader-unassigned-banner">
                  <span class="unassigned-hint">⚠️ 尚未指定组长</span>
                  <el-link
                    v-if="group.studentIds.length > 0"
                    type="primary"
                    :underline="false"
                    class="quick-set-link"
                    @click="group.leaderStudentId = Number(group.studentIds[0])"
                  >
                    设首位为组长
                  </el-link>
                </div>
              </div>
            </div>

            <!-- 第四列：删除本组（非空组删除后成员回到未分配池） -->
            <div class="td-col td-action">
              <el-button
                type="danger"
                link
                size="small"
                :icon="Delete"
                :disabled="groupForm.groups.length <= 1"
                @click="removeGroup(index)"
              >
                删除
              </el-button>
            </div>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="dialog-footer-actions">
          <div class="footer-left">
            <el-button
              size="small"
              :icon="Plus"
              :disabled="!students.length || groupForm.groups.length >= students.length"
              @click="addGroup"
            >
              新增分组
            </el-button>
            <span class="footer-hint">保存后每位同学需归属且仅归属一个分组；空组也可以保留。</span>
          </div>
          <div class="btn-group">
            <el-button @click="groupDialogVisible = false">取消</el-button>
            <el-button
              type="primary"
              :loading="groupSaving"
              :disabled="!groupForm.groups.length"
              @click="saveGroups"
            >
              保存固定分组
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <!-- 课堂表现管理弹窗 -->
    <el-dialog v-model="performanceDialogVisible" title="学生课堂表现评定" width="440px" destroy-on-close>
      <div v-if="performanceStudent" class="performance-modal-content">
        <div class="student-target-header">
          <span class="student-avatar-badge">{{ performanceStudent.studentName?.slice(0, 1) }}</span>
          <div class="student-detail-info">
            <div class="title-row">
              <strong>{{ performanceStudent.studentNo }} {{ performanceStudent.studentName }}</strong>
            </div>
            <div class="current-score-text">
              当前表现积分：<span class="score-highlight">{{ performanceStudent.performance?.score || 0 }} 分</span>
            </div>
          </div>
        </div>

        <div class="form-block">
          <label class="form-label">课堂表现分（-10 扣分 ~ +10 加分，正数加分、负数扣分）：</label>
          <PerformanceScoreStepper v-model="performanceForm.score" :min="-10" :max="10" :step="1" />
        </div>

        <div class="form-block">
          <label class="form-label">原因说明（可留空）：</label>
          <el-input
            v-model="performanceForm.reason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="例如：课堂发言积极、主动协助同学排查问题..."
          />
        </div>
      </div>
      <template #footer>
        <el-button @click="performanceDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="performanceSaving" @click="savePerformanceChange">保存评定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { indexRedoStudents, hasRedoAnswers, redoContextKey } from '../score/theoryRedo'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Edit,
  Refresh,
  Setting,
  Grid,
  Monitor,
  Operation,
  ArrowDown,
  RefreshLeft,
  DataAnalysis,
  InfoFilled,
  Delete,
  Plus
} from '@element-plus/icons-vue'
import {
  getClassroomDesktop,
  getClassroomDesktopOverview,
  saveClassroomLayout,
  getClassGroupSchemes,
  saveClassGroupScheme,
  previewClassGroupScheme
} from '@/api/business/classGrouping'
import { savePerformance } from '@/api/business/classroomPerformance'
import PerformanceScoreStepper from '@/components/PerformanceScoreStepper/index.vue'
import ClassroomSeatPanel from '@/components/SeatHelper/ClassroomSeatPanel.vue'
import ClassroomSeatGuardPanel from '@/components/SeatHelper/ClassroomSeatGuardPanel.vue'
import CompanionClassEntry from '@/components/StudyCompanion/ClassEntry.vue'
import { seatStateLabels, displaySeatName, classroomIp } from '@/utils/seatHelper'
import {
  studentNumberText,
  studentMetaItems,
  studentIdentityTitle
} from './studentIdentity'
const seatObservations = ref({})
const seatPanel = ref(null)
function canUpdateSeat(student) { return ['CHANGED', 'IP_MISMATCH', 'UNBOUND'].includes(seatObservations.value[student.studentId]?.state) }
function updateSeatObservations(rows) { seatObservations.value = Object.fromEntries(rows.map(row => [row.studentId, row])) }
function seatObservationLabel(id) { const row = seatObservations.value[id]; return row ? `${displaySeatName(row.seatName) || '机位未命名'} · ${seatStateLabels[row.state] || ''}` : '' }
function seatObservationTitle(id) { const row = seatObservations.value[id]; return row ? `${row.roomName || ''} ${displaySeatName(row.seatName) || '机位未命名'}；内网IP：${row.localIp || '未获取'}；常用机位：${displaySeatName(row.expectedSeat) || '未命名或未确认'}` : '' }

// 课堂控制综合下拉菜单命令分发
function handleClassroomCommand(cmd) {
  if (cmd === 'typing' || cmd === 'theory') {
    handleClassRedoCommand(cmd)
  } else if (cmd === 'layout') {
    layoutMode.value = !layoutMode.value
  } else if (cmd === 'group') {
    openGroupDialog()
  }
}

function getStudentNumber(student) {
  return studentNumberText(student)
}

function getStudentMetaItems(student) {
  return studentMetaItems(student, seatObservations.value[student.studentId])
}

function getStudentIdentityTitle(student) {
  const obs = seatObservations.value[student.studentId]
  const state = obs ? (seatStateLabels[obs.state] || '') : ''
  return studentIdentityTitle(student, obs, state)
}

// 判断是否有常驻需显示的备注
function hasCardRemarks(student) {
  if (student.remark) return true
  if (student.performance?.isAbsent) return true
  const obs = seatObservations.value[student.studentId]
  if (canUpdateSeat(student) || obs?.state === 'SHARED_DEVICE') return true
  return false
}

// 获取机位异常提示文本
function getSeatAlertText(student) {
  const obs = seatObservations.value[student.studentId]
  if (!obs) return ''
  if (['CHANGED', 'IP_MISMATCH'].includes(obs.state)) return `异机登录（${displaySeatName(obs.seatName) || obs.localIp || '新机位'}）`
  if (obs.state === 'OTHER_ROOM') return `跨机房(${obs.roomName || ''})`
  if (obs.state === 'SHARED_DEVICE') return '机位冲突'
  return ''
}
import { setStudentAbsent, getLessonGate, setLessonGate, getTheoryRedoContext, resetTheory, resetTyping } from '@/api/business/score'
import { getTypingRankSetting, setTypingRankSetting } from '@/api/business/typingRank'

const route = useRoute()
const router = useRouter()
// URL 可能被浏览器历史或外部链接写成 lessonId=undefined；不应让该占位文本触发后端类型转换错误。
const rawLessonId = String(route.query.lessonId || '').trim()
let lessonId = /^\d+$/.test(rawLessonId) && Number(rawLessonId) > 0 ? rawLessonId : ''
let lessonTitle = String(route.query.lessonTitle || '')
let entryYear = String(route.query.entryYear || '')
let classCode = String(route.query.classCode || '')

function goToClassScore() {
  router.push({
    path: '/business/score',
    query: {
      entryYear: entryYear || undefined,
      classCode: classCode || undefined,
      lessonId: lessonId || undefined
    }
  })
}
const historical = ref(false) // 未指派班级的历史课只读模式
const loading = ref(false)
const error = ref('')
const students = ref([])
const layout = ref(null)
const layoutMode = ref(false)
const showGroups = ref(false)

// 每排显示同学数量（默认6列，可3~12自由调节，实现流式方框缩放）
const columnsCount = ref(6)

const groupDialogVisible = ref(false)
const groupLoading = ref(false)
const groupSaving = ref(false)
const groupForm = ref({
  schemeName: '课堂分组',
  splitMode: 'SIZE',
  membersPerGroup: 4,
  groupCount: 1,
  mode: 'RANGE',
  groups: []
})
const dragging = ref(null)
const hasTyping = ref(false)
const hasTheory = ref(false)
const hasPractical = ref(false)
const typingRankEnabled = ref(false)
const typingRankSaving = ref(false)

// 题目发令闸状态与加载控制
const gateTheoryOpen = ref(false)
const gatePracticalOpen = ref(false)
const gateSaving = ref('')
const classRedoSaving = ref(false)

const isAllGateOpen = computed(() => {
  const theoryOk = !hasTheory.value || gateTheoryOpen.value
  const practicalOk = !hasPractical.value || gatePracticalOpen.value
  return theoryOk && practicalOk
})

// 课堂表现弹窗状态
const performanceDialogVisible = ref(false)
const performanceStudent = ref(null)
const performanceSaving = ref(false)
const performanceForm = ref({ score: 0, reason: '' })
let presenceRefreshTimer

// 统计数据计算
const onlineStudentCount = computed(() => students.value.filter(s => s.online).length)
const submittedStudentCount = computed(() =>
  students.value.filter(s => s.taskState === 'SUBMITTED' || s.taskState === 'GRADED').length
)
const absentStudentCount = computed(() =>
  students.value.filter(s => s.performance?.isAbsent).length
)

// 学生排序列表
const orderedStudents = computed(() =>
  students.value.slice().sort((a, b) => (a.sortNo ?? 999999) - (b.sortNo ?? 999999))
)

// 分组列表（计算组长名称以便大屏清晰显示）
const groupedStudents = computed(() => {
  const groups = new Map()
  orderedStudents.value.forEach(student => {
    const key = student.groupId ? `group-${student.groupId}` : 'ungrouped'
    if (!groups.has(key)) {
      groups.set(key, {
        key,
        name: student.groupName || '未分组',
        color: student.groupColor,
        leaderStudentId: student.leaderStudentId,
        students: []
      })
    }
    groups.get(key).students.push(student)
  })
  return Array.from(groups.values()).map(g => {
    const leader = g.students.find(s => Number(s.studentId) === Number(s.leaderStudentId))
    return {
      ...g,
      leaderName: leader ? `${leader.studentNo} ${leader.studentName}` : ''
    }
  })
})

const unassignedStudents = computed(() => {
  const assigned = new Set(
    groupForm.value.groups.flatMap(group => (group.studentIds || []).map(Number))
  )
  return orderedStudents.value.filter(student => !assigned.has(Number(student.studentId)))
})

/**
 * Flex 弹性流式卡片尺寸动态样式
 * 按照教师设定的每排 columnsCount 计算卡片宽度，自适应放大缩小
 */
const cardFluidStyle = computed(() => {
  const cols = Math.max(3, Math.min(12, Number(columnsCount.value) || 6))
  const gapPx = 12
  // 使用 calc((100% - (cols - 1) * gap) / cols) 精确控制一排显示的卡片数量
  return {
    flex: `0 0 calc((100% - ${(cols - 1) * gapPx}px) / ${cols})`,
    maxWidth: `calc((100% - ${(cols - 1) * gapPx}px) / ${cols})`
  }
})

/**
 * 根据列数不同，给卡片赋予舒适或紧凑样式类，实现方框内字体和间距的视觉梯度
 */
const cardDensityClass = computed(() => {
  const cols = Number(columnsCount.value) || 6
  if (cols <= 4) return 'density-comfortable' // 宽敞大方框：字号大，细节全
  if (cols >= 9) return 'density-compact'     // 紧凑小方框：全屏高密度
  return '' // 标准列数用基础样式（无 density-standard 定义，避免挂空类名）
})

function getScaleLabel() {
  const cols = Number(columnsCount.value) || 6
  if (cols <= 4) return '放大视图'
  if (cols >= 9) return '紧凑缩小视图'
  return '标准视图'
}

/** 调节列数并持久化记忆 */
function setColumns(cols) {
  columnsCount.value = cols
  localStorage.setItem('classroom_monitor_columns', String(cols))
}

function handleColumnsChange(val) {
  if (val) {
    localStorage.setItem('classroom_monitor_columns', String(val))
  }
}

let gateRequestVersion = 0
let desktopRequestVersion = 0
let desktopDisposed = false
let desktopPendingKey = null
const desktopKey = () => JSON.stringify([lessonId, entryYear, classCode])

async function fetchLessonGateState() {
  if (!lessonId || !entryYear || !classCode) return
  if (gateSaving.value) return
  const requestVersion = ++gateRequestVersion
  const key = desktopKey()
  try {
    const res = await getLessonGate(lessonId, entryYear, classCode)
    // 保存前发出的旧请求不能覆盖教师刚切换的状态；接口字段默认位于顶层。
    if (desktopDisposed || key !== desktopKey() || gateSaving.value || requestVersion !== gateRequestVersion) return
    const data = res.data || res
    gateTheoryOpen.value = Boolean(data.theoryOpen)
    gatePracticalOpen.value = Boolean(data.practicalOpen)
  } catch (e) {
    // 静默降级，不阻断大屏主渲染
  }
}

async function fetchTypingRankSetting() {
  if (!lessonId || !entryYear || !classCode || historical.value || !hasTyping.value) {
    typingRankEnabled.value = false
    return
  }
  try {
    const res = await getTypingRankSetting({ lessonId, entryYear, classCode })
    typingRankEnabled.value = res.data?.enabled !== false
  } catch {
    typingRankEnabled.value = false
  }
}

async function handleTypingRankToggle(value) {
  if (typingRankSaving.value) return
  typingRankSaving.value = true
  try {
    const res = await setTypingRankSetting({
      lessonId: Number(lessonId),
      entryYear,
      classCode,
      enabled: Boolean(value)
    })
    typingRankEnabled.value = res.data?.enabled !== false
    ElMessage.success(typingRankEnabled.value ? '本班打字实时榜已开启' : '本班打字实时榜已关闭')
  } catch (e) {
    typingRankEnabled.value = !value
    ElMessage.error(e?.msg || '打字榜开关保存失败')
  } finally {
    typingRankSaving.value = false
  }
}

async function handleGateToggle(kind, open) {
  if (historical.value) {
    ElMessage.warning('历史数据只读，不能修改题目开放状态')
    return
  }
  if (!lessonId || !entryYear || !classCode) return
  const requestVersion = ++gateRequestVersion
  const key = desktopKey()
  gateSaving.value = kind
  try {
    await setLessonGate(lessonId, entryYear, classCode, kind, open)
    if (desktopDisposed || key !== desktopKey() || requestVersion !== gateRequestVersion) return
    ElMessage.success(`${kind === 'theory' ? '理论测试题' : '操作题'}已${open ? '开启并向学生开放' : '关闭'}`)
  } catch (e) {
    if (desktopDisposed || key !== desktopKey() || requestVersion !== gateRequestVersion) return
    if (kind === 'theory') gateTheoryOpen.value = !open
    if (kind === 'practical') gatePracticalOpen.value = !open
    ElMessage.error(e?.msg || '设置题目开放状态失败')
  } finally {
    if (key === desktopKey() && requestVersion === gateRequestVersion) gateSaving.value = ''
  }
}

function currentRedoKey() {
  return redoContextKey([route.query.lessonId], route.query.entryYear, route.query.classCode)
}

async function handleClassRedoCommand(kind) {
  await handleDesktopRedo(kind)
}

async function handleSingleStudentRedo(student, kind) {
  if (student) await handleDesktopRedo(kind, student)
}

async function handleDesktopRedo(kind, student = null) {
  if (classRedoSaving.value || historical.value || !lessonId || !['typing', 'theory'].includes(kind)) return
  const key = redoContextKey([lessonId], entryYear, classCode)
  if (!key || key !== currentRedoKey()) return
  const isTyping = kind === 'typing'
  const kindLabel = isTyping ? '打字' : '理论'
  // 读取、确认和提交共用忙碌状态，避免连点打开多个确认框。
  classRedoSaving.value = true
  try {
    const res = await getTheoryRedoContext({ lessonId, entryYear, classCode })
    if (key !== currentRedoKey()) return
    const context = res?.data || res
    if (!context?.current) {
      ElMessage.warning('仅支持当前课程重做，请刷新课堂')
      return
    }
    const statuses = indexRedoStudents(context.students)
    const candidates = student ? [student] : students.value
    const validStudents = candidates.filter(s => !s.performance?.isAbsent && hasRedoAnswers(statuses[s.studentId], isTyping))
    if (!validStudents.length) {
      ElMessage.warning(`当前所选学生暂无可重做的${kindLabel}答卷`)
      return
    }
    const studentRevisions = Object.fromEntries(validStudents.map(s =>
      [s.studentId, Number(statuses[s.studentId][isTyping ? 'typingRevision' : 'revision'])]))
    const target = student ? `学生【${student.studentName}】` : `本班 ${validStudents.length} 名有答卷的学生`
    await ElMessageBox.confirm(
      `${entryYear}级${classCode}班 · ${lessonTitle || '当前课程'}：确认让${target}重做${kindLabel}测试？原${kindLabel}成绩将归档并清空，重新提交后重新计分。${isTyping ? '理论' : '打字'}、操作题及课堂表现不受影响；学生刷新或自动同步后进入新一轮。`,
      `确认${kindLabel}重做`, { type: 'warning', confirmButtonText: '确认重做', cancelButtonText: '取消' })
    if (key !== currentRedoKey()) {
      ElMessage.warning('班级或课程已切换，请重新操作')
      return
    }
    const result = await (isTyping ? resetTyping : resetTheory)({ lessonId, entryYear, classCode, studentRevisions })
    if (key !== currentRedoKey()) return
    const changed = Number(result.changedCount ?? result.data?.changedCount ?? 0)
    if (changed > 0) ElMessage.success(`已为 ${changed} 名学生安排${kindLabel}重做`)
    else ElMessage.info('没有可重置的答卷，已刷新课堂')
    await load(false)
  } catch (e) {
    if (e !== 'cancel' && e !== 'close' && key === currentRedoKey()) {
      ElMessage.error(e?.msg || e?.message || '重做失败，请刷新后重试')
    }
  } finally {
    classRedoSaving.value = false
  }
}

function loadDesktop(silent = false) {
  if (!entryYear || !classCode) {
    error.value = '缺少班级参数'
    return
  }
  const key = desktopKey()
  if (silent && desktopPendingKey === key) return
  const ticket = ++desktopRequestVersion
  desktopPendingKey = key
  const active = () => !desktopDisposed && ticket === desktopRequestVersion && key === desktopKey()
  if (!silent) loading.value = true
  error.value = ''
  const request = lessonId
    ? getClassroomDesktopOverview({ lessonId, entryYear, classCode })
    : getClassroomDesktop({ entryYear, classCode })

  return request
    .then(res => {
      if (!active()) return
      historical.value = !!res.data?.historical
      students.value = res.data?.students || []
      layout.value = res.data?.layout || null
      hasTyping.value = !!res.data?.hasTyping
      hasTheory.value = !!res.data?.hasTheory
      hasPractical.value = !!res.data?.hasPractical

      // 优先采用后端保存的列数设置，其次取本地偏好，最后默认 6
      if (res.data?.layout?.columnsCount && Number(res.data.layout.columnsCount) >= 3) {
        columnsCount.value = Number(res.data.layout.columnsCount)
      } else {
        const cached = localStorage.getItem('classroom_monitor_columns')
        if (cached && !isNaN(Number(cached))) {
          columnsCount.value = Number(cached)
        }
      }

      if (lessonId) {
        fetchLessonGateState()
        if (hasTyping.value) fetchTypingRankSetting()
      }
    })
    .catch(e => {
      if (active()) error.value = e?.msg || '课堂大屏加载失败'
    })
    .finally(() => {
      if (active()) { loading.value = false; desktopPendingKey = null }
    })
}

function load(silent = false) {
  return loadDesktop(silent)
}

function dragStart(student) {
  if (layoutMode.value) dragging.value = student
}

function drop(target) {
  if (!layoutMode.value || !dragging.value || dragging.value.studentId === target.studentId) return
  const from = students.value.indexOf(dragging.value)
  const to = students.value.indexOf(target)
  const list = students.value.slice()
  const [item] = list.splice(from, 1)
  list.splice(to, 0, item)
  students.value = list
  students.value.forEach((s, i) => {
    s.sortNo = i
  })
  dragging.value = null
}

function saveLayout() {
  const cols = Number(columnsCount.value) || 6
  saveClassroomLayout({
    entryYear,
    classCode,
    columnsCount: cols,
    items: students.value.map((s, i) => ({
      studentId: s.studentId,
      gridRow: Math.floor(i / cols),
      gridCol: i % cols,
      sortNo: i
    }))
  }).then(res => {
    layout.value = res.data?.layout || layout.value
    // 布局接口只返回座位字段，保留概览已经加载的任务、成绩与在线状态。
    const previous = new Map(students.value.map(student => [String(student.studentId), student]))
    students.value = res.data?.students?.map(student => ({ ...previous.get(String(student.studentId)), ...student })) || students.value
    layoutMode.value = false
    ElMessage.success(`布局与 ${cols} 列设置已保存`)
  }).catch(() => {
    // 保存失败保持调座模式并提示，避免用户误以为已生效
    ElMessage.error('布局保存失败，请稍后重试')
  })
}

function studentLabel(studentId) {
  const student = students.value.find(item => Number(item.studentId) === Number(studentId))
  return student ? `${student.studentNo} ${student.studentName}` : String(studentId)
}

function practicalNameClass(student) {
  if (!hasPractical.value) return ''
  if (student.taskState === 'RETURNED') return 'practical-returned'
  if (student.practical?.submitted) return 'practical-submitted'
  return ''
}

function normalizeGroups(groups, members = []) {
  const memberMap = members.reduce((result, item) => {
    const groupId = String(item.groupId)
    if (!result[groupId]) result[groupId] = []
    result[groupId].push(Number(item.studentId))
    return result
  }, {})
  return (groups || []).map((group, index) => ({
    key: `group-${group.groupId || index}-${Date.now()}`,
    groupName: group.groupName || `第${index + 1}组`,
    color: group.color || '#409EFF',
    studentIds: (group.studentIds || memberMap[String(group.groupId)] || []).map(Number),
    leaderStudentId: group.leaderStudentId == null ? null : Number(group.leaderStudentId)
  }))
}

function normalizeGroupPayload(groups) {
  return (groups || []).map(group => ({
    ...group,
    studentIds: (group.studentIds || []).map(Number),
    leaderStudentId: group.leaderStudentId ? Number(group.leaderStudentId) : null
  }))
}

async function openGroupDialog() {
  groupDialogVisible.value = true
  groupLoading.value = true
  try {
    const response = await getClassGroupSchemes({ entryYear, classCode })
    const data = response.data || {}
    const latest = (data.schemes || [])[0]
    groupForm.value.splitMode = 'SIZE'
    groupForm.value.membersPerGroup = Math.min(4, Math.max(1, students.value.length || 1))
    groupForm.value.groupCount = Math.min(
      students.value.length || 1,
      Math.max(1, latest?.groups?.length || Math.ceil((students.value.length || 1) / groupForm.value.membersPerGroup))
    )
    if (latest) {
      groupForm.value.schemeName = latest.schemeName || groupForm.value.schemeName
      groupForm.value.groups = normalizeGroups(latest.groups, latest.members)
    } else if (students.value.length) {
      // 没有保存过的固定组：直接给出默认四人连续预览
      const preview = await previewClassGroupScheme({
        entryYear,
        classCode,
        membersPerGroup: groupForm.value.membersPerGroup,
        mode: 'RANGE'
      })
      const previewData = preview.data || {}
      groupForm.value.mode = 'RANGE'
      groupForm.value.groups = normalizeGroups(previewData.groups, previewData.members)
    } else {
      groupForm.value.groups = []
    }
  } catch (e) {
    groupForm.value.groups = []
    ElMessage.warning(e?.msg || '分组方案加载失败，请先确认当前班级参数')
  } finally {
    groupLoading.value = false
  }
}

function handleGroupMembersChange(group) {
  // 一名学生只能属于一个固定组：本组选中后，从其它组自动移除，避免保存时才报错。
  const currentIds = new Set((group.studentIds || []).map(Number))
  groupForm.value.groups.forEach(item => {
    if (item === group) return
    item.studentIds = (item.studentIds || []).filter(id => !currentIds.has(Number(id)))
    if (item.leaderStudentId && !item.studentIds.includes(Number(item.leaderStudentId))) {
      item.leaderStudentId = null
    }
  })
  // 如果当前选中的组长不在最新的成员列表中，清空组长
  if (group.leaderStudentId && !currentIds.has(Number(group.leaderStudentId))) {
    group.leaderStudentId = null
  }
}

function addGroup() {
  if (!students.value.length) {
    ElMessage.warning('当前班级没有学生，不能新增分组')
    return
  }
  if (groupForm.value.groups.length >= students.value.length) {
    ElMessage.warning('分组数量不能超过学生人数')
    return
  }
  groupForm.value.groups.push({
    key: `manual-${Date.now()}-${groupForm.value.groups.length}`,
    groupName: `第${groupForm.value.groups.length + 1}组`,
    color: '#409EFF',
    studentIds: [],
    leaderStudentId: null
  })
}

async function removeGroup(index) {
  if (groupForm.value.groups.length <= 1) {
    ElMessage.warning('至少保留一个分组')
    return
  }
  const group = groupForm.value.groups[index]
  const memberCount = (group.studentIds || []).length
  if (memberCount > 0) {
    try {
      await ElMessageBox.confirm(
        `删除「${group.groupName || `第${index + 1}组`}」后，其中 ${memberCount} 名学生会回到未分配状态，需要再分配到其他组。`,
        '删除本组',
        { type: 'warning', confirmButtonText: '删除本组', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
  }
  groupForm.value.groups.splice(index, 1)
}

async function generateGroups() {
  groupLoading.value = true
  try {
    const splitMode = groupForm.value.splitMode
    const params = {
      entryYear,
      classCode,
      membersPerGroup: splitMode === 'COUNT' ? 0 : groupForm.value.membersPerGroup,
      mode: groupForm.value.mode
    }
    if (splitMode === 'COUNT') {
      params.groupCount = groupForm.value.groupCount
    }
    const response = await previewClassGroupScheme(params)
    const data = response.data || {}
    groupForm.value.groups = normalizeGroups(data.groups, data.members)
  } catch (e) {
    ElMessage.error(e?.msg || '自动生成分组失败')
  } finally {
    groupLoading.value = false
  }
}

async function saveGroups() {
  if (!groupForm.value.schemeName.trim()) {
    ElMessage.warning('请输入方案名称')
    return
  }
  if (!groupForm.value.groups.length) {
    ElMessage.warning('至少保留一个分组')
    return
  }
  if (groupForm.value.groups.length > students.value.length) {
    ElMessage.warning('分组数量不能超过学生人数')
    return
  }
  const groups = normalizeGroupPayload(groupForm.value.groups).map(group => ({
    ...group,
    leaderStudentId: group.studentIds.includes(Number(group.leaderStudentId))
      ? Number(group.leaderStudentId)
      : null
  }))
  const allIds = groups.flatMap(group => group.studentIds)
  if (allIds.length !== students.value.length || new Set(allIds).size !== students.value.length) {
    ElMessage.warning('请确保每名学生只分配到一个组，且不能遗漏；如名单刚变化请关闭重进')
    return
  }
  groupSaving.value = true
  try {
    await saveClassGroupScheme({
      entryYear,
      classCode,
      schemeName: groupForm.value.schemeName.trim(),
      groups
    })
    groupDialogVisible.value = false
    showGroups.value = true
    await loadDesktop()
    ElMessage.success('班级固定分组已保存')
  } catch (e) {
    ElMessage.error(e?.msg || '分组保存失败')
  } finally {
    groupSaving.value = false
  }
}

function taskLabel(taskState) {
  return (
    {
      ENTERED: '已进入',
      WORKING: '作答中',
      SUBMITTED: '已提交',
      GRADED: '已批改',
      RETURNED: '待重做',
      NO_TASK: '暂无任务',
      NOT_ENTERED: '未进入'
    }[taskState] || '同步中'
  )
}

function taskTagType(taskState) {
  return { WORKING: 'warning', SUBMITTED: 'success', GRADED: 'info', RETURNED: 'danger' }[taskState] || 'info'
}

function scoreLabel(value) {
  return value == null ? '-' : value
}

function practicalShortLabel(data) {
  if (!data || !data.submittedCount) return '未交'
  if (data.score == null) return '待批'
  return `${data.score}分`
}

function openPerformance(student) {
  if (student.performance?.isAbsent) {
    ElMessage.warning('该学生已请假，请先取消请假后再记录课堂表现')
    return
  }
  performanceStudent.value = student
  performanceForm.value = { score: Number(student.performance?.score || 0), reason: student.performance?.reason || '' }
  performanceDialogVisible.value = true
}

async function savePerformanceChange() {
  if (!performanceStudent.value) return
  // 与成绩查询页一致：直接保存绝对分（-10 扣分 ~ +10 加分），不再做方向+分值二次换算
  const score = Math.round(Number(performanceForm.value.score || 0))
  if (!Number.isFinite(score) || score < -10 || score > 10) {
    ElMessage.warning('课堂表现总分范围为 -10 到 +10')
    return
  }
  const reason = String(performanceForm.value.reason || '').trim()
  performanceSaving.value = true
  try {
    // isAbsent 为 Integer（0/1）：必须传数字 0，传布尔 false 会触发后端“请求参数格式错误”400
    await savePerformance({
      studentId: performanceStudent.value.studentId,
      lessonId: Number(lessonId),
      score,
      reason,
      isAbsent: 0
    })
    performanceStudent.value.performance = {
      ...(performanceStudent.value.performance || {}),
      score,
      reason,
      isAbsent: 0
    }
    performanceDialogVisible.value = false
    ElMessage.success('课堂表现已保存')
  } catch (e) {
    ElMessage.error(e?.msg || '课堂表现保存失败')
  } finally {
    performanceSaving.value = false
  }
}

async function toggleAbsent(student) {
  try {
    const next = !student.performance?.isAbsent
    await setStudentAbsent(student.studentId, Number(lessonId), next)
    student.performance = {
      ...(student.performance || {}),
      isAbsent: next,
      score: next ? 0 : student.performance?.score || 0
    }
    ElMessage.success(next ? '已标记请假' : '已取消请假')
  } catch (e) {
    ElMessage.error(e?.msg || '请假状态保存失败')
  }
}

onMounted(() => {
  load()
  presenceRefreshTimer = window.setInterval(() => {
    if (document.visibilityState === 'visible' && !layoutMode.value) {
      loadDesktop(true)
    }
  }, 30000)
})

watch(() => [route.query.lessonId, route.query.lessonTitle, route.query.entryYear, route.query.classCode], (values, oldValues) => {
  if (JSON.stringify(values) === JSON.stringify(oldValues)) return
  const nextRaw = String(values[0] || '').trim()
  ++desktopRequestVersion
  ++gateRequestVersion
  desktopPendingKey = null
  students.value = []
  layout.value = null
  dragging.value = null
  seatObservations.value = {}
  groupDialogVisible.value = false
  performanceDialogVisible.value = false
  performanceStudent.value = null
  layoutMode.value = false
  historical.value = true
  hasTyping.value = hasTheory.value = hasPractical.value = false
  gateTheoryOpen.value = gatePracticalOpen.value = false
  gateSaving.value = ''
  loading.value = false
  lessonId = /^\d+$/.test(nextRaw) && Number(nextRaw) > 0 ? nextRaw : ''
  lessonTitle = String(values[1] || '')
  entryYear = String(values[2] || '')
  classCode = String(values[3] || '')
  load()
})

onBeforeUnmount(() => {
  desktopDisposed = true
  ++desktopRequestVersion
  ++gateRequestVersion
  window.clearInterval(presenceRefreshTimer)
})
</script>

<style scoped>
/* 容器与基底样式 */
.classroom-desktop {
  padding: 16px 20px 40px;
  background: #f4f6fa;
  min-height: calc(100vh - 84px);
  box-sizing: border-box;
}

/* 顶部主工具栏 */
.desktop-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  background: #ffffff;
  padding: 16px 20px;
  border-radius: 10px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.04);
  border: 1px solid #e4e7ed;
  margin-bottom: 14px;
}

.title-section .main-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.page-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: #1d2129;
  letter-spacing: -0.2px;
}

.subtitle-hint {
  margin: 4px 0 0;
  font-size: 12px;
  color: #86909c;
  display: flex;
  align-items: center;
  gap: 4px;
}

.toolbar-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.toolbar-divider {
  height: 24px;
  margin: 0 4px;
  border-color: #e5e6eb;
}

/* 题目发令闸 */
.gate-launcher {
  display: flex;
  align-items: center;
  gap: 10px;
  background: #eef8eb;
  border: 1px solid #bfe3b4;
  padding: 4px 12px;
  border-radius: 8px;
}

.gate-launcher-label {
  font-size: 13px;
  font-weight: 600;
  color: #278619;
  white-space: nowrap;
}

.gate-switch-item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.gate-item-title {
  font-size: 12px;
  color: #3b8823;
  font-weight: 500;
  white-space: nowrap;
}

/* 每排人数控制组件 */
.columns-controller {
  display: flex;
  align-items: center;
  gap: 8px;
  background: #f2f3f5;
  padding: 3px 8px;
  border-radius: 8px;
  border: 1px solid #e5e6eb;
}

.ctrl-label {
  font-size: 12px;
  font-weight: 600;
  color: #4e5969;
  display: flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}

.cols-preset-group .el-button {
  padding: 4px 8px;
  font-size: 12px;
}

.cols-number-input {
  width: 78px;
}

.view-controls {
  display: flex;
  flex-wrap: wrap;
  min-width: 0;
  max-width: 100%;
  align-items: center;
  gap: 10px;
}

.typing-rank-switch {
  margin-left: 2px;
}

.typing-rank-switch :deep(.el-switch__label) {
  font-size: 12px;
}

/* 课堂概览指示条 */
.classroom-summary-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 20px;
  background: #ffffff;
  border-radius: 8px;
  padding: 10px 18px;
  margin-bottom: 16px;
  border: 1px solid #e5e6eb;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.02);
}

.summary-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #4e5969;
}

.summary-label {
  color: #86909c;
  font-size: 12px;
}

.summary-num {
  font-size: 15px;
  font-weight: 700;
  color: #1d2129;
}

.summary-item.online .summary-num {
  color: #00b42a;
}

.summary-item.offline .summary-num {
  color: #86909c;
}

.summary-item.progress .summary-num {
  color: #165dff;
}

.summary-item.absent .summary-num {
  color: #ff7d00;
}

.summary-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.summary-dot.is-online {
  background: #00b42a;
  box-shadow: 0 0 6px rgba(0, 180, 42, 0.4);
}

.summary-dot.is-offline {
  background: #c9cdd4;
}

.summary-scale-hint {
  margin-left: auto;
  font-size: 12px;
  color: #86909c;
}

/* 核心 Flex 弹性流式容器 */
.student-monitor-container {
  min-height: 200px;
}

.flex-fluid-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  width: 100%;
}

.fluid-card-wrapper {
  box-sizing: border-box;
  transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);
}

/* 学生卡片核心设计 */
.student-card-item {
  position: relative;
  background: #ffffff;
  border-radius: 10px;
  border: 1px solid #e5e6eb;
  padding: 12px 14px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
  transition: transform 0.2s ease, box-shadow 0.2s ease, border-color 0.2s ease;
  overflow: hidden;
}

.student-card-item:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 16px rgba(0, 0, 0, 0.08);
}

/* 在线与离线边框风格 */
.student-card-item.is-connected {
  border-top: 3px solid #00b42a;
}

.student-card-item.is-disconnected {
  border-top: 3px solid #c9cdd4;
  background: #fafbfc;
}

/* 组长卡片专属光晕 */
.student-card-item.is-leader {
  border-color: #f7ba2a;
  box-shadow: 0 0 0 1.5px #f7ba2a inset, 0 2px 8px rgba(247, 186, 42, 0.15);
}

.student-card-item.is-absent {
  background: #fffcf5;
  border-color: #ffd591;
}

/* 组长悬浮金标 */
.card-leader-ribbon {
  position: absolute;
  top: 0;
  right: 0;
  background: linear-gradient(135deg, #f7ba2a 0%, #d48806 100%);
  color: #ffffff;
  font-size: 10px;
  font-weight: 700;
  padding: 2px 8px;
  border-bottom-left-radius: 8px;
  box-shadow: -1px 1px 4px rgba(0, 0, 0, 0.15);
  letter-spacing: 0.5px;
  z-index: 2;
}

/* 卡片顶部栏 */
.card-top-bar {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 5px;
  justify-content: space-between;
  margin-bottom: 8px;
  padding-right: 18px; /* 留出组长角标间距 */
}

.student-identity {
  width: 100%;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  overflow: hidden;
}

.student-card-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  min-width: 0;
  color: #64748b;
  font-size: 10px;
  line-height: 1.3;
}

.student-meta-text {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 1px 5px;
  border-radius: 4px;
  background: #f8fafc;
}

/* 呼吸灯在线指示器 */
.presence-beacon {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  flex-shrink: 0;
  transition: all 0.3s;
}

.presence-beacon.beacon-online {
  background: #00b42a;
  box-shadow: 0 0 0 0 rgba(0, 180, 42, 0.7);
  animation: beacon-pulse 2s infinite;
}

.presence-beacon.beacon-offline {
  background: #c9cdd4;
}

@keyframes beacon-pulse {
  0% {
    box-shadow: 0 0 0 0 rgba(0, 180, 42, 0.6);
  }
  70% {
    box-shadow: 0 0 0 6px rgba(0, 180, 42, 0);
  }
  100% {
    box-shadow: 0 0 0 0 rgba(0, 180, 42, 0);
  }
}

.name-box {
  display: flex;
  align-items: center;
  gap: 5px;
  overflow: hidden;
}

.student-no-badge {
  max-width: 45%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: inline-block;
  font-size: 11px;
  font-weight: 700;
  color: #4e5969;
  background: #f2f3f5;
  padding: 1px 4px;
  border-radius: 4px;
  font-family: monospace;
}

.student-no-badge.is-offline {
  color: #64748b;
  background: #f1f5f9;
  font-weight: 500;
}

.student-name {
  flex-shrink: 0;
  font-size: 14px;
  color: #1d2129;
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
}
.student-name.practical-submitted { color: #16753b; }
.student-name.practical-returned { color: #b42318; }

.conn-status-tag {
  flex-shrink: 0;
  font-size: 10px;
  padding: 0 4px;
  height: 20px;
  line-height: 18px;
}

/* 作答进度胶囊 */
.card-task-capsule {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  background: #f7f8fa;
  padding: 3px 8px;
  border-radius: 6px;
  font-size: 11px;
}

.task-state-tag {
  font-size: 11px;
  padding: 0 6px;
  height: 20px;
  line-height: 18px;
}

.task-progress-text {
  font-size: 11px;
  color: #86909c;
  font-weight: 500;
}

/* 多维度成绩矩阵 */
.card-metrics-matrix {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 6px;
  margin-bottom: 8px;
}

.metric-pill {
  display: flex;
  align-items: center;
  gap: 4px;
  background: #f7f8fa;
  border: 1px solid #f2f3f5;
  padding: 4px 6px;
  border-radius: 6px;
  font-size: 11px;
  overflow: hidden;
}

.pill-icon {
  font-size: 11px;
}

.pill-title {
  color: #86909c;
  font-size: 10px;
  white-space: nowrap;
}

.pill-value {
  color: #1d2129;
  font-weight: 600;
  white-space: nowrap;
}

.pill-value.has-score {
  color: #ff7d00;
}

.pill-sub {
  color: #c9cdd4;
  font-size: 10px;
  white-space: nowrap;
}

/* IP 与备注小行 */
.card-meta-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11px;
  color: #86909c;
  margin-bottom: 6px;
  overflow: hidden;
  white-space: nowrap;
}

.ip-address {
  font-family: monospace;
  text-overflow: ellipsis;
  overflow: hidden;
}

.student-remark {
  color: #4e5969;
  background: #fff7e8;
  padding: 0 4px;
  border-radius: 3px;
  text-overflow: ellipsis;
  overflow: hidden;
}

/* 请假横条 */
.card-absent-banner {
  background: #fff7e6;
  border: 1px solid #ffd591;
  color: #d46b08;
  font-size: 11px;
  font-weight: 600;
  text-align: center;
  padding: 3px 0;
  border-radius: 4px;
  margin-bottom: 6px;
}

/* 底部操作条 */
.card-footer-actions {
  display: flex;
  gap: 6px;
  margin-top: auto;
  padding-top: 6px;
  border-top: 1px dashed #f2f3f5;
}

.action-mini-btn {
  flex: 1;
  font-size: 11px;
  padding: 4px 6px;
}

/* 密度阶梯自适应：舒适模式（列数 <= 4） */
.density-comfortable {
  padding: 16px 18px;
}
.density-comfortable .student-name {
  flex-shrink: 0;
  font-size: 16px;
}
.density-comfortable .student-no-badge {
  font-size: 12px;
  padding: 2px 6px;
}
.density-comfortable .metric-pill {
  padding: 6px 8px;
  font-size: 12px;
}
.density-comfortable .action-mini-btn {
  font-size: 12px;
  height: 28px;
}

/* 密度阶梯自适应：紧凑模式（列数 >= 9） */
.density-compact {
  padding: 8px 10px;
}
.density-compact .student-name {
  flex-shrink: 0;
  font-size: 12px;
}
.density-compact .student-no-badge {
  font-size: 10px;
}
.density-compact .card-metrics-matrix {
  gap: 4px;
}
.density-compact .metric-pill {
  padding: 2px 4px;
  font-size: 10px;
}
.density-compact .pill-sub {
  display: none; /* 紧凑视图隐藏副指标 */
}
.density-compact .card-meta-line {
  font-size: 10px;
}
.density-compact .action-mini-btn {
  font-size: 10px;
  height: 22px;
  padding: 0;
}

/* 分组聚类容器 */
.group-cluster-box {
  background: #ffffff;
  border-radius: 12px;
  border: 1px solid #e5e6eb;
  padding: 16px 18px;
  margin-bottom: 20px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.02);
}

.group-cluster-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
  padding-bottom: 10px;
  border-bottom: 1px solid #f2f3f5;
}

.group-cluster-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.group-indicator-color {
  width: 12px;
  height: 12px;
  border-radius: 3px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.2);
}

.group-name-text {
  font-size: 15px;
  font-weight: 700;
  color: #1d2129;
}

.group-cluster-leader-chip {
  display: flex;
  align-items: center;
  gap: 6px;
  background: #fffbe6;
  border: 1px solid #ffe58f;
  padding: 3px 10px;
  border-radius: 6px;
  color: #ad6800;
  font-size: 12px;
}

/* 调座模式悬浮底栏 */
.layout-footer-bar {
  position: sticky;
  bottom: 12px;
  background: #1d2129;
  color: #ffffff;
  border-radius: 10px;
  padding: 12px 24px;
  margin-top: 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.25);
  z-index: 100;
}

.footer-tip {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #e5e6eb;
}

/* “设置分组”弹窗专享样式：最后一列明确突出组长 */
.group-generate-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  background: #f7f8fa;
  padding: 12px 16px;
  border-radius: 8px;
  margin-bottom: 14px;
}

.group-generate-toolbar .form-item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.group-generate-toolbar .item-label {
  font-size: 13px;
  font-weight: 500;
  color: #4e5969;
}

.group-table-box {
  border: 1px solid #e5e6eb;
  border-radius: 8px;
  overflow: hidden;
  margin-top: 10px;
}

.group-table-header {
  display: flex;
  background: #f2f3f5;
  padding: 10px 14px;
  font-size: 13px;
  font-weight: 700;
  color: #1d2129;
  border-bottom: 1px solid #e5e6eb;
}

.th-col {
  box-sizing: border-box;
}

.th-name {
  width: 180px;
  flex-shrink: 0;
}

.th-members {
  flex: 1;
  padding: 0 12px;
}

/* 组长列标题（最后一列特别突出） */
.th-leader {
  width: 280px;
  flex-shrink: 0;
  color: #d48806;
  background: #fffbe6;
  padding: 4px 12px;
  border-radius: 4px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.th-action {
  width: 72px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #86909c;
}

.group-unassigned-pool {
  border: 1px dashed #c9cdd4;
  background: #fcfcfd;
  border-radius: 8px;
  padding: 10px 14px;
  margin-top: 10px;
}

.pool-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.pool-title {
  font-size: 13px;
  font-weight: 700;
  color: #4e5969;
}

.pool-tip {
  font-size: 11px;
  color: #86909c;
}

.pool-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

.pool-empty {
  font-size: 12px;
  color: #00b42a;
}

.unassigned-chip {
  background: #fff7e8;
  color: #d46b08;
  border-color: #ffd591;
  cursor: default;
}

.group-table-body {
  max-height: 480px;
  overflow-y: auto;
}

.group-table-row {
  display: flex;
  padding: 12px 14px;
  border-bottom: 1px solid #f2f3f5;
  align-items: center;
  transition: background 0.2s;
}

.group-table-row:last-child {
  border-bottom: none;
}

.group-table-row:hover {
  background: #fafbfc;
}

.td-col {
  box-sizing: border-box;
}

.td-name {
  width: 180px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.group-seq-badge {
  font-size: 12px;
  font-weight: 700;
  color: #165dff;
}

.group-name-input {
  width: 150px;
}

.member-count-hint {
  font-size: 11px;
  color: #86909c;
}

.td-members {
  flex: 1;
  padding: 0 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.group-member-multiselect {
  width: 100%;
}

.members-chip-cloud {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.empty-member-text {
  font-size: 12px;
  color: #c9cdd4;
}

.member-clickable-chip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  background: #f2f3f5;
  color: #4e5969;
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 4px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: all 0.2s;
}

.member-clickable-chip:hover {
  background: #e5e6eb;
  border-color: #c9cdd4;
}

.member-clickable-chip.is-current-leader {
  background: #fff7e6;
  color: #d46b08;
  border-color: #ffd591;
  font-weight: 600;
}

/* 最后一列：组长专属展示卡片 */
.td-leader {
  width: 280px;
  flex-shrink: 0;
  background: #fffcf0;
  border: 1px dashed #ffe58f;
  border-radius: 8px;
  padding: 10px 12px;
}

.td-action {
  width: 72px;
  flex-shrink: 0;
  display: flex;
  justify-content: center;
}

.leader-cell-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.leader-select-input {
  width: 100%;
}

.leader-designated-banner {
  display: flex;
  align-items: center;
  gap: 6px;
  background: #fff7e6;
  border: 1px solid #ffd591;
  padding: 4px 8px;
  border-radius: 6px;
  color: #d46b08;
  font-size: 12px;
}

.crown-glow {
  font-size: 14px;
}

.leader-unassigned-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11px;
  color: #86909c;
}

.quick-set-link {
  font-size: 11px;
}

.dialog-footer-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.footer-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.footer-hint {
  font-size: 12px;
  color: #86909c;
}

/* 课堂表现评定弹窗 */
.performance-modal-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.student-target-header {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #f7f8fa;
  padding: 12px 16px;
  border-radius: 8px;
}

.student-avatar-badge {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: #165dff;
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  font-weight: 700;
}

.student-detail-info .title-row {
  font-size: 15px;
  color: #1d2129;
}

.current-score-text {
  font-size: 12px;
  color: #86909c;
  margin-top: 2px;
}

.score-highlight {
  color: #ff7d00;
  font-weight: 700;
}

.form-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-label {
  font-size: 13px;
  font-weight: 600;
  color: #4e5969;
}

.mb12 {
  margin-bottom: 12px;
}

/* 响应式适配 */
@media (max-width: 1024px) {
  .desktop-toolbar {
    flex-direction: column;
    align-items: flex-start;
  }
  .toolbar-actions {
    width: 100%;
  }
  .group-table-header {
    display: none; /* 极小屏折叠表头 */
  }
  .group-table-row {
    flex-direction: column;
    align-items: stretch;
    gap: 10px;
  }
  .td-name, .td-members, .td-leader, .td-action {
    width: 100%;
    padding: 0;
  }

  .td-action {
    justify-content: flex-start;
  }
}

/* 题目发令静默胶囊指示舱样式 */
.gate-status-capsule {
  display: inline-flex;
  align-items: center;
  margin-right: 12px;
}
.gate-pill-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 12px;
  border-radius: 14px;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.2s ease;
  user-select: none;
  &.is-all-open {
    background: #f0f9eb;
    border: 1px solid #c2e7b0;
    color: #67c23a;
    .gate-status-dot { background: #67c23a; }
  }
  &.is-part-closed {
    background: #fdf6ec;
    border: 1px solid #f5dab1;
    color: #e6a23c;
    .gate-status-dot { background: #e6a23c; }
  }
  &:hover {
    filter: brightness(0.95);
  }
  .gate-status-dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
  }
  .gate-status-arrow {
    font-size: 12px;
    margin-left: 2px;
  }
}
.gate-popover-content {
  padding: 6px 4px;
  .gate-popover-header {
    display: flex;
    flex-direction: column;
    margin-bottom: 12px;
    padding-bottom: 8px;
    border-bottom: 1px solid #ebeef5;
    strong { font-size: 14px; color: #303133; }
    .gate-popover-hint { font-size: 12px; color: #909399; margin-top: 2px; }
  }
  .gate-popover-row {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 8px 0;
    &:not(:last-child) { border-bottom: 1px dashed #f2f6fc; }
    .row-label-group {
      display: flex;
      flex-direction: column;
      .row-title { font-size: 13px; font-weight: 600; color: #303133; }
      .row-desc { font-size: 11px; color: #909399; }
    }
  }
}
.mr8 {
  margin-right: 8px;
}
</style>


/* 课堂顶部状态栏：融合机位助手与全班看板 */
.classroom-top-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 14px;
}

.title-tip-icon {
  font-size: 15px;
  color: #94a3b8;
  cursor: pointer;
  transition: color 0.2s;
}
.title-tip-icon:hover {
  color: #0284c7;
}

/* 极简卡片视觉与常驻备注 */
.card-main-visual {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

/* 【关键要求】：备注一开始就要显示的常驻标签 */
.card-permanent-remarks {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 2px;
}

.remark-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.remark-pill.is-seat-alert {
  background: #fef2f2;
  color: #dc2626;
  border: 1px solid #fecaca;
  font-weight: 600;
}

.remark-pill.is-student-note {
  background: #fffbeb;
  color: #b45309;
  border: 1px solid #fde68a;
  font-weight: 500;
}

.remark-pill.is-absent-note {
  background: #f1f5f9;
  color: #64748b;
  border: 1px solid #cbd5e1;
}

/* 鼠标悬浮展开浮层（Hover 时顺滑展开，平常隐藏零噪音） */
.card-hover-overlay {
  opacity: 0;
  max-height: 0;
  overflow: hidden;
  pointer-events: none;
  transform: translateY(4px);
  transition: opacity 0.22s ease, max-height 0.28s ease, transform 0.22s ease, margin 0.2s ease;
}

.student-card-item:hover .card-hover-overlay {
  opacity: 1;
  max-height: 140px;
  overflow: visible;
  pointer-events: auto;
  transform: translateY(0);
  margin-top: 8px;
  border-top: 1px dashed #e2e8f0;
  padding-top: 8px;
}

.student-card-item {
  transition: box-shadow 0.25s ease, border-color 0.25s ease, transform 0.2s ease;
}

.student-card-item:hover {
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  border-color: #93c5fd;
  transform: translateY(-2px);
  z-index: 10;
}
