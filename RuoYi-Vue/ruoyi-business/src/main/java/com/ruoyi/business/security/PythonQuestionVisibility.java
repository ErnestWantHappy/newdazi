package com.ruoyi.business.security;

import com.ruoyi.business.domain.BizQuestion;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import java.util.Locale;

/** 仅控制教师题库共享，不影响学生按课程和题单读取已投放内容。 */
public final class PythonQuestionVisibility {
    private PythonQuestionVisibility() {}

    public static String normalize(String value) {
        String v = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        switch (v) {
            case "": case "Y": case "1": case "TRUE": case "是": case "公开": case "公共":
                return "Y";
            case "N": case "0": case "FALSE": case "否": case "隐藏": case "私有": case "仅自己": case "不公开":
                return "N";
            default:
                throw new ServiceException("是否公开请填写“是”或“否”");
        }
    }

    public static void checkCurrentSelection(BizQuestion question) {
        if (isPrivatePython(question)) checkSelection(question, SecurityUtils.getUserId());
    }

    private static boolean isPrivatePython(BizQuestion question) {
        return question != null && "PYTHON".equalsIgnoreCase(question.getPracticalMode())
                && !"Y".equalsIgnoreCase(question.getIsPublic()) && !"1".equals(question.getIsPublic());
    }

    public static void checkSelection(BizQuestion question, Long userId) {
        if (!isPrivatePython(question)) return;
        if (userId != null && (userId.equals(question.getCreatorId()) || SecurityUtils.isAdmin(userId))) return;
        throw new ServiceException("无权选用他人未公开的 Python 题", 403);
    }
}
