package com.ruoyi.business.mapper;

import java.util.Map;
import org.apache.ibatis.annotations.Param;

/**
 * 受保护资源引用查询。
 *
 * <p>文件路径本身不是权限凭证，统一从业务数据反查资源归属。</p>
 */
public interface ResourceAccessMapper
{
    Long selectAnswerIdByAnswerText(@Param("resource") String resource);

    Long selectAnswerIdByPreviewPath(@Param("resource") String resource);

    Long selectAttachmentAnswerIdByResourcePath(@Param("resource") String resource);

    Long selectAttachmentAnswerIdByPreviewPath(@Param("resource") String resource);

    Long selectStudentAnswerIdByResourceJson(@Param("resource") String resource);

    Long selectStudentAnswerIdByAttachmentAndResourceJson(@Param("attachmentId") Long attachmentId,
                                                          @Param("resource") String resource);

    Long selectCountyAnswerIdByResource(@Param("resource") String resource);

    Long selectQuestionIdByResource(@Param("resource") String resource);

    Long selectReferenceQuestionIdByResource(@Param("resource") String resource);

    Map<String, Object> selectExemptionAttachmentOwner(@Param("resource") String resource);

    /**
     * 未落业务表的通用上传：按路径反查题目归属，用于收紧教师草稿文件的读取范围。
     */
    Map<String, Object> selectQuestionOwnerByResource(@Param("resource") String resource);

    int countCurrentLessonQuestionForStudent(@Param("studentId") Long studentId,
                                             @Param("questionId") Long questionId);

    int countCountyQuestionResource(@Param("resource") String resource);

    int countCountyQuestionResourceForStudent(@Param("resource") String resource,
                                              @Param("studentId") Long studentId);

    int countCountyQuestionResourceForGrader(@Param("resource") String resource,
                                             @Param("graderId") Long graderId);

    int countCountyAnswerForActiveGrader(@Param("answerId") Long answerId,
                                         @Param("graderId") Long graderId);
}
