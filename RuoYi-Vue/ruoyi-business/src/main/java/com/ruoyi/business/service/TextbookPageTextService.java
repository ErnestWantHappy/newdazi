package com.ruoyi.business.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.business.domain.BizTextbookPage;
import com.ruoyi.common.exception.ServiceException;

/** 只读取离线生成的文字；不在请求内执行 PDF 提取或 OCR。 */
@Service
public class TextbookPageTextService
{
    static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    static final int MAX_TEXT_CHARS = 200000;
    static final int MAX_TOTAL_TEXT_CHARS = 400000;
    static final int MAX_LINES = 10000;
    static final int MAX_CHARS = 100000;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    @Autowired
    private TextbookStorageService storageService;

    public ObjectNode read(String bookCode, BizTextbookPage page)
    {
        Path textFile = storageService.resolvePageText(bookCode, page.getPageNo());
        try
        {
            byte[] bytes = readBounded(textFile);
            // 先限制嵌套和 token 数，避免畸形旁文件在构建 JSON 树时耗尽栈或内存。
            checkStructure(bytes);
            JsonNode input = JSON.readTree(bytes);
            require(input != null && input.isObject());
            require(integer(input, "schemaVersion") == 1);
            require(integer(input, "pageNo") == page.getPageNo());
            int width = integer(input, "width");
            int height = integer(input, "height");
            require(width > 0 && height > 0 && Integer.valueOf(width).equals(page.getWidth())
                    && Integer.valueOf(height).equals(page.getHeight()));
            String sha = string(input, "imageSha256");
            require(sha.matches("[a-fA-F0-9]{64}"));
            if (!sha.equalsIgnoreCase(page.getSha256()))
            {
                throw new ServiceException("本页文字与页图不匹配，请重新准备");
            }
            Path image = storageService.resolve(page.getImagePath());
            require(image.toRealPath().startsWith(storageService.getRoot().toRealPath()));
            // 目录哈希和实际文件都要匹配，防止页图替换后继续返回旧坐标。
            if (!sha.equalsIgnoreCase(sha256(image)))
            {
                throw new ServiceException("本页文字与页图不匹配，请重新准备");
            }
            String method = string(input, "method");
            require("PDF".equals(method) || "OCR".equals(method));
            int[] budget = {0, 0};
            ObjectNode result = JSON.createObjectNode();
            result.put("schemaVersion", 1);
            result.put("pageNo", page.getPageNo());
            result.put("imageSha256", sha);
            result.put("width", width);
            result.put("height", height);
            result.put("method", method);
            result.put("text", text(input, budget));
            JsonNode lines = input.get("lines");
            require(lines != null && lines.isArray() && lines.size() <= MAX_LINES);
            ArrayNode outputLines = result.putArray("lines");
            for (JsonNode line : lines)
            {
                require(line.isObject());
                ObjectNode outputLine = outputLines.addObject();
                outputLine.put("text", text(line, budget));
                outputLine.set("bbox", bbox(line));
                JsonNode chars = line.get("chars");
                require(chars != null && chars.isArray());
                budget[1] += chars.size();
                require(budget[1] <= MAX_CHARS);
                ArrayNode outputChars = outputLine.putArray("chars");
                for (JsonNode character : chars)
                {
                    require(character.isObject());
                    ObjectNode outputChar = outputChars.addObject();
                    outputChar.put("text", text(character, budget));
                    outputChar.set("bbox", bbox(character));
                }
            }
            // 只返回契约字段，避免旁文件中的调试信息或内部路径意外透传。
            return result;
        }
        catch (IOException | SecurityException ex)
        {
            throw new ServiceException("教材文字读取失败，请稍后重试");
        }
    }

    private byte[] readBounded(Path file) throws IOException
    {
        if (Files.size(file) > MAX_FILE_BYTES)
        {
            throw new ServiceException("教材文字文件过大");
        }
        try (InputStream input = Files.newInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            byte[] buffer = new byte[8192];
            int length;
            int total = 0;
            while ((length = input.read(buffer)) != -1)
            {
                total += length;
                if (total > MAX_FILE_BYTES)
                {
                    throw new ServiceException("教材文字文件过大");
                }
                output.write(buffer, 0, length);
            }
            return output.toByteArray();
        }
    }

    private void checkStructure(byte[] bytes) throws IOException
    {
        try (JsonParser parser = JSON.getFactory().createParser(bytes))
        {
            int depth = 0;
            int tokens = 0;
            int roots = 0;
            JsonToken token;
            while ((token = parser.nextToken()) != null)
            {
                require(++tokens <= 1000000);
                if (depth == 0)
                {
                    require(++roots == 1 && token == JsonToken.START_OBJECT);
                }
                if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY)
                {
                    require(++depth <= 12);
                }
                else if (token == JsonToken.END_OBJECT || token == JsonToken.END_ARRAY)
                {
                    depth--;
                }
            }
            require(roots == 1 && depth == 0);
        }
    }

    private int integer(JsonNode parent, String field)
    {
        JsonNode value = parent.get(field);
        require(value != null && value.isIntegralNumber() && value.canConvertToInt());
        return value.intValue();
    }

    private String string(JsonNode parent, String field)
    {
        JsonNode value = parent.get(field);
        require(value != null && value.isTextual());
        return value.textValue();
    }

    private String text(JsonNode parent, int[] budget)
    {
        String value = string(parent, "text");
        require(value.length() <= MAX_TEXT_CHARS);
        budget[0] += value.length();
        require(budget[0] <= MAX_TOTAL_TEXT_CHARS);
        return value;
    }

    private ArrayNode bbox(JsonNode parent)
    {
        JsonNode box = parent.get("bbox");
        require(box != null && box.isArray() && box.size() == 4);
        double[] values = new double[4];
        ArrayNode result = JSON.createArrayNode();
        for (int i = 0; i < 4; i++)
        {
            JsonNode value = box.get(i);
            require(value.isNumber());
            double coordinate = value.doubleValue();
            require(!Double.isNaN(coordinate) && !Double.isInfinite(coordinate)
                    && coordinate >= 0 && coordinate <= 1);
            values[i] = coordinate;
            result.add(coordinate);
        }
        require(values[0] <= values[2] && values[1] <= values[3]);
        return result;
    }

    private String sha256(Path image) throws IOException
    {
        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(image))
            {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = input.read(buffer)) != -1)
                {
                    digest.update(buffer, 0, length);
                }
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte value : digest.digest())
            {
                hex.append(Character.forDigit((value & 0xff) >>> 4, 16));
                hex.append(Character.forDigit(value & 0x0f, 16));
            }
            return hex.toString();
        }
        catch (NoSuchAlgorithmException ex)
        {
            throw new IllegalStateException("SHA-256 不可用");
        }
    }

    private void require(boolean valid)
    {
        if (!valid)
        {
            throw new ServiceException("教材文字数据无效，请重新准备");
        }
    }
}
