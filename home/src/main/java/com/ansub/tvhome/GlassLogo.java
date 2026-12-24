package com.ansub.tvhome;

/**
 * Takes the background out of an app's TV banner so only its logo is left (for the "glass" tiles).
 * Pure Java on ARGB int arrays, so it can be tested off the device.
 *
 * Works when the banner has a plain or softly graded background (Netflix, YouTube, Prime...).
 * A banner that is a photo, or has no clear background, is left alone (process returns null).
 */
final class GlassLogo {
    private GlassLogo() {}

    /** Result: pixels with alpha, and the bounding box {x0, y0, x1, y1} (inclusive) of what is left. */
    static final class Result {
        final int[] px;
        final int[] box;
        Result(int[] px, int[] box) { this.px = px; this.box = box; }
    }

    private static int dist(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255);
        int dg = ((a >> 8) & 255) - ((b >> 8) & 255);
        int db = (a & 255) - (b & 255);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    static Result process(int[] src, int w, int h) {
        if (w < 8 || h < 8) return null;
        // 1. is the border a plain / softly graded background?
        int bn = 0, smooth = 0, sr = 0, sg = 0, sb = 0;
        int prev = src[0];
        for (int i = 0; i < 2 * (w + h) - 4; i++) {
            int x, y;
            if (i < w) { x = i; y = 0; }
            else if (i < w + h - 1) { x = w - 1; y = i - w + 1; }
            else if (i < 2 * w + h - 2) { x = w - 1 - (i - (w + h - 1)) - 1; y = h - 1; }
            else { x = 0; y = h - 1 - (i - (2 * w + h - 2)) - 1; }
            if (x < 0 || y < 0 || x >= w || y >= h) continue;
            int p = src[y * w + x];
            if (((p >> 24) & 255) < 200) { smooth++; bn++; prev = p; continue; }   // already transparent
            if (dist(p, prev) < 22) smooth++;
            bn++;
            sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
            prev = p;
        }
        if (bn == 0 || smooth * 100 < bn * 92) return null;
        int opaque = Math.max(1, bn);
        int mean = 0xFF000000 | ((sr / opaque) << 16) | ((sg / opaque) << 8) | (sb / opaque);

        // 2. flood fill from the border through similar neighbours = the background
        boolean[] bg = new boolean[w * h];
        int[] queue = new int[w * h];
        int qh = 0, qt = 0;
        for (int x = 0; x < w; x++) { qt = seed(src, bg, queue, qt, x, w, mean); qt = seed(src, bg, queue, qt, (h - 1) * w + x, w, mean); }
        for (int y = 0; y < h; y++) { qt = seed(src, bg, queue, qt, y * w, w, mean); qt = seed(src, bg, queue, qt, y * w + w - 1, w, mean); }
        while (qh < qt) {
            int i = queue[qh++], x = i % w, y = i / w;
            int c = src[i];
            if (x > 0) qt = grow(src, bg, queue, qt, i - 1, c, mean);
            if (x < w - 1) qt = grow(src, bg, queue, qt, i + 1, c, mean);
            if (y > 0) qt = grow(src, bg, queue, qt, i - w, c, mean);
            if (y < h - 1) qt = grow(src, bg, queue, qt, i + w, c, mean);
        }
        int keyed = 0;
        for (boolean b : bg) if (b) keyed++;
        if (keyed * 100 < w * h * 25) return null;                 // little background: not a logo on a plain field

        // 3. small enclosed bits that look like the background (the holes in letters) go too
        boolean[] seen = new boolean[w * h];
        // on a dark background even a big enclosed dark area (inside a ring) is background; on a light one
        // a big white area (the triangle in YouTube's button) is part of the logo and stays
        int meanLum = (((mean >> 16) & 255) * 299 + ((mean >> 8) & 255) * 587 + (mean & 255) * 114) / 1000;
        int maxHole = meanLum < 100 ? w * h : Math.max(12, w * h / 250);
        for (int s = 0; s < w * h; s++) {
            if (bg[s] || seen[s] || dist(src[s], mean) > 26) continue;
            int n = 0, head = 0;
            queue[0] = s; seen[s] = true; int tail = 1;
            while (head < tail) {
                int i = queue[head++]; n++;
                int x = i % w, y = i / w;
                int[] nb = {x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1};
                for (int j : nb) if (j >= 0 && !bg[j] && !seen[j] && dist(src[j], mean) <= 26) { seen[j] = true; queue[tail++] = j; }
            }
            if (n <= maxHole) for (int k = 0; k < tail; k++) bg[queue[k]] = true;
        }

        // 4. alpha: background out; the pixels touching it are half-and-half, so take the background
        //    colour back out of them (no white fringe round a red N)
        int[] out = new int[w * h];
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (bg[i]) continue;
                int p = src[i];
                int a = (p >> 24) & 255;
                int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                int nbg = -1;
                if (x > 0 && bg[i - 1]) nbg = i - 1;
                else if (x < w - 1 && bg[i + 1]) nbg = i + 1;
                else if (y > 0 && bg[i - w]) nbg = i - w;
                else if (y < h - 1 && bg[i + w]) nbg = i + w;
                if (nbg >= 0) {
                    int bc = src[nbg];
                    int d = dist(p, bc);
                    int al = Math.min(255, d * 255 / 110);
                    if (al < 255 && al > 0) {
                        int br = (bc >> 16) & 255, bgc = (bc >> 8) & 255, bb = bc & 255;
                        r = clamp(br + (r - br) * 255 / al);
                        g = clamp(bgc + (g - bgc) * 255 / al);
                        b = clamp(bb + (b - bb) * 255 / al);
                    }
                    a = a * al / 255;
                }
                if (a < 8) continue;
                // a dark logo (YouTube's black wordmark) would vanish on a dark photo: make it white
                int lum = (r * 299 + g * 587 + b * 114) / 1000;
                int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                int sat = mx == 0 ? 0 : (mx - mn) * 100 / mx;
                if (lum < 80 && sat < 40) { r = g = b = 245; }
                out[i] = (a << 24) | (r << 16) | (g << 8) | b;
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
            }
        }
        if (x1 < 0) return null;
        return new Result(out, new int[] {x0, y0, x1, y1});
    }

    private static int clamp(int v) { return v < 0 ? 0 : Math.min(v, 255); }

    private static int seed(int[] src, boolean[] bg, int[] q, int qt, int i, int w, int mean) {
        if (bg[i] || dist(src[i], mean) > 150) return qt;
        bg[i] = true;
        q[qt++] = i;
        return qt;
    }

    private static int grow(int[] src, boolean[] bg, int[] q, int qt, int j, int from, int mean) {
        if (bg[j]) return qt;
        int c = src[j];
        if (dist(c, from) > 14 || dist(c, mean) > 150) return qt;
        bg[j] = true;
        q[qt++] = j;
        return qt;
    }
}
