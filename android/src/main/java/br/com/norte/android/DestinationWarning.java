package br.com.norte.android;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.mlkit.vision.text.Text;

/** Looks for a round amber ! immediately beside the highlighted destination address. */
final class DestinationWarning {
    static final String LABEL = "🟠 Alerta no cartão da corrida\nDestino sinalizado com ⚠";

    static boolean visible(Bitmap frame, Text recognized, String destination) {
        String address = " " + DestinationContext.normalize(destination) + " ";
        if (address.trim().isEmpty()) return false;
        // The same street can appear in both addresses. Only inspect rows below the trip label.
        int tripY = -1;
        for (Text.TextBlock block : recognized.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect bounds = line.getBoundingBox();
                if (bounds != null && DriverOffer.isTripLine(line.getText())) tripY = Math.max(tripY, bounds.centerY());
            }
        }
        if (tripY < 0) return false;
        for (Text.TextBlock block : recognized.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect bounds = line.getBoundingBox();
                if (bounds == null || bounds.centerY() <= tripY) continue;
                String words = DestinationContext.normalize(line.getText());
                if (words.length() < 7 || !address.contains(" " + words + " ")) continue;
                for (Text.Element element : line.getElements()) {
                    if (DestinationContext.normalize(element.getText()).length() < 2) continue;
                    Rect word = element.getBoundingBox();
                    if (word != null && besideWord(frame, word)) return true;
                    break;
                }
            }
        }
        return false;
    }

    private static boolean besideWord(Bitmap frame, Rect word) {
        int h = word.height();
        if (h < 5 || h > 180 || word.left < 0 || word.left >= frame.getWidth()
                || word.centerY() < 0 || word.centerY() >= frame.getHeight()) return false;
        int left = Math.max(0, word.left - 4 * h);
        int top = Math.max(0, word.centerY() - 2 * h);
        int right = Math.min(frame.getWidth(), word.right);
        int bottom = Math.min(frame.getHeight(), word.centerY() + 2 * h + 1);
        int w = right - left, rows = bottom - top;
        if (w <= 0 || rows <= 0) return false;
        int[] pixels = new int[w * rows];
        frame.getPixels(pixels, 0, w, left, top, w, rows);
        return hasMarker(pixels, w, rows, word.left - left, word.centerY() - top, h);
    }

    static boolean hasMarker(int[] pixels, int w, int rows, int wordX, int wordY, int h) {
        int letters = 0;
        for (int y = Math.max(0, wordY - h/2); y < Math.min(rows, wordY + h/2); y++)
            for (int x = wordX; x < w; x++)
                if (amber(pixels[y*w+x])) letters++;
        if (letters < Math.max(4, h/2)) return false;

        // At the top of the ! the circle has an uninterrupted amber chord. Its midpoint
        // gives candidate centers without scanning the map or trusting an isolated color.
        for (int y = 0; y < rows; y++) {
            int x = 0;
            while (x < wordX) {
                if (!amber(pixels[y*w+x])) { x++; continue; }
                int start = x++;
                while (x < wordX && amber(pixels[y*w+x])) x++;
                if (x-start < Math.max(5, h/2)) continue;
                int cx = (start + x - 1) / 2;
                for (int r = Math.max(4, h/3); r <= Math.min(h, wordX-cx); r++) {
                    int cy = y + r*3/4;
                    if (cx-r-2 < 0 || cx+r+2 >= w || cy-r-2 < 0 || cy+r+2 >= rows) continue;
                    if (circleWithExclamation(pixels, w, cx, cy, r)) return true;
                }
            }
        }
        return false;
    }

    private static boolean circleWithExclamation(int[] p, int w, int x, int y, int r) {
        int center = y*w+x, side = Math.max(2,r*2/3), outside = r+2;
        if (!amber(p[center-side]) || !amber(p[center+side]) ||
                !amber(p[center-r*3/4*w]) || !amber(p[center+r*4/5*w])) return false;
        if (amber(p[center-outside]) || amber(p[center+outside]) ||
                amber(p[center-outside*w]) || amber(p[center+outside*w])) return false;
        // A light vertical stem and dot, separated by amber, distinguish the warning
        // from bullets, colored lettering and solid location pins.
        return light(p[center-r*2/5*w]) && light(p[center-r/8*w]) &&
                amber(p[center+r/5*w]) && light(p[center+r/2*w]);
    }

    private static boolean amber(int p) {
        int red=(p>>16)&255, green=(p>>8)&255, blue=p&255;
        return red>75 && red-green>12 && green-blue>15 && red-blue>55 && green-blue>(red-blue)/3;
    }

    private static boolean light(int p) {
        int red=(p>>16)&255, green=(p>>8)&255, blue=p&255;
        return red>178 && green>171 && blue>135 && Math.max(red,green)-blue<85;
    }
}
