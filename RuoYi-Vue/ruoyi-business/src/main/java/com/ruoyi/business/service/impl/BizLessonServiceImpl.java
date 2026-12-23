package com.ruoyi.business.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizLessonGuideSheetBinding;
import com.ruoyi.business.domain.BizLessonQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.BizTextbookBook;
import com.ruoyi.business.domain.BizTextbookSection;
import com.ruoyi.business.domain.vo.BizLessonQuestionDetailVo;
import com.ruoyi.business.domain.vo.GradeGroupVo;
import com.ruoyi.business.domain.vo.LessonDetailVo;
import com.ruoyi.business.domain.vo.LessonInfoVo;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.CollaborationMapper;
import com.ruoyi.business.mapper.BizLessonQuestionMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.mapper.BizTextbookMapper;
import com.ruoyi.business.mapper.GuideSheetBindingMapper;
import com.ruoyi.business.mapper.LessonClassScopeMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.business.mapper.PurgeMapper;
import com.ruoyi.business.mapper.PracticalGradingDeadlineMapper;
import com.ruoyi.business.domain.ProgrammingQuestionConfig;
import com.ruoyi.business.service.LessonGuideSheetBindingService;
import com.ruoyi.business.service.StudentToolService;
import com.ruoyi.business.service.AnswerDeletionGuardService;
import com.ruoyi.business.service.PracticalRubricSnapshotService;
import com.ruoyi.business.service.FlowchartService;
import com.ruoyi.business.service.LessonClassQuestionBindingService;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.business.domain.BizTeacherClass;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysDeptMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.business.mapper.BizLessonMapper;
import com.ruoyi.business.util.LessonScopeUtils;
import com.ruoyi.business.mapper.IotMapper;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.service.IBizLessonService;
import org.apache.commons.lang3.StringUtils; // 新增：引入字符串工具类，便于班级编码清洗
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * 课程管理Service业务层处理 (最终修正版)
 */
@Service
public class BizLessonServiceImpl implements IBizLessonService
{
    private static final Logger log = LoggerFactory.getLogger(BizLessonServiceImpl.class);

    @Autowired
    private BizLessonMapper bizLessonMapper;

    @Autowired
    private BizStudentMapper bizStudentMapper;

    @Autowired
    private SysDeptMapper deptMapper;

    @Autowired
    private BizLessonQuestionMapper lessonQuestionMapper;

    @Autowired
    private BizLessonAssignmentMapper lessonAssignmentMapper;

    @Autowired
    private LessonClassScopeMapper lessonClassScopeMapper;

    @Autowired
    private PracticalGradingDeadlineMapper practicalGradingDeadlineMapper;

    @Autowired
    private BizTeacherClassMapper teacherClassMapper;

    @Autowired
    private com.ruoyi.business.mapper.BizQuestionMapper bizQuestionMapper;

    @Autowired
    private GuideSheetBindingMapper guideSheetBindingMapper;

    @Autowired
    private LessonGuideSheetBindingService lessonGuideSheetBindingService;

    @Autowired
    private AnswerDeletionGuardService answerDeletionGuardService;
    @Autowired
    private PurgeMapper purgeMapper;
    @Autowired
    private PurgeFileService purgeFileService;

    @Autowired
    private PracticalRubricSnapshotService practicalRubricSnapshotService;

    @Autowired
    private FlowchartService flowchartService;

    @Autowired
    private ProgrammingJudgeMapper programmingJudgeMapper;

    @Autowired
    private CollaborationMapper collaborationMapper;

    @Autowired
    private IotMapper iotMapper;

    @Autowired
    private StudentToolService studentToolService;

    @Autowired
    private LessonClassQuestionBindingService lessonClassQuestionBindingService;

    @Autowired
    private BizTextbookMapper textbookMapper;

    @Override
    public BizLesson selectBizLessonByLessonId(Long lessonId)
    {
        BizLesson lesson = bizLessonMapper.selectBizLessonByLessonId(lessonId);
        assertCanManageLesson(lesson);
        return lesson;
    }

    @Override
    public List<BizLesson> selectBizLessonList(BizLesson bizLesson)
    {
        bizLesson.setDeptId(SecurityUtils.getDeptId());
        if (StringUtils.isBlank(bizLesson.getStatus()))
        {
            bizLesson.setStatus("0");
        }
        return bizLessonMapper.selectBizLessonList(bizLesson);
    }

