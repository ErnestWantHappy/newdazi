# -*- coding: utf-8 -*-
"""离线教材文字旁文件；不改页图、清单或数据库。

运行（必须用 -I 隔离材料目录的 Python 模块）：
  output/textbook-text-venv/Scripts/python.exe -I scripts/textbook/generate_text.py
  ... -I scripts/textbook/generate_text.py --only xxkj-7-1-2026 --pages 1,8-10,123
  ... -I scripts/textbook/generate_text.py --verify-only

默认读取原13册和高中3册清单，TEXTBOOK_ROOT 默认是 output/textbook-pack-20261029/pages。
PDF rawdict 的单字框先应用页面 rotation_matrix，再相对旋转后 page.rect 归一化。
文字层为空、乱码或仅有页码时回退到现有 JPEG 的本机中文 OCR。OCR 行框内的
中文字符框优先使用识别模型的字符对齐位置；缺少对齐时沿行四边形等分。
两者均是识别估算位置（包括比例字体和标点），不是精确字形检测。
OCR 只读取本机图片；模型随 rapidocr_onnxruntime 安装，不调用外部识别服务。
空白页允许 text='' / lines=[]，会在报告单独列出，不能将其宣称为已识别文字。
缓存同时校验图像实际 SHA-256、尺寸、页号和完整契约；--force 可重新识别。
PDF 只有部分文字层的混合页仍可能漏掉图片内的字，须人工抽样；不承诺OCR全对。
"""

import argparse
import ast
import hashlib
import json
import math
import os
from pathlib import Path
import re
import sys
import tempfile
import time

import fitz
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
BASE = Path(__file__).resolve().parent
DEFAULT_MANIFESTS = [ROOT / 'output/textbook-pack-20261029/manifest.json',
                     ROOT / 'output/high-school-textbook-pack-20261109/manifest.json']


def load_json(path):
    return json.loads(Path(path).read_text(encoding='utf-8'))


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def atomic_json(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    name = None
    try:
        with tempfile.NamedTemporaryFile(mode='w', encoding='utf-8', newline='\n',
                                         prefix='.' + path.name + '.', suffix='.tmp',
                                         dir=path.parent, delete=False) as stream:
            name = stream.name
            json.dump(value, stream, ensure_ascii=False, separators=(',', ':'), allow_nan=False)
            stream.write('\n')
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(name, path)
    finally:
        if name and os.path.exists(name):
            os.unlink(name)


def source_page_no(page_no, start, end):
    if page_no < 1 or page_no > end - start + 1 or start < 1:
        raise ValueError('册页号超出源PDF页段')
    return start + page_no - 1


def select_pages(spec, total):
    if not spec:
        return list(range(1, total + 1))
    selected = set()
    for part in spec.split(','):
        if not re.fullmatch(r'\d+(?:-\d+)?', part):
            raise ValueError('页参数应为 1,8-10 格式')
        pair = [int(item) for item in part.split('-')]
        start, end = pair[0], pair[-1]
        if start < 1 or end > total or end < start:
            raise ValueError(f'页段 {part} 不在1..{total}内')
        selected.update(range(start, end + 1))
    return sorted(selected)


def safe_path(root, relative):
    candidate = (root / relative).resolve()
    if not candidate.is_relative_to(root.resolve()):
        raise ValueError('清单路径越过资源目录')
    return candidate


def load_books(manifests, volumes_path, hs_config):
    sources = {item['code']: Path(item['source']) for item in load_json(volumes_path)['books']}
    # 只解析高中脚本常量，绝不导入并执行导入管线。
    tree = ast.parse(Path(hs_config).read_text(encoding='utf-8-sig'))
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'BOOKS' for t in node.targets):
            sources.update({item['code']: Path(item['source']) for item in ast.literal_eval(node.value)})
    books, seen = [], set()
    for manifest_path in manifests:
        for item in load_json(manifest_path)['books']:
            code = item.get('book_code', item.get('code'))
            if not isinstance(code, str) or not re.fullmatch(r'[a-zA-Z0-9_-]+', code) or code in seen:
                raise ValueError(f'重复或非法册编码 {code}')
            seen.add(code)
            count = int(item.get('total_pages', item.get('totalPages')))
            start = int(item.get('source_page_start') or 1)
            end = int(item.get('source_page_end') or (start + count - 1))
            pages = {}
            for page in item['pages']:
                no = int(page.get('page_no', page.get('pageNo')))
                if no in pages:
                    raise ValueError(f'{code} 重复页号 {no}')
                pages[no] = {'file': page.get('file', page.get('path')), 'sha256': page['sha256'],
                             'width': int(page['width']), 'height': int(page['height'])}
            if sorted(pages) != list(range(1, count + 1)) or end - start + 1 != count:
                raise ValueError(f'{code} 页图清单与源页段不连续或数量不符')
            books.append({'code': code, 'count': count, 'start': start, 'end': end,
                          'source': sources[code], 'sourceSha256': item.get('source_sha256', item.get('sourceSha256')),
                          'pages': pages})
    return books


