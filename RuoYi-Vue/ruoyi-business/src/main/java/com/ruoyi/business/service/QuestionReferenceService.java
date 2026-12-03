package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.FlowchartQuestionConfig;
import com.ruoyi.business.domain.ProgrammingQuestionConfig;
import com.ruoyi.business.domain.ProgrammingTestCase;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.FlowchartMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.common.exception.ServiceException;

/**
 * 题库“引用”只生成当前教师自己的新题，不修改原题、原课程引用或原成绩。
 * 公开的他人的 Python 题只复制公开样例，隐藏测试点和参考代码必须由引用者重新补充。
 */
@Service
public class QuestionReferenceService {
    private final BizQuestionMapper questionMapper;
    private final IBizQuestionService questionService;
    private final ProgrammingJudgeMapper programmingMapper;
    private final FlowchartMapper flowchartMapper;
    private final FlowchartDocumentService documentService;
    private final FlowchartStructureCheckService checkService;

    public QuestionReferenceService(BizQuestionMapper questionMapper,
                                    IBizQuestionService questionService,
                                    ProgrammingJudgeMapper programmingMapper,
                                    FlowchartMapper flowchartMapper,
                                    FlowchartDocumentService documentService,
                                    FlowchartStructureCheckService checkService) {
        this.questionMapper = questionMapper;
        this.questionService = questionService;
        this.programmingMapper = programmingMapper;
        this.flowchartMapper = flowchartMapper;
        this.documentService = documentService;
        this.checkService = checkService;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reference(Long questionId, Long userId, String username, boolean admin) {
        if (questionId == null) throw new ServiceException("请选择要引用的题目");
        BizQuestion source = questionMapper.selectBizQuestionByQuestionId(questionId);
        if (source == null) throw new ServiceException("原题不存在或已被删除");
        String mode = normalizeMode(source);
        if (!"PYTHON".equals(mode) && !"FLOWCHART".equals(mode)) {
            throw new ServiceException("目前只支持引用 Python 在线编程题和画程流程图题");
        }
        boolean owned = admin || (userId != null && userId.equals(source.getCreatorId()));
        if (!owned && !isPublic(source)) {
            throw new ServiceException("无权引用他人未公开的题目", 403);
        }
        boolean sensitiveCopy = owned;
        List<String> warnings = new ArrayList<String>();

        BizQuestion copy = copyBaseQuestion(source, mode, sensitiveCopy);
        if (questionService.insertBizQuestion(copy) != 1) {
            throw new ServiceException("引用失败，新题未创建");
        }
        if ("PYTHON".equals(mode)) {
            copyPythonConfig(source.getQuestionId(), copy.getQuestionId(), username, sensitiveCopy, warnings);
        } else {
            copyFlowchartConfig(source.getQuestionId(), copy.getQuestionId(), username, sensitiveCopy, warnings);
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("questionId", copy.getQuestionId());
        result.put("sourceQuestionId", source.getQuestionId());
        result.put("copyMode", sensitiveCopy ? "FULL" : "PUBLIC_CONTENT");
        result.put("warnings", warnings);
        return result;
    }

    private BizQuestion copyBaseQuestion(BizQuestion source, String mode, boolean sensitiveCopy) {
        BizQuestion copy = new BizQuestion();
        copy.setQuestionType("practical");
        copy.setQuestionContent(withReferenceSuffix(source.getQuestionContent()));
        // 题库更新 Python 题时会强制清空年级/学期/课次，引用时不带过去，避免“看得到、一保存就没”。
        if (!"PYTHON".equals(mode)) {
            copy.setGrade(source.getGrade());
            copy.setSemester(source.getSemester());
            copy.setLessonNum(source.getLessonNum());
        }
        copy.setDifficulty(source.getDifficulty());
        // analysis 与参考答案同级保护，他人公开题不复制。
        copy.setAnalysis(sensitiveCopy ? source.getAnalysis() : null);
        copy.setPracticalMode(mode);
        // 引用默认私有，由引用教师确认后再公开；原题 ID、创建者和统计字段全部重新生成。
        copy.setIsPublic("N");
        copy.setPracticalImageMaxCount(source.getPracticalImageMaxCount());
        if ("PYTHON".equals(mode)) {
            copy.setAnswer(sensitiveCopy ? source.getAnswer() : null);
        }
        return copy;
    }

    private void copyPythonConfig(Long sourceQuestionId, Long targetQuestionId, String username,
                                  boolean sensitiveCopy, List<String> warnings) {
        ProgrammingQuestionConfig source = programmingMapper.selectConfig(sourceQuestionId);
        if (source == null) {
            warnings.add("原题没有 Python 判题配置，已创建新题；请补全题面、测试点和参考代码后再使用。");
            return;
        }
        ProgrammingQuestionConfig copy = new ProgrammingQuestionConfig();
        copy.setQuestionId(targetQuestionId);
        copy.setLanguageCode("python");
        copy.setExternalId(null);
        copy.setTitle(withReferenceSuffix(source.getTitle()));
        copy.setKnowledgePoints(source.getKnowledgePoints());
        copy.setNoInput(source.getNoInput());
        copy.setValidationStatus("DRAFT");
        copy.setValidatedAt(null);
        copy.setValidatedBy(null);
        copy.setContentVersion(1);
        copy.setStarterCode(source.getStarterCode());
        copy.setInputDescription(source.getInputDescription());
        copy.setOutputDescription(source.getOutputDescription());
        copy.setSampleExplanation(source.getSampleExplanation());
        copy.setConstraintsText(source.getConstraintsText());
        copy.setNotesText(source.getNotesText());
        copy.setTimeLimitSeconds(source.getTimeLimitSeconds());
        copy.setMemoryLimitKb(source.getMemoryLimitKb());
        copy.setMaxProcesses(source.getMaxProcesses());
        copy.setMaxFileSizeKb(source.getMaxFileSizeKb());
        copy.setMaxOutputKb(source.getMaxOutputKb());
        copy.setEnabled(source.getEnabled());
        copy.setCreateBy(username);
        copy.setUpdateBy(username);
        programmingMapper.upsertConfig(copy);

        List<ProgrammingTestCase> sourceCases = programmingMapper.selectTestCases(sourceQuestionId);
        int order = 0;
        int copied = 0;
        for (ProgrammingTestCase sourceCase : sourceCases == null ? new ArrayList<ProgrammingTestCase>() : sourceCases) {
            if (!sensitiveCopy && !"1".equals(sourceCase.getIsPublic())) continue;
            ProgrammingTestCase testCase = new ProgrammingTestCase();
            testCase.setQuestionId(targetQuestionId);
            testCase.setCaseName(sourceCase.getCaseName());
            testCase.setInputText(sourceCase.getInputText());
            testCase.setExpectedOutput(sourceCase.getExpectedOutput());
            testCase.setIsPublic(sensitiveCopy ? sourceCase.getIsPublic() : "1");
            testCase.setScoreWeight(sourceCase.getScoreWeight());
            testCase.setOrderNum(++order);
            testCase.setCreateBy(username);
            testCase.setUpdateBy(username);
            programmingMapper.insertTestCase(testCase);
            copied++;
        }
        if (!sensitiveCopy) {
            warnings.add("已复制公开样例；隐藏测试点和原参考代码没有复制，请引用者自行补充并重新验题。");
        }
        if (copied == 0) warnings.add("原题没有可复制的测试点，请为新题补充测试点并重新验题。");
    }

    private void copyFlowchartConfig(Long sourceQuestionId, Long targetQuestionId, String username,
                                     boolean sensitiveCopy, List<String> warnings) {
        FlowchartQuestionConfig source = flowchartMapper.selectQuestionConfig(sourceQuestionId);
        if (source == null) {
            warnings.add("原题没有画程基础图或标准答案配置，已创建新题；请补全后再用于课程。");
            return;
        }
        FlowchartQuestionConfig copy = new FlowchartQuestionConfig();
        copy.setQuestionId(targetQuestionId);
        copy.setSchemaVersion(FlowchartDocumentService.SCHEMA_VERSION);
        copy.setStarterJson(documentService.normalizeDocument(source.getStarterJson(), "学生基础图"));
        copy.setAnswerJson(documentService.normalizeDocument(source.getAnswerJson(), "标准答案"));
        copy.setPermissionsJson(sensitiveCopy
                ? documentService.normalizePermissions(source.getPermissionsJson())
                : documentService.normalizePermissions(null));
        String rules;
        if (sensitiveCopy && hasText(source.getRulesJson())) {
            rules = source.getRulesJson();
        } else if (documentService.readDocument(copy.getAnswerJson()).path("nodes").isEmpty()) {
            rules = "[]";
        } else {
            rules = checkService.generateRules(copy.getAnswerJson());
        }
        copy.setRulesJson(rules);
        // 与教师保存配置走同一次零分值结构检查，避免未校验 JSON 直接进入题库。
        checkService.check(copy.getAnswerJson(), copy.getAnswerJson(), copy.getRulesJson(), 100);
        copy.setCreateBy(username);
        copy.setUpdateBy(username);
        flowchartMapper.insertQuestionConfig(copy);
        if (!sensitiveCopy) {
            warnings.add("已复制基础图和标准答案；评分规则已按标准答案重新生成，编辑权限恢复默认。");
        }
    }

    private String normalizeMode(BizQuestion question) {
        if (!"practical".equalsIgnoreCase(question.getQuestionType())) return "";
        return question.getPracticalMode() == null ? "" : question.getPracticalMode().trim().toUpperCase();
    }

    private boolean isPublic(BizQuestion question) {
        return "Y".equalsIgnoreCase(question.getIsPublic()) || "1".equals(question.getIsPublic());
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private String withReferenceSuffix(String value) {
        if (!hasText(value)) return "引用题";
        String text = value.trim();
        return text.endsWith("（引用）") ? text : text + "（引用）";
    }
}
