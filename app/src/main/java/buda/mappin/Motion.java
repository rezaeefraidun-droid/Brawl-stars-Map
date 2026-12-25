package buda.mappin;

import java.util.Arrays;

/** Estimates how far the background scrolled between two grayscale frames. */
final class Motion {
    static final int SIZE = 320;
    private static final int BLOCK = 32, RANGE = 10;
    private static final int LEFT = 80, TOP = 112, COLS = 5, ROWS = 3;

    /** Returns {dx, dy} in pixels, or null when the frames do not agree. */
    static int[] shift(byte[] before, byte[] now) {
        int[] xs = new int[COLS * ROWS], ys = new int[COLS * ROWS];
        int n = 0;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int bx = LEFT + col * BLOCK, by = TOP + row * BLOCK;
                if (flat(before, bx, by)) continue;
                int best = Integer.MAX_VALUE, bestX = 0, bestY = 0;
                for (int dy = -RANGE; dy <= RANGE; dy++) {
                    for (int dx = -RANGE; dx <= RANGE; dx++) {
                        int sum = 0;
                        for (int y = by; y < by + BLOCK && sum < best; y += 2) {
                            for (int x = bx; x < bx + BLOCK; x += 2) {
                                sum += Math.abs((before[y * SIZE + x] & 255)
                                        - (now[(y + dy) * SIZE + x + dx] & 255));
                            }
                        }
                        if (sum < best) {
                            best = sum;
                            bestX = dx;
                            bestY = dy;
                        }
                    }
                }
                // Mean difference above 20 gray levels means no real match.
                if (best > 20 * BLOCK * BLOCK / 4) continue;
                xs[n] = bestX;
                ys[n] = bestY;
                n++;
            }
        }
        if (n < 5) return null;
        // The median ignores blocks covered by moving players and effects.
        Arrays.sort(xs, 0, n);
        Arrays.sort(ys, 0, n);
        return new int[] {xs[n / 2], ys[n / 2]};
    }

    private static boolean flat(byte[] f, int bx, int by) {
        int min = 255, max = 0;
        for (int y = by; y < by + BLOCK; y += 2) {
            for (int x = bx; x < bx + BLOCK; x += 2) {
                int v = f[y * SIZE + x] & 255;
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
        }
        return max - min < 30;
    }
}