def norm_bbox(box, width, height):
    if width <= 0 or height <= 0 or len(box) != 4 or not all(math.isfinite(float(v)) for v in box):
        raise ValueError('非有限坐标或无效尺寸')
    x0, y0, x1, y1 = map(float, box)
    values = [min(1., max(0., x0 / width)), min(1., max(0., y0 / height)),
              min(1., max(0., x1 / width)), min(1., max(0., y1 / height))]
    if values[2] <= values[0] or values[3] <= values[1]:
        return None
    return values


def union_bbox(chars):
    boxes = [char['bbox'] for char in chars]
    return [min(b[0] for b in boxes), min(b[1] for b in boxes),
            max(b[2] for b in boxes), max(b[3] for b in boxes)]


def finalize_lines(lines):
    """去掉行首尾空白字符，避免检索文本出现无意义缩进；行内空格保留。"""
    cleaned = []
    for line in lines:
        chars = line['chars']
        while chars and not chars[0]['text'].strip():
            chars = chars[1:]
        while chars and not chars[-1]['text'].strip():
            chars = chars[:-1]
        if chars:
            cleaned.append({'text': ''.join(c['text'] for c in chars),
                            'bbox': union_bbox(chars), 'chars': chars})
    return cleaned


def extract_pdf_lines(page):
    lines = []
    # 不包含图像字节，避免 rawdict 为扫描页复制整页原图。
    flags = fitz.TEXTFLAGS_RAWDICT & ~fitz.TEXT_PRESERVE_IMAGES
    for block in page.get_text('rawdict', flags=flags, sort=True)['blocks']:
        for line in block.get('lines', []):
            chars = []
            for span in line.get('spans', []):
                for char in span.get('chars', []):
                    value = char['c']
                    if not value or any(ord(c) < 32 for c in value):
                        continue
                    rect = fitz.Rect(char['bbox']) * page.rotation_matrix
                    box = norm_bbox(rect, page.rect.width, page.rect.height)
                    if box:
                        chars.append({'text': value, 'bbox': box})
            if chars:
                lines.append({'text': ''.join(c['text'] for c in chars), 'bbox': union_bbox(chars), 'chars': chars})
    return finalize_lines(lines)


def usable_pdf(lines):
    text = ''.join(line['text'] for line in lines)
    visible = ''.join(c for c in text if not c.isspace())
    if len(visible) < 4:
        return False
    # 未映射字形、私用区和控制字符不能冒充可选中文字。
    bad = sum(c == '\ufffd' or 0xe000 <= ord(c) <= 0xf8ff or ord(c) < 32 for c in visible)
    meaningful = sum(c.isalnum() for c in visible)
    # 去掉常见审稿水印后再判定，避免仅有页码/水印的扫描页跳过OCR。
    content = re.sub(r'仅供作者审稿|仅供审稿|仅供教学使用|仅供教学|仅供试教|浙江教育出版社|版权所有|[\d\s\W_]+', '', text)
    cjk = len(re.findall(r'[\u3400-\u9fff]', content))
    letters = sum(c.isalpha() for c in content)
    return (bad == 0 and meaningful >= 8 and meaningful / len(visible) >= .35
            and (cjk >= 4 or letters >= 12))


