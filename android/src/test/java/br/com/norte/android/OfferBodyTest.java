package br.com.norte.android;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OfferBodyTest {
    private static final int WIDTH=64, HEIGHT=24;
    private static final String[] DIGIT_ONE={"010","110","010","010","111"};
    private static final String[] DIGIT_ZERO={"111","101","101","101","111"};
    private static final String[] DIGIT_EIGHT={"111","101","111","101","111"};

    @Test public void toleratesShadeAndRestyledEdgesWhenTheSamePrintRemains() {
        byte[] printed=offer(DIGIT_ZERO,40,245);
        byte[] shaded=offer(DIGIT_ZERO,72,212);
        shaded[8*WIDTH+40]=OfferBody.tone(104);
        assertTrue(OfferBody.matchesPrint(printed,shaded,WIDTH));
    }

    @Test public void distinguishesOneDigitAndNewLetteringWithinTheBody() {
        byte[] printed=offer(DIGIT_ZERO,40,245);
        assertFalse(OfferBody.matchesPrint(printed,offer(DIGIT_EIGHT,40,245),WIDTH));
        byte[] added=printed.clone();
        added[8*WIDTH+56]=OfferBody.tone(42);
        assertFalse(OfferBody.matchesPrint(printed,added,WIDTH));
    }

    @Test public void missingNumberUnderAnIntermediateShadeFailsLocalSupport() {
        byte[] printed=offer(DIGIT_ZERO,40,245);
        byte[] erased=printed.clone();
        for (int y=8;y<18;y++) Arrays.fill(erased,y*WIDTH+40,y*WIDTH+46,OfferBody.tone(128));
        assertFalse(OfferBody.matchesPrint(printed,erased,WIDTH));

        Arrays.fill(erased,OfferBody.tone(128));
        assertFalse(OfferBody.matchesPrint(printed,erased,WIDTH));
        assertFalse(OfferBody.matchesPrint(erased,erased,WIDTH));
    }

    private static byte[] offer(String[] lastDigit,int ink,int background) {
        byte[] print=new byte[WIDTH*HEIGHT];
        Arrays.fill(print,OfferBody.tone(background));
        draw(print,DIGIT_ONE,8,ink);
        draw(print,DIGIT_ZERO,24,ink);
        draw(print,lastDigit,40,ink);
        return print;
    }

    private static void draw(byte[] print,String[] glyph,int x,int ink) {
        for (int row=0;row<glyph.length;row++) for (int col=0;col<glyph[row].length();col++) {
            if (glyph[row].charAt(col)!='1') continue;
            int pos=(8+row*2)*WIDTH+x+col*2;
            for (int scan=0;scan<2;scan++) Arrays.fill(print,pos+scan*WIDTH,pos+scan*WIDTH+2,OfferBody.tone(ink));
        }
    }
}
