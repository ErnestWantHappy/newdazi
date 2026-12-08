package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.PasswordSecurityMapper;
import com.ruoyi.common.exception.ServiceException;

/** 行政班改密锁默认关闭；锁开启后学生自助改密必须被拒绝。 */
class PasswordSecurityServiceTest
{
    private PasswordSecurityService service;
    private PasswordSecurityMapper mapper;

    @BeforeEach
    void setUp()
    {
        service = new PasswordSecurityService();
        mapper = org.mockito.Mockito.mock(PasswordSecurityMapper.class);
        ReflectionTestUtils.setField(service, "mapper", mapper);
    }

    @Test
    void missingPolicyMeansUnlocked()
    {
        when(mapper.selectClassLocked(9L, "2024", "1")).thenReturn(null);

        assertFalse(service.isClassLocked(student()));
    }

    @Test
    void lockedClassRejectsSelfChange()
    {
        when(mapper.selectClassLocked(9L, "2024", "1")).thenReturn(1);

        assertTrue(service.isClassLocked(student()));
        assertThrows(ServiceException.class, () -> service.assertSelfChangeAllowed(student()));
    }

    private static BizStudent student()
    {
        BizStudent student = new BizStudent();
        student.setStudentId(1L);
        student.setDeptId(9L);
        student.setEntryYear("2024");
        student.setClassCode("1");
        return student;
    }
}