def sparse_pdf_should_ocr(pdf_lines, ocr_lines):
    """PDF文字层偏少时用OCR对照；只有OCR明显更完整才替换，防止误伤正常稀疏页。"""
    pdf_text = ''.join(line['text'] for line in pdf_lines)
    ocr_text = ''.join(line['text'] for line in ocr_lines)
    pdf_len = len(re.sub(r'\s', '', pdf_text))
    ocr_len = len(re.sub(r'\s', '', ocr_text))
    pdf_cjk = len(re.findall(r'[\u3400-\u9fff]', pdf_text))
    ocr_cjk = len(re.findall(r'[\u3400-\u9fff]', ocr_text))
    return ocr_len >= max(40, int(pdf_len * 1.8)) and ocr_cjk >= max(4, int(pdf_cjk * 1.5))


def ocr_lines_from_result(result, width, height):
    lines = []
    for item in result or []:
        quad, text = item[0], str(item[1])
        if not text.strip() or any(ord(c) < 32 and c not in '\t' for c in text):
            text = re.sub(r'\s+', ' ', text).strip()
        if not text:
            continue
        points = [[float(p[0]), float(p[1])] for p in quad]
        if len(points) != 4:
            raise ValueError('OCR行框必须为四边形')
        chars = []
        # 优先使用CTC识别对齐的单字位置；有空格/词组且无法逐字对齐时再均分行框。
        if (len(item) >= 5 and isinstance(item[3], list) and isinstance(item[4], list)
                and len(item[3]) == len(item[4]) and ''.join(item[4]) == text):
            aligned = []
            for value, quad_box in zip(item[4], item[3]):
                if len(value) != 1:
                    break
                box = norm_bbox([min(p[0] for p in quad_box), min(p[1] for p in quad_box),
                                 max(p[0] for p in quad_box), max(p[1] for p in quad_box)], width, height)
                if not box:
                    break
                aligned.append({'text': value, 'bbox': box})
            if len(aligned) == len(text):
                lines.append({'text': text, 'bbox': union_bbox(aligned), 'chars': aligned})
                continue
        # 沿上下边插值分字，保留斜行位置；这一回退仅是字符均分估算。
        for i, char in enumerate(text):
            fractions = (i / len(text), (i + 1) / len(text))
            corners = []
            for left, right in ((points[0], points[1]), (points[3], points[2])):
                corners.extend([[left[0] + (right[0] - left[0]) * t,
                                 left[1] + (right[1] - left[1]) * t] for t in fractions])
            box = norm_bbox([min(p[0] for p in corners), min(p[1] for p in corners),
                             max(p[0] for p in corners), max(p[1] for p in corners)], width, height)
            if box:
                chars.append({'text': char, 'bbox': box})
        if chars:
            lines.append({'text': ''.join(c['text'] for c in chars), 'bbox': union_bbox(chars), 'chars': chars})
    return finalize_lines(lines)


class LocalOCR:
    def __init__(self, threads=2):
        self.engine = None
        self.threads = threads

    def __call__(self, image_path, width, height):
        if self.engine is None:
            from rapidocr_onnxruntime import RapidOCR
            self.engine = RapidOCR(intra_op_num_threads=self.threads, inter_op_num_threads=1)
        result, _ = self.engine(str(image_path), return_word_box=True)
        return ocr_lines_from_result(result, width, height)


def make_payload(page, page_no, image_path, digest, width, height, ocr):
    lines = extract_pdf_lines(page)
    method = 'PDF'
    audited = False
    if not usable_pdf(lines):
        lines = ocr(image_path, width, height)
        method = 'OCR'
    elif len(re.sub(r'\s', '', ''.join(line['text'] for line in lines))) < 100:
        # 文字层偏少可能是“正文在图片里、PDF只剩图表刻度”的混合页。
        audited = True
        candidate = ocr(image_path, width, height)
        if sparse_pdf_should_ocr(lines, candidate):
            lines = candidate
            method = 'OCR'
    return {'schemaVersion': 1, 'pageNo': page_no, 'imageSha256': digest,
            'width': width, 'height': height, 'method': method,
            'text': '\n'.join(line['text'] for line in lines), 'lines': lines}, audited


