package com.ruoyi.business.service;

import java.io.File;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import com.ruoyi.business.domain.PracticalAttachment;
import com.ruoyi.business.mapper.BizStudentAnswerMapper;
import com.ruoyi.business.mapper.PracticalArtifactMapper;
import com.ruoyi.business.utils.FileConversionUtils;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.constant.Constants;

/**
 * 统一处理 Office/PDF/图片附件：人工预览与 AI 页图规范化彼此独立收口。
 */
@Service
public class PracticalAttachmentConversionService
{
    private static final Logger log = LoggerFactory.getLogger(PracticalAttachmentConversionService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /**
     * 与 PracticalArtifactService.MAX_NORMALIZATION_RETRY_COUNT 及重置 SQL 的
     * {@code normalized_retry_count < 3} 保持一致：顶满即不再被任何自动/人工重试领取。
     */
    private static final int MAX_RETRY_COUNT = 3;

    @Autowired private PracticalArtifactMapper artifactMapper;
    @Autowired private BizStudentAnswerMapper studentAnswerMapper;
    @Autowired private PracticalPageRenderer pageRenderer;
    @Autowired @Lazy private PracticalAttachmentConversionService self;

    public boolean convertAsync(Long attachmentId)
    {
        PracticalAttachment attachment = artifactMapper.selectAttachmentById(attachmentId);
        if (attachment == null || !("OFFICE".equals(attachment.getFileKind()) || "PDF".equals(attachment.getFileKind())
                || "IMAGE".equals(attachment.getFileKind()))) return false;
        Date claimedAt = new Date();
        if (artifactMapper.claimAttachmentNormalization(attachmentId, claimedAt) <= 0) return false;
        try {
            self.processClaimedAsync(attachmentId);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // 转换队列已满，退回待转换，不能让提交或批改列表因此报错。
            artifactMapper.releaseAttachmentNormalizationClaim(attachmentId);
            log.warn("附件转换队列已满，attachmentId={} 已退回待转换", attachmentId);
            return false;
        }
        return true;
    }

    @Async("conversionExecutor")
    public void processClaimedAsync(Long attachmentId)
    {
        Date claimedAt = new Date();
        PracticalAttachment attachment = artifactMapper.selectAttachmentById(attachmentId);
        if (attachment == null) return;

        try
        {
            File source = resourceFile(attachment.getResourcePath());
            if (!source.isFile())
            {
                if ("OFFICE".equals(attachment.getFileKind()))
                {
                    markPreviewFailed(attachment, "源文件不存在");
                }
                markNormalizationFailed(attachment, "源文件不存在");
                return;
            }
            File visualSource = source;
            if ("OFFICE".equals(attachment.getFileKind()))
            {
                artifactMapper.claimAttachmentPreview(attachmentId, claimedAt);
                attachment.setPreviewStatus("converting");
                attachment.setPreviewPath(null);
                attachment.setPreviewErrorMessage(null);
                syncLegacyPreview(attachment);
                if (!FileConversionUtils.isLibreOfficeInstalled())
                {
                    markPreviewFailed(attachment, "LibreOffice 未安装或不可用");
                    markNormalizationFailed(attachment, "LibreOffice 未安装或不可用");
                    return;
                }
                String pdfPath = FileConversionUtils.convertOfficeToPdfWithLibreOffice(
                        source.getAbsolutePath(), source.getParent());
                visualSource = pdfPath == null ? null : new File(pdfPath);
                if (visualSource == null || !visualSource.isFile())
                {
                    markOfficeConversionFailed(attachment, source.getAbsolutePath());
                    return;
                }
                String prefix = attachment.getResourcePath().substring(
                        0, attachment.getResourcePath().lastIndexOf('/') + 1);
                attachment.setPreviewStatus("success");
                attachment.setPreviewPath(prefix + visualSource.getName());
                attachment.setPreviewErrorMessage(null);
                attachment.setUpdateTime(new Date());
                artifactMapper.updateAttachmentPreview(attachment);
                syncLegacyPreview(attachment);
            }
            else if (!"PDF".equals(attachment.getFileKind()) && !"IMAGE".equals(attachment.getFileKind()))
            {
                markNormalizationFailed(attachment, "历史文件格式不支持自动页图化");
                return;
            }

            boolean spreadsheet = "OFFICE".equals(attachment.getFileKind())
                    && FileConversionUtils.isSpreadsheetPreviewSource(source);
            String rendererVersion = spreadsheet ? PracticalPageRenderer.SPREADSHEET_RENDERER_VERSION
                    : PracticalPageRenderer.RENDERER_VERSION;
            attachment.setRendererVersion(rendererVersion);
            // Excel 调整失败时可沿用原布局，页图始终从当前 PDF 渲染，避免复用不同分页的预览。
            PracticalAttachment cached = spreadsheet || attachment.getSha256() == null ? null
                    : artifactMapper.selectReusableNormalization(
                            attachment.getSha256(), rendererVersion, attachmentId);
            if (cached != null && normalizedFilesExist(cached.getNormalizedPagesJson()))
            {
                List<String> copiedPages = pageRenderer.copyCachedPages(
                        attachment, source, parsePages(cached.getNormalizedPagesJson()));
                markNormalized(attachment, copiedPages, rendererVersion);
                return;
            }

            markNormalized(attachment, pageRenderer.render(attachment, visualSource), rendererVersion);
        }
        catch (Exception e)
        {
            // 自愈中断线程后必须清除中断标志，防止后续写库时触发 JDBC interrupted 异常。
            Thread.interrupted();
            String reason = e.getMessage() == null ? "规范化渲染异常" : e.getMessage();
            if (FileConversionUtils.isUnconvertibleMessage(reason))
            {
                // 页数超限、加密 PDF 等确定性内容错误顶满重试计数，避免挂载“重试耗尽/僵尸积压”误报。
                attachment.setNormalizedRetryCount(MAX_RETRY_COUNT);
                if ("OFFICE".equals(attachment.getFileKind()) && !"success".equals(attachment.getPreviewStatus()))
                {
                    attachment.setPreviewRetryCount(MAX_RETRY_COUNT);
                    markPreviewFailed(attachment, reason);
                }
                log.warn("【逻辑作品页图】命中不可转换内容限制，已停止自动重试 attachmentId={}, reason={}",
                        attachmentId, reason);
            }
            else
            {
                log.error("【逻辑作品页图】失败 attachmentId={}", attachmentId, e);
                if ("OFFICE".equals(attachment.getFileKind()) && !"success".equals(attachment.getPreviewStatus()))
                {
                    markPreviewFailed(attachment, reason);
                }
            }
            markNormalizationFailed(attachment, reason);
        }
    }

    public boolean retry(Long attachmentId)
    {
        return retry(attachmentId, false, false);
    }

    public boolean retry(Long attachmentId, boolean manualOverride, boolean allowUnconvertible)
    {
        PracticalAttachment attachment = artifactMapper.selectAttachmentById(attachmentId);
        if (attachment == null || "unsupported".equals(attachment.getNormalizedStatus())) return false;
        boolean unconvertible = FileConversionUtils.isUnconvertibleMessage(attachment.getPreviewErrorMessage())
                || FileConversionUtils.isUnconvertibleMessage(attachment.getNormalizedErrorMessage());
        if (unconvertible && !allowUnconvertible)
        {
            log.warn("【逻辑作品重转】附件已被判定不可转换，跳过重试 attachmentId={}", attachmentId);
            return false;
        }
        if (allowUnconvertible && attachment.getResourcePath() != null)
        {
            FileConversionUtils.clearUnconvertibleMark(resourceFile(attachment.getResourcePath()).getAbsolutePath());
        }
        if (manualOverride)
        {
            if ("OFFICE".equals(attachment.getFileKind())
                    && !"success".equals(attachment.getPreviewStatus())
                    && reconcileExistingOfficePreview(attachmentId)
                    && "success".equals(attachment.getNormalizedStatus()))
            {
                return true;
            }
            if (artifactMapper.resetAttachmentForManualRetry(attachmentId, new Date()) <= 0)
            {
                return false;
            }
            if ("OFFICE".equals(attachment.getFileKind())
                    && !"success".equals(attachment.getPreviewStatus())
                    && attachment.getFileOrder() != null
                    && attachment.getFileOrder() == 0)
            {
                studentAnswerMapper.updatePreviewByPracticalVersion(
                        attachment.getVersionId(), "pending", null, null);
            }
            return self.convertAsync(attachmentId);
        }
        // 队列拒绝留下的待转换附件没有处理失败，直接原子领取，不消耗文件重试次数。
        if ("pending".equals(attachment.getNormalizedStatus())) return self.convertAsync(attachmentId);
        if (artifactMapper.resetAttachmentNormalization(attachmentId, new Date()) <= 0) return false;
        boolean queued = self.convertAsync(attachmentId);
        if (!queued)
        {
            // 投递转换队列满属于系统过载，必须回退刚加的 1 次计次，避免白烧重试上限。
            artifactMapper.rollbackAttachmentRetryCount(attachmentId);
            return false;
        }
        return true;
    }

    /** 对账旧版本已经生成的 PDF，避免重复转换并消除附件状态误报。 */
    public boolean reconcileExistingOfficePreview(Long attachmentId)
    {
        PracticalAttachment attachment = artifactMapper.selectAttachmentById(attachmentId);
        if (attachment == null || !"OFFICE".equals(attachment.getFileKind())
                || attachment.getResourcePath() == null)
        {
            return false;
        }
        File source = resourceFile(attachment.getResourcePath());
        String pdfName = source.getName().replaceFirst("(?i)\\.[^.]+$", ".pdf");
        if (pdfName.equals(source.getName())) pdfName = source.getName() + ".pdf";
        File pdf = new File(source.getParentFile(), pdfName);
        if (!pdf.isFile() || pdf.length() <= 0) return false;

        String prefix = attachment.getResourcePath().substring(
                0, attachment.getResourcePath().lastIndexOf('/') + 1);
        attachment.setPreviewStatus("success");
        attachment.setPreviewPath(prefix + pdf.getName());
        attachment.setPreviewErrorMessage(null);
        attachment.setUpdateTime(new Date());
        artifactMapper.updateAttachmentPreview(attachment);
        syncLegacyPreview(attachment);
        return true;
    }

    private void markNormalized(PracticalAttachment attachment, List<String> pages, String version)
            throws Exception
    {
        attachment.setNormalizedStatus("success");
        attachment.setNormalizedPages(pages);
        attachment.setNormalizedPagesJson(JSON.writeValueAsString(pages));
        attachment.setRendererVersion(version);
        attachment.setNormalizedErrorMessage(null);
        attachment.setUpdateTime(new Date());
        artifactMapper.updateAttachmentNormalization(attachment);
        log.info("【逻辑作品页图】成功 attachmentId={}, pages={}",
                attachment.getAttachmentId(), pages.size());
    }

    private void markNormalizationFailed(PracticalAttachment attachment, String reason)
    {
        attachment.setNormalizedStatus("failed");
        attachment.setNormalizedPagesJson(null);
        attachment.setNormalizedPages(Collections.<String>emptyList());
        attachment.setRendererVersion(PracticalPageRenderer.RENDERER_VERSION);
        attachment.setNormalizedErrorMessage(truncate(reason));
        attachment.setUpdateTime(new Date());
        artifactMapper.updateAttachmentNormalization(attachment);
    }

    /**
     * Office 素材转 PDF 失败后的收口。
     * <p>
     * 与操作题（AsyncConversionWorkerService）、区域抽测（同前）两条通道保持同一判定：
     * 只有共享池和一次性隔离进程都转不动，FileConversionUtils 才会把它登记为不可转换，
     * 此时必须顶满两个重试计数并落库标记文本。
     * <p>
     * 为什么不能只写“PDF 文件生成失败”：教师看到这句话会以为是临时故障而反复手动重转，
     * 而手动重转走的 {@code resetAttachmentNormalization} 条件是
     * {@code normalized_retry_count < 3}，计数没顶满就每次都能捞回，
     * 每捞一次就把共享池再打崩一轮，这正是线上反复崩溃的成因之一。
     * <p>
     * 原始素材文件一律保留不删；教师重新上传后是新文件新行，不会被这条标记误伤。
     *
     * @param sourceAbsolutePath 源文件绝对路径，用于查询是否已被登记为不可转换
     */
    void markOfficeConversionFailed(PracticalAttachment attachment, String sourceAbsolutePath)
    {
        if (FileConversionUtils.isUnconvertible(sourceAbsolutePath))
        {
            attachment.setPreviewRetryCount(MAX_RETRY_COUNT);
            attachment.setNormalizedRetryCount(MAX_RETRY_COUNT);
            markPreviewFailed(attachment, FileConversionUtils.UNCONVERTIBLE_MESSAGE);
            markNormalizationFailed(attachment, FileConversionUtils.UNCONVERTIBLE_MESSAGE);
            log.warn("【逻辑作品页图】素材两条通道均无法转换，已标记并停止重试 attachmentId={}",
                    attachment.getAttachmentId());
        }
        else
        {
            markPreviewFailed(attachment, "PDF 文件生成失败");
            markNormalizationFailed(attachment, "PDF 文件生成失败");
        }
    }

    private void markPreviewFailed(PracticalAttachment attachment, String reason)
    {
        attachment.setPreviewStatus("failed");
        attachment.setPreviewPath(null);
        attachment.setPreviewErrorMessage(truncate(reason));
        attachment.setUpdateTime(new Date());
        artifactMapper.updateAttachmentPreview(attachment);
        syncLegacyPreview(attachment);
    }

    private void syncLegacyPreview(PracticalAttachment attachment)
    {
        if (attachment.getFileOrder() != null && attachment.getFileOrder() == 0)
        {
            studentAnswerMapper.updatePreviewByPracticalVersion(
                    attachment.getVersionId(), attachment.getPreviewStatus(),
                    attachment.getPreviewPath(), attachment.getPreviewErrorMessage());
        }
    }

    private File resourceFile(String resourcePath)
    {
        String relative = resourcePath.replaceFirst(Constants.RESOURCE_PREFIX, "");
        return new File(RuoYiConfig.getProfile() + relative);
    }

    private boolean normalizedFilesExist(String pagesJson)
    {
        try
        {
            for (String page : parsePages(pagesJson)) if (!resourceFile(page).isFile()) return false;
            return !parsePages(pagesJson).isEmpty();
        }
        catch (Exception e)
        {
            return false;
        }
    }

    private List<String> parsePages(String pagesJson) throws Exception
    {
        if (pagesJson == null || pagesJson.trim().isEmpty()) return Collections.emptyList();
        return JSON.readValue(pagesJson, new TypeReference<List<String>>() { });
    }

    private String truncate(String value)
    {
        if (value == null) return null;
        return value.length() <= 255 ? value : value.substring(0, 255);
    }
}
