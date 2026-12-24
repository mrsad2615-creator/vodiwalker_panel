#!/usr/bin/env python3
"""Small known-answer tests for parity image metrics."""
import math
import unittest

from PIL import Image

from parity_metrics import common_canvas, pixel_metrics


class PixelMetricsTests(unittest.TestCase):
    def test_known_uniform_channel_differences(self):
        black = Image.new('RGB', (2, 2), (0, 0, 0))
        shifted = Image.new('RGB', (2, 2), (10, 20, 30))
        _, metrics = pixel_metrics(black, shifted)
        self.assertEqual(metrics['mae_rgb_0_255'], 20.0)
        self.assertEqual(metrics['changed_pixel_fraction_gt16'], 1.0)
        expected_mse = (10 ** 2 + 20 ** 2 + 30 ** 2) / 3
        self.assertAlmostEqual(metrics['psnr_db'], 20 * math.log10(255 / math.sqrt(expected_mse)), places=5)

    def test_identical_images_have_zero_error(self):
        sample = Image.new('RGB', (3, 2), (17, 38, 91))
        _, metrics = pixel_metrics(sample, sample.copy())
        self.assertEqual(metrics['mae_rgb_0_255'], 0.0)
        self.assertEqual(metrics['changed_pixel_fraction_gt16'], 0.0)
        self.assertIsNone(metrics['psnr_db'])
        self.assertEqual(metrics['global_luma_ssim'], 1.0)

    def test_different_dimensions_are_not_aligned_or_resized(self):
        with self.assertRaises(ValueError):
            pixel_metrics(Image.new('RGB', (2, 2)), Image.new('RGB', (2, 3)))

    def test_common_canvas_preserves_source_sizes_and_reports_centered_geometry(self):
        web = Image.new('RGB', (4, 2), (255, 0, 0))
        native = Image.new('RGB', (2, 3), (0, 0, 255))
        web_canvas, native_canvas, geometry = common_canvas(web, native)
        self.assertEqual(web.size, (4, 2))
        self.assertEqual(native.size, (2, 3))
        self.assertEqual(web_canvas.size, (4, 3))
        self.assertEqual(native_canvas.size, (4, 3))
        self.assertEqual(geometry['webOriginPx'], {'x': 0, 'y': 0})
        self.assertEqual(geometry['nativeOriginPx'], {'x': 1, 'y': 0})
        self.assertEqual(geometry['overlapPx'], {'left': 1, 'top': 0, 'right': 3, 'bottom': 2})
        self.assertEqual(geometry['alignment'], 'top aligned, horizontal centers aligned; no scaling or warping')

    def test_common_canvas_aligns_crops_without_resampling(self):
        # Vertical overlap is guaranteed by top alignment, while each image has positive size.
        web_canvas, native_canvas, geometry = common_canvas(
            Image.new('RGB', (1, 1)), Image.new('RGB', (3, 2))
        )
        self.assertEqual(web_canvas.size, native_canvas.size)
        self.assertGreater(geometry['overlapPx']['right'], geometry['overlapPx']['left'])


if __name__ == '__main__':
    unittest.main()
