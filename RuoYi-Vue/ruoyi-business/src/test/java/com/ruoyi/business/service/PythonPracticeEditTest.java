package com.ruoyi.business.service;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.*;
import com.ruoyi.business.mapper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PythonPracticeEditTest {
    @Test
    void appendUsesMaximumAndReusesSnapshotWithoutDeletingHistory() {
        PythonPracticeMapper mapper = mock(PythonPracticeMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        ProgrammingJudgeMapper judge = mock(ProgrammingJudgeMapper.class);
        PythonPracticeService service = new PythonPracticeService();
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "questionMapper", questions);
        ReflectionTestUtils.setField(service, "judgeMapper", judge);
        ReflectionTestUtils.setField(service, "dataLabMapper", mock(DataLabMapper.class));
        BizQuestion question = new BizQuestion();
        question.setQuestionType("practical"); question.setPracticalMode("PYTHON");
        question.setIsPublic("Y");
        when(questions.selectQuestionForUpdate(9L)).thenReturn(question);
        ProgrammingQuestionConfig config = new ProgrammingQuestionConfig();
        config.setValidationStatus("VALID");
        when(judge.selectConfig(9L)).thenReturn(config);
        ProgrammingTestCase visible = new ProgrammingTestCase(), hidden = new ProgrammingTestCase();
        visible.setIsPublic("1"); hidden.setIsPublic("0");
        when(judge.selectTestCases(9L)).thenReturn(Arrays.asList(visible, hidden));
        when(mapper.selectReusableSnapshot(2L, 9L)).thenReturn(80L);
        when(mapper.selectMaxPlanQuestionSort(2L)).thenReturn(7);
        Map<?, ?> result = ReflectionTestUtils.invokeMethod(service, "addQuestionToVersion", 2L, 9L, null, null, "test");
        assertEquals(80L, result.get("snapshotId"));
        verify(mapper).insertPlanQuestion(argThat(row -> Integer.valueOf(8).equals(row.get("sortNo")) && Long.valueOf(80).equals(row.get("snapshotId"))));
        verify(mapper, never()).insertSnapshot(anyMap());
        verify(mapper, never()).insertSnapshotCase(anyMap());
        verify(mapper).updateSnapshot(argThat(row -> Long.valueOf(80).equals(row.get("snapshotId"))));
        verify(mapper, times(2)).upsertSnapshotCase(argThat(row -> Long.valueOf(80).equals(row.get("snapshotId"))));
        verify(mapper).deleteExcessSnapshotCases(80L, 2);
        when(mapper.countPlanQuestionBySort(2L, 3)).thenReturn(1);
        assertEquals(Integer.valueOf(8), ReflectionTestUtils.invokeMethod(service, "resolveSortNo", 2L, 3));
    }

    @Test
    void syncQuestionSnapshotsRefreshesAllLinkedPlanSnapshotsInPlace() {
        PythonPracticeMapper mapper = mock(PythonPracticeMapper.class);
        BizQuestionMapper questions = mock(BizQuestionMapper.class);
        ProgrammingJudgeMapper judge = mock(ProgrammingJudgeMapper.class);
        PythonPracticeService service = new PythonPracticeService();
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "questionMapper", questions);
        ReflectionTestUtils.setField(service, "judgeMapper", judge);

        BizQuestion question = new BizQuestion();
        question.setQuestionId(99L);
        question.setQuestionType("practical");
        question.setPracticalMode("PYTHON");
        question.setQuestionContent("更新后的题目描述");
        question.setDifficulty("MEDIUM");
        when(questions.selectBizQuestionByQuestionId(99L)).thenReturn(question);

        ProgrammingQuestionConfig config = new ProgrammingQuestionConfig();
        config.setTitle("更新后的新标题");
        config.setKnowledgePoints("循环结构");
        config.setNoInput("0");
        config.setInputDescription("一行一个整数");
        config.setOutputDescription("输出平方");
        config.setTimeLimitSeconds(2.0);
        config.setMemoryLimitKb(131072);
        config.setUpdateBy("teacher1");
        when(judge.selectConfig(99L)).thenReturn(config);

        ProgrammingTestCase c1 = new ProgrammingTestCase();
        c1.setCaseName("公开点1"); c1.setInputText("3"); c1.setExpectedOutput("9"); c1.setIsPublic("1"); c1.setScoreWeight(50D);
        ProgrammingTestCase c2 = new ProgrammingTestCase();
        c2.setCaseName("隐藏点1"); c2.setInputText("5"); c2.setExpectedOutput("25"); c2.setIsPublic("0"); c2.setScoreWeight(50D);
        when(judge.selectTestCases(99L)).thenReturn(Arrays.asList(c1, c2));
        when(mapper.selectPythonSnapshotIdsByQuestion(99L)).thenReturn(Arrays.asList(101L, 202L));

        int synced = service.syncQuestionSnapshots(99L);
        assertEquals(2, synced);
        verify(mapper).updateSnapshot(argThat(row ->
            Long.valueOf(101L).equals(row.get("snapshotId"))
            && "更新后的新标题".equals(row.get("questionTitle"))
            && "更新后的题目描述".equals(row.get("questionContent"))
        ));
        verify(mapper).updateSnapshot(argThat(row ->
            Long.valueOf(202L).equals(row.get("snapshotId"))
            && "更新后的新标题".equals(row.get("questionTitle"))
        ));
        verify(mapper, times(4)).upsertSnapshotCase(anyMap());
        verify(mapper).deleteExcessSnapshotCases(101L, 2);
        verify(mapper).deleteExcessSnapshotCases(202L, 2);
    }

    @Test
    void draftAndPublishedEditsAcquireParentLockBeforeVersionReads() {
        PythonPracticeMapper mapper = mock(PythonPracticeMapper.class);
        PythonPracticeService service = new PythonPracticeService();
        ReflectionTestUtils.setField(service, "mapper", mapper);
        Map<String, Object> version = new HashMap<>();
        version.put("plan_id", 1L); version.put("dept_id", 10L); version.put("version_status", "DRAFT");
        when(mapper.selectPlanByVersion(2L)).thenReturn(version);
        assertEquals(Long.valueOf(2), ReflectionTestUtils.invokeMethod(service, "ensureEditableVersion", 2L, 20L, "test", 10L));
        org.mockito.InOrder order = inOrder(mapper);
        order.verify(mapper).lockPlanByVersion(2L);
        order.verify(mapper).selectPlanByVersion(2L);
        version.put("version_status", "PUBLISHED");
        Map<String, Object> draft = new HashMap<>(); draft.put("plan_version_id", 3L);
        when(mapper.selectLatestDraftVersion(1L)).thenReturn(draft);
        assertEquals(Long.valueOf(3), ReflectionTestUtils.invokeMethod(service, "ensureEditableVersion", 2L, 20L, "test", 10L));
        verify(mapper, never()).insertPlanVersion(anyMap());
    }
}
