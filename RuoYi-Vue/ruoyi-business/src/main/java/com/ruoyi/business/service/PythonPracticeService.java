package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Date;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.domain.ProgrammingQuestionConfig;
import com.ruoyi.business.domain.ProgrammingTestCase;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.business.mapper.PythonPracticeMapper;
import com.ruoyi.business.mapper.BizTeacherClassMapper;
import com.ruoyi.business.domain.BizTeacherClass;
import com.ruoyi.business.util.AcademicYearUtils;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.business.judge.Judge0Client;
import com.ruoyi.business.judge.Judge0Properties;
import com.ruoyi.business.judge.Judge0Request;
import com.ruoyi.business.judge.Judge0Result;
import com.ruoyi.business.judge.Judge0StatusMapper;
import com.ruoyi.business.judge.JudgeOutcome;
import com.ruoyi.business.judge.JudgeOutput;
import com.ruoyi.business.judge.JudgeSourceWrapper;
import com.ruoyi.business.judge.OutputComparator;
import com.ruoyi.common.core.redis.RedisCache;
import java.util.concurrent.TimeUnit;

/** 独立 Python 刷题服务：不读取或写入课程答案和课程成绩。 */
@Service
public class PythonPracticeService {
    @Autowired private PythonPracticeMapper mapper;
    @Autowired private com.ruoyi.business.mapper.BizExtensionClassMapper extensionMapper;
    @Autowired private ExtensionClassService extensionService;
    @Autowired private com.ruoyi.business.mapper.DataLabMapper dataLabMapper;
    @Autowired private IDataLabService dataLabService;
    @Autowired private BizQuestionMapper questionMapper;
    @Autowired private ProgrammingJudgeMapper judgeMapper;
    @Autowired private BizStudentMapper studentMapper;
    @Autowired private BizTeacherClassMapper teacherClassMapper;
    @Autowired private SysDeptMapper deptMapper;
    @Autowired private Judge0Properties judgeProperties;
    @Autowired @Qualifier("judge0HttpClient") private Judge0Client httpClient;
    @Autowired @Qualifier("judge0MockClient") private Judge0Client mockClient;
    @Autowired private RedisCache redisCache;

    public List<Map<String, Object>> teacherPlans(Long deptId, String entryYear, Long extensionClassId) {
        List<Map<String, Object>> plans = mapper.selectPlans(deptId, entryYear, extensionClassId);
        plans.removeIf(plan -> {
            if (!"extension".equals(plan.get("plan_scope")) && !"legacy".equals(plan.get("plan_scope"))) return false;
            try { extensionService.authorized(number(plan.get("extension_class_id")),false); return false; }
            catch (ServiceException ex) { return true; }
        });
        String schoolType = resolveSchoolType(deptId);
        for (Map<String, Object> plan : plans) {
            Long versionId = number(plan.get("plan_version_id"));
            List<Map<String, Object>> classes = versionId == null
                ? Collections.<Map<String, Object>>emptyList()
                : decorateCurrentClasses(mapper.selectPlanClasses(versionId), schoolType);
            plan.put("class_names", joinClassLabels(classes));
        }
        return plans;
    }

    public List<Map<String, Object>> managedClasses(Long userId, Long deptId) {
        List<Map<String, Object>> classes = mapper.selectManagedClasses(userId, deptId,
            SecurityUtils.isAdmin(userId) || SecurityUtils.hasRole("researcher"));
        // 与 ExtensionClassService.requireTeacher 口径一致：兼任教研员的教师同样需要能创建拓展题单；
        // 纯教研员没有 teacher 角色，仍不会看到拓展班目标班级。
        if (SecurityUtils.isAdmin(userId) || SecurityUtils.hasRole("admin") || SecurityUtils.hasRole("teacher")) {
            for (Map<String,Object> group : extensionMapper.classes(deptId, extensionService.admin() ? null : userId)) {
                if (!"ACTIVE".equals(group.get("status"))) continue;
                group.put("student_count",group.get("member_count")); classes.add(group);
            }
        }
        return decorateCurrentClasses(classes, resolveSchoolType(deptId));
    }