def valid_payload(data, page_no, digest, width, height):
    try:
        if (data['schemaVersion'] != 1 or data['pageNo'] != page_no or data['imageSha256'] != digest
                or data['width'] != width or data['height'] != height or data['method'] not in ('PDF', 'OCR')
                or not isinstance(data['text'], str) or not isinstance(data['lines'], list)):
            return False
        for line in data['lines']:
            if not isinstance(line['text'], str) or not line['text'] or not isinstance(line['chars'], list) or not line['chars']:
                return False
            for element in [line] + line['chars']:
                box = element['bbox']
                if (len(box) != 4 or not all(isinstance(v, (float, int)) and math.isfinite(v) and 0 <= v <= 1 for v in box)
                        or box[0] >= box[2] or box[1] >= box[3]):
                    return False
            if any(not isinstance(c['text'], str) or len(c['text']) != 1 for c in line['chars']):
                return False
            if line['text'] != ''.join(c['text'] for c in line['chars']):
                return False
            if any(abs(a - b) > 1e-9 for a, b in zip(line['bbox'], union_bbox(line['chars']))):
                return False
        return data['text'] == '\n'.join(line['text'] for line in data['lines'])
    except (KeyError, TypeError, ValueError):
        return False


def cached_payload(path, page_no, digest, width, height):
    try:
        data = load_json(path)
        return data if valid_payload(data, page_no, digest, width, height) else None
    except (OSError, ValueError, TypeError):
        return None


def is_sparse_pdf_sidecar(path):
    try:
        data = load_json(path)
        return (data.get('method') == 'PDF'
                and len(re.sub(r'\s', '', data.get('text', ''))) < 100)
    except (OSError, ValueError, TypeError):
        return False


