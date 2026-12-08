package com.ruoyi.business.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 学生答题记录实体
 * 
 * @author zdx
 * @date 2025-12-30
 */
public class BizStudentAnswer extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 记录ID */
    private Long answerId;

    /** 学生ID */
    private Long studentId;

    /** 课程ID */
    private Long lessonId;

    /** 题目ID */
    private Long questionId;

    /** 学生答案 */
    private String studentAnswer;

    /** 是否正确 */
    private Boolean isCorrect;

    /** 得分 */
    private Integer score;

    /** 答题时间(秒) */
    private Integer answerTime;

    /** 提交时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date submitTime;

    /** 打字速度(字符/分钟) */
    private Integer typingSpeed;

    /** 正确率(%) */
    private Double accuracyRate;

    /** 完成率(%) */
    private Double completionRate;

    /** 预览状态：pending/converting/success/failed */
    private String previewStatus;

    /** 预览文件路径 (PDF) */
    private String previewPath;

    /** 预览重试次数 */
    private Integer previewRetryCount;

    /** 最近一次预览重试时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date previewLastRetryTime;

    /** 预览失败原因 */
    private String previewErrorMessage;

    /** 操作题逻辑作品ID；非操作题为空 */
    private Long practicalArtifactId;

    /** 操作题当前提交版本ID；非操作题或历史未回填时为空 */
    private Long practicalVersionId;

    // --- 非数据库字段，用于查询展示 ---
    private String studentName;
    private String studentNo;
    private String classCode;

    /** 重交保留历史最高分标记；非数据库字段，打字题与课程编程题提交时置 true */
    private Boolean keepBestScore;

    /** 理论题终态提交标记；非数据库字段，防止重复请求覆盖已判分答案。 */
    private Boolean terminalSubmission;

    /** 页面读取的理论轮次，用于拒绝重做前的过期交卷；不写入答案表。 */
    private Long theoryRevision;
    private Long typingRevision;
    private Boolean typingSubmission;
    /** 打字历史记录用；非数据库字段，不参与答案表写入。 */
    private String typingContentHash;
    private Integer typingHistoryAttemptCount;
    private Integer typingHistoryBestSpeed;
    private Integer typingCompletedCount;
    private Integer typingCorrectCount;
    public Long getTypingRevision() { return typingRevision; }
    public void setTypingRevision(Long value) { typingRevision = value; }
    public Boolean getTypingSubmission() { return typingSubmission; }
    public void setTypingSubmission(Boolean value) { typingSubmission = value; }
    public String getTypingContentHash() { return typingContentHash; }
    public void setTypingContentHash(String value) { typingContentHash = value; }
    public Integer getTypingHistoryAttemptCount() { return typingHistoryAttemptCount; }
    public void setTypingHistoryAttemptCount(Integer value) { typingHistoryAttemptCount = value; }
    public Integer getTypingHistoryBestSpeed() { return typingHistoryBestSpeed; }
    public void setTypingHistoryBestSpeed(Integer value) { typingHistoryBestSpeed = value; }
    public Integer getTypingCompletedCount() { return typingCompletedCount; }
    public void setTypingCompletedCount(Integer value) { typingCompletedCount = value; }
    public Integer getTypingCorrectCount() { return typingCorrectCount; }
    public void setTypingCorrectCount(Integer value) { typingCorrectCount = value; }
    public Long getTheoryRevision() { return theoryRevision; }
    public void setTheoryRevision(Long value) { theoryRevision = value; }

    // Getters and Setters
    public Long getAnswerId() { return answerId; }
    public void setAnswerId(Long answerId) { this.answerId = answerId; }

    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }

    public Long getLessonId() { return lessonId; }
    public void setLessonId(Long lessonId) { this.lessonId = lessonId; }

    public Long getQuestionId() { return questionId; }
    public void setQuestionId(Long questionId) { this.questionId = questionId; }

    public String getStudentAnswer() { return studentAnswer; }
    public void setStudentAnswer(String studentAnswer) { this.studentAnswer = studentAnswer; }

    public Boolean getIsCorrect() { return isCorrect; }
    public void setIsCorrect(Boolean isCorrect) { this.isCorrect = isCorrect; }

    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }

    public Integer getAnswerTime() { return answerTime; }
    public void setAnswerTime(Integer answerTime) { this.answerTime = answerTime; }

    public Date getSubmitTime() { return submitTime; }
    public void setSubmitTime(Date submitTime) { this.submitTime = submitTime; }

    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }

    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }

    public String getClassCode() { return classCode; }
    public void setClassCode(String classCode) { this.classCode = classCode; }

    public Integer getTypingSpeed() { return typingSpeed; }
    public void setTypingSpeed(Integer typingSpeed) { this.typingSpeed = typingSpeed; }

    public Double getAccuracyRate() { return accuracyRate; }
    public void setAccuracyRate(Double accuracyRate) { this.accuracyRate = accuracyRate; }

    public Double getCompletionRate() { return completionRate; }
    public void setCompletionRate(Double completionRate) { this.completionRate = completionRate; }

    public String getPreviewStatus() { return previewStatus; }
    public void setPreviewStatus(String previewStatus) { this.previewStatus = previewStatus; }

    public String getPreviewPath() { return previewPath; }
    public void setPreviewPath(String previewPath) { this.previewPath = previewPath; }

    public Integer getPreviewRetryCount() { return previewRetryCount; }
    public void setPreviewRetryCount(Integer previewRetryCount) { this.previewRetryCount = previewRetryCount; }

    public Date getPreviewLastRetryTime() { return previewLastRetryTime; }
    public void setPreviewLastRetryTime(Date previewLastRetryTime) { this.previewLastRetryTime = previewLastRetryTime; }

    public String getPreviewErrorMessage() { return previewErrorMessage; }
    public void setPreviewErrorMessage(String previewErrorMessage) { this.previewErrorMessage = previewErrorMessage; }

    public Long getPracticalArtifactId() { return practicalArtifactId; }
    public void setPracticalArtifactId(Long practicalArtifactId) { this.practicalArtifactId = practicalArtifactId; }


    public Boolean getKeepBestScore() { return keepBestScore; }
    public void setKeepBestScore(Boolean keepBestScore) { this.keepBestScore = keepBestScore; }
    public Boolean getTerminalSubmission() { return terminalSubmission; }
    public void setTerminalSubmission(Boolean terminalSubmission) { this.terminalSubmission = terminalSubmission; }
    public Long getPracticalVersionId() { return practicalVersionId; }
    public void setPracticalVersionId(Long practicalVersionId) { this.practicalVersionId = practicalVersionId; }
}
