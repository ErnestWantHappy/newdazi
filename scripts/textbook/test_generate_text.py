# -*- coding: utf-8 -*-
"""运行：python -I scripts/textbook/test_generate_text.py。使用临时资源，不改真实教材。"""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock

import fitz

spec = importlib.util.spec_from_file_location('generate_text', Path(__file__).with_name('generate_text.py'))
pipeline = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pipeline)


class TextSidecarTests(unittest.TestCase):
    def test_combined_source_boundaries_and_page_selection(self):
        self.assertEqual(pipeline.source_page_no(1, 126, 248), 126)
        self.assertEqual(pipeline.source_page_no(123, 126, 248), 248)
        for no in (0, 124):
            with self.assertRaises(ValueError):
                pipeline.source_page_no(no, 126, 248)
        self.assertEqual(pipeline.select_pages('123,1,8-10,9', 123), [1, 8, 9, 10, 123])
        for value in ('0', '124', '9-8', '../1', '1,'):
            with self.assertRaises(ValueError):
                pipeline.select_pages(value, 123)

    def test_real_manifest_mapping_is_sixteen_books_1840_pages(self):
        books = pipeline.load_books(pipeline.DEFAULT_MANIFESTS, pipeline.BASE / 'volumes.json',
                                    pipeline.BASE / 'high_school_20261109.py')
        self.assertEqual(len(books), 16)
        self.assertEqual(sum(b['count'] for b in books), 1840)
        seven = next(b for b in books if b['code'] == 'xxkj-7-1-2026')
        self.assertEqual((seven['start'], seven['end'], seven['count']), (126, 248, 123))

    def test_pdf_rotation_matches_rendered_glyph_for_all_quarter_turns(self):
        # 用真实渲染像素验证旋转框，不能用与实现相同的矩阵再计算一次作为期望。
        for rotation in (0, 90, 180, 270):
            with self.subTest(rotation=rotation), fitz.open() as doc:
                page = doc.new_page(width=300, height=200)
                page.insert_text((40, 75), 'ABCD', fontsize=24)
                page.set_rotation(rotation)
                lines = pipeline.extract_pdf_lines(page)
                self.assertEqual(lines[0]['text'], 'ABCD')
                pix = page.get_pixmap(alpha=False)
                from PIL import Image, ImageChops
                image = Image.frombytes('RGB', (pix.width, pix.height), pix.samples)
                ink = ImageChops.difference(image, Image.new('RGB', image.size, 'white')).getbbox()
                box = lines[0]['bbox']
                self.assertLessEqual(box[0] * pix.width, ink[0])
                self.assertLessEqual(box[1] * pix.height, ink[1])
                self.assertGreaterEqual(box[2] * pix.width, ink[2] - 1)
                self.assertGreaterEqual(box[3] * pix.height, ink[3] - 1)
                self.assertLess((box[2] - box[0]) * pix.width * (box[3] - box[1]) * pix.height, 5000)
                self.assertTrue(all(0 <= v <= 1 for v in box))

    def test_pdf_crop_origin_and_rotation_stay_inside_page(self):
        with fitz.open() as doc:
            page = doc.new_page(width=400, height=300)
            page.insert_text((90, 130), 'CROP', fontsize=20)
            page.set_cropbox(fitz.Rect(50, 60, 350, 260))
            page.set_rotation(90)
            lines = pipeline.extract_pdf_lines(page)
            self.assertEqual(lines[0]['text'], 'CROP')
            self.assertTrue(all(0 <= v <= 1 for v in lines[0]['bbox']))
            self.assertGreater(lines[0]['bbox'][0], .5)

    def test_ocr_fallback_empty_page_and_estimated_char_coordinates(self):
        ocr_result = [[[[10, 20], [90, 24], [90, 44], [10, 40]], '中文测试', .98]]
        lines = pipeline.ocr_lines_from_result(ocr_result, 100, 100)
        self.assertEqual(lines[0]['chars'][0]['bbox'], [.1, .2, .3, .41])
        self.assertEqual(lines[0]['text'], '中文测试')
        ocr = Mock(return_value=lines)
        with fitz.open() as doc:
            page = doc.new_page()
            payload, audited = pipeline.make_payload(page, 3, 'unused.jpg', 'a' * 64, 100, 100, ocr)
            ocr.assert_called_once_with('unused.jpg', 100, 100)
            self.assertFalse(audited)
            self.assertEqual(payload['method'], 'OCR')
            self.assertTrue(pipeline.valid_payload(payload, 3, 'a' * 64, 100, 100))
            page.insert_text((50, 50), '123')
            self.assertFalse(pipeline.usable_pdf(pipeline.extract_pdf_lines(page)))
            empty, _ = pipeline.make_payload(page, 3, 'unused.jpg', 'a' * 64, 100, 100, Mock(return_value=[]))
            self.assertEqual(empty['text'], '')
            self.assertTrue(pipeline.valid_payload(empty, 3, 'a' * 64, 100, 100))

    def test_ocr_prefers_nonuniform_character_alignment(self):
        quad = [[0, 0], [100, 0], [100, 20], [0, 20]]
        aligned = [[[0, 0], [30, 0], [30, 20], [0, 20]],
                   [[40, 0], [100, 0], [100, 20], [40, 20]]]
        lines = pipeline.ocr_lines_from_result([[quad, '中文', .99, aligned, ['中', '文']]], 100, 100)
        self.assertEqual(lines[0]['chars'][0]['bbox'], [0, 0, .3, .2])
        self.assertEqual(lines[0]['chars'][1]['bbox'], [.4, 0, 1, .2])
        # 对齐内容不匹配时不能写入错字位置，必须回退行框均分。
        lines = pipeline.ocr_lines_from_result([[quad, '中文', .99, aligned, ['中', '英']]], 100, 100)
        self.assertEqual(lines[0]['chars'][0]['bbox'], [0, 0, .5, .2])

    def test_pdf_preferred_and_garbled_layer_falls_back(self):
        with fitz.open() as doc:
            page = doc.new_page(width=2000, height=200)
            page.insert_text((20, 50), 'A real text layer for audit threshold ' * 6)
            ocr = Mock(side_effect=AssertionError('文字充足的PDF不应调用OCR'))
            payload, audited = pipeline.make_payload(page, 1, None, 'a' * 64, 1400, 2000, ocr)
            self.assertFalse(audited)
            self.assertEqual(payload['method'], 'PDF')
            self.assertIn('A real text layer', payload['text'])
        for text in ('\ufffd' * 10, '\ue001' * 10, '12', '    ', '2026033020260330',
                     '仅供作者审稿 2 0 2 6 0 3 3 0', '浙江教育出版社 2026 版权所有'):
            self.assertFalse(pipeline.usable_pdf([{'text': text}]))

    def test_sparse_pdf_only_replaced_when_ocr_is_denser(self):
        quad = [[0, 0], [100, 0], [100, 20], [0, 20]]
        denser = pipeline.ocr_lines_from_result([[quad, '中文正文' * 30, .99]], 100, 100)
        same = pipeline.ocr_lines_from_result([[quad, 'SPARSE PDF TEXT LAYER', .99]], 100, 100)
        with fitz.open() as doc:
            page = doc.new_page(width=500, height=200)
            page.insert_text((20, 50), 'SPARSE PDF TEXT LAYER')
            payload, audited = pipeline.make_payload(page, 1, 'x.jpg', 'a' * 64, 100, 100,
                                                     Mock(return_value=denser))
            self.assertTrue(audited)
            self.assertEqual(payload['method'], 'OCR')
            self.assertGreater(len(payload['text']), 80)
            payload, audited = pipeline.make_payload(page, 1, 'x.jpg', 'a' * 64, 100, 100,
                                                     Mock(return_value=same))
            self.assertTrue(audited)
            self.assertEqual(payload['method'], 'PDF')

    def test_cache_rejects_stale_hash_wrong_dimensions_and_malformed_boxes(self):
        lines = pipeline.ocr_lines_from_result([[[[0, 0], [100, 0], [100, 20], [0, 20]], '测试', .9]], 100, 100)
        value = dict(schemaVersion=1, pageNo=1, imageSha256='a' * 64, width=100, height=100,
                     method='OCR', text='测试', lines=lines)
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / 'text/0001.json'
            pipeline.atomic_json(path, value)
            self.assertIsNotNone(pipeline.cached_payload(path, 1, 'a' * 64, 100, 100))
            self.assertIsNone(pipeline.cached_payload(path, 1, 'b' * 64, 100, 100))
            self.assertIsNone(pipeline.cached_payload(path, 1, 'a' * 64, 100, 101))
            self.assertIsNone(pipeline.cached_payload(path, 2, 'a' * 64, 100, 100))
            before = path.read_bytes()
            with self.assertRaises(ValueError):
                pipeline.atomic_json(path, {'bad': float('nan')})
            self.assertEqual(path.read_bytes(), before)
            self.assertEqual(list(path.parent.glob('*.tmp')), [])
            value['lines'][0]['chars'][0]['bbox'][0] = -1
            pipeline.atomic_json(path, value)
            self.assertIsNone(pipeline.cached_payload(path, 1, 'a' * 64, 100, 100))
            path.write_text('{broken', encoding='utf-8')
            self.assertIsNone(pipeline.cached_payload(path, 1, 'a' * 64, 100, 100))

    def test_source_mapping_rejects_wrong_page_count(self):
        import copy
        books = pipeline.load_books([pipeline.DEFAULT_MANIFESTS[0]], pipeline.BASE / 'volumes.json',
                                    pipeline.BASE / 'high_school_20261109.py')
        original = copy.deepcopy(pipeline.load_json(pipeline.DEFAULT_MANIFESTS[0]))
        broken = copy.deepcopy(original)
        broken['books'][0]['pages'].pop()
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / 'manifest.json'
            path.write_text(json.dumps(broken), encoding='utf-8')
            with self.assertRaises(ValueError):
                pipeline.load_books([path], pipeline.BASE / 'volumes.json',
                                    pipeline.BASE / 'high_school_20261109.py')
            path.write_text('{"books": [{"book_code": "../escape", "pages": []}]}', encoding='utf-8')
            with self.assertRaises(ValueError):
                pipeline.load_books([path], pipeline.BASE / 'volumes.json',
                                    pipeline.BASE / 'high_school_20261109.py')
        self.assertEqual(len(books), 13)

    def test_path_traversal_and_nonfinite_geometry_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            with self.assertRaises(ValueError):
                pipeline.safe_path(Path(temp), '../escape.jpg')
        with self.assertRaises(ValueError):
            pipeline.norm_bbox([0, 0, float('nan'), 3], 100, 100)
        self.assertEqual(pipeline.norm_bbox([-1, -1, 110, 120], 100, 100), [0, 0, 1, 1])


if __name__ == '__main__':
    unittest.main(verbosity=2)
