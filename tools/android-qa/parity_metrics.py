"""Same-size descriptive image metrics used by the DYNOVA parity review."""
import math

from PIL import Image, ImageChops, ImageStat


def pixel_metrics(left, right):
    """Compute metrics on direct pixel coordinates without resizing or registration."""
    if left.size != right.size:
        raise ValueError(f'Image sizes differ: {left.size} vs {right.size}')
    rgb_left = left.convert('RGB')
    rgb_right = right.convert('RGB')
    diff = ImageChops.difference(rgb_left, rgb_right)
    histogram = diff.histogram()
    pixels = rgb_left.width * rgb_left.height
    channel_count = pixels * 3
    absolute_sum = sum(
        value * sum(histogram[channel * 256 + value] for channel in range(3))
        for value in range(256)
    )
    squared_sum = sum(
        value * value * sum(histogram[channel * 256 + value] for channel in range(3))
        for value in range(256)
    )
    mae = absolute_sum / channel_count
    changed = sum(1 for pixel in diff.get_flattened_data() if max(pixel) > 16)
    mse = squared_sum / channel_count
    psnr = None if mse == 0 else 20 * math.log10(255 / math.sqrt(mse))

    gray_left, gray_right = rgb_left.convert('L'), rgb_right.convert('L')
    stat_a, stat_b = ImageStat.Stat(gray_left), ImageStat.Stat(gray_right)
    mean_a, mean_b = stat_a.mean[0], stat_b.mean[0]
    var_a, var_b = stat_a.var[0], stat_b.var[0]
    covariance = sum(
        (x - mean_a) * (y - mean_b)
        for x, y in zip(gray_left.get_flattened_data(), gray_right.get_flattened_data())
    ) / pixels
    c1, c2 = (0.01 * 255) ** 2, (0.03 * 255) ** 2
    global_ssim = ((2 * mean_a * mean_b + c1) * (2 * covariance + c2)) / (
        (mean_a ** 2 + mean_b ** 2 + c1) * (var_a + var_b + c2)
    )
    metrics = {
        'mae_rgb_0_255': round(mae, 6),
        'changed_pixel_fraction_gt16': round(changed / pixels, 8),
        'psnr_db': None if psnr is None else round(psnr, 6),
        'global_luma_ssim': round(global_ssim, 8),
        'metric_note': 'Global grayscale SSIM is descriptive only; no threshold or visual verdict is applied.'
    }
    if not 0 <= metrics['mae_rgb_0_255'] <= 255 or not 0 <= metrics['changed_pixel_fraction_gt16'] <= 1:
        raise AssertionError(f'Pixel metric outside its valid range: {metrics}')
    return diff, metrics
