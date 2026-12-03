package com.ruoyi.business.service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.exception.ServiceException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResearchActivityUploadServiceTest
{
    private final ResearchActivityUploadService service = new ResearchActivityUploadService();

    @TempDir Path tempDir;

    @Test
    void acceptsDocumentsAndRejectsDisguisedOfficeArchives() throws Exception
    {
        assertDoesNotThrow(() -> service.validatePackage(file("notes.pdf", "application/pdf", 100,
                "%PDF-1.7".getBytes("US-ASCII"))));
        assertDoesNotThrow(() -> service.validatePackage(file("notes.doc", "application/msword", 100,
                hex(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1))));
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(bytes))
        {
            for (String entry : new String[]{"[Content_Types].xml", "word/document.xml"})
            {
                zip.putNextEntry(new java.util.zip.ZipEntry(entry));
                zip.write("<document/>".getBytes("UTF-8"));
                zip.closeEntry();
            }
        }
        assertDoesNotThrow(() -> service.validatePackage(file("notes.docx", "application/octet-stream", bytes.size(), bytes.toByteArray())));
        assertThrows(ServiceException.class, () -> service.validatePackage(file("notes.xlsx", "application/octet-stream", bytes.size(), bytes.toByteArray())));
        assertThrows(ServiceException.class, () -> service.validatePackage(file("fake.pdf", "application/pdf", 100, hex(0x50, 0x4B))));
        assertThrows(ServiceException.class, () -> service.validatePackage(file("fake.docx", "application/octet-stream", 100, hex(0x50, 0x4B))));
    }

    @Test
    void accepts49MiBAndExactly50MiBButRejectsOneByteMore() throws Exception
    {
        assertDoesNotThrow(() -> service.validatePackage(file("a.zip", "application/zip",
                49L * 1024L * 1024L, hex(0x50, 0x4B, 0x03, 0x04))));
        assertDoesNotThrow(() -> service.validatePackage(file("a.zip", "application/zip",
                50L * 1024L * 1024L, hex(0x50, 0x4B, 0x03, 0x04))));
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.validatePackage(file("a.zip", "application/zip",
                        50L * 1024L * 1024L + 1, hex(0x50, 0x4B, 0x03, 0x04))));
        assertTrue(error.getMessage().contains("超过50MB"));
    }

    @Test
    void validatesZipRar4Rar5And7zSignatures() throws Exception
    {
        assertDoesNotThrow(() -> service.validatePackage(file("a.zip", "application/octet-stream", 100,
                hex(0x50, 0x4B, 0x03, 0x04))));
        assertDoesNotThrow(() -> service.validatePackage(file("a.rar", "application/vnd.rar", 100,
                hex(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00))));
        assertDoesNotThrow(() -> service.validatePackage(file("a.rar", "application/x-rar-compressed", 100,
                hex(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))));
        assertDoesNotThrow(() -> service.validatePackage(file("a.7z", "application/x-7z-compressed", 100,
                hex(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C))));
    }

    @Test
    void acceptsLegacyRarMimeAliasesWithRar4AndRar5Headers() throws Exception
    {
        byte[] rar4 = hex(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00);
        byte[] rar5 = hex(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00);
        for (String mime : new String[] { "application/x-rar", "application/x-compressed", "application/x-compress" })
        {
            assertDoesNotThrow(() -> service.validatePackage(file("a.rar", mime, 100, rar4)), mime);
            assertDoesNotThrow(() -> service.validatePackage(file("a.rar", mime, 100, rar5)), mime);
        }
    }

    @Test
    void legacyRarMimeAliasesStillRequireRarSignature() throws Exception
    {
        for (String mime : new String[] { "application/x-rar", "application/x-compressed", "application/x-compress" })
        {
            // 改后缀的普通文本、ZIP 都不能借宽松 MIME 过关
            assertThrows(ServiceException.class, () -> service.validatePackage(
                    file("fake.rar", mime, 100, "plain".getBytes("US-ASCII"))), mime);
            assertThrows(ServiceException.class, () -> service.validatePackage(
                    file("fake.rar", mime, 100, hex(0x50, 0x4B, 0x03, 0x04))), mime);
        }
        // 新增 MIME 只对 rar 生效，zip 后缀配这些 MIME 仍拒绝
        assertThrows(ServiceException.class, () -> service.validatePackage(
                file("fake.zip", "application/x-rar", 100, hex(0x50, 0x4B, 0x03, 0x04))));
    }

    @Test
    void rejectsDisguisedArchiveByExtensionMimeOrHeader() throws Exception
    {
        assertThrows(ServiceException.class, () -> service.validatePackage(
                file("fake.zip", "application/zip", 100, "plain".getBytes())));
        assertThrows(ServiceException.class, () -> service.validatePackage(
                file("fake.exe", "application/zip", 100, hex(0x50, 0x4B))));
        assertThrows(ServiceException.class, () -> service.validatePackage(
                file("fake.zip", "text/plain", 100, hex(0x50, 0x4B))));
    }

    @Test
    void rejectsPackagePathTraversal()
    {
        assertThrows(ServiceException.class, () -> service.resolvePackagePath("../../outside.zip"));
        assertDoesNotThrow(() -> service.resolvePackagePath("1/2/2026/07/22/a.zip"));
    }

    @Test
    void validatesJpegPngAndWebpHeaders() throws Exception
    {
        assertDoesNotThrow(() -> service.validateImage(file("a.jpg", "image/jpeg", 100,
                hex(0xFF, 0xD8, 0xFF, 0xE0))));
        assertDoesNotThrow(() -> service.validateImage(file("a.png", "image/png", 100,
                hex(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))));
        assertDoesNotThrow(() -> service.validateImage(file("a.webp", "image/webp", 100,
                hex(0x52, 0x49, 0x46, 0x46, 0x00, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50))));
        assertThrows(ServiceException.class, () -> service.validateImage(
                file("fake.png", "image/png", 100, "plain".getBytes())));
    }

    @Test
    void resolvesCurrentResourceViewImageUrl() throws Exception
    {
        ReflectionTestUtils.setField(service, "profile", tempDir.toString());
        Path image = tempDir.resolve("upload/research-activity/images/2026/09/04/example.png");
        Files.createDirectories(image.getParent());
        Files.write(image, hex(0x89, 0x50, 0x4E, 0x47));

        assertEquals(image.toAbsolutePath().normalize(), service.resolvePublicImagePath(
                "/prod-api/common/resource/view?resource=%2Fprofile%2Fupload%2Fresearch-activity%2Fimages%2F2026%2F09%2F04%2Fexample.png"));
        assertEquals(image.toAbsolutePath().normalize(), service.resolvePublicImagePath(
                "/common/resource/view?resource=/profile/upload/research-activity/images/2026/09/04/example.png"));
    }

    @Test
    void rejectsResourceViewOutsideResearchImageDirectory() throws Exception
    {
        ReflectionTestUtils.setField(service, "profile", tempDir.toString());
        assertThrows(ServiceException.class, () -> service.resolvePublicImagePath(
                "/prod-api/common/resource/view?resource=/profile/upload/2026/09/04/private.png"));
        assertThrows(ServiceException.class, () -> service.resolvePublicImagePath(
                "/prod-api/common/resource/view?resource=../../outside.png"));
        assertThrows(ServiceException.class, () -> service.resolvePublicImagePath(
                "/prod-api/common/resource/view?resource=/profile/upload/research-activity/images/a.png&resource=/profile/upload/research-activity/images/b.png"));
    }

    @Test
    void createsDownscaledJpegForLoginPreviewAndKeepsOriginal() throws Exception
    {
        ReflectionTestUtils.setField(service, "profile", tempDir.toString());
        Path original = tempDir.resolve("upload/research-activity/images/2026/10/08/classroom.png");
        Files.createDirectories(original.getParent());
        BufferedImage source = new BufferedImage(3200, 2000, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = source.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, 3200, 2000);
        graphics.dispose();
        ImageIO.write(source, "png", original.toFile());

        Path preview = service.resolveLoginPreviewImage(original);

        assertNotEquals(original, preview);
        assertTrue(Files.isRegularFile(original));
        assertTrue(Files.isRegularFile(preview));
        assertTrue(preview.toString().endsWith(".jpg"));
        BufferedImage result = ImageIO.read(preview.toFile());
        assertEquals(1600, result.getWidth());
        assertEquals(1000, result.getHeight());
        assertEquals(preview, service.resolveLoginPreviewImage(original));
    }

    private MultipartFile file(String name, String mime, long size, byte[] header) throws Exception
    {
        MultipartFile file = mock(MultipartFile.class);
        lenient().when(file.isEmpty()).thenReturn(false);
        lenient().when(file.getSize()).thenReturn(size);
        lenient().when(file.getOriginalFilename()).thenReturn(name);
        lenient().when(file.getContentType()).thenReturn(mime);
        lenient().when(file.getInputStream()).thenAnswer(invocation -> (InputStream) new ByteArrayInputStream(header));
        return file;
    }

    private byte[] hex(int... values)
    {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) bytes[i] = (byte) values[i];
        return bytes;
    }
}
