package com.ruoyi.business.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.business.domain.BizLessonClassQuestion;

/**
 * 班级题目版本绑定数据访问。
 */
public interface BizLessonClassQuestionMapper
{
    Long lockLesson(@Param("lessonId") Long lessonId);

    Long lockCurrentAssignment(@Param("lessonId") Long lessonId,
                               @Param("deptId") Long deptId,
                               @Param("entryYear") String entryYear,
                               @Param("classCode") String classCode);

    List<BizLessonClassQuestion> selectByClass(@Param("lessonId") Long lessonId,
                                                @Param("deptId") Long deptId,
                                                @Param("entryYear") String entryYear,
                                                @Param("classCode") String classCode);

    List<Map<String, Object>> selectClassScopes(@Param("lessonId") Long lessonId,
                                                 @Param("deptId") Long deptId,
                                                 @Param("entryYear") String entryYear);

    int countClassEvidence(@Param("lessonId") Long lessonId,
                           @Param("deptId") Long deptId,
                           @Param("entryYear") String entryYear,
                           @Param("classCode") String classCode);

    int countLockedByClass(@Param("lessonId") Long lessonId,
                           @Param("deptId") Long deptId,
                           @Param("entryYear") String entryYear,
                           @Param("classCode") String classCode);

    int countBindingsByQuestionIds(@Param("questionIds") List<Long> questionIds);

    int batchInsertIgnore(@Param("rows") List<BizLessonClassQuestion> rows);

    int deleteByClass(@Param("lessonId") Long lessonId,
                      @Param("deptId") Long deptId,
                      @Param("entryYear") String entryYear,
                      @Param("classCode") String classCode);

    int lockByClass(@Param("lessonId") Long lessonId,
                    @Param("deptId") Long deptId,
                    @Param("entryYear") String entryYear,
                    @Param("classCode") String classCode);

    int updateQuestionMeta(@Param("lessonId") Long lessonId,
                           @Param("deptId") Long deptId,
                           @Param("entryYear") String entryYear,
                           @Param("classCode") String classCode,
                           @Param("questionId") Long questionId,
                           @Param("questionScore") Long questionScore,
                           @Param("orderNum") Long orderNum,
                           @Param("typingDurationOverride") Integer typingDurationOverride);

    int deleteByLessonId(@Param("lessonId") Long lessonId);

    int deleteMigrationByLessonId(@Param("lessonId") Long lessonId);
}
