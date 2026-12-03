package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.business.domain.FlowchartQuestionConfig;
import com.ruoyi.business.domain.ProgrammingQuestionConfig;
import com.ruoyi.business.domain.ProgrammingTestCase;
import com.ruoyi.business.mapper.BizQuestionMapper;
import com.ruoyi.business.mapper.FlowchartMapper;
import com.ruoyi.business.mapper.ProgrammingJudgeMapper;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QuestionReferenceServiceTest {
    @Mock private BizQuestionMapper questionMapper;
    @Mock private IBizQuestionService questionService;
    @Mock private ProgrammingJudgeMapper programmingMapper;
    @Mock private FlowchartMapper flowchartMapper;
    @Mock private FlowchartDocumentService documentService;
    @Mock private FlowchartStructureCheckService checkService;

    private QuestionReferenceService service;

    @BeforeEach
    void setUp() {
        service = new QuestionReferenceService(questionMapper, questionService, programmingMapper,
                flowchartMapper, documentService, checkService);
    }

    @Test
    void publicPythonQuestionCopiesOnlyPublicCasesAndNoReferenceCode() {
        BizQuestion source = pythonQuestion(11L, 7L, "Y");
        source.setAnalysis("参考解析");
        source.setGrade(6L);
        source.setSemester("上");
        source.setLessonNum(3);
        when(questionMapper.selectBizQuestionByQuestionId(11L)).thenReturn(source);
        when(questionService.insertBizQuestion(any(BizQuestion.class))).thenAnswer(invocation -> {
            BizQuestion copy = invocation.getArgument(0);
            copy.setQuestionId(99L);
            return 1;
        });
        ProgrammingQuestionConfig config = pythonConfig(11L, "循环求和");
        when(programmingMapper.selectConfig(11L)).thenReturn(config);
        when(programmingMapper.selectTestCases(11L)).thenReturn(Arrays.asList(
                testCase("公开样例", "1", 1), testCase("隐藏样例", "0", 2)));

        Map<String, Object> result = service.reference(11L, 8L, "teacherB", false);

        ArgumentCaptor<BizQuestion> question = ArgumentCaptor.forClass(BizQuestion.class);
        verify(questionService).insertBizQuestion(question.capture());
        assertNull(question.getValue().getAnswer());
        // analysis 与参考答案同级保护，他人公开题不复制；PYTHON 题不维护年级/学期/课次。
        assertNull(question.getValue().getAnalysis());
        assertNull(question.getValue().getGrade());
        assertNull(question.getValue().getSemester());
        assertNull(question.getValue().getLessonNum());
        assertEquals("N", question.getValue().getIsPublic());
        assertEquals("PYTHON", question.getValue().getPracticalMode());
        assertEquals("循环求和（引用）", question.getValue().getQuestionContent());
        assertEquals(99L, result.get("questionId"));
        assertEquals("PUBLIC_CONTENT", result.get("copyMode"));
        assertTrue(String.valueOf(result.get("warnings")).contains("隐藏测试点"));

        ArgumentCaptor<ProgrammingQuestionConfig> copiedConfig = ArgumentCaptor.forClass(ProgrammingQuestionConfig.class);
        verify(programmingMapper).upsertConfig(copiedConfig.capture());
        assertEquals("DRAFT", copiedConfig.getValue().getValidationStatus());
        assertNull(copiedConfig.getValue().getExternalId());
        assertEquals(1, copiedConfig.getValue().getContentVersion());

        ArgumentCaptor<ProgrammingTestCase> copiedCase = ArgumentCaptor.forClass(ProgrammingTestCase.class);
        verify(programmingMapper).insertTestCase(copiedCase.capture());
        assertEquals("公开样例", copiedCase.getValue().getCaseName());
        assertEquals("1", copiedCase.getValue().getIsPublic());
        assertEquals(99L, copiedCase.getValue().getQuestionId());
        assertEquals(7L, source.getCreatorId());
        assertEquals(11L, source.getQuestionId());
        verify(questionService, never()).updateBizQuestion(any(BizQuestion.class));
    }

    @Test
    void ownPythonQuestionCopiesReferenceCodeAndAllCases() {
        BizQuestion source = pythonQuestion(12L, 8L, "N");
        source.setAnalysis("自己的解析");
        when(questionMapper.selectBizQuestionByQuestionId(12L)).thenReturn(source);
        when(questionService.insertBizQuestion(any(BizQuestion.class))).thenAnswer(invocation -> {
            invocation.<BizQuestion>getArgument(0).setQuestionId(100L);
            return 1;
        });
        when(programmingMapper.selectConfig(12L)).thenReturn(pythonConfig(12L, "成绩统计"));
        when(programmingMapper.selectTestCases(12L)).thenReturn(Arrays.asList(
                testCase("公开样例", "1", 1), testCase("隐藏样例", "0", 2)));

        Map<String, Object> result = service.reference(12L, 8L, "teacherA", false);

        ArgumentCaptor<BizQuestion> question = ArgumentCaptor.forClass(BizQuestion.class);
        verify(questionService).insertBizQuestion(question.capture());
        assertEquals("print('ok')", question.getValue().getAnswer());
        assertEquals("自己的解析", question.getValue().getAnalysis());
        assertEquals("FULL", result.get("copyMode"));
        ArgumentCaptor<ProgrammingTestCase> copiedCase = ArgumentCaptor.forClass(ProgrammingTestCase.class);
        verify(programmingMapper, org.mockito.Mockito.times(2)).insertTestCase(copiedCase.capture());
        assertEquals("0", copiedCase.getAllValues().get(1).getIsPublic());
    }

    @Test
    void otherTeachersPrivateQuestionIsRejected() {
        when(questionMapper.selectBizQuestionByQuestionId(13L)).thenReturn(pythonQuestion(13L, 7L, "N"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.reference(13L, 8L, "teacherB", false));

        assertTrue(error.getMessage().contains("无权引用"));
        verify(questionService, never()).insertBizQuestion(any(BizQuestion.class));
    }

    @Test
    void nonPythonAndNonFlowchartQuestionIsRejected() {
        BizQuestion source = pythonQuestion(14L, 7L, "Y");
        source.setPracticalMode("FILE");
        when(questionMapper.selectBizQuestionByQuestionId(14L)).thenReturn(source);

        assertThrows(ServiceException.class, () -> service.reference(14L, 8L, "teacherB", false));
        verify(questionService, never()).insertBizQuestion(any(BizQuestion.class));
    }

    @Test
    void publicFlowchartCopiesBaseAndAnswerWithFreshRulesAndPermissions() throws Exception {
        BizQuestion source = pythonQuestion(15L, 7L, "Y");
        source.setPracticalMode("FLOWCHART");
        source.setGrade(5L);
        source.setSemester("下");
        source.setLessonNum(2);
        when(questionMapper.selectBizQuestionByQuestionId(15L)).thenReturn(source);
        when(questionService.insertBizQuestion(any(BizQuestion.class))).thenAnswer(invocation -> {
            invocation.<BizQuestion>getArgument(0).setQuestionId(101L);
            return 1;
        });
        FlowchartQuestionConfig config = new FlowchartQuestionConfig();
        config.setStarterJson("{\"nodes\":[]}");
        config.setAnswerJson("{\"nodes\":[{\"id\":\"n1\"}]}");
        config.setPermissionsJson("{\"allowAddNode\":false}");
        config.setRulesJson("[{\"id\":\"old\"}]");
        when(flowchartMapper.selectQuestionConfig(15L)).thenReturn(config);
        when(documentService.normalizeDocument(config.getStarterJson(), "学生基础图")).thenReturn(config.getStarterJson());
        when(documentService.normalizeDocument(config.getAnswerJson(), "标准答案")).thenReturn(config.getAnswerJson());
        when(documentService.normalizePermissions(null)).thenReturn(FlowchartDocumentService.DEFAULT_PERMISSIONS);
        when(documentService.readDocument(config.getAnswerJson())).thenReturn(new ObjectMapper().readTree(config.getAnswerJson()));
        when(checkService.generateRules(config.getAnswerJson())).thenReturn("[{\"id\":\"new\"}]");

        Map<String, Object> result = service.reference(15L, 8L, "teacherB", false);

        ArgumentCaptor<BizQuestion> question = ArgumentCaptor.forClass(BizQuestion.class);
        verify(questionService).insertBizQuestion(question.capture());
        // 画程题维护年级/学期/课次，引用时保留。
        assertEquals(5L, question.getValue().getGrade());
        assertEquals("下", question.getValue().getSemester());
        assertEquals(2, question.getValue().getLessonNum());
        ArgumentCaptor<FlowchartQuestionConfig> copied = ArgumentCaptor.forClass(FlowchartQuestionConfig.class);
        verify(flowchartMapper).insertQuestionConfig(copied.capture());
        assertEquals(101L, copied.getValue().getQuestionId());
        assertEquals(config.getStarterJson(), copied.getValue().getStarterJson());
        assertEquals(config.getAnswerJson(), copied.getValue().getAnswerJson());
        assertEquals(FlowchartDocumentService.DEFAULT_PERMISSIONS, copied.getValue().getPermissionsJson());
        assertEquals("[{\"id\":\"new\"}]", copied.getValue().getRulesJson());
        assertEquals("PUBLIC_CONTENT", result.get("copyMode"));
        verify(checkService).check(eq(config.getAnswerJson()), eq(config.getAnswerJson()), eq("[{\"id\":\"new\"}]"), eq(100));
        assertFalse(String.valueOf(result.get("warnings")).isEmpty());
    }

    @Test
    void configWriteFailureLeavesTransactionToRollback() {
        BizQuestion source = pythonQuestion(16L, 8L, "N");
        when(questionMapper.selectBizQuestionByQuestionId(16L)).thenReturn(source);
        when(questionService.insertBizQuestion(any(BizQuestion.class))).thenAnswer(invocation -> {
            invocation.<BizQuestion>getArgument(0).setQuestionId(102L);
            return 1;
        });
        when(programmingMapper.selectConfig(16L)).thenReturn(pythonConfig(16L, "统计"));
        when(programmingMapper.selectTestCases(16L)).thenReturn(Arrays.asList(testCase("公开样例", "1", 1)));
        org.mockito.Mockito.doThrow(new ServiceException("写测试点失败"))
                .when(programmingMapper).insertTestCase(any(ProgrammingTestCase.class));

        assertThrows(ServiceException.class, () -> service.reference(16L, 8L, "teacherA", false));
    }

    private BizQuestion pythonQuestion(Long questionId, Long creatorId, String isPublic) {
        BizQuestion question = new BizQuestion();
        question.setQuestionId(questionId);
        question.setCreatorId(creatorId);
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        question.setQuestionContent("循环求和");
        question.setIsPublic(isPublic);
        question.setAnswer("print('ok')");
        return question;
    }

    private ProgrammingQuestionConfig pythonConfig(Long questionId, String title) {
        ProgrammingQuestionConfig config = new ProgrammingQuestionConfig();
        config.setQuestionId(questionId);
        config.setTitle(title);
        config.setExternalId("PY001");
        config.setValidationStatus("VALID");
        config.setContentVersion(3);
        return config;
    }

    private ProgrammingTestCase testCase(String name, String isPublic, int order) {
        ProgrammingTestCase testCase = new ProgrammingTestCase();
        testCase.setCaseName(name);
        testCase.setInputText("1 2");
        testCase.setExpectedOutput("3");
        testCase.setIsPublic(isPublic);
        testCase.setScoreWeight(50D);
        testCase.setOrderNum(order);
        return testCase;
    }
}
