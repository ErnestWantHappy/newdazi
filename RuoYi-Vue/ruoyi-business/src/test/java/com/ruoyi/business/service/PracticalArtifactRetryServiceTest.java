package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import com.ruoyi.business.domain.PracticalAttachment;
import com.ruoyi.business.domain.vo.PracticalSubmissionVo;
import com.ruoyi.business.mapper.PracticalArtifactMapper;
import com.ruoyi.business.utils.FileConversionUtils;

@ExtendWith(MockitoExtension.class)
class PracticalArtifactRetryServiceTest
{
    @Mock private PracticalArtifactMapper artifactMapper;
    @Mock private PracticalAttachmentConversionService conversionService;

    private PracticalArtifactService service;

    @BeforeEach
    void setUp()
    {
        service = new PracticalArtifactService();
        ReflectionTestUtils.setField(service, "artifactMapper", artifactMapper);
        ReflectionTestUtils.setField(service, "conversionService", conversionService);
    }

    @Test
    void officeRecoveryRetriesRecoverableAttachmentsWithAtomicClaim()
    {
        PracticalAttachment first = attachment(11L);
        PracticalAttachment second = attachment(12L);
        when(artifactMapper.selectRecoverableAttachments(any(Date.class), any(Date.class), eq(3)))
                .thenReturn(Arrays.asList(first, second));
        when(conversionService.retry(11L)).thenReturn(true);
        when(conversionService.retry(12L)).thenReturn(false);

        Map<String, Object> result = service.retryAttachmentsAfterOfficeRecovered();

        assertEquals(2, result.get("matchedCount"));
        assertEquals(1, result.get("triggeredCount"));
        assertEquals(1, result.get("skippedCount"));
        verify(conversionService).retry(11L);
        verify(conversionService).retry(12L);
    }

    @Test
    void shouldRetryExhaustedAndStuckPendingAttachmentsWhileProtectingActiveAndUnconvertible()
    {
        Date now = new Date();
        Date elevenMinutesAgo = new Date(System.currentTimeMillis() - 11L * 60L * 1000L);
        PracticalAttachment failed = attachment(1L, "failed", now, 0);
        PracticalAttachment staleConverting = attachment(2L, "converting", elevenMinutesAgo, 1);
        PracticalAttachment exhaustedFailed = attachment(4L, "failed", now, 3);
        PracticalAttachment stuckPending = attachment(5L, "pending", elevenMinutesAgo, 3);
        PracticalAttachment officePreviewPendingStuck = attachment(6L, "success", elevenMinutesAgo, 3);
        officePreviewPendingStuck.setFileKind("OFFICE");
        officePreviewPendingStuck.setPreviewStatus("pending");
        officePreviewPendingStuck.setPreviewLastRetryTime(elevenMinutesAgo);

        PracticalAttachment active = attachment(3L, "converting", now, 0);
        PracticalAttachment unconvertible = attachment(7L, "failed", now, 3);
        unconvertible.setPreviewErrorMessage(FileConversionUtils.UNCONVERTIBLE_MESSAGE);

        PracticalSubmissionVo submission = new PracticalSubmissionVo();
        submission.setAttachments(Arrays.asList(
                failed, staleConverting, active, exhaustedFailed, stuckPending,
                officePreviewPendingStuck, unconvertible));
        when(conversionService.retry(1L, true, false)).thenReturn(true);
        when(conversionService.retry(2L, true, false)).thenReturn(true);
        when(conversionService.retry(4L, true, false)).thenReturn(true);
        when(conversionService.retry(5L, true, false)).thenReturn(true);
        when(conversionService.retry(6L, true, false)).thenReturn(true);

        Map<String, Object> summary = service.retryFailedAttachmentsSummary(Collections.singletonList(submission));
        assertEquals(5, summary.get("matchedCount"));
        assertEquals(5, summary.get("triggeredCount"));
        assertEquals(0, summary.get("skippedCount"));
        assertEquals(1, summary.get("skippedUnconvertibleCount"));

        verify(conversionService).retry(1L, true, false);
        verify(conversionService).retry(2L, true, false);
        verify(conversionService).retry(4L, true, false);
        verify(conversionService).retry(5L, true, false);
        verify(conversionService).retry(6L, true, false);
        verify(conversionService, never()).retry(eq(3L), eq(true), eq(false));
        verify(conversionService, never()).retry(eq(7L), eq(true), eq(false));
    }

    @Test
    void scheduledRecoveryRequeuesPendingAttachment() {
        PracticalAttachment pending = attachment(13L, "pending", new Date(0L), 0);
        when(artifactMapper.selectRecoverableAttachments(any(Date.class), any(Date.class), eq(3)))
                .thenReturn(Collections.singletonList(pending));
        when(conversionService.retry(13L)).thenReturn(true);
        Map<String, Object> result = service.retryAttachmentsAfterOfficeRecovered();
        assertEquals(1, result.get("triggeredCount"));
        verify(conversionService).retry(13L);
    }

    private PracticalAttachment attachment(Long id)
    {
        PracticalAttachment attachment = new PracticalAttachment();
        attachment.setAttachmentId(id);
        return attachment;
    }

    private PracticalAttachment attachment(Long id, String status, Date lastRetry, int retryCount)
    {
        PracticalAttachment attachment = attachment(id);
        attachment.setNormalizedStatus(status);
        attachment.setNormalizedLastRetryTime(lastRetry);
        attachment.setNormalizedRetryCount(retryCount);
        return attachment;
    }
}