    public Map<String, Object> planDetail(Long planId, Long deptId) {
        Map<String, Object> plan = mapper.selectPlan(planId);
        requirePlanDept(plan, deptId);
        if (plan.get("extension_class_id")!=null) extensionService.authorized(number(plan.get("extension_class_id")),false);
        Long versionId = number(plan.get("plan_version_id"));
        plan.put("questions", versionId == null ? Collections.emptyList() : mapper.selectPlanQuestions(versionId));
        String schoolType = resolveSchoolType(deptId);
        plan.put("classes", versionId == null ? Collections.emptyList()
            : decorateCurrentClasses(mapper.selectPlanClasses(versionId), schoolType));
        Long publishedVersionId = number(plan.get("published_version_id"));
        plan.put("publishedClasses", publishedVersionId == null ? Collections.emptyList()
            : decorateCurrentClasses(mapper.selectPlanClasses(publishedVersionId), schoolType));
        return plan;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createPlan(Map<String, Object> request, Long userId, String username, Long deptId) {
        require(request, "planName");
        List<Map<String, String>> classes = parseClasses(request.get("classes"));
        if (classes.isEmpty()) throw new ServiceException("请至少选择一个目标班级");
        validateManagedClasses(classes, userId, deptId);
        Map<String, Object> plan = new HashMap<String, Object>(request);
        String entryYear = classes.get(0).get("entryYear");
        plan.put("grade", intValue(request.get("grade"), 0));
        plan.put("entryYear", entryYear);
        plan.put("semester", "0");
        plan.put("deptId", deptId);
        plan.put("creatorId", userId);
        plan.put("createBy", username);
        Map<String,Object> target = extensionTarget(classes, userId, deptId);
        mapper.insertPlan(plan);
        extensionMapper.setPlanScope(number(plan.get("planId")), target == null ? "regular" : "extension",
            target == null ? null : number(target.get("extension_class_id")));
        Map<String, Object> version = new HashMap<String, Object>();
        version.put("planId", plan.get("planId")); version.put("versionNo", 1); version.put("creatorId", userId); version.put("createBy", username);
        mapper.insertPlanVersion(version);
        replacePlanClasses(number(version.get("planVersionId")), classes, userId, deptId, username);
        Map<String, Object> result = new HashMap<String, Object>(plan);
        result.put("planVersionId", version.get("planVersionId")); result.put("versionNo", 1);
        result.put("classes", classes);
        return result;
    }

    /** 题单删除采用物理删除，学生练习记录一并清理，不再保留归档入口。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deletePlan(Long planId, Long userId, Long deptId) {
        Map<String, Object> plan = mapper.selectPlan(planId);
        requirePlanDept(plan, deptId);
        requirePlanOwner(plan, userId);
        Map<String, Object> result = new HashMap<String, Object>();
        mapper.deletePlanDrafts(planId);
        mapper.deletePlanSubmissionCases(planId);
        mapper.deletePlanSubmissions(planId);
        dataLabMapper.deletePlanSubmissions(planId);
        dataLabMapper.deletePlanSnapshots(planId);
        mapper.deletePlanProgress(planId);
        mapper.deleteAllPlanClasses(planId);
        mapper.deletePlanQuestions(planId);
        mapper.deleteExtensionQuestions(planId);
        mapper.deleteExtensionClasses(planId);
        mapper.deletePlanSnapshotCases(planId);
        mapper.deletePlanSnapshots(planId);
        if ("extension".equals(plan.get("plan_scope"))) extensionMapper.deletePlanMembers(planId);
        mapper.deletePlanVersions(planId);
        mapper.deleteExtensions(planId);
        mapper.deletePlan(planId);
        result.put("deleteMode", "HARD_DELETED");
        return result;
    }

    /** 兼容内部旧调用；控制器删除入口必须传入当前用户。 */
    @Deprecated
    public Map<String, Object> deletePlan(Long planId, Long deptId) {
        return deletePlan(planId, null, deptId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updatePlan(Long planId, Map<String, Object> request, Long userId,
                                          String username, Long deptId) {
        require(request, "planName");
        Map<String, Object> plan = mapper.selectPlan(planId);
        requirePlanDept(plan, deptId);
        requirePlanOwner(plan, userId);
        List<Map<String, String>> classes = parseClasses(request.get("classes"));
        if (classes.isEmpty()) throw new ServiceException("请至少选择一个目标班级");
        validateManagedClasses(classes, userId, deptId);
        Map<String,Object> target = extensionTarget(classes,userId,deptId);
        Long targetId = target == null ? null : number(target.get("extension_class_id"));
        if (!java.util.Objects.equals(targetId,number(plan.get("extension_class_id"))))
            throw new ServiceException("题单不能更换学习空间或拓展班，请新建题单");
        Long editableVersionId = ensureEditableVersion(number(plan.get("plan_version_id")), userId, username, deptId);
        mapper.updatePlanName(planId, String.valueOf(request.get("planName")).trim(), username);
        replacePlanClasses(editableVersionId, classes, userId, deptId, username);
        return planDetail(planId, deptId);
    }

    /** 已发布版本保持不变；首次修改时复制成新草稿，学生继续使用旧发布版本。 */
    private Long ensureEditableVersion(Long planVersionId, Long userId, String username, Long deptId) {
        // 题单主行是所有版本编辑的共同锁，避免并发克隆草稿及分配相同序号。
        mapper.lockPlanByVersion(planVersionId);
        Map<String, Object> version = mapper.selectPlanByVersion(planVersionId);
        requirePlanDept(version, deptId);
        requirePlanOwner(version, userId);
        String status = String.valueOf(version.get("version_status"));
        if ("DRAFT".equals(status)) return planVersionId;
        if (!"PUBLISHED".equals(status)) throw new ServiceException("该题单版本不能修改");
        Long planId = number(version.get("plan_id"));
        Map<String, Object> existing = mapper.selectLatestDraftVersion(planId);
        if (existing != null) return number(existing.get("plan_version_id"));
        Map<String, Object> draft = new HashMap<String, Object>();
        draft.put("planId", planId);
        draft.put("versionNo", mapper.selectMaxVersionNo(planId) + 1);
        draft.put("creatorId", userId);
        draft.put("createBy", username);
        mapper.insertPlanVersion(draft);
        Long targetId = number(draft.get("planVersionId"));
        mapper.clonePlanClasses(planVersionId, targetId, username);
        mapper.cloneSnapshots(planVersionId, targetId, username);
        dataLabMapper.cloneSnapshots(planVersionId, targetId);
        mapper.cloneSnapshotCases(planVersionId, targetId);
        mapper.clonePlanQuestions(planVersionId, targetId);
        return targetId;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addQuestion(Long planVersionId, Long questionId, Integer sortNo, String stage, String username, Long deptId) {
        Long editableVersionId = ensureEditableVersion(planVersionId, SecurityUtils.getUserId(), username, deptId);
        return addQuestionToVersion(editableVersionId, questionId, sortNo, stage, username);
    }

    private Map<String, Object> addQuestionToVersion(Long planVersionId, Long questionId, Integer sortNo,
                                                     String stage, String username) {
        if (mapper.countPlanVersionQuestion(planVersionId, questionId) > 0) throw new ServiceException("该题已在当前题单中");
        BizQuestion question = questionMapper.selectBizQuestionByQuestionId(questionId);
        if (question != null && "practical".equalsIgnoreCase(question.getQuestionType()) && "DATA_LAB".equals(question.getPracticalMode())) {
            return addDataLabQuestion(planVersionId, question, sortNo, stage, username);
        }
        if (question == null || !"practical".equalsIgnoreCase(question.getQuestionType()) || !"PYTHON".equalsIgnoreCase(question.getPracticalMode())) {
            throw new ServiceException("只能加入 Python 在线编程题");
        }
        ProgrammingQuestionConfig config = judgeMapper.selectConfig(questionId);
        if (config == null || !"1".equals(config.getEnabled())) throw new ServiceException("该题尚未启用判题规则");
        if (!"VALID".equals(config.getValidationStatus())) throw new ServiceException("该题尚未通过参考代码验证，不能加入题单");
        validateTestCases(questionId);
        Long reusableSnapshotId = mapper.selectReusableSnapshot(planVersionId, questionId);
        if (reusableSnapshotId != null && dataLabMapper.selectSnapshot(planVersionId, questionId) != null) throw new ServiceException("本版本已存在实验快照，请另建题目");
        Map<String, Object> snapshot = buildSnapshotPayload(planVersionId, question, config, username);
        List<ProgrammingTestCase> cases = judgeMapper.selectTestCases(questionId);
        if (reusableSnapshotId == null) {
            mapper.insertSnapshot(snapshot);
            int order = 1;
            for (ProgrammingTestCase item : cases) {
                Map<String, Object> row = new HashMap<String, Object>(); row.put("snapshotId", snapshot.get("snapshotId")); row.put("caseName", item.getCaseName()); row.put("inputText", item.getInputText()); row.put("expectedOutput", item.getExpectedOutput()); row.put("isPublic", item.getIsPublic()); row.put("scoreWeight", item.getScoreWeight()); row.put("orderNum", order++); mapper.insertSnapshotCase(row);
            }
        } else {
            // 保留已有快照主键以维系历史提交，同时原地刷新为题库最新题面与测试点。
            refreshSnapshotInPlace(reusableSnapshotId, snapshot, cases);
            snapshot.clear();
            snapshot.put("snapshotId", reusableSnapshotId);
        }
        Map<String, Object> link = new HashMap<String, Object>(); link.put("planVersionId", planVersionId); link.put("questionId", questionId); link.put("snapshotId", snapshot.get("snapshotId")); link.put("sortNo", resolveSortNo(planVersionId, sortNo)); link.put("stage", stage == null ? "BEGINNER" : stage); link.put("requiredFlag", "1"); mapper.insertPlanQuestion(link);
        snapshot.put("planVersionId", planVersionId);
        return snapshot;
    }

    /**
     * 题库修改 Python 题面、判题配置或测试点后，原地同步所有关联题单的快照。
     * 保持 snapshot_id 与同序号 snapshot_case_id 不变，不破坏学生草稿、历史提交和完成进度。
     */
    @Transactional(rollbackFor = Exception.class)
    public int syncQuestionSnapshots(Long questionId) {
        if (questionId == null) return 0;
        BizQuestion question = questionMapper.selectBizQuestionByQuestionId(questionId);
        if (question == null || !"practical".equalsIgnoreCase(question.getQuestionType())
            || !"PYTHON".equalsIgnoreCase(question.getPracticalMode())) {
            return 0;
        }
        ProgrammingQuestionConfig config = judgeMapper.selectConfig(questionId);
        if (config == null) return 0;
        List<Long> snapshotIds = mapper.selectPythonSnapshotIdsByQuestion(questionId);
        if (snapshotIds == null || snapshotIds.isEmpty()) return 0;
        Map<String, Object> snapshot = buildSnapshotPayload(null, question, config, config.getUpdateBy());
        List<ProgrammingTestCase> cases = judgeMapper.selectTestCases(questionId);
        int synced = 0;
        for (Long snapshotId : snapshotIds) {
            if (snapshotId == null) continue;
            refreshSnapshotInPlace(snapshotId, snapshot, cases);
            synced++;
        }
        return synced;
    }

    private Map<String, Object> buildSnapshotPayload(Long planVersionId, BizQuestion question,
                                                     ProgrammingQuestionConfig config, String username) {
        Map<String, Object> snapshot = new HashMap<String, Object>();
        snapshot.put("sourceType", "BASE_VERSION"); snapshot.put("sourceId", planVersionId); snapshot.put("questionId", question.getQuestionId());
        snapshot.put("snapshotHash", UUID.randomUUID().toString().replace("-", "")); snapshot.put("questionContent", question.getQuestionContent());
        snapshot.put("questionTitle", config.getTitle()); snapshot.put("difficulty", question.getDifficulty()); snapshot.put("knowledgePoints", config.getKnowledgePoints()); snapshot.put("noInput", config.getNoInput());
        snapshot.put("inputDescription", config.getInputDescription()); snapshot.put("outputDescription", config.getOutputDescription()); snapshot.put("sampleExplanation", config.getSampleExplanation());
        snapshot.put("constraintsText", config.getConstraintsText()); snapshot.put("notesText", config.getNotesText()); snapshot.put("starterCode", config.getStarterCode());
        snapshot.put("timeLimitSeconds", config.getTimeLimitSeconds()); snapshot.put("memoryLimitKb", config.getMemoryLimitKb()); snapshot.put("maxProcesses", config.getMaxProcesses()); snapshot.put("maxFileSizeKb", config.getMaxFileSizeKb()); snapshot.put("maxOutputKb", config.getMaxOutputKb()); snapshot.put("createBy", username);
        return snapshot;
    }

    private void refreshSnapshotInPlace(Long snapshotId, Map<String, Object> snapshot, List<ProgrammingTestCase> cases) {
        Map<String, Object> update = new HashMap<String, Object>(snapshot);
        update.put("snapshotId", snapshotId);
        mapper.updateSnapshot(update);
        if (hasValidPublicAndHiddenCases(cases)) {
            int order = 1;
            for (ProgrammingTestCase item : cases) {
                Map<String, Object> row = new HashMap<String, Object>();
                row.put("snapshotId", snapshotId);
                row.put("caseName", item.getCaseName());
                row.put("inputText", item.getInputText());
                row.put("expectedOutput", item.getExpectedOutput());
                row.put("isPublic", item.getIsPublic());
                row.put("scoreWeight", item.getScoreWeight());
                row.put("orderNum", order++);
                mapper.upsertSnapshotCase(row);
            }
            mapper.deleteExcessSnapshotCases(snapshotId, cases.size());
        }
    }

    private boolean hasValidPublicAndHiddenCases(List<ProgrammingTestCase> cases) {
        if (cases == null || cases.isEmpty()) return false;
        boolean hasPublic = false, hasHidden = false;
        for (ProgrammingTestCase item : cases) {
            if (item == null) continue;
            if ("1".equals(item.getIsPublic())) hasPublic = true;
            else hasHidden = true;
        }
        return hasPublic && hasHidden;
    }

    /** 题单序号受唯一键约束：位置已被占用时直接追加到末尾，而不是让数据库报重复键。 */
    private Map<String, Object> addDataLabQuestion(Long versionId, BizQuestion question, Integer sortNo, String stage, String username) {
        com.ruoyi.business.domain.DataLabConfig config = dataLabService.getConfig(question.getQuestionId());
        if (config == null || config.getExcelFileUrl() == null || config.getMaxScore() == null) throw new ServiceException("实验题尚未配置数据文件和满分");
        Long snapshotId = mapper.selectReusableSnapshot(versionId, question.getQuestionId());
        Map<String, Object> snapshot = new HashMap<>();
        if (snapshotId == null) {
            snapshot.put("sourceType", "BASE_VERSION"); snapshot.put("sourceId", versionId); snapshot.put("questionId", question.getQuestionId());
            snapshot.put("snapshotHash", UUID.randomUUID().toString().replace("-", "")); snapshot.put("questionContent", question.getQuestionContent());
            snapshot.put("questionTitle", config.getExperimentName()); snapshot.put("difficulty", question.getDifficulty());
            snapshot.put("noInput", "1"); snapshot.put("starterCode", config.getStarterCode()); snapshot.put("timeLimitSeconds", 30);
            snapshot.put("memoryLimitKb", 262144); snapshot.put("maxProcesses", 1); snapshot.put("maxFileSizeKb", 10240); snapshot.put("maxOutputKb", 64); snapshot.put("createBy", username);
            mapper.insertSnapshot(snapshot);
            snapshotId = number(snapshot.get("snapshotId"));
            dataLabMapper.insertSnapshot(snapshotId, config);
        } else if (dataLabMapper.selectSnapshot(versionId, question.getQuestionId()) == null) {
            throw new ServiceException("本版本已存在其他作答方式的快照，请另建题目");
        }
        Map<String, Object> link = new HashMap<>();
        link.put("planVersionId", versionId); link.put("questionId", question.getQuestionId()); link.put("snapshotId", snapshotId);
        link.put("sortNo", resolveSortNo(versionId, sortNo)); link.put("stage", stage == null ? "BEGINNER" : stage); link.put("requiredFlag", "1");
        mapper.insertPlanQuestion(link);
        link.put("practicalMode", "DATA_LAB"); return link;
    }

    private int resolveSortNo(Long planVersionId, Integer requested) {
        if (requested != null && requested > 0 && mapper.countPlanQuestionBySort(planVersionId, requested) == 0) return requested;
        return mapper.selectMaxPlanQuestionSort(planVersionId) + 1;
    }

    /** 从 V2 系统题中按知识点和难度自动配题，教师仍可在发布前增删调整。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> recommendQuestions(Long planVersionId, Integer requestedCount, String username, Long deptId) {
        Long editableVersionId = ensureEditableVersion(planVersionId, SecurityUtils.getUserId(), username, deptId);
        int count = requestedCount == null ? 12 : requestedCount.intValue();
        if (count < 1 || count > 30) throw new ServiceException("一次推荐题数应在 1 至 30 道之间");
        List<Map<String, Object>> selected = selectRecommended(mapper.selectRecommendedQuestions(editableVersionId), count);
        if (selected.isEmpty()) {
            throw new ServiceException("暂无可推荐的 V2 系统题，请先完成系统题库导入和验证");
        }
        for (Map<String, Object> item : selected) {
            Long questionId = number(item.get("question_id"));
            addQuestionToVersion(editableVersionId, questionId, null, stageByDifficulty(String.valueOf(item.get("difficulty"))), username);
        }
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("recommendedCount", selected.size());
        result.put("requestedCount", count);
        result.put("questions", selected);
        result.put("planVersionId", editableVersionId);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addQuestions(Long planVersionId, List<?> questionIds, String username, Long deptId) {
        if (questionIds == null || questionIds.isEmpty()) throw new ServiceException("请选择要加入的题目");
        if (questionIds.size() > 100) throw new ServiceException("一次最多加入 100 道题");
        Long editableVersionId = ensureEditableVersion(planVersionId, SecurityUtils.getUserId(), username, deptId);
        int added = 0;
        Set<Long> unique = new HashSet<Long>();
        for (Object item : questionIds) {
            Long questionId = numberOrNull(item);
            if (questionId == null || !unique.add(questionId)) continue;
            addQuestionToVersion(editableVersionId, questionId, null, null, username);
            added++;
        }
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("planVersionId", editableVersionId);
        result.put("addedCount", added);
        return result;
    }

    /** 固定比例为简单 50%、中等约 40%、困难补足，并优先让主知识点不重复。 */
    private static List<Map<String, Object>> selectRecommended(List<Map<String, Object>> candidates, int requestedCount) {
        List<Map<String, Object>> source = candidates == null ? Collections.<Map<String, Object>>emptyList() : candidates;
        int target = Math.min(Math.max(0, requestedCount), source.size());
        List<Map<String, Object>> selected = new ArrayList<Map<String, Object>>();
        int simple = (target + 1) / 2;
        int medium = Math.min(target - simple, (int) Math.round(target * 0.4D));
        int hard = target - simple - medium;
        pickDiverse(source, "SIMPLE", simple, selected);
        pickDiverse(source, "MEDIUM", medium, selected);
        pickDiverse(source, "HARD", hard, selected);
        pickDiverse(source, null, target - selected.size(), selected);
        return selected;
    }

    private static void pickDiverse(List<Map<String, Object>> source, String difficulty, int count, List<Map<String, Object>> selected) {
        if (count <= 0) return;
        java.util.Set<Long> selectedIds = new java.util.HashSet<Long>();
        java.util.Set<String> knowledge = new java.util.HashSet<String>();
        for (Map<String, Object> item : selected) {
            selectedIds.add(number(item.get("question_id")));
            knowledge.add(primaryKnowledge(item.get("knowledge_points")));
        }
        int before = selected.size();
        for (Map<String, Object> item : source) {
            if (selected.size() - before >= count) break;
            Long id = number(item.get("question_id"));
            if (selectedIds.contains(id) || (difficulty != null && !difficulty.equals(String.valueOf(item.get("difficulty"))))) continue;
            String point = primaryKnowledge(item.get("knowledge_points"));
            if (knowledge.contains(point)) continue;
            selected.add(item); selectedIds.add(id); knowledge.add(point);
        }
        for (Map<String, Object> item : source) {
            if (selected.size() - before >= count) break;
            Long id = number(item.get("question_id"));
            if (selectedIds.contains(id) || (difficulty != null && !difficulty.equals(String.valueOf(item.get("difficulty"))))) continue;
            selected.add(item); selectedIds.add(id);
        }
    }

    private static String primaryKnowledge(Object value) {
        String text = value == null ? "未分类" : String.valueOf(value).trim();
        if (text.isEmpty()) return "未分类";
        int comma = text.indexOf('，');
        if (comma < 0) comma = text.indexOf(',');
        return comma < 0 ? text : text.substring(0, comma).trim();
    }

    private static String stageByDifficulty(String difficulty) {
        return "HARD".equals(difficulty) ? "ADVANCED" : ("MEDIUM".equals(difficulty) ? "SYNTAX" : "BEGINNER");
    }

    /**
     * 已发布题单允许直接撤下题目，但不删除快照和学生提交，保证历史练习可追溯。
     */
    @Transactional(rollbackFor = Exception.class)
    public void removeQuestion(Long planVersionId, Long questionId, Long deptId) {
        Long editableVersionId = ensureEditableVersion(planVersionId, SecurityUtils.getUserId(), SecurityUtils.getUsername(), deptId);
        if (mapper.deletePlanQuestion(editableVersionId, questionId) != 1) {
            throw new ServiceException("题目不存在或已被移除");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reorderQuestions(Long planVersionId, List<?> questionIds, Long deptId) {
        if (questionIds == null || questionIds.isEmpty()) throw new ServiceException("题目顺序不能为空");
        Long editableVersionId = ensureEditableVersion(planVersionId, SecurityUtils.getUserId(), SecurityUtils.getUsername(), deptId);
        if (questionIds.size() != mapper.selectPlanQuestionCount(editableVersionId)) throw new ServiceException("题目顺序与当前题单不一致，请刷新后重试");
        mapper.offsetPlanQuestionSort(editableVersionId);
        Set<Long> unique = new HashSet<Long>();
        int sortNo = 1;
        for (Object item : questionIds) {
            Long questionId = numberOrNull(item);
            if (questionId == null || !unique.add(questionId)
                || mapper.updatePlanQuestionSort(editableVersionId, questionId, sortNo++) != 1) {
                throw new ServiceException("题目顺序包含无效或重复题目");
            }
        }
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("planVersionId", editableVersionId);
        result.put("questions", mapper.selectPlanQuestions(editableVersionId));
        return result;
    }

    public Map<String, Object> analytics(Long planVersionId, Long deptId, String entryYear,
                                         String classCode, Long userId) {
        Map<String, Object> plan = mapper.selectPlanByVersion(planVersionId);
        requirePlanDept(plan, deptId);
        if (entryYear == null || entryYear.trim().isEmpty() || classCode == null || classCode.trim().isEmpty()) {
            throw new ServiceException("请选择题单中的一个班级查看学情");
        }
        if (plan.get("extension_class_id")!=null) extensionService.authorized(number(plan.get("extension_class_id")),false);
        else ensureManagedClass(userId, deptId, entryYear.trim(), classCode.trim());
        if (mapper.countPlanClass(planVersionId, deptId, entryYear.trim(), classCode.trim()) == 0) {
            throw new ServiceException("该班级不属于当前题单");
        }
        List<Map<String, Object>> students = mapper.selectPlanAnalyticsStudents(planVersionId, deptId, entryYear.trim(), classCode.trim());
        decorateCurrentClasses(students, resolveSchoolType(deptId));
        List<Map<String, Object>> questions = mapper.selectPlanAnalyticsQuestions(planVersionId, deptId, entryYear.trim(), classCode.trim());
        int started = 0, completed = 0, submissions = 0;
        for (Map<String, Object> row : students) {
            int attempted = intValue(row.get("attempted_count"), 0);
            int passed = intValue(row.get("completed_count"), 0);
            int total = intValue(row.get("question_count"), 0);
            if (attempted > 0) started++;
            if (total > 0 && passed >= total) completed++;
            submissions += intValue(row.get("submit_count"), 0);
        }
        for (Map<String, Object> row : questions) {
            int target = intValue(row.get("target_student_count"), 0);
            int passed = intValue(row.get("passed_student_count"), 0);
            int attempted = intValue(row.get("attempted_student_count"), 0);
            row.put("passRate", target == 0 ? 0D : Math.round(1000D * passed / target) / 10D);
            row.put("attemptRate", target == 0 ? 0D : Math.round(1000D * attempted / target) / 10D);
        }
        Map<String, Object> summary = new HashMap<String, Object>();
        summary.put("targetStudents", students.size()); summary.put("questionCount", questions.size());
        summary.put("startedStudents", started); summary.put("completedStudents", completed);
        summary.put("completionRate", students.isEmpty() ? 0D : Math.round(1000D * completed / students.size()) / 10D);
        summary.put("totalSubmissions", submissions);
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("summary", summary); result.put("students", students); result.put("questions", questions);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> publish(Long planId, Long planVersionId, Long userId, Long deptId) {
        mapper.lockPlanByVersion(planVersionId);
        Map<String, Object> plan = mapper.selectPlan(planId);
        requirePlanDept(plan, deptId);
        requirePlanOwner(plan, userId);
        Map<String, Object> version = mapper.selectPlanByVersion(planVersionId);
        if (version == null || !planId.equals(number(version.get("plan_id")))) throw new ServiceException("题单版本不存在或不属于当前题单");
        int questionCount = mapper.selectPlanQuestionCount(planVersionId);
        int labCount = 0;
        for (Map<String, Object> question : mapper.selectPlanQuestions(planVersionId)) {
            if ("DATA_LAB".equals(question.get("practical_mode"))) labCount++;
        }
        if ("extension".equals(plan.get("plan_scope"))) {
            extensionService.authorized(number(plan.get("extension_class_id")),true);
            extensionMapper.lock(number(plan.get("extension_class_id")));
            if (labCount > 0) throw new ServiceException("拓展班只支持纯 Python 题单，请移除数据实验题");
        }
        if (questionCount == 0 || mapper.selectSnapshotPublicCaseCount(planVersionId, true) < questionCount - labCount || mapper.selectSnapshotPublicCaseCount(planVersionId, false) < questionCount - labCount) {
            throw new ServiceException("发布前必须为每道题配置公开和隐藏测试点");
        }
        if (mapper.countPlanClasses(planVersionId) == 0) throw new ServiceException("发布前必须至少选择一个目标班级");
        if ("extension".equals(plan.get("plan_scope")) && !"PUBLISHED".equals(version.get("version_status"))) extensionMapper.snapshotPlan(number(plan.get("extension_class_id")),planVersionId);
        mapper.retractPublishedVersions(planId, planVersionId);
        if (mapper.publishVersion(planId, planVersionId) != 1) throw new ServiceException("题单版本不存在或不属于当前题单");
        Integer versionNo = mapper.selectVersionNo(planVersionId);
        if (versionNo == null) throw new ServiceException("题单版本不存在");
        mapper.updateCurrentVersion(planId, versionNo);
        return mapper.selectPlan(planId);
    }

    public Map<String, Object> studentOverview(Long userId, Long deptId) { return studentOverview(userId,deptId,"regular"); }

    public Map<String, Object> studentOverview(Long userId, Long deptId, String space) {
        BizStudent student = studentMapper.selectBizStudentByUserId(userId);
        if (student == null) throw new ServiceException("当前账号不是学生");
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("student", student);
        List<Map<String, Object>> questions = questionsForSpace(student,space);
        Map<String, Map<String, Object>> progress = new HashMap<String, Map<String, Object>>();
        for (Map<String, Object> item : mapper.selectStudentProgress(student.getStudentId())) progress.put(progressKey(item), item);
        for (Map<String, Object> item : dataLabMapper.selectStudentProgress(userId)) progress.put(progressKey(item), item);
        for (Map<String, Object> item : questions) item.put("progress", progress.get(progressKey(item)));
        result.put("questions", questions);
        return result;
    }

    public Map<String, Object> studentQuestion(Long userId, Long deptId, String sourceType, Long sourceId, Long questionId) {
        BizStudent student = requireStudent(userId);
        assertStudentScope(student, deptId, sourceType, sourceId, questionId);
        Map<String, Object> question = mapper.selectQuestion(sourceType, sourceId, questionId);
        if (question == null) throw new ServiceException("题目不存在或未开放");
        Map<String, Object> result = new HashMap<String, Object>(question);
        if ("DATA_LAB".equals(question.get("practical_mode"))) return result;
        result.put("draft", mapper.selectDraft(student.getStudentId(), sourceType, sourceId, questionId));
        result.put("publicCases", mapper.selectSnapshotCases(number(question.get("snapshot_id")), true));
        List<Map<String, Object>> history = mapper.selectSubmissions(student.getStudentId(), sourceType, sourceId, questionId);
        for (Map<String, Object> submission : history) {
            submission.put("caseResults", mapper.selectSubmissionCases(number(submission.get("submission_id"))));
        }
        result.put("history", history);
        return result;
    }

    public Map<String, Object> saveDraft(Long userId, String sourceType, Long sourceId, Long questionId, String sourceCode) {
        BizStudent student = requireStudent(userId); assertStudentScope(student, student.getDeptId(), sourceType, sourceId, questionId); Map<String, Object> question = mapper.selectQuestion(sourceType, sourceId, questionId);
        if (question == null) throw new ServiceException("题目不存在或未开放");
        if ("DATA_LAB".equals(question.get("practical_mode"))) throw new ServiceException("实验题请使用实验成果提交入口");
        Map<String, Object> row = new HashMap<String, Object>(); row.put("studentId", student.getStudentId()); row.put("sourceType", sourceType); row.put("sourceId", sourceId); row.put("questionId", questionId); row.put("snapshotId", question.get("snapshot_id")); row.put("sourceCode", sourceCode == null ? "" : sourceCode); mapper.upsertDraft(row); return row;
    }

    /**
     * 刷题页的“交互运行”：只跑代码、不落提交和成绩，程序到下一个 input() 停下让前端继续问。
     * 高版本浏览器本机运行失败降级时也走这里，师生不需要知道区别。
     */
    public Map<String, Object> runInteractive(Long userId, String space, String sourceType, Long sourceId,
                                              Long questionId, String sourceCode, String stdin) {
        BizStudent student = requireStudent(userId);
        assertStudentSpace(userId, space, sourceType, sourceId, questionId);
        Map<String, Object> question = mapper.selectQuestion(sourceType, sourceId, questionId);
        if (question == null) throw new ServiceException("题目不存在或未开放");
        if ("DATA_LAB".equals(question.get("practical_mode"))) throw new ServiceException("实验题请使用实验成果提交入口");
        String code = sourceCode == null ? "" : sourceCode;
        if (code.trim().isEmpty()) throw new ServiceException("请先输入 Python 代码");
        if (code.length() > 131072) throw new ServiceException("代码长度不能超过 128KB");
        if (stdin != null && stdin.length() > 65536) throw new ServiceException("程序输入不能超过 64KB");
        Judge0Request request = new Judge0Request();
        // 套壳后提示语带标记，运行结果才能按“提示语 → 你输入 → 输出”回放
        request.setSourceCode(JudgeSourceWrapper.wrap(code));
        request.setStdin(stdin);
        request.setCpuTimeLimit(decimal(question.get("time_limit_seconds"), 2D));
        request.setMemoryLimitKb(intValue(question.get("memory_limit_kb"), 131072));
        request.setMaxProcesses(intValue(question.get("max_processes"), 8));
        request.setMaxFileSizeKb(intValue(question.get("max_file_size_kb"), 1024));
        request.setMaxOutputKb(intValue(question.get("max_output_kb"), 64));
        // 交互运行每填一行输入就重跑一次，必须和课程链路一样限流，
        // 否则一个班同时降级到服务器运行时会把判题机打满，正常交卷反而排队。
        String runToken = reserveInteractiveRun(student);
        Judge0Result result;
        try {
            result = executeSync(request);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceException("运行被中断，请稍后重试");
        } finally {
            releaseInteractiveRun(student, runToken);
        }
        boolean needInput = JudgeOutput.needsMoreInput(result == null ? null : result.getStderr());
        String output = result == null ? "" : JudgeOutput.of(result.getStdout()).terminalText(stdin)
                + JudgeOutput.cleanError(result.getStderr()) + stringOrEmpty(result.getCompileOutput());
        if (!needInput && result != null && result.getStatusId() != null && result.getStatusId() != 3) {
            output += "\n" + JudgeOutcome.statusMessage(Judge0StatusMapper.toPlatformStatus(result));
        }
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("success", needInput || (result != null && result.getStatusId() != null && result.getStatusId() == 3));
        data.put("needInput", needInput);
        // 去掉末尾空行，避免终端底部多出一行空白；中间换行必须保留
        String trimmed = output.replaceAll("[\\r\\n]+$", "");
        data.put("output", trimmed.length() > 32768 ? trimmed.substring(0, 32768) + "\n输出已截断" : trimmed);
        data.put("statusCode", result == null ? "SERVICE_ERROR" : Judge0StatusMapper.toPlatformStatus(result));
        return data;
    }

    /**
     * 同一学生同一时间只允许一次交互运行，并按班级限制并发；判题机故障时也不放行超额请求。
     *
     * 锁 TTL 必须覆盖 executeSync 的最坏轮询耗时（默认 24×500ms=12 秒，服务器把间隔调大后接近 108 秒），
     * 原来的 10 秒会在运行途中过期，学生就能重复占额度。锁值写本次请求的随机令牌，
     * 释放时只删自己的锁，避免超时后误删下一次运行的新锁。
     */
    private String reserveInteractiveRun(BizStudent student) {
        String studentKey = practiceInteractiveKey(student);
        String token = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redisCache.setCacheObjectIfAbsent(studentKey, token, 120, TimeUnit.SECONDS)))
            throw new ServiceException("上一次运行还没结束，请稍候再试");
        String classKey = classKey(student);
        long active = redisCache.incrementCounterWithTtl(classKey, 180, TimeUnit.SECONDS);
        // 配置缺失时按默认 8 人放行，不能让缺省配置把整班运行直接拦死。
        Integer configured = judgeProperties.getClassConcurrency();
        int limit = configured == null ? 8 : Math.max(1, configured.intValue());
        if (active > limit) {
            redisCache.decrementCounterOrDelete(classKey);
            redisCache.deleteObjectIfValueMatches(studentKey, token);
            throw new ServiceException("本班同时运行的人数较多，请稍后再试");
        }
        return token;
    }

    private void releaseInteractiveRun(BizStudent student, String token) {
        redisCache.deleteObjectIfValueMatches(practiceInteractiveKey(student), token);
        // 班级槽位是本次请求自己加的，无论学生锁是否已过期都必须归还，否则额度只减不增。
        redisCache.decrementCounterOrDelete(classKey(student));
    }

    private String practiceInteractiveKey(BizStudent student) {
        return "judge0:practice:interactive:" + student.getStudentId();
    }

    /** 和课程判题链路保持同样的班级标识，避免不同学校/年级的同名班被合并计数。 */
    private String classKey(BizStudent student) {
        return "judge0:practice:class:" + student.getDeptId() + ":" + student.getEntryYear() + ":" + student.getClassCode();
    }

    /** 同步提交并等待终态；抽出来便于交互运行复用同一套轮询边界。 */
    private Judge0Result executeSync(Judge0Request request) throws InterruptedException {
        Judge0Result result = client().submit(request);
        if (result == null || result.getToken() == null) throw new ServiceException("判题服务未返回结果，请稍后重试");
        for (int poll = 0; poll < Math.max(1, judgeProperties.getMaxPolls()); poll++) {
            Thread.sleep(Math.max(100, judgeProperties.getPollIntervalMs()));
            result = client().poll(result.getToken());
            if (result != null && result.isFinished()) return result;
        }
        throw new ServiceException("运行时间较长，请稍后重试");
    }

    public Map<String, Object> submit(Long userId, String sourceType, Long sourceId, Long questionId, String sourceCode, String submitType, String customInput, PythonPracticeSubmissionWorker submissionWorker) {
        BizStudent student = requireStudent(userId); assertStudentScope(student, student.getDeptId(), sourceType, sourceId, questionId); Map<String, Object> question = mapper.selectQuestion(sourceType, sourceId, questionId);
        if (question == null) throw new ServiceException("题目不存在或未开放");
        String normalizedType = submitType == null ? "SUBMIT" : submitType.trim().toUpperCase();
        if ("DATA_LAB".equals(question.get("practical_mode"))) throw new ServiceException("实验题请使用实验成果提交入口");
        if (!"RUN".equals(normalizedType) && !"SUBMIT".equals(normalizedType) && !"CUSTOM_RUN".equals(normalizedType)) throw new ServiceException("不支持的运行方式");
        String code = sourceCode == null ? "" : sourceCode;
        if (code.trim().isEmpty()) throw new ServiceException("请先输入 Python 代码");
        if (code.length() > 131072) throw new ServiceException("代码长度不能超过 128KB");
        String input = customInput == null ? "" : customInput;
        if (input.length() > 65536) throw new ServiceException("自定义输入不能超过 64KB");
        Map<String, Object> row = new HashMap<String, Object>(); row.put("submissionKey", UUID.randomUUID().toString().replace("-", "")); row.put("studentId", student.getStudentId()); row.put("sourceType", sourceType); row.put("sourceId", sourceId); row.put("questionId", questionId); row.put("snapshotId", question.get("snapshot_id")); row.put("sourceCode", code); row.put("customInput", "CUSTOM_RUN".equals(normalizedType) ? input : null); row.put("submitType", normalizedType); mapper.insertSubmission(row); row.put("statusCode", "WAITING"); row.put("statusMessage", "已进入独立刷题判题队列");
        try {
            submissionWorker.judge(number(row.get("submissionId")));
        }
        catch (RuntimeException ex) {
            // 异步执行器满载会在投递阶段直接拒绝；必须结束本次记录，避免学生端永久显示“等待判题”。
            Map<String, Object> result = new HashMap<String, Object>();
            result.put("submissionId", row.get("submissionId"));
            result.put("statusCode", "SERVICE_BUSY");
            result.put("statusMessage", "判题队列繁忙，请稍后重新提交");
            result.put("score", null);
            result.put("passedCaseCount", 0);
            result.put("totalCaseCount", 0);
            result.put("judgeSummary", "判题队列繁忙");
            mapper.updateSubmissionResult(result);
            row.put("statusCode", result.get("statusCode"));
            row.put("statusMessage", result.get("statusMessage"));
        }
        return row;
    }

    /** 独立提交的异步判题，只更新 Python 刷题提交表。 */
    public void markStuckSubmissionAsServiceFailure(Long submissionId) {
        Map<String, Object> submission = mapper.selectSubmission(submissionId);
        if (submission == null) return;
        String status = String.valueOf(submission.get("status_code"));
        if (!"WAITING".equals(status) && !"JUDGING".equals(status)) return;
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("submissionId", submissionId);
        result.put("statusCode", "SERVICE_ERROR");
        result.put("statusMessage", "判题进程重启后未恢复，代码和提交已保留");
        result.put("score", null);
        result.put("passedCaseCount", 0);
        result.put("totalCaseCount", 0);
        result.put("judgeSummary", "判题进程重启后未恢复");
        mapper.updateSubmissionResult(result);
    }

    /** 独立提交的异步判题，只更新 Python 刷题提交表。 */
    public void judgeSubmission(Long submissionId) {
        Map<String, Object> submission = mapper.selectSubmission(submissionId);
        if (submission == null || mapper.markSubmissionJudging(submissionId) != 1) return;
        try {
            boolean customRun = "CUSTOM_RUN".equals(String.valueOf(submission.get("submit_type")));
            List<Map<String, Object>> cases;
            if (customRun) {
                Map<String, Object> customCase = new HashMap<String, Object>();
                customCase.put("case_name", "自定义输入"); customCase.put("input_text", submission.get("custom_input")); customCase.put("is_public", "1"); customCase.put("order_num", 1);
                customCase.put("time_limit_seconds", submission.get("time_limit_seconds")); customCase.put("memory_limit_kb", submission.get("memory_limit_kb"));
                cases = Collections.singletonList(customCase);
            } else {
                cases = mapper.selectSnapshotCases(number(submission.get("snapshot_id")), "RUN".equals(submission.get("submit_type")));
            }
            if (cases.isEmpty()) throw new ServiceException("题目尚未配置测试点");
            int passed = 0; String firstFailure = ""; double totalWeight = 0D; double passedWeight = 0D;
            int order = 1;
            for (Map<String, Object> item : cases) {
                String expectedOutput = customRun ? null : stringOrNull(item.get("expected_output"));
                String sourceCode = String.valueOf(submission.get("source_code"));
                Judge0Request request = new Judge0Request(); request.setSourceCode(JudgeSourceWrapper.wrap(sourceCode)); request.setStdin(stringOrNull(item.get("input_text"))); request.setExpectedOutput(JudgeSourceWrapper.needsWrap(sourceCode) ? null : expectedOutput);
                request.setCpuTimeLimit(decimal(item.get("time_limit_seconds"), 2D)); request.setMemoryLimitKb(intValue(item.get("memory_limit_kb"), 131072));
                Judge0Result result = client().submit(request);
                if (result == null || result.getToken() == null) throw new ServiceException("Judge0 未返回提交令牌");
                for (int poll = 0; poll < Math.max(1, judgeProperties.getMaxPolls()); poll++) { Thread.sleep(Math.max(100, judgeProperties.getPollIntervalMs())); result = client().poll(result.getToken()); if (result != null && result.isFinished()) break; }
                if (result == null || !result.isFinished()) throw new ServiceException("Judge0 判题轮询超时");
                String status = customRun ? JudgeOutcome.runStatus(result) : JudgeOutcome.caseStatus(result, expectedOutput);
                if (!customRun && "SERVICE_ERROR".equals(status)) throw new ServiceException("判题服务异常");
                if ("ACCEPTED".equals(status)) passed++; else if (firstFailure.isEmpty()) firstFailure = status;
                // 权重必须参与算分，否则同一道题在题单和课程里分数不一致。
                double weight = decimal(item.get("score_weight"), 1D);
                totalWeight += weight;
                if ("ACCEPTED".equals(status)) passedWeight += weight;
                boolean publicCase = customRun || "1".equals(String.valueOf(item.get("is_public")));
                Map<String, Object> caseRow = new HashMap<String, Object>();
                caseRow.put("submissionId", submissionId); caseRow.put("snapshotCaseId", number(item.get("snapshot_case_id"))); caseRow.put("caseName", stringOrEmpty(item.get("case_name"))); caseRow.put("isPublic", publicCase ? "1" : "0"); caseRow.put("statusCode", status);
                caseRow.put("judge0StatusId", result == null ? null : result.getStatusId()); caseRow.put("timeSeconds", result == null ? null : result.getTimeSeconds()); caseRow.put("memoryKb", result == null ? null : result.getMemoryKb()); caseRow.put("outputText", publicCase && result != null ? JudgeOutput.of(result.getStdout()).terminalText(stringOrNull(item.get("input_text"))) : null); caseRow.put("errorSummary", publicCase ? judgeError(result) : JudgeOutcome.statusMessage(status)); caseRow.put("orderNum", order++);
                mapper.insertSubmissionCase(caseRow);
            }
            String status = passed == cases.size() ? "ACCEPTED" : (passed > 0 ? "PARTIAL" : (firstFailure.isEmpty() ? "SERVICE_ERROR" : firstFailure));
            int score = customRun ? 0 : JudgeOutcome.weightedScore(100D, passedWeight, totalWeight);
            Map<String, Object> result = new HashMap<String, Object>(); result.put("submissionId", submissionId); result.put("statusCode", status); result.put("statusMessage", customRun && "ACCEPTED".equals(status) ? "运行完成" : JudgeOutcome.statusMessage(status)); result.put("score", customRun ? null : score); result.put("passedCaseCount", passed); result.put("totalCaseCount", cases.size()); result.put("judgeSummary", customRun ? "自定义输入运行" : passed + "/" + cases.size()); mapper.updateSubmissionResult(result);
            if ("SUBMIT".equalsIgnoreCase(String.valueOf(submission.get("submit_type")))) {
                Map<String, Object> progress = new HashMap<String, Object>();
                progress.put("studentId", submission.get("student_id")); progress.put("sourceType", submission.get("source_type")); progress.put("sourceId", submission.get("source_id")); progress.put("questionId", submission.get("question_id"));
                progress.put("bestScore", score); progress.put("passedFlag", passed == cases.size() ? "1" : "0");
                progress.put("firstPassTime", passed == cases.size() ? new Date() : null); mapper.upsertProgress(progress);
            }
        } catch (Exception ex) { Map<String, Object> result = new HashMap<String, Object>(); result.put("submissionId", submissionId); result.put("statusCode", "SERVICE_ERROR"); result.put("statusMessage", "判题服务异常，代码和提交已保留"); result.put("score", null); result.put("passedCaseCount", 0); result.put("totalCaseCount", 0); result.put("judgeSummary", "判题服务异常"); mapper.updateSubmissionResult(result); }
    }

    private Judge0Client client() { if ("mock".equalsIgnoreCase(judgeProperties.getMode())) return mockClient; if ("http".equalsIgnoreCase(judgeProperties.getMode())) return httpClient; throw new ServiceException("Judge0 判题服务未启用"); }
    private static int intValue(Object value, int fallback) { return value == null ? fallback : Integer.valueOf(String.valueOf(value)); }
    private static double decimal(Object value, double fallback) { return value == null ? fallback : Double.valueOf(String.valueOf(value)); }
    private static String stringOrNull(Object value) { return value == null ? null : String.valueOf(value); }
    private static String stringOrEmpty(Object value) { return value == null ? "" : String.valueOf(value); }
    private static String judgeError(Judge0Result result) {
        if (result == null) return "判题服务未返回结果";
        String detail = result.getCompileOutput();
        if (detail == null || detail.trim().isEmpty()) detail = result.getStderr();
        if (detail == null || detail.trim().isEmpty()) detail = result.getMessage();
        if (detail == null || detail.trim().isEmpty()) return null;
        return detail.length() > 1000 ? detail.substring(0, 1000) : detail;
    }
    private String statusMessage(String status) { if ("ACCEPTED".equals(status)) return "通过"; if ("PARTIAL".equals(status)) return "部分通过"; if ("WRONG_ANSWER".equals(status)) return "答案错误"; if ("SYNTAX_ERROR".equals(status)) return "语法错误"; if ("RUNTIME_ERROR".equals(status)) return "运行时错误"; if ("TIME_LIMIT".equals(status)) return "运行超时"; if ("MEMORY_LIMIT".equals(status)) return "内存超限"; if ("SERVICE_BUSY".equals(status)) return "判题队列繁忙"; return "判题服务异常，代码和提交已保留"; }

    private BizStudent requireStudent(Long userId) { BizStudent student = studentMapper.selectBizStudentByUserId(userId); if (student == null) throw forbidden("当前账号不是学生"); return student; }
    private void assertStudentScope(BizStudent student, Long deptId, String sourceType, Long sourceId, Long questionId) {
        Long actualDept = deptId == null ? student.getDeptId() : deptId;
        boolean allowed = false;
        List<Map<String,Object>> visible = new ArrayList<>(mapper.selectStudentQuestions(actualDept, student.getEntryYear(), student.getClassCode()));
        Map<String,Object> group=extensionService.membership(student);
        if (group!=null) visible.addAll(questionsForSpace(student,"extension"));
        for (Map<String, Object> item : visible) {
            if (sourceType.equals(item.get("source_type")) && sourceId != null && sourceId.equals(number(item.get("source_id"))) && questionId != null && questionId.equals(number(item.get("question_id")))) { allowed = true; break; }
        }
        if (!allowed) throw forbidden("题目不属于当前学生可练习范围");
    }
    private Map<String,Object> extensionTarget(List<Map<String,String>> classes,Long userId,Long deptId) {
        Map<String,Object> target=null; boolean regular=false;
        for (Map<String,String> item:classes) {
            Map<String,Object> group=extensionMapper.carrier(deptId,item.get("entryYear"),item.get("classCode"));
            if (group==null) regular=true;
            else {
                extensionService.authorized(number(group.get("extension_class_id")),true);
                if (target!=null && !target.get("extension_class_id").equals(group.get("extension_class_id")))
                    throw new ServiceException("一个拓展题单只能投给一个拓展班");
                target=group;
            }
        }
        if (regular && target!=null) throw new ServiceException("常规班与拓展班不能混投同一题单");
        return target;
    }
    private List<Map<String,Object>> questionsForSpace(BizStudent student,String space) {
        if ("regular".equals(space)) return mapper.selectStudentQuestions(student.getDeptId(),student.getEntryYear(),student.getClassCode());
        if (!"extension".equals(space)) throw new ServiceException("学习空间无效");
        Map<String,Object> group=extensionService.membership(student);
        if (group==null) throw forbidden("你已不在该拓展班");
        return mapper.selectExtensionStudentQuestions(student.getDeptId(),String.valueOf(group.get("entry_year")),String.valueOf(group.get("class_code")),number(group.get("extension_class_id")));
    }
    public void assertStudentSpace(Long userId,String space,String sourceType,Long sourceId,Long questionId) {
        for (Map<String,Object> item : questionsForSpace(requireStudent(userId),space)) {
            if (sourceType.equals(item.get("source_type")) && sourceId.equals(number(item.get("source_id"))) && questionId.equals(number(item.get("question_id")))) return;
        }
        throw forbidden("题目不属于当前学习空间");
    }

    private static void require(Map<String, Object> request, String... keys) { for (String key : keys) if (request.get(key) == null || String.valueOf(request.get(key)).trim().isEmpty()) throw new ServiceException("缺少参数：" + key); }
    private static Long number(Object value) { return value == null ? null : Long.valueOf(String.valueOf(value)); }
    private void validateTestCases(Long questionId) {
        List<ProgrammingTestCase> cases = judgeMapper.selectTestCases(questionId);
        boolean hasPublic = false; boolean hasHidden = false;
        for (ProgrammingTestCase item : cases) { if ("1".equals(item.getIsPublic())) hasPublic = true; else hasHidden = true; }
        if (cases.isEmpty() || !hasPublic || !hasHidden) throw new ServiceException("题目必须同时配置公开和隐藏测试点");
    }
    private static String progressKey(Map<String, Object> item) { return String.valueOf(item.get("source_type")) + ":" + item.get("source_id") + ":" + item.get("question_id"); }
    private static void requirePlanDept(Map<String, Object> plan, Long deptId) {
        if (plan == null) throw new ServiceException("题单不存在");
        if (deptId != null && !deptId.equals(number(plan.get("dept_id")))) throw forbidden("无权访问该题单");
    }

    private void requirePlanOwner(Map<String, Object> plan, Long userId) {
        if (plan == null) throw new ServiceException("题单不存在");
        if ("legacy".equals(plan.get("plan_scope"))) throw new ServiceException("历史题单仅可查看");
        if ("extension".equals(plan.get("plan_scope"))) {
            extensionService.authorized(number(plan.get("extension_class_id")),true);
            return;
        }
        if (userId == null) return;
        Long creatorId = number(plan.get("creator_id"));
        if (creatorId == null) return;
        boolean privileged = false;
        try { privileged = SecurityUtils.isAdmin(userId) || SecurityUtils.hasRole("researcher"); }
        catch (Exception ignored) { }
        if (privileged) return;
        if (userId == null || creatorId == null || !userId.equals(creatorId)) {
            throw new ServiceException("只能编辑自己创建的题单");
        }
    }
    private void replacePlanClasses(Long planVersionId, List<Map<String, String>> classes, Long userId,
                                    Long deptId, String username) {
        mapper.deletePlanClasses(planVersionId);
        for (Map<String, String> item : classes) {
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("planVersionId", planVersionId); row.put("deptId", deptId);
            row.put("entryYear", item.get("entryYear")); row.put("classCode", item.get("classCode"));
            row.put("createBy", username); mapper.insertPlanClass(row);
        }
    }

    private void validateManagedClasses(List<Map<String, String>> classes, Long userId, Long deptId) {
        for (Map<String, String> item : classes) {
            ensureManagedClass(userId, deptId, item.get("entryYear"), item.get("classCode"));
        }
    }

    private static List<Map<String, String>> parseClasses(Object value) {
        if (!(value instanceof List)) return Collections.emptyList();
        List<Map<String, String>> result = new ArrayList<Map<String, String>>();
        Set<String> seen = new HashSet<String>();
        for (Object raw : (List<?>) value) {
            String entryYear = null, classCode = null;
            if (raw instanceof Map) {
                Map<?, ?> item = (Map<?, ?>) raw;
                Object yearValue = item.containsKey("entryYear") ? item.get("entryYear") : item.get("entry_year");
                Object classValue = item.containsKey("classCode") ? item.get("classCode") : item.get("class_code");
                entryYear = yearValue == null ? null : String.valueOf(yearValue).trim();
                classCode = classValue == null ? null : String.valueOf(classValue).trim();
            } else if (raw != null) {
                String text = String.valueOf(raw).trim();
                int split = text.indexOf("::");
                if (split > 0) { entryYear = text.substring(0, split).trim(); classCode = text.substring(split + 2).trim(); }
            }
            if (entryYear == null || entryYear.isEmpty() || classCode == null || classCode.isEmpty()) continue;
            String key = entryYear + "\n" + classCode;
            if (!seen.add(key)) continue;
            Map<String, String> item = new HashMap<String, String>();
            item.put("entryYear", entryYear); item.put("classCode", classCode); result.add(item);
        }
        return result;
    }
    private void ensureManagedClass(Long userId, Long deptId, String entryYear, String classCode) {
        Map<String,Object> extension=extensionMapper.carrier(deptId,entryYear,classCode);
        if (extension!=null) { extensionService.authorized(number(extension.get("extension_class_id")),true); return; }
        if (SecurityUtils.isAdmin(userId) || SecurityUtils.hasRole("researcher")) return;
        BizTeacherClass query = new BizTeacherClass(); query.setUserId(userId); query.setDeptId(deptId); query.setEntryYear(entryYear); query.setClassCode(classCode);
        if (teacherClassMapper.checkTeacherClassExists(query) <= 0) throw forbidden("当前教师无权管理该班级");
    }

    /** 只向教师展示当前仍在校的教学班，毕业届和未来入学年份不会混入选项。 */
    private List<Map<String, Object>> decorateCurrentClasses(List<Map<String, Object>> source, String schoolType) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        LocalDate today = LocalDate.now();
        if (source == null) return result;
        List<Map<String,Object>> extensions=new ArrayList<>();
        for (Map<String,Object> row : source) {
            if (row.get("extension_class_id")!=null) {
                row.put("class_label","拓展班 · "+row.get("class_name")); extensions.add(row);
            }
        }
        source=new ArrayList<>(source); source.removeAll(extensions); result.addAll(extensions);
        if (schoolType == null) {
            for (Map<String, Object> row : source) {
                String entryYear = stringOrNull(row.get("entry_year"));
                String classCode = stringOrNull(row.get("class_code"));
                if (entryYear == null || classCode == null) continue;
                // 县级机构没有学段，无法换算自然年级；保留原始入学年份，避免整个页面因展示字段而不可用。
                row.put("class_label", entryYear + "级" + classCode + "班");
                result.add(row);
            }
            result.sort(Comparator
                .comparingInt((Map<String, Object> row) -> intValue(row.get("entry_year"), Integer.MIN_VALUE)).reversed()
                .thenComparingInt(row -> intValue(row.get("class_code"), Integer.MAX_VALUE)));
            return result;
        }
        for (Map<String, Object> row : source) {
            String entryYear = stringOrNull(row.get("entry_year"));
            String classCode = stringOrNull(row.get("class_code"));
            try {
                int grade = AcademicYearUtils.resolveAbsoluteGrade(entryYear, schoolType, today);
                row.put("absolute_grade", grade);
                row.put("class_label", AcademicYearUtils.resolveClassLabel(entryYear, classCode, schoolType, today));
                result.add(row);
            }
            catch (IllegalArgumentException ignored) {
                // 教师当前选班只呈现在校班级；历史届仍保留在原始学生和成绩数据中。
            }
        }
        result.sort(Comparator
            .comparingInt((Map<String, Object> row) -> intValue(row.get("absolute_grade"), Integer.MAX_VALUE))
            .thenComparingInt(row -> intValue(row.get("class_code"), Integer.MAX_VALUE)));
        return result;
    }

    private String resolveSchoolType(Long deptId) {
        SysDept dept = deptMapper.selectDeptById(deptId);
        if (dept == null || dept.getSchoolType() == null || dept.getSchoolType().trim().isEmpty()) {
            return null;
        }
        return dept.getSchoolType().trim();
    }

    private static String joinClassLabels(List<Map<String, Object>> classes) {
        StringBuilder result = new StringBuilder();
        for (Map<String, Object> item : classes) {
            if (result.length() > 0) result.append('、');
            result.append(String.valueOf(item.get("class_label")));
        }
        return result.toString();
    }

    private static ServiceException forbidden(String message) {
        return new ServiceException(message, HttpStatus.FORBIDDEN);
    }

    private static Long numberOrNull(Object value) {
        if (value instanceof Number) return ((Number) value).longValue();
        if (value == null || String.valueOf(value).trim().isEmpty()) return null;
        try { return Long.valueOf(String.valueOf(value).trim()); }
        catch (NumberFormatException ex) { return null; }
    }
}
