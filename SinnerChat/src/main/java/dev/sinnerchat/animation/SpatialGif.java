package dev.sinnerchat.animation;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class SpatialGif {
    static final int WIDTH = 24;
    static final int HEIGHT = 16;
    static final int MAX_FRAMES = 16;
    static final int MAX_GIFS = 10;
    private static final int MAX_PACKED_VALUES = 1536;
    private static final int COLORS = 15;

    private SpatialGif() {}

    static Format formatFor(int count) {
        if (count < 1 || count > MAX_GIFS) {
            throw new IllegalArgumentException("Invalid number of spatial GIFs: " + count);
        }
        if (count <= 2) {
            return new Format(WIDTH, HEIGHT, MAX_FRAMES);
        }
        int width = 16;
        int height = 12;
        int frames = Math.min(MAX_FRAMES, MAX_PACKED_VALUES / (count * width * height / 8));
        return new Format(width, height, frames);
    }

    static Encoded encode(List<BufferedImage> frames, int frameTicks, Integer background) {
        if (frames.isEmpty()) {
            throw new IllegalArgumentException("Spatial GIF needs at least one frame");
        }
        int width = frames.getFirst().getWidth();
        int height = frames.getFirst().getHeight();
        int[] pixels = new int[frames.size() * width * height];
        Map<Integer, Integer> histogram = new TreeMap<>();
        int offset = 0;
        for (BufferedImage frame : frames) {
            if (frame.getWidth() != width || frame.getHeight() != height) {
                throw new IllegalArgumentException("Unexpected spatial GIF frame size");
            }
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int argb = frame.getRGB(x, y);
                    int alpha = argb >>> 24;
                    int rgb = argb & 0xFFFFFF;
                    if (background != null) {
                        rgb = composite(rgb, background, alpha);
                    } else if (alpha < 128) {
                        pixels[offset++] = -1;
                        continue;
                    }
                    pixels[offset++] = rgb;
                    histogram.merge(rgb, 1, Integer::sum);
                }
            }
        }

        List<List<Integer>> boxes = new ArrayList<>();
        if (!histogram.isEmpty()) {
            boxes.add(new ArrayList<>(histogram.keySet()));
        }
        while (boxes.size() < COLORS) {
            List<Integer> box = boxes.stream().filter(values -> values.size() > 1)
                .max(Comparator.comparingLong(values -> score(values, histogram))).orElse(null);
            if (box == null) {
                break;
            }
            int shift = widestChannel(box);
            box.sort(Comparator.comparingInt(rgb -> (rgb >> shift) & 255));
            int total = box.stream().mapToInt(histogram::get).sum();
            int count = 0;
            int split = 0;
            while (split < box.size() - 1 && count < (total + 1) / 2) {
                count += histogram.get(box.get(split++));
            }
            boxes.remove(box);
            boxes.add(new ArrayList<>(box.subList(0, split)));
            boxes.add(new ArrayList<>(box.subList(split, box.size())));
        }
        int[] palette = new int[boxes.size()];
        for (int i = 0; i < boxes.size(); i++) {
            long r = 0, g = 0, b = 0, count = 0;
            for (int rgb : boxes.get(i)) {
                int weight = histogram.get(rgb);
                r += ((rgb >> 16) & 255) * (long) weight;
                g += ((rgb >> 8) & 255) * (long) weight;
                b += (rgb & 255) * (long) weight;
                count += weight;
            }
            palette[i] = ((int) (r / count) << 16) | ((int) (g / count) << 8) | (int) (b / count);
        }

        int[] packed = new int[(pixels.length + 7) / 8];
        for (int i = 0; i < pixels.length; i++) {
            int index = pixels[i] == -1 ? 0 : closest(pixels[i], palette) + 1;
            packed[i / 8] |= index << ((i % 8) * 4);
        }
        return new Encoded(width, height, frames.size(), frameTicks, palette, packed);
    }

    private static int composite(int rgb, int background, int alpha) {
        int result = 0;
        for (int shift : new int[] {16, 8, 0}) {
            int color = (rgb >> shift) & 255;
            int base = (background >> shift) & 255;
            result |= ((color * alpha + base * (255 - alpha) + 127) / 255) << shift;
        }
        return result;
    }

    private static int closest(int rgb, int[] palette) {
        int best = 0;
        int distance = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int dr = ((rgb >> 16) & 255) - ((palette[i] >> 16) & 255);
            int dg = ((rgb >> 8) & 255) - ((palette[i] >> 8) & 255);
            int db = (rgb & 255) - (palette[i] & 255);
            int candidate = dr * dr + dg * dg + db * db;
            if (candidate < distance) {
                distance = candidate;
                best = i;
            }
        }
        return best;
    }

    private static int widestChannel(List<Integer> colors) {
        int bestShift = 16;
        int bestRange = -1;
        for (int shift : new int[] {16, 8, 0}) {
            int min = 255, max = 0;
            for (int rgb : colors) {
                int channel = (rgb >> shift) & 255;
                min = Math.min(min, channel);
                max = Math.max(max, channel);
            }
            if (max - min > bestRange) {
                bestRange = max - min;
                bestShift = shift;
            }
        }
        return bestShift;
    }

    private static long score(List<Integer> colors, Map<Integer, Integer> histogram) {
        int shift = widestChannel(colors);
        int min = 255, max = 0;
        long count = 0;
        for (int rgb : colors) {
            int channel = (rgb >> shift) & 255;
            min = Math.min(min, channel);
            max = Math.max(max, channel);
            count += histogram.get(rgb);
        }
        return count * (max - min);
    }

    record Format(int width, int height, int maxFrames) {}
    record Encoded(int width, int height, int frameCount, int frameTicks, int[] palette, int[] pixels) {}
}
