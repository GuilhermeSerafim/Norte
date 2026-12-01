package br.com.norte.android;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.mlkit.vision.text.Text;

/** Horizontal contrast of the whole viewport, paired with the card's strict text anchors. */
final class LayoutEvidence {
    private static final int LONG_EDGE=240;
    private static final int STRONG=32, WEAK=12;
    private static final int CHANGED_EDGES=6;
    private final int width,height,left,top,right,bottom,actionTop,actionBottom;
    private final short[] contrast;

    enum Match { BODY, EXTERIOR, DIFFERENT }

    private LayoutEvidence(int[] samples,int width,int height,int left,int top,int right,int bottom,
                           int actionTop,int actionBottom) {
        this.width=width; this.height=height;
        this.left=left; this.top=top; this.right=right; this.bottom=bottom;
        this.actionTop=actionTop; this.actionBottom=actionBottom;
        contrast=new short[width*height];
        for (int y=0;y<height;y++) for (int x=1;x<width;x++) {
            int i=y*width+x;
            contrast[i]=(short)(samples[i]-samples[i-1]);
        }
    }

    static LayoutEvidence capture(Bitmap frame,Bitmap preview,Text text) {
        Rect header=null, action=null;
        for (Text.TextBlock block:text.getTextBlocks()) for (Text.Line line:block.getLines()) {
            Rect box=line.getBoundingBox();
            if (box==null || box.isEmpty()) continue;
            String words=DestinationContext.normalize(line.getText());
            if (DriverOffer.CATEGORY.matcher(line.getText()).find()) {
                if (header!=null) return null;
                header=box;
            }
            if (words.equals("aceitar") || words.equals("selecionar")) {
                if (action!=null) return null;
                action=box;
            }
        }
        if (header==null || action==null || header.bottom>=action.top) return null;
        int left=Math.min(header.left,action.left), right=Math.max(header.right,action.right);
        int top=header.top, bottom=action.bottom;
        int lastTextAbove=header.bottom, firstTextBelow=preview.getHeight();
        boolean actionClear=true;
        for (Text.TextBlock block:text.getTextBlocks()) for (Text.Line line:block.getLines()) {
            Rect box=line.getBoundingBox();
            if (box==null) continue;
            if (!box.isEmpty()) {
                if (box.bottom<=action.top) lastTextAbove=Math.max(lastTextAbove,box.bottom);
                else if (box.top>=action.bottom) firstTextBelow=Math.min(firstTextBelow,box.top);
                else if (box.top!=action.top || box.bottom!=action.bottom
                        || box.left!=action.left || box.right!=action.right) actionClear=false;
            }
            if (box.top<top || box.bottom>bottom) continue;
            left=Math.min(left,box.left);
            right=Math.max(right,box.right);
        }
        int pad=2*Math.max(header.height(),action.height());
        int width=sampleSize(frame.getWidth(),frame.getHeight());
        int height=sampleSize(frame.getHeight(),frame.getWidth());
        float sx=width/(float)preview.getWidth(), sy=height/(float)preview.getHeight();
        int sampleLeft=Math.max(0,(int)((left-pad)*sx)), sampleTop=Math.max(0,(int)((top-pad)*sy));
        int sampleRight=Math.min(width,(int)Math.ceil((right+pad)*sx));
        int sampleBottom=Math.min(height,(int)Math.ceil((bottom+pad)*sy));
        if (width*height-(sampleRight-sampleLeft)*(sampleBottom-sampleTop)<width) return null;
        // The action's colored background extends beyond its OCR lettering. Keep the
        // band inside the card envelope and stop before adjacent recognized lines.
        int actionPad=(3*action.height()+1)/2;
        int bandTop=sampleRowLimit(Math.max(lastTextAbove,action.top-actionPad),preview.getHeight(),height);
        int bandBottom=actionClear
                ? sampleRowLimit(Math.min(firstTextBelow,action.bottom+actionPad),preview.getHeight(),height) : 0;
        return fromSamples(sample(frame,width,height),width,height,sampleLeft,sampleTop,sampleRight,sampleBottom,
                Math.max(sampleTop,bandTop),Math.min(sampleBottom,bandBottom));
    }

    static LayoutEvidence fromSamples(int[] samples,int width,int height,int left,int top,int right,int bottom) {
        return fromSamples(samples,width,height,left,top,right,bottom,0,0);
    }

    static LayoutEvidence fromSamples(int[] samples,int width,int height,int left,int top,int right,int bottom,
                                      int actionTop,int actionBottom) {
        return new LayoutEvidence(samples,width,height,left,top,right,bottom,actionTop,actionBottom);
    }

    boolean matches(Bitmap frame) {
        return sampleSize(frame.getWidth(),frame.getHeight())==width
                && sampleSize(frame.getHeight(),frame.getWidth())==height
                && matchesSamples(sample(frame,width,height));
    }

