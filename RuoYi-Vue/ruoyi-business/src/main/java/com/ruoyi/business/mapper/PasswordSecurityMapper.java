package com.ruoyi.business.mapper;

import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/**
 * 学生密码安全：班级锁、改密审计和疑似批量改密事件。
 * 审计表只保存账号、来源和操作结果，不保存任何密码或密码哈希。
 */
public interface PasswordSecurityMapper
{
    Integer selectClassLocked(@Param("deptId") Long deptId,
                              @Param("entryYear") String entryYear,
                              @Param("classCode") String classCode);

    Map<String, Object> selectClassPolicy(@Param("deptId") Long deptId,
                                          @Param("entryYear") String entryYear,
                                          @Param("classCode") String classCode);

    int upsertClassPolicy(@Param("deptId") Long deptId,
                          @Param("entryYear") String entryYear,
                          @Param("classCode") String classCode,
                          @Param("locked") boolean locked,
                          @Param("updateBy") Long updateBy);

    int countManagedClass(@Param("userId") Long userId,
                          @Param("deptId") Long deptId,
                          @Param("entryYear") String entryYear,
                          @Param("classCode") String classCode);

    List<Map<String, Object>> selectManagedClassPolicies(@Param("userId") Long userId,
                                                         @Param("deptId") Long deptId);

    int insertAudit(Map<String, Object> audit);

    int attachAuditRisk(@Param("auditId") Long auditId, @Param("riskEventId") Long riskEventId);

    List<Map<String, Object>> selectRecentSelfChangeTargets(@Param("deptId") Long deptId,
                                                            @Param("sourceType") String sourceType,
                                                            @Param("sourceKey") String sourceKey,
                                                            @Param("since") Date since);

    Map<String, Object> selectOpenRiskEvent(@Param("deptId") Long deptId,
                                            @Param("sourceType") String sourceType,
                                            @Param("sourceKey") String sourceKey,
                                            @Param("since") Date since);

    int insertRiskEvent(Map<String, Object> event);

    int updateRiskEvent(Map<String, Object> event);

    int insertRiskReadForClasses(@Param("eventId") Long eventId,
                                 @Param("deptId") Long deptId,
                                 @Param("entryYear") String entryYear,
                                 @Param("classCode") String classCode);

    int markRiskRead(@Param("eventId") Long eventId, @Param("userId") Long userId);

    int countRiskRead(@Param("eventId") Long eventId, @Param("userId") Long userId);

    Map<String, Object> selectRiskEvent(@Param("eventId") Long eventId);

    int updateRiskEventStatus(@Param("eventId") Long eventId,
                              @Param("status") String status,
                              @Param("handledBy") Long handledBy,
                              @Param("handledByName") String handledByName,
                              @Param("handleNote") String handleNote);

    List<Map<String, Object>> selectRiskEventsForTeacher(@Param("deptId") Long deptId,
                                                         @Param("userId") Long userId,
                                                         @Param("limit") int limit);

    List<Map<String, Object>> selectRiskEventsForAdmin(@Param("deptId") Long deptId,
                                                       @Param("limit") int limit);

    int countUnreadRiskEvents(@Param("deptId") Long deptId, @Param("userId") Long userId);

    List<Map<String, Object>> selectAuditsForTeacher(@Param("deptId") Long deptId,
                                                     @Param("userId") Long userId,
                                                     @Param("limit") int limit);

    List<Map<String, Object>> selectAuditsForAdmin(@Param("deptId") Long deptId,
                                                   @Param("limit") int limit);

    int countTodayAuditsForTeacher(@Param("deptId") Long deptId, @Param("userId") Long userId);

    int countTodayAuditsForAdmin(@Param("deptId") Long deptId);

    int deleteAuditsBefore(@Param("before") Date before);

    int deleteRiskEventsBefore(@Param("before") Date before);
}
