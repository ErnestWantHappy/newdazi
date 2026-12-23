package com.ruoyi.business.util;

import java.sql.SQLException;

/**
 * 识别“新表尚未迁移”这类可降级错误，避免把表不存在和真实数据库故障混为一谈。
 */
public final class DatabaseErrorUtils
{
    private DatabaseErrorUtils()
    {
    }

    public static boolean isMissingTable(Throwable error)
    {
        Throwable current = error;
        while (current != null)
        {
            if (current instanceof SQLException)
            {
                SQLException sql = (SQLException) current;
                if (sql.getErrorCode() == 1146 || "42S02".equals(sql.getSQLState()))
                {
                    return true;
                }
                String message = sql.getMessage();
                if (message != null && (message.contains("doesn't exist") || message.contains("Unknown table")))
                {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
