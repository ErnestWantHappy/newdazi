package com.ruoyi.business.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/** 本节机位保护、临时凭证和相同文件提示的数据访问。 */
public interface ClassroomSecurityMapper
{
    Map<String, Object> selectGuard(@Param("lessonId") Long lessonId,
                                    @Param("deptId") Long deptId,
                                    @Param("entryYear") String entryYear,
                                    @Param("classCode") String classCode);

    Map<String, Object> selectGuardForUpdate(@Param("lessonId") Long lessonId,
                                             @Param("deptId") Long deptId,
                                             @Param("entryYear") String entryYear,
                                             @Param("classCode") String classCode);

    int confirmGuard(@Param("lessonId") Long lessonId,
                     @Param("deptId") Long deptId,
                     @Param("entryYear") String entryYear,
                     @Param("classCode") String classCode,
                     @Param("roomName") String roomName,
                     @Param("teacherId") Long teacherId);

    int updateGuardEnabled(@Param("lessonId") Long lessonId,
                           @Param("deptId") Long deptId,
                           @Param("entryYear") String entryYear,
                           @Param("classCode") String classCode,
                           @Param("enabled") int enabled,
                           @Param("teacherId") Long teacherId);

    int deleteAuthorizations(@Param("lessonId") Long lessonId,
                             @Param("deptId") Long deptId,
                             @Param("entryYear") String entryYear,
                             @Param("classCode") String classCode);

    int insertAuthorization(@Param("lessonId") Long lessonId,
                            @Param("deptId") Long deptId,
                            @Param("entryYear") String entryYear,
                            @Param("classCode") String classCode,
                            @Param("studentId") Long studentId,
                            @Param("deviceId") String deviceId,
                            @Param("roomName") String roomName,
                            @Param("seatName") String seatName,
                            @Param("localIp") String localIp,
                            @Param("teacherId") Long teacherId);

    int updateAuthorizationDevice(@Param("lessonId") Long lessonId,
                                  @Param("deptId") Long deptId,
                                  @Param("entryYear") String entryYear,
                                  @Param("classCode") String classCode,
                                  @Param("studentId") Long studentId,
                                  @Param("deviceId") String deviceId,
                                  @Param("roomName") String roomName,
                                  @Param("seatName") String seatName,
                                  @Param("localIp") String localIp,
                                  @Param("teacherId") Long teacherId);

    List<Map<String, Object>> selectAuthorizations(@Param("lessonId") Long lessonId,
                                                   @Param("deptId") Long deptId,
                                                   @Param("entryYear") String entryYear,
                                                   @Param("classCode") String classCode);

    Map<String, Object> selectAuthorization(@Param("lessonId") Long lessonId,
                                            @Param("deptId") Long deptId,
                                            @Param("entryYear") String entryYear,
                                            @Param("classCode") String classCode,
                                            @Param("studentId") Long studentId);

    Map<String, Object> selectAuthorizationByDevice(@Param("lessonId") Long lessonId,
                                                    @Param("deptId") Long deptId,
                                                    @Param("entryYear") String entryYear,
                                                    @Param("classCode") String classCode,
                                                    @Param("deviceId") String deviceId);

    List<Map<String, Object>> selectAuthorizationsByLocalIp(@Param("lessonId") Long lessonId,
                                                           @Param("deptId") Long deptId,
                                                           @Param("entryYear") String entryYear,
                                                           @Param("classCode") String classCode,
                                                           @Param("localIp") String localIp);

    int cancelPendingRequests(@Param("lessonId") Long lessonId,
                              @Param("deptId") Long deptId,
                              @Param("entryYear") String entryYear,
                              @Param("classCode") String classCode,
                              @Param("studentId") Long studentId,
                              @Param("teacherId") Long teacherId,
                              @Param("note") String note);

    int cancelAllPendingRequests(@Param("lessonId") Long lessonId,
                                 @Param("deptId") Long deptId,
                                 @Param("entryYear") String entryYear,
                                 @Param("classCode") String classCode,
                                 @Param("teacherId") Long teacherId,
                                 @Param("note") String note);

    int insertRequest(@Param("lessonId") Long lessonId,
                      @Param("deptId") Long deptId,
                      @Param("entryYear") String entryYear,
                      @Param("classCode") String classCode,
                      @Param("studentId") Long studentId,
                      @Param("deviceId") String deviceId,
                      @Param("roomName") String roomName,
                      @Param("seatName") String seatName,
                      @Param("localIp") String localIp,
                      @Param("reason") String reason);

    Map<String, Object> selectLatestPendingRequest(@Param("lessonId") Long lessonId,
                                                   @Param("deptId") Long deptId,
                                                   @Param("entryYear") String entryYear,
                                                   @Param("classCode") String classCode,
                                                   @Param("studentId") Long studentId);

    List<Map<String, Object>> selectRequests(@Param("lessonId") Long lessonId,
                                             @Param("deptId") Long deptId,
                                             @Param("entryYear") String entryYear,
                                             @Param("classCode") String classCode);

    Map<String, Object> selectRequest(@Param("requestId") Long requestId);

    Map<String, Object> selectRequestForUpdate(@Param("requestId") Long requestId);

    int resolveRequest(@Param("requestId") Long requestId,
                       @Param("status") String status,
                       @Param("teacherId") Long teacherId,
                       @Param("note") String note);

    int insertAccessLog(@Param("lessonId") Long lessonId,
                        @Param("deptId") Long deptId,
                        @Param("entryYear") String entryYear,
                        @Param("classCode") String classCode,
                        @Param("studentId") Long studentId,
                        @Param("deviceId") String deviceId,
                        @Param("roomName") String roomName,
                        @Param("seatName") String seatName,
                        @Param("localIp") String localIp,
                        @Param("action") String action,
                        @Param("resourceHint") String resourceHint,
                        @Param("allowed") int allowed,
                        @Param("reason") String reason);

    List<Map<String, Object>> selectAccessLogs(@Param("lessonId") Long lessonId,
                                               @Param("deptId") Long deptId,
                                               @Param("entryYear") String entryYear,
                                               @Param("classCode") String classCode);

    List<String> selectAcknowledgedDuplicateShas(@Param("deptId") Long deptId,
                                                 @Param("entryYear") String entryYear,
                                                 @Param("classCode") String classCode,
                                                 @Param("lessonId") Long lessonId,
                                                 @Param("questionId") Long questionId);

    int upsertDuplicateAck(@Param("deptId") Long deptId,
                           @Param("entryYear") String entryYear,
                           @Param("classCode") String classCode,
                           @Param("lessonId") Long lessonId,
                           @Param("questionId") Long questionId,
                           @Param("sha256") String sha256,
                           @Param("teacherId") Long teacherId);
}
