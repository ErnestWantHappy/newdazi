package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.business.domain.BizTextbookPage;
import com.ruoyi.common.exception.ServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

class TextbookPageTextServiceTest
{
    @TempDir Path root;
    private final ObjectMapper json = new ObjectMapper();
    private TextbookStorageService storage;
    private TextbookPageTextService service;
    private BizTextbookPage page;
    private Path sidecar;
    private Path image;

    @BeforeEach
    void setUp() throws Exception
    {
        storage = new TextbookStorageService();
        ReflectionTestUtils.setField(storage, "root", root.toString());
        service = new TextbookPageTextService();
        ReflectionTestUtils.setField(service, "storageService", storage);
        Files.createDirectories(root.resolve("xxkj-7-0-2026/text"));
        sidecar = root.resolve("xxkj-7-0-2026/text/0012.json");
        image = root.resolve("xxkj-7-0-2026/p012.jpg");
        byte[] bytes = "original-image".getBytes(StandardCharsets.UTF_8);
        Files.write(image, bytes);
        StringBuilder sha = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes))
        {
            sha.append(String.format("%02x", value & 0xff));
        }
        page = new BizTextbookPage();
        page.setPageNo(12);
        page.setImagePath("xxkj-7-0-2026/p012.jpg");
        page.setSha256(sha.toString());
        page.setWidth(1400);
        page.setHeight(1980);
    }

    private ObjectNode valid()
    {
        ObjectNode data = json.createObjectNode();
        data.put("schemaVersion", 1).put("pageNo", 12).put("imageSha256", page.getSha256())
                .put("width", 1400).put("height", 1980).put("method", "PDF").put("text", "教材文字\n第二行");
        ObjectNode line = data.putArray("lines").addObject();
        line.put("text", "教材文字");
        line.putArray("bbox").add(0).add(0.1).add(1).add(0.2);
        ObjectNode character = line.putArray("chars").addObject();
        character.put("text", "教");
        character.putArray("bbox").add(0).add(0.1).add(0.2).add(0.2);
        return data;
    }

    private void write(ObjectNode data) throws Exception
    {
        Files.write(sidecar, json.writeValueAsBytes(data));
    }

    private ObjectNode read()
    {
        return service.read("xxkj-7-0-2026", page);
    }

    @Test
    void pdfAndOcrReturnOnlyContractFieldsWithNormalizedCoordinates() throws Exception
    {
        for (String method : Arrays.asList("PDF", "OCR"))
        {
            ObjectNode data = valid();
            data.put("method", method).put("sourcePath", "private-internal-path");
            ((ObjectNode) data.get("lines").get(0)).put("debugPath", "private-internal-path");
            write(data);
            ObjectNode result = read();
            assertEquals(method, result.get("method").asText());
            assertEquals("教材文字\n第二行", result.get("text").asText());
            assertEquals(1400, result.get("width").asInt());
            assertEquals(0.2, result.at("/lines/0/chars/0/bbox/2").asDouble());
            assertFalse(result.toString().contains("private-internal-path"));
            assertEquals(8, result.size());
        }
    }

    @Test
    void emptyPageTextIsValid() throws Exception
    {
        ObjectNode data = valid();
        data.put("text", "");
        data.putArray("lines");
        write(data);
        assertTrue(read().get("lines").isEmpty());
    }

    @Test
    void missingSidecarIsBusinessNotReadyWithoutPath()
    {
        assertEquals("本页文字尚未准备", assertThrows(ServiceException.class, this::read).getMessage());
    }

    @Test
    void rejectsHashMismatchAndActuallyReplacedImage() throws Exception
    {
        ObjectNode data = valid();
        data.put("imageSha256", String.join("", java.util.Collections.nCopies(64, "0")));
        write(data);
        assertTrue(assertThrows(ServiceException.class, this::read).getMessage().contains("不匹配"));
        write(valid());
        Files.write(image, new byte[] {9, 8, 7});
        assertTrue(assertThrows(ServiceException.class, this::read).getMessage().contains("不匹配"));
    }

    @Test
    void rejectsWrongPageVersionDimensionsMethodAndScalarTypes() throws Exception
    {
        for (String field : Arrays.asList("pageNo", "schemaVersion", "width", "height"))
        {
            ObjectNode data = valid();
            data.put(field, 0);
            write(data);
            assertThrows(ServiceException.class, this::read, field);
            data = valid();
            data.put(field, "1");
            write(data);
            assertThrows(ServiceException.class, this::read, field);
        }
        for (String field : Arrays.asList("method", "imageSha256", "text", "lines"))
        {
            ObjectNode data = valid();
            data.remove(field);
            write(data);
            assertThrows(ServiceException.class, this::read, field);
        }
        write(valid().put("method", "HTML"));
        assertThrows(ServiceException.class, this::read);
    }

    @Test
    void rejectsOutOfRangeReversedNonNumericAndMalformedBoxes() throws Exception
    {
        for (String box : Arrays.asList("[-0.1,0,1,1]", "[0,0,1.1,1]", "[0.8,0,0.2,1]",
                "[0,0.8,1,0.2]", "[0,0,1]", "[0,0,1,1,1]", "[0,0,\"1\",1]", "[0,0,null,1]"))
        {
            for (boolean character : Arrays.asList(false, true))
            {
                ObjectNode data = valid();
                ObjectNode target = (ObjectNode) data.get("lines").get(0);
                if (character) target = (ObjectNode) target.get("chars").get(0);
                target.set("bbox", json.readTree(box));
                write(data);
                assertThrows(ServiceException.class, this::read, box);
            }
        }
    }

    @Test
    void rejectsTooLargeFileAndTextAndAggregateText() throws Exception
    {
        Files.write(sidecar, new byte[TextbookPageTextService.MAX_FILE_BYTES + 1]);
        assertEquals("教材文字文件过大", assertThrows(ServiceException.class, this::read).getMessage());
        char[] chars = new char[TextbookPageTextService.MAX_TEXT_CHARS + 1];
        Arrays.fill(chars, 'a');
        write(valid().put("text", new String(chars)));
        assertThrows(ServiceException.class, this::read);
        String text = new String(chars, 0, TextbookPageTextService.MAX_TEXT_CHARS);
        ObjectNode data = valid().put("text", text);
        ObjectNode line = (ObjectNode) data.get("lines").get(0);
        line.put("text", text);
        write(data);
        assertThrows(ServiceException.class, this::read);
    }

    @Test
    void rejectsExcessiveLinesAndCharacters() throws Exception
    {
        ObjectNode data = valid();
        ArrayNode lines = data.putArray("lines");
        for (int i = 0; i <= TextbookPageTextService.MAX_LINES; i++) lines.addNull();
        write(data);
        assertThrows(ServiceException.class, this::read);
        data = valid();
        ArrayNode chars = ((ObjectNode) data.get("lines").get(0)).putArray("chars");
        for (int i = 0; i <= TextbookPageTextService.MAX_CHARS; i++) chars.addNull();
        write(data);
        assertThrows(ServiceException.class, this::read);
    }

    @Test
    void malformedDuplicateTrailingAndDeepJsonFailWithoutExposingContent() throws Exception
    {
        String deep = String.join("", java.util.Collections.nCopies(30, "[")) + "0"
                + String.join("", java.util.Collections.nCopies(30, "]"));
        for (String source : Arrays.asList("{\"secret\":", "{\"x\":1,\"x\":2}", "{}{}", "{\"x\":" + deep + "}"))
        {
            Files.write(sidecar, source.getBytes(StandardCharsets.UTF_8));
            String message = assertThrows(ServiceException.class, this::read).getMessage();
            assertFalse(message.contains(root.toString()));
            assertFalse(message.contains("secret"));
        }
    }

    @Test
    void traversalAbsolutePathsAndDirectorySidecarAreRejected() throws Exception
    {
        for (String code : Arrays.asList("../outside", "a/b", "a\\b", root.toString(), ".", ".."))
        {
            assertThrows(ServiceException.class, () -> service.read(code, page));
        }
        Files.createDirectory(sidecar);
        assertEquals("教材文字文件无效", assertThrows(ServiceException.class, this::read).getMessage());
    }

    @Test
    void ioFailureHasExplicitSafeMessage() throws Exception
    {
        write(valid());
        Path broken = mock(Path.class);
        when(broken.getFileSystem()).thenThrow(new SecurityException("private-path"));
        TextbookStorageService failingStorage = mock(TextbookStorageService.class);
        when(failingStorage.resolvePageText("xxkj-7-0-2026", 12)).thenReturn(broken);
        ReflectionTestUtils.setField(service, "storageService", failingStorage);
        assertEquals("教材文字读取失败，请稍后重试", assertThrows(ServiceException.class, this::read).getMessage());
    }
}
