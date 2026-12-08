package com.ruoyi.business.domain.dto;

/**
 * 课堂打字实时榜条目。实时进度标记 finalResult=false，正式交卷后同一学生改为正式成绩。
 */
public class TypingRankEntry
{
    private Long studentId;
    private String studentName;
    private String studentNo;
    private Integer score;
    private Integer typingSpeed;
    private Double accuracyRate;
    private Double completionRate;
    private Boolean finalResult;
    private Long updatedAt;
    private Integer rank;
    private Boolean self;

    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }
    public Integer getTypingSpeed() { return typingSpeed; }
    public void setTypingSpeed(Integer typingSpeed) { this.typingSpeed = typingSpeed; }
    public Double getAccuracyRate() { return accuracyRate; }
    public void setAccuracyRate(Double accuracyRate) { this.accuracyRate = accuracyRate; }
    public Double getCompletionRate() { return completionRate; }
    public void setCompletionRate(Double completionRate) { this.completionRate = completionRate; }
    public Boolean getFinalResult() { return finalResult; }
    public void setFinalResult(Boolean finalResult) { this.finalResult = finalResult; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
    public Integer getRank() { return rank; }
    public void setRank(Integer rank) { this.rank = rank; }
    public Boolean getSelf() { return self; }
    public void setSelf(Boolean self) { this.self = self; }
}
