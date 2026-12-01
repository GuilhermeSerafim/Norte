package br.com.norte.android;

import org.junit.Test;

import static org.junit.Assert.*;

public class LayoutEvidenceActionTest {
    private static final int W=40, H=60;
    private static final int LEFT=8, TOP=25, RIGHT=32, BOTTOM=54;
    private static final int ACTION_TOP=47, ACTION_BOTTOM=54;

    private final int[] original=new int[W*H];

    @Test public void buttonAnimationCanChangeTheBodyWithoutChangingTheRestOfTheViewport() {
        LayoutEvidence evidence=evidence();
        int[] animation=original.clone();
        draw(animation,10,30,48,53);
        assertEquals(LayoutEvidence.Match.EXTERIOR,evidence.compareSamples(animation,0));
        assertTrue(evidence.matchesOutsideActionSamples(animation,0));
    }

    @Test public void otherTextAndASecondCardAreStillCheckedAboveBesideAndBelowTheButton() {
        LayoutEvidence evidence=evidence();
        int[][] regions={{10,30,9,17},{10,30,40,46},{0,8,48,52},{32,40,48,52},{10,30,54,58}};
        for (int[] rectangle:regions) {
            int[] changed=original.clone();
            draw(changed,10,30,48,53);
            draw(changed,rectangle[0],rectangle[1],rectangle[2],rectangle[3]);
            assertFalse(evidence.matchesOutsideActionSamples(changed,0));
        }
        int[] crossesButtonEdge=original.clone();
        draw(crossesButtonEdge,LEFT,LEFT+1,48,54);
        assertFalse(evidence.matchesOutsideActionSamples(crossesButtonEdge,0));
    }

    @Test public void mapAndChangedAddressDigitRemainVisibleToTheGuard() {
        // A narrow vertical stroke is enough when it occupies several sample rows.
        draw(original,15,16,34,40);
        LayoutEvidence evidence=evidence();
        int[] differentNumber=original.clone();
        draw(differentNumber,16,17,34,40);
        assertFalse(evidence.matchesOutsideActionSamples(differentNumber,0));
        int[] map=new int[W*H];
        draw(map,1,39,12,58);
        assertFalse(evidence.matchesOutsideActionSamples(map,0));
    }

    @Test public void onlyTheReportedStatusInsetIsExcludedAndMissingActionIsConservative() {
        int[] chromeAndAnimation=original.clone();
        draw(chromeAndAnimation,1,39,1,4);
        draw(chromeAndAnimation,10,30,48,53);
        assertFalse(evidence().matchesOutsideActionSamples(chromeAndAnimation,0));
        assertTrue(evidence().matchesOutsideActionSamples(chromeAndAnimation,4));
        assertFalse(LayoutEvidence.fromSamples(original,W,H,LEFT,TOP,RIGHT,BOTTOM)
                .matchesOutsideActionSamples(chromeAndAnimation,4));
    }

    private LayoutEvidence evidence() {
        return LayoutEvidence.fromSamples(original,W,H,LEFT,TOP,RIGHT,BOTTOM,ACTION_TOP,ACTION_BOTTOM);
    }

    private static void draw(int[] pixels,int left,int right,int top,int bottom) {
        for (int y=top;y<bottom;y++) for (int x=left;x<right;x++) pixels[y*W+x]=(x-left)%2==0 ? 200 : 0;
    }
}
