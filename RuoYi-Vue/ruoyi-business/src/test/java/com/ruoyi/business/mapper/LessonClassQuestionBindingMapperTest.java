package com.ruoyi.business.mapper;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import com.ruoyi.business.domain.BizLesson;
import com.ruoyi.business.domain.BizLessonQuestion;
import com.ruoyi.business.domain.BizQuestion;

class LessonClassQuestionBindingMapperTest
{
    @Test
    void bindingRelatedMapperXmlLoads() throws Exception
    {
        Configuration configuration = new Configuration();
        configuration.getTypeAliasRegistry().registerAlias("BizLesson", BizLesson.class);
        configuration.getTypeAliasRegistry().registerAlias("BizLessonQuestion", BizLessonQuestion.class);
        configuration.getTypeAliasRegistry().registerAlias("BizQuestion", BizQuestion.class);
        List<String> resources = Arrays.asList(
                "mapper/business/BizLessonClassQuestionMapper.xml",
                "mapper/business/BizLessonQuestionMapper.xml",
                "mapper/business/BizStudentAnswerMapper.xml",
                "mapper/business/BizLessonMapper.xml",
                "mapper/business/PracticalGradingDeadlineMapper.xml",
                "mapper/business/ClassGroupingMapper.xml",
                "mapper/business/BizStudentTaskStateMapper.xml",
                "mapper/business/TheoryRedoMapper.xml",
                "mapper/business/BizQuestionMapper.xml",
                "mapper/business/ProgrammingJudgeMapper.xml",
                "mapper/business/FlowchartMapper.xml",
                "mapper/business/ResourceAccessMapper.xml",
                "mapper/business/TeachingSupervisionMapper.xml",
                "mapper/business/LoginPreviewMapper.xml"
        );
        for (String resource : resources)
        {
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
            {
                assertNotNull(input, "缺少 Mapper：" + resource);
                new XMLMapperBuilder(input, configuration, resource,
                        configuration.getSqlFragments()).parse();
            }
        }

        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.BizLessonClassQuestionMapper.lockLesson"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.BizLessonClassQuestionMapper.lockCurrentAssignment"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.BizLessonClassQuestionMapper.countBindingsByQuestionIds"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.BizLessonQuestionMapper.selectDetailsByLessonAndClass"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.ClassGroupingMapper.selectDesktopAnswerOverview"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.BizStudentTaskStateMapper.selectClassSummary"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.TheoryRedoMapper.classStatus"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.BizLessonClassQuestionMapper.countLockedByClass"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.FlowchartMapper.countQuestionDependencies"));
        assertTrue(configuration.hasStatement(
                "com.ruoyi.business.mapper.ResourceAccessMapper.countCurrentLessonQuestionForStudent"));
    }
}
