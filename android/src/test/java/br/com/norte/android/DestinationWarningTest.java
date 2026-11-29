package br.com.norte.android;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DestinationWarningTest {
    private static final int W = 112, H = 110, AMBER = 0xff996709, WHITE = 0xfff9f8ef;

    private static int[] crop(boolean stem, boolean dot, boolean coloredAddress) {
        int[] pixels = new int[W*H];
        Arrays.fill(pixels, WHITE);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int dx = x-43, dy = y-61;
            if (dx*dx + dy*dy <= 20*20) pixels[y*W+x] = AMBER;
            if (stem && Math.abs(dx)<=2 && dy>=-12 && dy<=1) pixels[y*W+x] = WHITE;
            if (dot && dx*dx + (dy-10)*(dy-10) <= 9) pixels[y*W+x] = WHITE;
            if (x>=80 && x<104 && y>=36 && y<39) pixels[y*W+x] = coloredAddress ? AMBER : 0xff202020;
        }
        return pixels;
    }

    @Test public void needsHighlightedAddressAndCompleteExclamation() {
        assertTrue(DestinationWarning.hasMarker(crop(true,true,true),W,H,80,40,32));
        assertFalse(DestinationWarning.hasMarker(crop(false,false,true),W,H,80,40,32));
        assertFalse(DestinationWarning.hasMarker(crop(true,false,true),W,H,80,40,32));
        assertFalse(DestinationWarning.hasMarker(crop(true,true,false),W,H,80,40,32));
    }
}
