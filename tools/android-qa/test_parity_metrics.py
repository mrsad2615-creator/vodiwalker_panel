#!/usr/bin/env python3
"""Small known-answer tests for parity image metrics."""
import math
import unittest

from PIL import Image

from parity_metrics import pixel_metrics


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


if __name__ == '__main__':
    unittest.main()