def run(args):
    started = time.time()
    manifests = args.manifest or DEFAULT_MANIFESTS
    books = load_books(manifests, args.volumes, args.high_school_config)
    only = set(args.only.split(',')) if args.only else None
    if only and only - {b['code'] for b in books}:
        raise ValueError(f'未知册编码 {sorted(only - {b["code"] for b in books})}')
    books = [b for b in books if not only or b['code'] in only]
    root = Path(args.textbook_root).resolve()
    ocr = LocalOCR(args.ocr_threads)
    report = {'schemaVersion': 1, 'startedAt': time.strftime('%Y-%m-%d %H:%M:%S'),
              'textbookRoot': str(root), 'verifyOnly': args.verify_only, 'sparseAudit': args.sparse_audit,
              'ocrCharacterBoxes': 'recognition_alignment_preferred_equal_division_fallback_both_estimates',
              'books': [], 'pages': [], 'failed': [], 'emptyPages': [], 'lowTextPages': []}
    page_map = {}
    for book in books:
        selected = select_pages(args.pages, book['count'])
        if args.sparse_audit:
            selected = [no for no in selected
                        if is_sparse_pdf_sidecar(root / book['code'] / 'text' / f'{no:04d}.json')]
        page_map[book['code']] = selected
    done = 0
    total = sum(len(page_map[book['code']]) for book in books)
    print(f'计划 {len(books)} 册 {total} 页；PDF单字优先，OCR字符框为估算。', flush=True)
    for book in books:
        code = book['code']
        stats = {'bookCode': code, 'selected': 0, 'generated': 0, 'cached': 0, 'PDF': 0, 'OCR': 0,
                 'ocrAudit': 0, 'empty': 0, 'failed': 0}
        report['books'].append(stats)
        document = None
        book_start = time.time()
        try:
            if not args.verify_only:
                print(f'[{code}] 核对源PDF与页段 {book["start"]}-{book["end"]}', flush=True)
                if sha256_file(book['source']) != book['sourceSha256']:
                    raise ValueError('源PDF哈希与清单不符，拒绝使用可能错位的文字层')
                document = fitz.open(book['source'])
                if book['end'] > len(document):
                    raise ValueError('源PDF实际页数小于映射页段')
            for no in page_map[code]:
                stats['selected'] += 1
                page_started = time.time()
                try:
                    meta = book['pages'][no]
                    image_path = safe_path(root, meta['file'])
                    digest = sha256_file(image_path)
                    with Image.open(image_path) as image:
                        width, height = image.size
                    if digest != meta['sha256'] or (width, height) != (meta['width'], meta['height']):
                        raise ValueError('实际页图哈希或尺寸与清单不符')
                    target = root / code / 'text' / f'{no:04d}.json'
                    data = None if (args.force or args.sparse_audit) else cached_payload(target, no, digest, width, height)
                    was_cached = data is not None
                    if was_cached:
                        stats['cached'] += 1
                    elif args.verify_only:
                        raise ValueError('旁文件缺失、过期或契约校验失败')
                    else:
                        page = document[source_page_no(no, book['start'], book['end']) - 1]
                        data, audited = make_payload(page, no, image_path, digest, width, height, ocr)
                        if audited:
                            stats['ocrAudit'] += 1
                        if not valid_payload(data, no, digest, width, height):
                            raise ValueError('新生成旁文件契约校验失败')
                        atomic_json(target, data)
                        stats['generated'] += 1
                    stats[data['method']] += 1
                    detail = {'bookCode': code, 'pageNo': no, 'method': data['method'],
                              'characters': len(data['text']),
                              'chineseCharacters': len(re.findall(r'[\u3400-\u9fff]', data['text'])),
                              'cached': was_cached}
                    report['pages'].append(detail)
                    if no > 7 and len(re.sub(r'\s', '', data['text'])) < 60:
                        report['lowTextPages'].append(detail)
                    if not data['text'].strip():
                        stats['empty'] += 1
                        report['emptyPages'].append({'bookCode': code, 'pageNo': no})
                    done += 1
                    if done % 25 == 0:
                        report.update(finishedPages=done, plannedPages=total,
                                      elapsedSeconds=round(time.time() - started, 3))
                        atomic_json(args.report, report)
                    print(f'[{done}/{total}] {code}/{no:04d} {data["method"]} '
                          f'{len(data["text"])}字 {time.time() - page_started:.2f}s', flush=True)
                except Exception as exc:
                    stats['failed'] += 1
                    report['failed'].append({'bookCode': code, 'pageNo': no, 'error': str(exc)})
                    print(f'[失败] {code}/{no:04d}: {exc}', flush=True)
        except Exception as exc:
            report['failed'].append({'bookCode': code, 'pageNo': None, 'error': str(exc)})
            stats['failed'] += 1
            print(f'[册失败] {code}: {exc}', flush=True)
        finally:
            if document is not None:
                document.close()
            stats['elapsedSeconds'] = round(time.time() - book_start, 3)
            report['elapsedSeconds'] = round(time.time() - started, 3)
            report['finishedPages'] = done
            report['plannedPages'] = total
            atomic_json(args.report, report)
            print(f'[册完成] {code} {stats}', flush=True)
    report['finishedAt'] = time.strftime('%Y-%m-%d %H:%M:%S')
    atomic_json(args.report, report)
    print(f'完成 {done}/{total} 页，失败 {len(report["failed"])}，空文字 {len(report["emptyPages"])}；'
          f'耗时 {report["elapsedSeconds"]:.1f}s。报告 {args.report}', flush=True)
    return 1 if report['failed'] else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--manifest', action='append', type=Path, help='可重复传入原清单/高中清单')
    parser.add_argument('--volumes', type=Path, default=BASE / 'volumes.json')
    parser.add_argument('--high-school-config', type=Path, default=BASE / 'high_school_20261109.py')
    parser.add_argument('--textbook-root', type=Path,
                        default=os.environ.get('TEXTBOOK_ROOT', str(ROOT / 'output/textbook-pack-20261029/pages')))
    parser.add_argument('--only', help='册编码，逗号分隔；默认全部')
    parser.add_argument('--pages', help='册内页号，例如1,8-10；默认全部')
    parser.add_argument('--force', action='store_true', help='忽略已有缓存重新生成')
    parser.add_argument('--sparse-audit', action='store_true',
                        help='只重查现有PDF且非空白字符<100的稀疏页，OCR明显更完整时改判OCR')
    parser.add_argument('--verify-only', action='store_true', help='只复核实际页图与旁文件，不识别不写旁文件')
    parser.add_argument('--ocr-threads', type=int, default=2)
    parser.add_argument('--report', type=Path, default=ROOT / 'output/textbook-text-report.json')
    args = parser.parse_args()
    if args.force and args.verify_only:
        parser.error('--force 与 --verify-only 不能同时使用')
    if args.sparse_audit and args.verify_only:
        parser.error('--sparse-audit 与 --verify-only 不能同时使用')
    if args.ocr_threads < 1:
        parser.error('--ocr-threads 必须大于0')
    return run(args)


if __name__ == '__main__':
    if not sys.flags.isolated:
        sys.exit('请用 python -I scripts/textbook/generate_text.py 隔离运行')
    sys.exit(main())
