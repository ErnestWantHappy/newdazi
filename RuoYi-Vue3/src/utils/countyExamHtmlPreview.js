import { buildPracticalHtmlPreview } from './practicalHtmlPreview.js';

export const HTML_PREVIEW_MAX_BYTES = 2 * 1024 * 1024;

export function isCountyExamHtmlFile(path) {
  if (!path) return false;
  const clean = String(path).trim().split(/[?#]/)[0];
  return /\.html?$/i.test(clean);
}

function toUint8Array(input) {
  if (input instanceof Uint8Array) return input;
  if (input instanceof ArrayBuffer) return new Uint8Array(input);
  if (ArrayBuffer.isView(input)) {
    return new Uint8Array(input.buffer, input.byteOffset, input.byteLength);
  }
  throw new Error('网页内容格式无效，请点击「下载原文件」查看');
}

function decodeWithCharset(bytes, charset) {
  try {
    return new TextDecoder(charset, { fatal: true }).decode(bytes);
  } catch (error) {
    if (error instanceof RangeError) {
      throw error;
    }
    return null;
  }
}

export function decodeHtmlPreviewBytes(input) {
  const bytes = toUint8Array(input);
  if (bytes.byteLength > HTML_PREVIEW_MAX_BYTES) {
    throw new Error('网页文件超过 2 MiB，请点击「下载原文件」查看');
  }
  if (bytes.byteLength === 0) {
    return '';
  }

  let text = null;
  if (bytes.length >= 3 && bytes[0] === 0xef && bytes[1] === 0xbb && bytes[2] === 0xbf) {
    text = decodeWithCharset(bytes.subarray(3), 'utf-8');
  } else if (bytes.length >= 2 && bytes[0] === 0xff && bytes[1] === 0xfe) {
    text = decodeWithCharset(bytes.subarray(2), 'utf-16le');
  } else if (bytes.length >= 2 && bytes[0] === 0xfe && bytes[1] === 0xff) {
    text = decodeWithCharset(bytes.subarray(2), 'utf-16be');
  } else {
    text = decodeWithCharset(bytes, 'utf-8');
    if (text === null) {
      try {
        text = decodeWithCharset(bytes, 'gb18030');
      } catch (error) {
        if (error instanceof RangeError) {
          text = decodeWithCharset(bytes, 'gbk');
        } else {
          throw error;
        }
      }
    }
  }

  if (text === null) {
    throw new Error('网页编码无法识别，请点击「下载原文件」查看');
  }

  for (let i = 0; i < text.length; i++) {
    const code = text.charCodeAt(i);
    if (code < 32 && code !== 10 && code !== 13 && code !== 9) {
      throw new Error('文件内容异常，请点击「下载原文件」查看');
    }
  }
  return text;
}

export function buildCountyExamHtmlPreviewDocument(source) {
  return buildPracticalHtmlPreview(source);
}