    boolean matchesSamples(int[] samples) {
        return matchesSamples(samples,0,true,false);
    }

    Match compare(Bitmap frame,int displayStatusTop,int displayHeight) {
        if (sampleSize(frame.getWidth(),frame.getHeight())!=width
                || sampleSize(frame.getHeight(),frame.getWidth())!=height) return Match.DIFFERENT;
        return compareSamples(sample(frame,width,height),statusSampleLimit(displayStatusTop,displayHeight,height));
    }

    boolean matchesOutsideAction(Bitmap frame,int displayStatusTop,int displayHeight) {
        return actionTop<actionBottom
                && sampleSize(frame.getWidth(),frame.getHeight())==width
                && sampleSize(frame.getHeight(),frame.getWidth())==height
                && matchesOutsideActionSamples(sample(frame,width,height),
                    statusSampleLimit(displayStatusTop,displayHeight,height));
    }

    boolean matchesOutsideActionSamples(int[] samples,int firstRow) {
        return actionTop<actionBottom && firstRow>=0 && firstRow<height
                && matchesSamples(samples,firstRow,false,true);
    }

    boolean matchesBodySamples(int[] samples,int firstRow) {
        return compareSamples(samples,firstRow)==Match.BODY;
    }

    Match compareSamples(int[] samples,int firstRow) {
        if (firstRow<0 || firstRow>=height) return Match.DIFFERENT;
        int body=0,outside=0;
        for (int y=firstRow;y<height;y++) for (int x=1;x<width;x++) {
            int i=y*width+x;
            if (!conflicts(contrast[i],samples[i]-samples[i-1])) continue;
            body++;
            if (outsidePair(x,y) && ++outside>=CHANGED_EDGES) return Match.DIFFERENT;
        }
        return body<CHANGED_EDGES ? Match.BODY : Match.EXTERIOR;
    }

    private boolean matchesSamples(int[] samples,int firstRow,boolean exteriorOnly,boolean outsideActionOnly) {
        int changed=0;
        for (int y=firstRow;y<height;y++) for (int x=1;x<width;x++) {
            if (exteriorOnly && !outsidePair(x,y)) continue;
            if (outsideActionOnly && y>=actionTop && y<actionBottom && x>left && x<right) continue;
            int i=y*width+x;
            int before=contrast[i], after=samples[i]-samples[i-1];
            // A flat shade change across a row leaves its horizontal edges in place.
            if (conflicts(before,after)) {
                if (++changed>=CHANGED_EDGES) return false;
            }
        }
        return true;
    }

    static int displayStatusInset(int displayHeight,boolean verifiedMaximum,int maximumInset,int rootInset,int windowTop) {
        if (verifiedMaximum) return maximumInset>0 && maximumInset<displayHeight ? maximumInset : 0;
        // Insets from the attached overlay root are relative to its own window.
        if (rootInset<=0 || windowTop<0 || windowTop>=displayHeight || rootInset>=displayHeight-windowTop) return 0;
        return rootInset+windowTop;
    }

    static int statusSampleLimit(int displayStatusTop,int displayHeight,int sampledHeight) {
        return sampleRowLimit(displayStatusTop,displayHeight,sampledHeight);
    }

    private static int sampleRowLimit(int top,int sourceHeight,int sampledHeight) {
        if (top<=0 || sourceHeight<=0) return 0;
        // Classify each sample by its center in display coordinates, without two rounds of truncation.
        return Math.max(0,(int)Math.ceil(top*(double)sampledHeight/sourceHeight-.5));
    }

    private static boolean conflicts(int before,int after) {
        return Math.abs(before)>=STRONG && !supports(before,after)
                || Math.abs(after)>=STRONG && !supports(after,before);
    }

    private boolean outsidePair(int x,int y) {
        return y<top || y>=bottom || x<left || x>right;
    }

    private static boolean supports(int strong,int other) {
        return strong>0 ? other>=WEAK : other<=-WEAK;
    }

    private static int sampleSize(int side,int other) {
        return Math.max(1,Math.round(side*Math.min(1f,LONG_EDGE/(float)Math.max(side,other))));
    }

    private static int[] sample(Bitmap frame,int width,int height) {
        Bitmap small=Bitmap.createScaledBitmap(frame,width,height,true);
        try {
            int[] pixels=new int[width*height];
            small.getPixels(pixels,0,width,0,0,width,height);
            for (int i=0;i<pixels.length;i++) {
                int rgb=pixels[i];
                pixels[i]=(77*((rgb>>16)&255)+150*((rgb>>8)&255)+29*(rgb&255))>>8;
            }
            return pixels;
        } finally { if (small!=frame) small.recycle(); }
    }
}
