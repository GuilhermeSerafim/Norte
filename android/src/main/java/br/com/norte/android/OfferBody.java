package br.com.norte.android;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.mlkit.vision.text.Text;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** In-memory evidence for the printed card, excluding the map and the animated action button. */
final class OfferBody {
    private static final int TILE=8, MIN_TONE_PIXELS=4;
    private static final byte INK=-2, PAPER=2;
    private final Rect area;
    private final int width,height;
    private final byte[] digest, print;
    private final OfferFingerprint action;

    private OfferBody(Rect area,Bitmap frame,OfferFingerprint action) {
        this.area=area;
        width=frame.getWidth();
        height=frame.getHeight();
        this.action=action;
        print=new byte[area.width()*area.height()];
        digest=digest(frame,area,print);
    }

    static OfferBody capture(Text text,Bitmap preview,Bitmap frame) {
        Rect heading=null,action=null;
        for (Text.TextBlock block:text.getTextBlocks()) for (Text.Line line:block.getLines()) {
            Rect box=line.getBoundingBox();
            if (box==null || box.isEmpty()) continue;
            if (DriverOffer.CATEGORY.matcher(line.getText()).find()) {
                if (heading!=null) return null;
                heading=box;
            }
            String words=DestinationContext.normalize(line.getText());
            if (words.equals("aceitar") || words.equals("selecionar")) {
                if (action!=null) return null;
                action=box;
            }
        }
        if (heading==null || action==null || heading.bottom>=action.top) return null;
        Rect content=new Rect(heading);
        int lines=0;
        for (Text.TextBlock block:text.getTextBlocks()) for (Text.Line line:block.getLines()) {
            Rect box=line.getBoundingBox();
            if (box!=null && !box.isEmpty() && box.top>=heading.bottom && box.bottom<=action.top) {
                content.union(box);
                lines++;
            }
        }
        if (lines<4) return null;
        int pad=heading.height();
        float x=frame.getWidth()/(float)preview.getWidth(), y=frame.getHeight()/(float)preview.getHeight();
        Rect area=new Rect(Math.max(0,(int)((content.left-pad)*x)),Math.max(0,(int)(heading.top*y)),
                Math.min(frame.getWidth(),(int)Math.ceil((content.right+pad)*x)),
                Math.min(frame.getHeight(),(int)Math.ceil(content.bottom*y)));
        return area.isEmpty() ? null : new OfferBody(area,frame,OfferFingerprint.fromAction(action,preview,frame));
    }

    boolean matches(Bitmap frame) {
        return width==frame.getWidth() && height==frame.getHeight() && Arrays.equals(digest,digest(frame,area,null));
    }

    boolean matchesAction(Bitmap frame) {
        return action!=null && action.matches(frame);
    }

    /** Checks the print within the learned rectangle. Other cards outside it need a separate check. */
    boolean matchesPrint(Bitmap frame) {
        if (width!=frame.getWidth() || height!=frame.getHeight()) return false;
        int width=area.width(),rows=Math.min(16,area.height());
        int[] pixels=new int[width*rows];
        byte[] current=new byte[print.length];
        for (int y=0;y<area.height();y+=rows) {
            int count=Math.min(rows,area.height()-y);
            frame.getPixels(pixels,0,width,area.left,area.top+y,width,count);
            readTones(pixels,current,y*width,width*count);
        }
        return matchesPrint(print,current,width);
    }

    static boolean matchesPrint(byte[] reference,byte[] current,int width) {
        if (width<=0 || reference.length!=current.length || reference.length%width!=0) return false;
        int height=reference.length/width;
        boolean hasInk=false,hasPaper=false;
        for (int top=0;top<height;top+=TILE) for (int left=0;left<width;left+=TILE) {
            int oldInk=0,oldPaper=0,ink=0,paper=0;
            for (int y=top;y<Math.min(top+TILE,height);y++) {
                for (int x=left;x<Math.min(left+TILE,width);x++) {
                    int i=y*width+x;
                    byte before=reference[i],after=current[i];
                    if (before==INK) {
                        if (after==PAPER) return false;
                        oldInk++;
                        if (after<0) ink++;
                    } else if (before==PAPER) {
                        if (after==INK) return false;
                        oldPaper++;
                        if (after>0) paper++;
                    }
                }
            }
            // Intermediate shades cannot erase a local patch of printed text.
            if ((oldInk>=MIN_TONE_PIXELS && ink*2<oldInk)
                    || (oldPaper>=MIN_TONE_PIXELS && paper*2<oldPaper)) return false;
            hasInk|=oldInk>=MIN_TONE_PIXELS;
            hasPaper|=oldPaper>=MIN_TONE_PIXELS;
        }
        return hasInk && hasPaper;
    }

    static byte tone(int luminance) {
        if (luminance<=96) return INK;
        if (luminance>=160) return PAPER;
        if (luminance<=112) return -1;
        if (luminance>=144) return 1;
        return 0;
    }

    private static void readTones(int[] pixels,byte[] tones,int offset,int count) {
        for (int i=0;i<count;i++) {
            int rgb=pixels[i];
            tones[offset+i]=tone((77*((rgb>>16)&255)+150*((rgb>>8)&255)+29*(rgb&255))>>8);
        }
    }

    private static byte[] digest(Bitmap frame,Rect area,byte[] print) {
        try {
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            int width=area.width(), rows=Math.min(16,area.height());
            int[] pixels=new int[width*rows];
            ByteBuffer bytes=ByteBuffer.allocate(pixels.length*4);
            for (int y=area.top;y<area.bottom;y+=rows) {
                int height=Math.min(rows,area.bottom-y);
                frame.getPixels(pixels,0,width,area.left,y,width,height);
                bytes.asIntBuffer().put(pixels,0,width*height);
                hash.update(bytes.array(),0,width*height*4);
                if (print!=null) readTones(pixels,print,(y-area.top)*width,width*height);
            }
            return hash.digest();
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