    @Override
    public int insertBizLesson(BizLesson bizLesson)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (bizLesson.getGrade() == null)
        {
            throw new ServiceException("课程开设年级不能为空");
        }
        if (StringUtils.isBlank(bizLesson.getEntryYear()))
        {
            bizLesson.setEntryYear(calculateEntryYearFromGrade(bizLesson.getGrade()));
        }
        bizLesson.setCreatorId(loginUser.getUserId());
        bizLesson.setDeptId(loginUser.getDeptId());
        bizLesson.setCreateBy(loginUser.getUsername());
        Integer maxLessonNum = bizLessonMapper.selectMaxLessonNumByEntryYearGradeAndCreator(
                bizLesson.getEntryYear(), bizLesson.getGrade(), loginUser.getUserId(),
                loginUser.getUsername(), loginUser.getDeptId());
        bizLesson.setLessonNum((maxLessonNum == null ? 0 : maxLessonNum) + 1);
        if (bizLesson.getCreateTime() == null) {
            bizLesson.setCreateTime(new Date());
        }
        return bizLessonMapper.insertBizLesson(bizLesson);
    }

    @Override
    public int updateBizLesson(BizLesson bizLesson)
    {
        BizLesson existing = bizLessonMapper.selectBizLessonByLessonId(bizLesson.getLessonId());
        assertCanManageLesson(existing);
        preserveLessonEntryYear(existing, bizLesson.getEntryYear());
        preserveLessonGrade(existing, bizLesson.getGrade());
        bizLesson.setEntryYear(existing.getEntryYear());
        bizLesson.setGrade(existing.getGrade());
        bizLesson.setLessonNum(existing.getLessonNum());
        bizLesson.setCreatorId(existing.getCreatorId());
        bizLesson.setDeptId(existing.getDeptId());
        bizLesson.setUpdateBy(SecurityUtils.getUsername());
        bizLesson.setUpdateTime(new Date());
        int affected = bizLessonMapper.updateBizLesson(bizLesson);
        if (affected != 1)
        {
            throw new ServiceException("课程已被其他操作修改或删除，请刷新后重试");
        }
        return affected;
    }

    @Override
    @Transactional
    public int deleteBizLessonByLessonIds(Long[] lessonIds)
    {
        // 2026-09-10 用户确认：普通删除即连同成绩与作品清理，复用 remove 权限；不可恢复后果由前端确认框说明。
        return purgeBizLessonByLessonIds(lessonIds);
    }

    @Override
    @Transactional
    public int deleteBizLessonByLessonId(Long lessonId)
    {
        return purgeBizLessonByLessonIds(new Long[] { lessonId });
    }

    /**
     * 彻底清除课程：连成绩、作品、附件一起物理删除，不可恢复。
     * 用户已确认彻底清除语义；仍保留跨校/归属校验与事务，批量失败整体回滚。
     * 题库题目本身不删（跨课程复用）；129 协作存档与免抽测快照保留（审计）。
     */
    @Override
    @Transactional
    public int purgeBizLessonByLessonIds(Long[] lessonIds)
    {
        return purgeInternal(lessonIds);
    }

    /**
     * 普通删除与旧 purge 接口共用的清理实现：先逐课校验归属，再按依赖顺序删行，提交后收尾文件。
     */
    private int purgeInternal(Long[] lessonIds)
    {
        LinkedHashSet<Long> existingLessonIds = new LinkedHashSet<>();
        if (lessonIds != null)
        {
            for (Long lessonId : lessonIds)
            {
                if (lessonId == null)
                {
                    continue;
                }
                BizLesson lesson = bizLessonMapper.selectBizLessonByLessonId(lessonId);
                if (lesson == null)
                {
                    continue;
                }
                assertCanManageLesson(lesson);
                existingLessonIds.add(lessonId);
            }
        }
        if (existingLessonIds.isEmpty())
        {
            return 0;
        }
        List<Long> ids = new ArrayList<>(existingLessonIds);
        // 1) 先收文件候选（删行之前）
        List<String> fileCandidates = new ArrayList<>(purgeMapper.selectLessonAnswerFilePaths(ids));
        List<Long> doomedArtifacts = purgeMapper.selectDoomedArtifactIds(ids);
        if (!doomedArtifacts.isEmpty())
        {
            fileCandidates.addAll(purgeMapper.selectArtifactFilePaths(doomedArtifacts));
        }
        fileCandidates.addAll(purgeMapper.selectLessonReferenceFilePaths(ids));
        List<Long> roomIds = purgeMapper.selectRoomIdsByLessons(ids);
        if (!roomIds.isEmpty())
        {
            fileCandidates.addAll(purgeMapper.selectCollabFilePathsByRooms(roomIds));
        }
        // 2) 按依赖顺序删行：评分与 AI 先于答案，版本附件先于答案，答案先于作品归属
        purgeMapper.deleteScoringDetailsByLessons(ids);
        purgeMapper.deleteAiResultsByLessons(ids);
        if (!doomedArtifacts.isEmpty())
        {
            purgeMapper.deleteAttachmentsByArtifacts(doomedArtifacts);
            purgeMapper.deleteVersionsByArtifacts(doomedArtifacts);
        }
        purgeMapper.deleteAnswersByLessons(ids);
        if (!doomedArtifacts.isEmpty())
        {
            purgeMapper.deleteArtifactsByIds(doomedArtifacts);
        }
        purgeMapper.deleteAnswerBackupTableByLessons(ids);
        purgeMapper.deleteAnswerOrphansByLessons(ids);
        purgeMapper.deleteTaskStatesByLessons(ids);
        purgeMapper.deletePerformancesByLessons(ids);
        purgeMapper.deleteCheckinsByLessons(ids);
        purgeMapper.deleteProgrammingSubmissionsByLessons(ids);
        purgeMapper.deleteProgrammingDraftsByLessons(ids);
        purgeMapper.deleteFlowchartSubmissionsByLessons(ids);
        purgeMapper.deleteFlowchartDraftsByLessons(ids);
        purgeMapper.deleteFlowchartSnapshotsByLessons(ids);
        // 导学单四张表都要清：作品记录与进度靠 binding_id 关联，必须先于绑定删除。
        purgeMapper.deleteGuideUploadsByLessons(ids);
        purgeMapper.deleteGuideAnswersByLessons(ids);
        purgeMapper.deleteGuideProgressByLessons(ids);
        purgeMapper.deleteGuideBindingsByLessons(ids);
        purgeMapper.deleteLessonToolsByLessons(ids);
        if (!roomIds.isEmpty())
        {
            purgeMapper.deleteCollabTicketsByRooms(roomIds);
            purgeMapper.deleteCollabRevisionsByRooms(roomIds);
        }
        purgeMapper.deleteCollabRoomsByLessons(ids);
        purgeMapper.deleteCollabActivitiesByLessons(ids);
        purgeMapper.deleteGradingDeadlineAuditsByLessons(ids);
        purgeMapper.deleteGradingDeadlinesMainByLessons(ids);
        purgeMapper.deleteRubricsByLessons(ids);
        purgeMapper.deleteReferenceAnswersByLessons(ids);
        // AI 事件与采用审计按 job_id 关联，没有 lesson_id，必须赶在任务表删除前清理。
        purgeMapper.deleteAiEventsByLessons(ids);
        purgeMapper.deleteAiApplyAuditsByLessons(ids);
        purgeMapper.deleteAiJobsByLessons(ids);
        purgeMapper.deleteScoreAdjustmentsByLessons(ids);
        // 推进历史的 lesson_id 与 next_lesson_id 都必须非空，被删课程两端的记录都只能删行，不能置空。
        purgeMapper.deleteAssignmentHistoryRowsByLessons(ids);
        purgeMapper.deleteAssignmentHistoryRowsByNextLessonIds(ids);
        // 分组快照的组与成员子表按 snapshot_id 关联，父表删除前必须先清子表，否则学生永远无法彻底删除。
        purgeMapper.deleteGroupSnapshotMembersByLessons(ids);
        purgeMapper.deleteGroupSnapshotGroupsByLessons(ids);
        purgeMapper.deleteGroupSnapshotsByLessons(ids);
        // 重做历史保存的是删题前的答案快照，课程没了就没有保留意义。
        purgeMapper.deleteTheoryRedoHistoryByLessons(ids);
        purgeMapper.deleteTypingRedoHistoryByLessons(ids);
        purgeMapper.deleteClassScopesByLessons(ids);
        // 3) 沿用既有级联（物联、监管事实、题目引用、指派）
        for (Long lessonId : ids)
        {
            lessonQuestionMapper.deleteByLessonId(lessonId);
            lessonAssignmentMapper.deleteByLessonId(lessonId);
            deleteIotData(lessonId);
            deleteSupervisionFacts(lessonId);
        }
        Long[] targetIds = ids.toArray(new Long[0]);
        int affected = bizLessonMapper.deleteBizLessonByLessonIds(targetIds);
        if (affected != targetIds.length)
        {
            throw new ServiceException("部分课程已发生变化，彻底清除已取消，请刷新后重试");
        }
        // 4) 文件收尾放在事务提交后：中途失败只留孤儿文件，不产生断裂引用
        final List<String> pendingFiles = fileCandidates;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override
            public void afterCommit()
            {
                try {
                    purgeFileService.deleteUnreferenced(pendingFiles);
                } catch (Exception ex) {
                    log.warn("课程删除已提交，独占文件清理待重试", ex);
                }
            }
        });
        return affected;
    }

    @Override
    @Transactional
    public int updateLessonStatus(Long lessonId, String status)
    {
        if (!"0".equals(status) && !"1".equals(status))
        {
            throw new ServiceException("课程状态只能是正常或已归档");
        }
        BizLesson lesson = bizLessonMapper.selectBizLessonByLessonId(lessonId);
        if (lesson == null)
        {
            throw new ServiceException("课程不存在，请刷新后重试");
        }
        assertCanManageLesson(lesson);
        String current = StringUtils.defaultIfBlank(lesson.getStatus(), "0");
        if (status.equals(current))
        {
            return 0;
        }
        int rows = bizLessonMapper.updateLessonStatus(lessonId, status, SecurityUtils.getUsername());
        if (rows != 1)
        {
            throw new ServiceException("课程状态修改失败，请刷新后重试");
        }
        return rows;
    }

    @Override
    public List<GradeGroupVo> getTeacherDashboardData() {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long deptId = null;
        if (loginUser != null && loginUser.getUser() != null)
        {
            deptId = loginUser.getUser().getDeptId();
        }
        if (deptId == null)
        {
            log.warn("【教师首页数据】当前教师未绑定校区，无法加载首页数据");
            return new ArrayList<>();
        }
        String username = loginUser != null ? loginUser.getUsername() : "unknown";
        log.debug("【教师首页数据】开始获取数据，教师: {}, 学校ID: {}", username, deptId);

        SysDept school = deptMapper.selectDeptById(deptId);
        if (school == null) {
            log.warn("【教师首页数据】无法找到教师关联的学校信息，DeptId: {}", deptId);
            return new ArrayList<>();
        }
        String schoolType = school.getSchoolType();
        log.debug("【教师首页数据】学校类型: {}", schoolType);

        // 改为从教师管理的班级表（biz_teacher_class）获取年级分组，而不是全校学生
        BizTeacherClass tcQuery = new BizTeacherClass();
        tcQuery.setUserId(loginUser.getUserId());
        tcQuery.setDeptId(deptId);
        List<BizTeacherClass> managedClasses = teacherClassMapper.selectBizTeacherClassList(tcQuery);
        log.debug("【教师首页数据】步骤1: 从 biz_teacher_class 查询到 {} 条该教师管理的班级记录。", managedClasses.size());

        Map<String, List<String>> yearClassMap = managedClasses.stream()
                .filter(Objects::nonNull)
                .filter(tc -> tc.getEntryYear() != null && !tc.getEntryYear().isEmpty())
                .collect(Collectors.groupingBy(
                        BizTeacherClass::getEntryYear,
                        Collectors.mapping(tc -> tc.getClassCode() + "班", 
                            Collectors.collectingAndThen(Collectors.toList(), 
                                list -> list.stream().distinct().collect(Collectors.toList())))
                ));
        log.debug("【教师首页数据】步骤2: 成功按入学年份分组，共 {} 个年份组。", yearClassMap.size());

        List<GradeGroupVo> result = new ArrayList<>();
        for (String entryYear : yearClassMap.keySet()) {
            log.debug("【教师首页数据】步骤3: 正在处理入学年份: {}", entryYear);
            GradeGroupVo gradeGroup = new GradeGroupVo();
            gradeGroup.setEntryYear(entryYear);

            Map<String, Long> gradeInfo = calculateGradeInfo(entryYear, schoolType);
            gradeGroup.setGradeName(gradeInfo.keySet().iterator().next());
            Long currentGradeId = gradeInfo.values().iterator().next();
            gradeGroup.setGradeId(currentGradeId);
            log.debug("【教师首页数据】计算得出年级为: {}, 年级ID: {}", gradeGroup.getGradeName(), currentGradeId);

            gradeGroup.setAllClassesInGrade(yearClassMap.get(entryYear));

            // 按稳定 entry_year 装课：已毕业(gradeId=-1)/新生(0) 也必须查课，
            // 禁止用「当前年级号 > 0」误杀历史届课程卡片。
            List<LessonInfoVo> selfLessons = bizLessonMapper.selectLessonsByEntryYearAndCreator(entryYear, username, deptId);
            log.debug("【教师首页数据】届别 {}（{}）自建课程 {} 门。", entryYear, gradeGroup.getGradeName(),
                    selfLessons == null ? 0 : selfLessons.size());

            List<LessonInfoVo> sharedLessons = bizLessonMapper.selectSharedLessonsByEntryYearAndUser(
                    entryYear, loginUser.getUserId(), deptId, username);
            log.debug("【教师首页数据】届别 {} 共享课程 {} 门。", entryYear,
                    sharedLessons == null ? 0 : sharedLessons.size());

            List<LessonInfoVo> allLessons = new ArrayList<>();
            if (selfLessons != null) {
                allLessons.addAll(selfLessons);
            }
            if (sharedLessons != null) {
                allLessons.addAll(sharedLessons);
            }
            // 自建和共享课程合并后统一排序，确保最新课程固定在左上角。
            allLessons.sort((a, b) -> {
                long timeA = a.getCreateTime() == null ? 0L : a.getCreateTime().getTime();
                long timeB = b.getCreateTime() == null ? 0L : b.getCreateTime().getTime();
                int byCreateTime = Long.compare(timeB, timeA);
                if (byCreateTime != 0) {
                    return byCreateTime;
                }
                long idA = a.getLessonId() == null ? 0L : a.getLessonId();
                long idB = b.getLessonId() == null ? 0L : b.getLessonId();
                return Long.compare(idB, idA);
            });

            gradeGroup.setLessons(allLessons);

            result.add(gradeGroup);
        }

        result.sort((a, b) -> b.getEntryYear().compareTo(a.getEntryYear()));
        fillDashboardAssignments(result, deptId);
        log.debug("【教师首页数据】数据组装完成，共返回 {} 个年级组的数据。", result.size());

        return result;
    }

    @Override
    public LessonDetailVo selectLessonDetailsByLessonId(Long lessonId) {
        LessonDetailVo detailVo = new LessonDetailVo();
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long deptId = null;
        if (loginUser != null && loginUser.getUser() != null)
        {
            deptId = loginUser.getUser().getDeptId();
        }
        if (deptId == null)
        {
            log.warn("【课程详情】当前教师未绑定校区，无法查询课程详情");
            return null;
        }

        BizLesson lesson = bizLessonMapper.selectBizLessonByLessonId(lessonId);
        if (lesson == null) return null;
        assertCanViewLesson(lesson);

        boolean isCreator = loginUser.getUserId().equals(lesson.getCreatorId())
                || (lesson.getCreatorId() == null && loginUser.getUsername().equals(lesson.getCreateBy()));
        boolean canManage = SecurityUtils.isAdmin(loginUser.getUserId()) || isCreator;
        final Long viewerDeptId = deptId;

        List<BizLessonQuestionDetailVo> questions = lessonQuestionMapper.selectDetailsByLessonId(lessonId);
        List<String> assignedClassCodes = lessonAssignmentMapper.selectClassCodesByLessonIdAndEntryYear(
                lessonId, lesson.getEntryYear());
        if (CollectionUtils.isEmpty(assignedClassCodes)) {
            assignedClassCodes = new ArrayList<>();
        } else {
            // 共享教师只能看到本人负责班级与课程指派班级的交集。
            if (!canManage)
            {
                assignedClassCodes = assignedClassCodes.stream()
                        .filter(code -> canManageAssignedClass(loginUser.getUserId(), viewerDeptId,
                                lesson.getEntryYear(), code))
                        .collect(Collectors.toList());
            }
            // 为班级编码补充“班”字，保持与前端复选框一致
            assignedClassCodes = assignedClassCodes.stream()
                    .filter(StringUtils::isNotBlank)
                    .map(code -> code.endsWith("班") ? code : code + "班")
                    .distinct()
                    .collect(Collectors.toList());
        }

        BizTeacherClass classQuery = new BizTeacherClass();
        classQuery.setUserId(loginUser.getUserId());
        classQuery.setDeptId(deptId);
        classQuery.setEntryYear(lesson.getEntryYear());
        List<String> allClassesInGrade = teacherClassMapper.selectBizTeacherClassList(classQuery).stream()
                .map(BizTeacherClass::getClassCode)
                .filter(StringUtils::isNotBlank)
                .map(code -> code.endsWith("班") ? code : code + "班")
                .distinct()
                .sorted()
                .collect(Collectors.toList());

        detailVo.setLessonId(lesson.getLessonId());
        detailVo.setLessonTitle(lesson.getLessonTitle());
        detailVo.setGrade(lesson.getGrade());
        detailVo.setEntryYear(lesson.getEntryYear());
        detailVo.setSemester(lesson.getSemester());
        detailVo.setLessonNum(lesson.getLessonNum());
        detailVo.setShuffleMode(lesson.getShuffleMode() != null ? lesson.getShuffleMode() : 0);
        detailVo.setRandomChoiceCount(lesson.getRandomChoiceCount() != null ? lesson.getRandomChoiceCount() : 0);
        detailVo.setRandomJudgmentCount(lesson.getRandomJudgmentCount() != null ? lesson.getRandomJudgmentCount() : 0);
        // 历史课无 lesson_mode 时按测评课处理
        detailVo.setLessonMode(normalizeLessonMode(lesson.getLessonMode()));
        detailVo.setTeacherNote(lesson.getTeacherNote());
        // 考勤课不暴露自动推进配置；测评课返回库内配置（默认关）
        boolean attendanceDetail = "attendance".equals(normalizeLessonMode(lesson.getLessonMode()));
        detailVo.setAutoAdvanceEnabled(attendanceDetail ? Boolean.FALSE : Boolean.TRUE.equals(lesson.getAutoAdvanceEnabled()));
        detailVo.setAutoAdvanceThresholdPct(lesson.getAutoAdvanceThresholdPct() != null ? lesson.getAutoAdvanceThresholdPct() : 50);
        detailVo.setAutoAdvanceDelayHours(lesson.getAutoAdvanceDelayHours() != null
                ? lesson.getAutoAdvanceDelayHours() : new java.math.BigDecimal("2.0"));
        // 物联网开关：考勤课一律按关闭返回，前端仅对常规课显示入口。
        detailVo.setIotEnabled(!attendanceDetail && Boolean.TRUE.equals(lesson.getIotEnabled()));
        detailVo.setTextbookBookId(lesson.getTextbookBookId());
        detailVo.setTextbookSectionKey(lesson.getTextbookSectionKey());
        detailVo.setQuestions(questions);
        detailVo.setAssignedClassCodes(assignedClassCodes);
        detailVo.setAllClassesInGrade(allClassesInGrade);
        // 本节课工具：课程设计器回填，学生端面板先展示
        detailVo.setLessonTools(studentToolService.getLessonTools(lessonId));
        BizLessonGuideSheetBinding binding = guideSheetBindingMapper.selectCurrentByLessonId(lessonId);
        detailVo.setGuideSheetBinding(binding);
        detailVo.setGuideSheetEnabled(binding != null && "Y".equals(binding.getEnabled()));
        detailVo.setSourceSheetId(binding == null ? null : binding.getSourceSheetId());
        detailVo.setCanDesign(canManage);
        detailVo.setReadOnly(!canManage);

        return detailVo;
    }

    @Override
    @Transactional
    public LessonDetailVo saveLessonDetails(LessonDetailVo lessonDetailVo) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        String username = loginUser.getUsername();
        Long userId = loginUser.getUserId();
        Long deptId = loginUser.getUser().getDeptId();

        BizLesson existingLesson = null;
        if (lessonDetailVo.getLessonId() != null)
        {
            existingLesson = bizLessonMapper.selectBizLessonByLessonId(lessonDetailVo.getLessonId());
            assertCanManageLesson(existingLesson);
            // 常规设计器只维护常规课：拓展课由拓展班模块创建，历史课只读。
            LessonScopeUtils.requireRegular(existingLesson, "拓展课和历史课不能通过课程设计器修改");
        }
        validateLessonContent(lessonDetailVo);

        String entryYear = StringUtils.trimToNull(lessonDetailVo.getEntryYear());
        if (existingLesson != null)
        {
            preserveLessonEntryYear(existingLesson, entryYear);
            entryYear = existingLesson.getEntryYear();
            preserveLessonGrade(existingLesson, lessonDetailVo.getGrade());
            lessonDetailVo.setGrade(existingLesson.getGrade());
        }
        if (StringUtils.isBlank(entryYear))
        {
            entryYear = calculateEntryYearFromGrade(lessonDetailVo.getGrade());
        }
        validateEntryYear(entryYear);
        lessonDetailVo.setEntryYear(entryYear);

        // 教材绑定：旧版前端不提交 touched，跳过写入，避免缓存页面保存时静默清空已选教材。
        Long textbookBookId = null;
        String textbookSectionKey = null;
        if (Boolean.TRUE.equals(lessonDetailVo.getTextbookBindingTouched()))
        {
            textbookBookId = lessonDetailVo.getTextbookBookId();
            textbookSectionKey = StringUtils.trimToNull(lessonDetailVo.getTextbookSectionKey());
            // 提交的绑定与库内完全一致时不再校验教材上下架与目录：原册下架后老师仍要能改课程标题等其它字段，
            // 不能因为“教材不可用”整节课都保存不了。只有实际改动绑定才重新校验。
            boolean bindingUnchanged = existingLesson != null
                    && Objects.equals(existingLesson.getTextbookBookId(), textbookBookId)
                    && Objects.equals(StringUtils.trimToNull(existingLesson.getTextbookSectionKey()), textbookSectionKey);
            if ((textbookBookId != null || textbookSectionKey != null) && !bindingUnchanged)
            {
                if (textbookBookId == null || textbookSectionKey == null)
                {
                    throw new ServiceException("教材选择不完整，请重新选择本课对应教材");
                }
                BizTextbookBook textbookBook = textbookMapper.selectBookById(textbookBookId);
                if (textbookBook == null)
                {
                    throw new ServiceException("所选教材未上架或不存在，请重新选择");
                }
                if (lessonDetailVo.getGrade() == null || textbookBook.getGrade() == null
                        || textbookBook.getGrade().longValue() != lessonDetailVo.getGrade().longValue())
                {
                    throw new ServiceException("所选教材与课程年级不一致，请重新选择");
                }
                String textbookSemester = StringUtils.trimToNull(lessonDetailVo.getSemester());
                if (!"9".equals(textbookBook.getSemester())
                        && !Objects.equals(textbookBook.getSemester(), textbookSemester))
                {
                    throw new ServiceException("所选教材与课程学期不一致，请重新选择");
                }
                boolean sectionMatched = false;
                List<BizTextbookSection> sections = textbookMapper.selectSectionsByBookId(textbookBookId);
                if (sections != null)
                {
                    for (BizTextbookSection section : sections)
                    {
                        if (textbookSectionKey.equals(section.getSectionKey())
                                && "LESSON".equals(section.getKind()))
                        {
                            sectionMatched = true;
                            break;
                        }
                    }
                }
                if (!sectionMatched)
                {
                    throw new ServiceException("所选教材课次不存在，请重新选择");
                }
            }
        }

        Long targetDeptId = (existingLesson != null && existingLesson.getDeptId() != null)
                ? existingLesson.getDeptId() : deptId;

        BizLesson lessonToSave = new BizLesson();
        lessonToSave.setLessonId(lessonDetailVo.getLessonId());
        lessonToSave.setDeptId(targetDeptId);
        lessonToSave.setLessonTitle(lessonDetailVo.getLessonTitle());
        lessonToSave.setGrade(lessonDetailVo.getGrade());
        lessonToSave.setEntryYear(entryYear);
        lessonToSave.setSemester(lessonDetailVo.getSemester());
        Integer lessonNum;
        if (lessonToSave.getLessonId() == null) {
            Integer maxLessonNum = bizLessonMapper.selectMaxLessonNumByEntryYearGradeAndCreator(
                    entryYear, lessonDetailVo.getGrade(), userId, username, targetDeptId);
            lessonNum = (maxLessonNum == null ? 0 : maxLessonNum) + 1;
        } else {
            lessonNum = existingLesson.getLessonNum();
        }
        lessonToSave.setLessonNum(lessonNum);
        lessonToSave.setShuffleMode(lessonDetailVo.getShuffleMode() != null ? lessonDetailVo.getShuffleMode() : 0);
        lessonToSave.setRandomChoiceCount(lessonDetailVo.getRandomChoiceCount() != null ? lessonDetailVo.getRandomChoiceCount() : 0);
        lessonToSave.setRandomJudgmentCount(lessonDetailVo.getRandomJudgmentCount() != null ? lessonDetailVo.getRandomJudgmentCount() : 0);
        String normalizedMode = normalizeLessonMode(lessonDetailVo.getLessonMode());
        lessonToSave.setLessonMode(normalizedMode);
        // 允许清空教师说明
        lessonToSave.setTeacherNote(lessonDetailVo.getTeacherNote() == null ? "" : lessonDetailVo.getTeacherNote().trim());
        // 推进策略：考勤强制关；常规课一律采用教师统一策略（不在设计器逐课配置）
        applyTeacherAdvancePolicyToLesson(lessonToSave, userId, targetDeptId, normalizedMode);
        // 物联网开关：考勤课强制关闭；常规课按设计器选择保存。
        lessonToSave.setIotEnabled("attendance".equals(normalizedMode)
                ? Boolean.FALSE : Boolean.TRUE.equals(lessonDetailVo.getIotEnabled()));

        if (lessonToSave.getLessonId() == null) {
            lessonToSave.setCreatorId(userId);
            lessonToSave.setCreateBy(username);
            lessonToSave.setCreateTime(new Date());
            bizLessonMapper.insertBizLesson(lessonToSave);
        } else {
            lessonToSave.setUpdateBy(username);
            lessonToSave.setUpdateTime(new Date());
            if (bizLessonMapper.updateBizLesson(lessonToSave) != 1)
            {
                throw new ServiceException("课程已被其他操作修改或删除，请刷新后重试");
            }
        }
        Long lessonId = lessonToSave.getLessonId();
        lessonDetailVo.setLessonId(lessonId);
        if (Boolean.TRUE.equals(lessonDetailVo.getTextbookBindingTouched()))
        {
            bizLessonMapper.updateTextbookBinding(lessonId, textbookBookId, textbookSectionKey);
        }

        // 调分不覆盖历史答题成绩；班级题集替换必须保留已开始班级的原版本。
        List<Long> previousQuestionIds = lessonQuestionMapper.selectQuestionIdsByLessonId(lessonId);
        List<BizLessonQuestion> previousRelations = lessonQuestionMapper.selectByLessonId(lessonId);
        List<BizLessonQuestionDetailVo> questions = lessonDetailVo.getQuestions();
        LinkedHashSet<Long> newQuestionIds = questions == null
                ? new LinkedHashSet<Long>()
                : questions.stream().filter(Objects::nonNull)
                    .map(BizLessonQuestionDetailVo::getQuestionId).filter(Objects::nonNull)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        // 与含图题安全另存共用题目行锁，避免检查引用后又被课程绑定。
        for (Long questionId : new java.util.TreeSet<Long>(newQuestionIds)) {
            com.ruoyi.business.domain.BizQuestion locked = bizQuestionMapper.selectQuestionForUpdate(questionId);
            // 共享收回后保留原课程，禁止新增引用。可见性以持锁读取的题目为准。
            if (previousQuestionIds == null || !previousQuestionIds.contains(questionId)) {
                com.ruoyi.business.security.PythonQuestionVisibility.checkSelection(locked, userId);
            }
        }
        // 旧客户端可能不提交时长；先保留旧覆盖，再按班级固化历史题集。
        Map<Long, Integer> typingOverrides = new HashMap<>();
        if (previousRelations != null) {
            for (BizLessonQuestion previous : previousRelations) {
                if (previous.getTypingDurationOverride() != null) {
                    typingOverrides.put(previous.getQuestionId(), previous.getTypingDurationOverride());
                }
            }
        }
        List<BizLessonQuestion> questionToInsert = new ArrayList<>();
        if (!CollectionUtils.isEmpty(questions)) {
            for (BizLessonQuestionDetailVo question : questions) {
                com.ruoyi.business.domain.BizQuestion storedQuestion = bizQuestionMapper.selectBizQuestionByQuestionId(question.getQuestionId());
                // 题型以题库为准，时长只写课程关联；本人题和共享题采用相同隔离规则。
                // 题目行缺失的历史课程保持原保存行为，不因新增时长覆盖而阻断整课保存。
                if (storedQuestion != null && "typing".equals(storedQuestion.getQuestionType())) {
                    Integer duration = question.getTypingDuration();
                    if (duration != null && (duration < 1 || duration > 30)) {
                        throw new ServiceException("课程打字时长必须为1至30分钟");
                    }
                    Integer previousOverride = typingOverrides.get(question.getQuestionId());
                    Integer override;
                    Integer effectiveDuration;
                    if (duration == null) {
                        // 旧客户端未提交时长：保留原课程覆盖，避免静默丢失。
                        override = previousOverride;
                        effectiveDuration = previousOverride != null
                                ? previousOverride : storedQuestion.getTypingDuration();
                    } else if (duration.equals(storedQuestion.getTypingDuration())) {
                        // 与题库一致时不落覆盖，保持“改原题会同步到未单独调整的课程”的既有行为。
                        override = null;
                        effectiveDuration = duration;
                    } else if (previousOverride != null && previousOverride.equals(duration)) {
                        override = previousOverride;
                        effectiveDuration = duration;
                    } else {
                        override = duration;
                        effectiveDuration = duration;
                    }
                    if (override == null) {
                        typingOverrides.remove(question.getQuestionId());
                    } else {
                        typingOverrides.put(question.getQuestionId(), override);
                    }
                    question.setTypingDuration(effectiveDuration);
                } else {
                    typingOverrides.remove(question.getQuestionId());
                }
                if ("DATA_LAB".equalsIgnoreCase(question.getPracticalMode())
                        || (storedQuestion != null && "DATA_LAB".equalsIgnoreCase(storedQuestion.getPracticalMode()))) {
                    throw new ServiceException("数据分析实验题请通过 Python 练习题单发布，暂不支持加入课程");
                }
                if ("practical".equalsIgnoreCase(question.getQuestionType()) && "PYTHON".equalsIgnoreCase(question.getPracticalMode())) {
                    ProgrammingQuestionConfig config = programmingJudgeMapper.selectConfig(question.getQuestionId());
                    if (config == null || !"1".equals(config.getEnabled()) || !"VALID".equals(config.getValidationStatus())) {
                        throw new ServiceException("Python 题“" + question.getQuestionContent() + "”尚未通过参考代码验证，不能加入课程");
                    }
                }
            }
            questionToInsert = questions.stream().map(q -> {
                BizLessonQuestion item = new BizLessonQuestion();
                item.setLessonId(lessonId);
                item.setQuestionId(q.getQuestionId());
                item.setQuestionScore(q.getQuestionScore());
                item.setOrderNum(q.getOrderNum());
                item.setTypingDurationOverride(typingOverrides.get(q.getQuestionId()));
                return item;
            }).collect(Collectors.toList());
        }
        lessonClassQuestionBindingService.prepareQuestionChange(
                lessonId, targetDeptId, entryYear, previousRelations,
                questionToInsert, lessonDetailVo.getAssignedClassCodes(), username);

        // 答案继续保留在线表，由班级题目快照隔离；不再因模板换题把历史答卷移走。
        lessonQuestionMapper.deleteByLessonId(lessonId);
        if (!CollectionUtils.isEmpty(questionToInsert)) {
            lessonQuestionMapper.batchInsert(questionToInsert);
        }
        practicalRubricSnapshotService.snapshotLesson(lessonId, questions, userId);
        flowchartService.snapshotLesson(lessonId, questions);

        // 本节课工具：随课程保存，全量替换
        studentToolService.replaceLessonTools(lessonId, lessonDetailVo.getLessonTools());

        // 保存课程会重建指派行；先保留原班级的课堂开放状态，避免普通编辑把已上课班级重新关掉。
        final String assignmentEntryYear = entryYear;
        List<BizLessonAssignment> previousAssignments = lessonAssignmentMapper.selectAssignmentsByLessonId(lessonId);
        Map<String, BizLessonAssignment> previousByClass = previousAssignments == null
                ? new HashMap<>()
                : previousAssignments.stream()
                    .filter(Objects::nonNull)
                    .filter(item -> Objects.equals(targetDeptId, item.getDeptId()))
                    .filter(item -> Objects.equals(assignmentEntryYear, item.getEntryYear()))
                    .filter(item -> StringUtils.isNotBlank(item.getClassCode()))
                    .collect(Collectors.toMap(
                            item -> com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(item.getClassCode()),
                            item -> item, (left, right) -> left));

        lessonClassScopeMapper.markLessonAssignmentsInactive(lessonId);
        lessonAssignmentMapper.deleteByLessonId(lessonId);
        List<String> classCodes = lessonDetailVo.getAssignedClassCodes();
        if (!CollectionUtils.isEmpty(classCodes)) {
            validateAssignedClasses(userId, targetDeptId, entryYear, classCodes);
            List<BizLessonAssignment> assignments = new ArrayList<>();
            for (String classCode : classCodes) {
                if (StringUtils.isBlank(classCode)) {
                    continue;
                }
                String pureClassCode = com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(classCode);
                
                // 【核心】班级互斥：删除该班级在其他课程的指派
                deactivateOtherCurrentAssignments(targetDeptId, entryYear, pureClassCode, lessonId);
                
                BizLessonAssignment assignment = new BizLessonAssignment();
                assignment.setLessonId(lessonId);
                assignment.setDeptId(targetDeptId);
                assignment.setClassCode(pureClassCode);
                assignment.setEntryYear(entryYear);
                assignment.setAssignerId(userId);
                assignment.setAssignTime(new Date());
                BizLessonAssignment previous = previousByClass.get(pureClassCode);
                applyInitialGatePolicy(assignment, previous, lessonDetailVo);
                carryOverReadyTime(assignment, previous);
                assignments.add(assignment);
            }
            if (!assignments.isEmpty()) {
                lessonAssignmentMapper.batchInsert(assignments);
                for (BizLessonAssignment assignment : assignments) {
                    lessonClassScopeMapper.upsertCurrentAssignment(assignment);
                }
            }
        }
        lessonClassQuestionBindingService.syncAssignedBindings(
                lessonId, targetDeptId, entryYear, username);
        BizLessonGuideSheetBinding binding = lessonGuideSheetBindingService.synchronize(
                lessonDetailVo, lessonId, userId, username);
        lessonDetailVo.setGuideSheetBinding(binding);
        lessonDetailVo.setSourceSheetId(binding == null ? null : binding.getSourceSheetId());
        lessonDetailVo.setGuideSheetEnabled(binding != null && "Y".equals(binding.getEnabled()));
        return lessonDetailVo;
    }

    /** 只有新班级采用设计器初始策略；已有班级必须保留课堂中的真实开关状态。 */
    private void applyInitialGatePolicy(BizLessonAssignment assignment,
                                        BizLessonAssignment previous,
                                        LessonDetailVo detailVo)
    {
        if (previous != null)
        {
            assignment.setTheoryOpen(previous.getTheoryOpen() == null ? 0 : previous.getTheoryOpen());
            assignment.setPracticalOpen(previous.getPracticalOpen() == null ? 0 : previous.getPracticalOpen());
            return;
        }
        assignment.setTheoryOpen(Boolean.TRUE.equals(detailVo.getInitialTheoryOpen()) ? 1 : 0);
        assignment.setPracticalOpen(Boolean.TRUE.equals(detailVo.getInitialPracticalOpen()) ? 1 : 0);
    }

    /**
     * 自动推进的等待起点挂在指派行上；课程保存会删行重建，不带走它教师每保存一次，已达阈值的班级就要重新等一个完整窗口。
     */
    private void carryOverReadyTime(BizLessonAssignment assignment, BizLessonAssignment previous)
    {
        if (previous != null)
        {
            assignment.setAutoAdvanceReadyTime(previous.getAutoAdvanceReadyTime());
        }
    }

    /**
     * 课程物理删除时同步清理本功能新增事实，避免监管对账产生孤儿记录。
     */
    private void deleteSupervisionFacts(Long lessonId)
    {
        lessonClassQuestionBindingService.deleteByLessonId(lessonId);
        practicalGradingDeadlineMapper.deleteAuditsByLessonId(lessonId);
        practicalGradingDeadlineMapper.deleteDeadlinesByLessonId(lessonId);
        lessonClassScopeMapper.deleteByLessonId(lessonId);
    }

    /** 物联网实验通过外键挂在课程下，必须先清理子表再删除实验和课程。 */
    private void deleteIotData(Long lessonId)
    {
        iotMapper.deleteMessagesByLessonId(lessonId);
        iotMapper.deleteEventsByLessonId(lessonId);
        iotMapper.deleteGroupStudentsByLessonId(lessonId);
        iotMapper.deleteDevicesByLessonId(lessonId);
        iotMapper.deleteGroupsByLessonId(lessonId);
        iotMapper.deleteClassConfigsByLessonId(lessonId);
        iotMapper.deleteExperimentsByLessonId(lessonId);
    }

    /**
     * 课程设计器改派班级时，当前指派表和稳定事实必须在同一事务同步切换。
     */
    void deactivateOtherCurrentAssignments(Long deptId, String entryYear,
                                           String classCode, Long currentLessonId)
    {
        lessonClassScopeMapper.markOtherAssignmentsInactive(
                deptId, entryYear, classCode, currentLessonId);
        lessonAssignmentMapper.deleteOtherAssignmentsByClass(
                entryYear, classCode, deptId, currentLessonId);
    }

    private void validateLessonContent(LessonDetailVo detailVo)
    {
        String lessonMode = normalizeLessonMode(detailVo.getLessonMode());
        detailVo.setLessonMode(lessonMode);

        List<BizLessonQuestionDetailVo> questions = detailVo.getQuestions();
        boolean hasOrdinaryQuestions = !CollectionUtils.isEmpty(questions);
        if (hasOrdinaryQuestions)
        {
            long totalScore = 0L;
            List<BizLessonQuestionDetailVo> choiceQuestions = new ArrayList<>();
            for (BizLessonQuestionDetailVo question : questions)
            {
                if (question == null || question.getQuestionId() == null || question.getQuestionScore() == null
                        || question.getQuestionScore() < 0)
                {
                    throw new ServiceException("课程题目或分值配置不完整");
                }
                if ("choice".equals(question.getQuestionType()))
                {
                    choiceQuestions.add(question);
                }
                else
                {
                    totalScore += question.getQuestionScore();
                }
            }
            int shuffleMode = detailVo.getShuffleMode() == null ? 0 : detailVo.getShuffleMode();
            totalScore += com.ruoyi.business.utils.QuestionGroupShuffleUtil.calculateChoiceEffectiveScore(
                    choiceQuestions, shuffleMode, detailVo.getRandomChoiceCount(), detailVo.getRandomContextCount(), false);
            if (shuffleMode == 2)
            {
                // 候选题不等于学生试卷：仅扣除未抽中的判断题，打字和操作题仍全量计分。
                totalScore -= unselectedQuestionScore(questions, "judgment", detailVo.getRandomJudgmentCount());
            }
            if (totalScore != 100L)
            {
                throw new ServiceException("学生实际作答题目总分必须为100分，当前为" + totalScore + "分");
            }
            // 一课一道操作题：FILE/PYTHON/FLOWCHART 共用一个名额；已有多道的存量课允许保持现状，但不允许新增
            long practicalCount = 0L;
            for (BizLessonQuestionDetailVo question : questions)
            {
                if (question != null && "practical".equalsIgnoreCase(question.getQuestionType()))
                {
                    practicalCount++;
                }
            }
            if (practicalCount > 1L)
            {
                long existingPractical = 0L;
                if (detailVo.getLessonId() != null)
                {
                    List<BizLessonQuestionDetailVo> existing = lessonQuestionMapper.selectDetailsByLessonId(detailVo.getLessonId());
                    if (existing != null)
                    {
                        for (BizLessonQuestionDetailVo q : existing)
                        {
                            if (q != null && "practical".equalsIgnoreCase(q.getQuestionType()))
                            {
                                existingPractical++;
                            }
                        }
                    }
                }
                if (practicalCount > Math.max(1L, existingPractical))
                {
                    throw new ServiceException("一门课程最多只能添加一道操作题");
                }
            }
        }

        BizLessonGuideSheetBinding current = detailVo.getLessonId() == null
                ? null : guideSheetBindingMapper.selectCurrentByLessonId(detailVo.getLessonId());

        // 考勤课：允许 0 题、不绑导学单；若已加题或启用导学单则自动按测评规则校验（升级路径）
        if ("attendance".equals(lessonMode))
        {
            if (hasOrdinaryQuestions || Boolean.TRUE.equals(detailVo.getGuideSheetEnabled()) || current != null)
            {
                // 已具备测评内容时，仍允许保持 attendance 标记，但内容规则与测评课一致
                if (Boolean.TRUE.equals(detailVo.getGuideSheetEnabled())
                        && detailVo.getSourceSheetId() == null && current == null)
                {
                    throw new ServiceException("开启电子导学单时必须选择一份导学单");
                }
            }
            return;
        }

        if (!hasOrdinaryQuestions && !Boolean.TRUE.equals(detailVo.getGuideSheetEnabled()) && current == null)
        {
            throw new ServiceException("请至少添加普通题目或启用电子导学单（考勤课请将课程用途设为「课堂考勤」）");
        }

        if (Boolean.TRUE.equals(detailVo.getGuideSheetEnabled()))
        {
            if (detailVo.getSourceSheetId() == null && current == null)
            {
                throw new ServiceException("开启电子导学单时必须选择一份导学单");
            }
        }
    }

    /** 部分抽取必须同分，才能用未抽题量扣除候选池分值并保证每份试卷总分一致。 */
    private long unselectedQuestionScore(List<BizLessonQuestionDetailVo> questions, String type, Integer count)
    {
        if (count != null && count < 0)
        {
            throw new ServiceException("随机抽题数量不能为负数");
        }
        List<BizLessonQuestionDetailVo> candidates = questions.stream()
                .filter(q -> type.equals(q.getQuestionType())).collect(Collectors.toList());
        // 与学生端保持一致：未设置、0 或超过题库数量时全部作答。
        if (count == null || count == 0 || count >= candidates.size())
        {
            return 0L;
        }
        long score = candidates.get(0).getQuestionScore();
        if (candidates.stream().anyMatch(q -> q.getQuestionScore() != score))
        {
            throw new ServiceException("随机抽题时，同一题型的候选题分值必须一致");
        }
        return (candidates.size() - count) * score;
    }

    /** 归一化课程用途；非法值回退为测评课，避免脏数据阻断保存 */
    private String normalizeLessonMode(String lessonMode)
    {
        if ("attendance".equalsIgnoreCase(lessonMode))
        {
            return "attendance";
        }
        return "assessment";
    }

    /**
     * 写入自动推进配置：考勤课强制关闭；阈值 30～100；延迟 0.5～24 小时。
     */
    private void applyAutoAdvanceConfig(BizLesson lessonToSave, LessonDetailVo detailVo, String lessonMode)
    {
        if ("attendance".equals(lessonMode))
        {
            lessonToSave.setAutoAdvanceEnabled(Boolean.FALSE);
            lessonToSave.setAutoAdvanceThresholdPct(50);
            lessonToSave.setAutoAdvanceDelayHours(new java.math.BigDecimal("2.0"));
            return;
        }
        boolean enabled = Boolean.TRUE.equals(detailVo.getAutoAdvanceEnabled());
        lessonToSave.setAutoAdvanceEnabled(enabled);
        int pct = detailVo.getAutoAdvanceThresholdPct() != null ? detailVo.getAutoAdvanceThresholdPct() : 50;
        if (pct < 30)
        {
            pct = 30;
        }
        if (pct > 100)
        {
            pct = 100;
        }
        lessonToSave.setAutoAdvanceThresholdPct(pct);
        java.math.BigDecimal delay = detailVo.getAutoAdvanceDelayHours() != null
                ? detailVo.getAutoAdvanceDelayHours()
                : new java.math.BigDecimal("2.0");
        if (delay.compareTo(new java.math.BigDecimal("0.5")) < 0)
        {
            delay = new java.math.BigDecimal("0.5");
        }
        if (delay.compareTo(new java.math.BigDecimal("24")) > 0)
        {
            delay = new java.math.BigDecimal("24");
        }
        lessonToSave.setAutoAdvanceDelayHours(delay);
    }

    /**
     * 常规课跟随教师统一推进策略；考勤强制关闭。
     */
    private void applyTeacherAdvancePolicyToLesson(BizLesson lessonToSave, Long teacherId, Long deptId, String lessonMode)
    {
        if ("attendance".equals(lessonMode))
        {
            lessonToSave.setAutoAdvanceEnabled(Boolean.FALSE);
            lessonToSave.setAutoAdvanceThresholdPct(50);
            lessonToSave.setAutoAdvanceDelayHours(new java.math.BigDecimal("2.0"));
            return;
        }
        BizLesson policy = bizLessonMapper.selectAdvancePolicyByTeacher(teacherId, deptId);
        if (policy == null)
        {
            lessonToSave.setAutoAdvanceEnabled(Boolean.FALSE);
            lessonToSave.setAutoAdvanceThresholdPct(50);
            lessonToSave.setAutoAdvanceDelayHours(new java.math.BigDecimal("2.0"));
            return;
        }
        lessonToSave.setAutoAdvanceEnabled(Boolean.TRUE.equals(policy.getAutoAdvanceEnabled()));
        lessonToSave.setAutoAdvanceThresholdPct(
                policy.getAutoAdvanceThresholdPct() != null ? policy.getAutoAdvanceThresholdPct() : 50);
        lessonToSave.setAutoAdvanceDelayHours(
                policy.getAutoAdvanceDelayHours() != null ? policy.getAutoAdvanceDelayHours() : new java.math.BigDecimal("2.0"));
    }

    @Override
    public Map<String, Object> getTeacherAdvancePolicy()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long teacherId = loginUser.getUserId();
        Long deptId = loginUser.getDeptId();
        BizLesson sample = bizLessonMapper.selectAdvancePolicyByTeacher(teacherId, deptId);
        Map<String, Object> policy = new HashMap<>();
        if (sample == null)
        {
            policy.put("autoAdvanceEnabled", Boolean.FALSE);
            policy.put("autoAdvanceThresholdPct", 50);
            policy.put("autoAdvanceDelayHours", new java.math.BigDecimal("2.0"));
            policy.put("hasPolicy", Boolean.FALSE);
            return policy;
        }
        policy.put("autoAdvanceEnabled", Boolean.TRUE.equals(sample.getAutoAdvanceEnabled()));
        policy.put("autoAdvanceThresholdPct",
                sample.getAutoAdvanceThresholdPct() != null ? sample.getAutoAdvanceThresholdPct() : 50);
        policy.put("autoAdvanceDelayHours",
                sample.getAutoAdvanceDelayHours() != null ? sample.getAutoAdvanceDelayHours() : new java.math.BigDecimal("2.0"));
        policy.put("hasPolicy", Boolean.TRUE);
        return policy;
    }

    @Override
    public Map<String, Object> updateTeacherAdvancePolicy(LessonDetailVo config)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        String username = loginUser.getUsername();
        Long teacherId = loginUser.getUserId();
        Long deptId = loginUser.getDeptId();
        LessonDetailVo safe = config != null ? config : new LessonDetailVo();
        BizLesson probe = new BizLesson();
        applyAutoAdvanceConfig(probe, safe, "assessment");
        bizLessonMapper.upsertAdvancePolicy(
                teacherId,
                deptId,
                Boolean.TRUE.equals(probe.getAutoAdvanceEnabled()),
                probe.getAutoAdvanceThresholdPct(),
                probe.getAutoAdvanceDelayHours(),
                username);
        int rows = bizLessonMapper.updateAdvancePolicyByCreator(
                teacherId,
                username,
                deptId,
                Boolean.TRUE.equals(probe.getAutoAdvanceEnabled()),
                probe.getAutoAdvanceThresholdPct(),
                probe.getAutoAdvanceDelayHours(),
                username);
        lessonAssignmentMapper.clearReadyTimesByTeacher(teacherId, username, deptId);
        Map<String, Object> policy = getTeacherAdvancePolicy();
        policy.put("updatedLessons", rows);
        return policy;
    }

    private void validateAssignedClasses(Long userId, Long deptId, String entryYear, List<String> classCodes)
    {
        if (StringUtils.isBlank(entryYear))
        {
            throw new ServiceException("无法根据课程年级确定入学年份");
        }
        java.util.Set<String> available = bizStudentMapper.selectDistinctYearAndClassByDeptId(deptId).stream()
                .filter(Objects::nonNull)
                .filter(student -> entryYear.equals(student.getEntryYear()))
                .map(BizStudent::getClassCode)
                .filter(StringUtils::isNotBlank)
                .collect(java.util.stream.Collectors.toSet());
        for (String classCode : classCodes)
        {
            String normalized = com.ruoyi.business.config.ClassroomRoomKey.normalizeClassCode(classCode);
            if (!available.contains(normalized))
            {
                throw new ServiceException("班级不存在或不属于当前学校：" + classCode);
            }
            if (!SecurityUtils.isAdmin(userId))
            {
                BizTeacherClass managed = new BizTeacherClass();
                managed.setUserId(userId);
                managed.setDeptId(deptId);
                managed.setEntryYear(entryYear);
                managed.setClassCode(normalized);
                if (teacherClassMapper.checkTeacherClassExists(managed) <= 0)
                {
                    throw new ServiceException("只能指派自己管理的班级：" + classCode);
                }
            }
        }
    }

    private void assertCanManageLesson(BizLesson lesson)
    {
        if (lesson!=null && lesson.getLessonScope()!=null && !"regular".equals(lesson.getLessonScope()))
            throw new ServiceException("拓展签到课请从拓展班入口管理，历史课程仅可查看");
        if (lesson == null)
        {
            throw new ServiceException("课程不存在");
        }
        Long userId = SecurityUtils.getUserId();
        if (SecurityUtils.isAdmin(userId))
        {
            return;
        }
        boolean sameDept = lesson.getDeptId() != null && lesson.getDeptId().equals(SecurityUtils.getDeptId());
        boolean creator = userId.equals(lesson.getCreatorId())
                || (lesson.getCreatorId() == null && SecurityUtils.getUsername().equals(lesson.getCreateBy()));
        // 课程创建者即使调岗后仍需维护本人课程；部门和班级范围只约束非创建者协作者。
        if (!creator)
        {
            throw new ServiceException("无权管理该课程");
        }
    }

    private void assertCanViewLesson(BizLesson lesson)
    {
        if (lesson == null)
        {
            throw new ServiceException("课程不存在");
        }
        Long userId = SecurityUtils.getUserId();
        if (SecurityUtils.isAdmin(userId))
        {
            return;
        }
        Long deptId = SecurityUtils.getDeptId();
        boolean sameDept = lesson.getDeptId() != null && lesson.getDeptId().equals(deptId);
        boolean creator = userId.equals(lesson.getCreatorId())
                || (lesson.getCreatorId() == null && SecurityUtils.getUsername().equals(lesson.getCreateBy()));
        if (!creator && (!sameDept || !hasManagedAssignedClass(lesson, userId, deptId)))
        {
            throw new ServiceException("无权查看该课程");
        }
    }

    private boolean hasManagedAssignedClass(BizLesson lesson, Long userId, Long deptId)
    {
        List<String> assignedClasses = lessonAssignmentMapper.selectClassCodesByLessonIdAndEntryYear(
                lesson.getLessonId(), lesson.getEntryYear());
        if (CollectionUtils.isEmpty(assignedClasses)) return false;
        return assignedClasses.stream().anyMatch(code ->
                canManageAssignedClass(userId, deptId, lesson.getEntryYear(), code));
    }

    private boolean canManageAssignedClass(Long userId, Long deptId, String entryYear, String classCode)
    {
        if (userId == null || deptId == null || StringUtils.isBlank(entryYear) || StringUtils.isBlank(classCode))
        {
            return false;
        }
        BizTeacherClass managed = new BizTeacherClass();
        managed.setUserId(userId);
        managed.setDeptId(deptId);
        managed.setEntryYear(entryYear.trim());
        managed.setClassCode(classCode.trim().replace("班", ""));
        return teacherClassMapper.checkTeacherClassExists(managed) > 0;
    }

    private void assertLessonHasNoGuideSheetHistory(Long lessonId)
    {
        lessonGuideSheetBindingService.assertLessonHasNoHistory(lessonId);
    }

    private Map<String, Long> calculateGradeInfo(String entryYear, String schoolType) {
        Map<String, Long> gradeInfo = new HashMap<>();
        if (entryYear == null || schoolType == null) {
            gradeInfo.put("未知年级", 0L);
            return gradeInfo;
        }
        try {
            int entryYearInt = Integer.parseInt(entryYear);
            int gradeNum = AcademicYearUtils.resolveAcademicStartYear(java.time.LocalDate.now())
                    - entryYearInt + 1;

            if (gradeNum <= 0) {
                gradeInfo.put("新生", 0L);
                return gradeInfo;
            }

            String[] chineseNums = {"", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二"};

            switch (schoolType) {
                case "1":
                    if (gradeNum <= 6) {
                        gradeInfo.put(chineseNums[gradeNum] + "年级", (long) gradeNum);
                    } else {
                        gradeInfo.put("已毕业", -1L);
                    }
                    break;
                case "2":
                    long juniorGrade = gradeNum + 6;
                    if (juniorGrade <= 9) {
                        gradeInfo.put(chineseNums[(int)juniorGrade] + "年级", juniorGrade);
                    } else {
                        gradeInfo.put("已毕业", -1L);
                    }
                    break;
                case "3":
                    if (gradeNum <= 3) {
                        gradeInfo.put("高" + chineseNums[gradeNum], (long) gradeNum + 9);
                    } else {
                        gradeInfo.put("已毕业", -1L);
                    }
                    break;
                default:
                    gradeInfo.put("未知学段", 0L);
                    break;
            }
        } catch (NumberFormatException e) {
            gradeInfo.put("未知年级", 0L);
        }
        return gradeInfo;
    }

    private String calculateEntryYearFromGrade(Long grade) {
        if (grade == null) {
            throw new ServiceException("课程年级不能为空");
        }
        try {
            return AcademicYearUtils.resolveEntryYear(grade.intValue(), java.time.LocalDate.now());
        } catch (IllegalArgumentException e) {
            throw new ServiceException(e.getMessage());
        }
    }

    private void preserveLessonEntryYear(BizLesson existing, String requestedEntryYear)
    {
        if (existing == null || StringUtils.isBlank(existing.getEntryYear()))
        {
            throw new ServiceException("课程所属入学年份缺失，请先执行学年迁移");
        }
        if (StringUtils.isNotBlank(requestedEntryYear)
                && !existing.getEntryYear().equals(requestedEntryYear.trim()))
        {
            throw new ServiceException("课程所属入学年份不可修改，如需跨届使用请复制为新课程");
        }
    }

    /**
     * 开设年级决定历史分栏、课次和推进边界，普通编辑只能修改课程内容，不能迁移年级。
     */
    private void preserveLessonGrade(BizLesson existing, Long requestedGrade)
    {
        if (existing == null || existing.getGrade() == null)
        {
            throw new ServiceException("课程开设年级缺失，请先治理历史数据");
        }
        if (requestedGrade != null && !existing.getGrade().equals(requestedGrade))
        {
            throw new ServiceException("课程开设年级不可修改，如需跨年级使用请复制为新课程");
        }
    }

    /** 一次读取全部课程的当前指派，避免教师首页随课程数增长产生 N+1 查询。 */
    private void fillDashboardAssignments(List<GradeGroupVo> groups, Long deptId)
    {
        List<Long> lessonIds = groups.stream()
                .filter(Objects::nonNull)
                .flatMap(group -> group.getLessons() == null
                        ? java.util.stream.Stream.<LessonInfoVo>empty()
                        : group.getLessons().stream())
                .map(LessonInfoVo::getLessonId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (lessonIds.isEmpty())
        {
            return;
        }
        List<BizLessonAssignment> assignments = lessonAssignmentMapper.selectAssignmentsByLessonIds(lessonIds, deptId);
        if (assignments == null)
        {
            assignments = new ArrayList<>();
        }
        Map<String, List<String>> classesByLesson = assignments.stream()
                .filter(Objects::nonNull)
                .filter(item -> item.getLessonId() != null && StringUtils.isNotBlank(item.getEntryYear()))
                .collect(Collectors.groupingBy(
                        item -> item.getLessonId() + "#" + item.getEntryYear(),
                        Collectors.mapping(BizLessonAssignment::getClassCode,
                                Collectors.collectingAndThen(
                                        Collectors.toCollection(LinkedHashSet::new),
                                        values -> values.stream()
                                                .filter(StringUtils::isNotBlank)
                                                .map(code -> code.endsWith("班") ? code : code + "班")
                                                .collect(Collectors.toList())))));
        groups.stream()
                .filter(Objects::nonNull)
                .filter(group -> group.getLessons() != null)
                .forEach(group -> group.getLessons().forEach(lesson -> {
                    List<String> assignedClasses = classesByLesson.getOrDefault(
                            lesson.getLessonId() + "#" + lesson.getEntryYear(), new ArrayList<>());
                    if ("shared".equals(lesson.getCourseType()))
                    {
                        HashSet<String> managedClasses = group.getAllClassesInGrade() == null
                                ? new HashSet<>() : new HashSet<>(group.getAllClassesInGrade());
                        assignedClasses = assignedClasses.stream()
                                .filter(managedClasses::contains)
                                .collect(Collectors.toList());
                    }
                    lesson.setAssignedClasses(assignedClasses);
                }));

        List<Long> openCollaborationLessonIds = collaborationMapper.selectOpenLessonIdsByLessonIds(lessonIds, deptId);
        if (openCollaborationLessonIds == null) openCollaborationLessonIds = new ArrayList<>();
        HashSet<Long> openCollaborationSet = new HashSet<>(openCollaborationLessonIds);
        groups.stream()
                .filter(Objects::nonNull)
                .filter(group -> group.getLessons() != null)
                .flatMap(group -> group.getLessons().stream())
                .forEach(lesson -> lesson.setHasCollaboration(openCollaborationSet.contains(lesson.getLessonId())));
    }

    private void validateEntryYear(String entryYear)
    {
        if (StringUtils.isBlank(entryYear) || !entryYear.matches("\\d{4}"))
        {
            throw new ServiceException("课程所属入学年份格式错误");
        }
    }
}
