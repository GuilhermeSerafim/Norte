package br.com.norte.android;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.mlkit.vision.text.Text;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Transient text shapes of a single offer. No screenshots or OCR strings are retained here. */
final class OfferFingerprint {
    private final int width, height;
    private final List<Band> bands;

    private OfferFingerprint(Bitmap frame,List<Band> bands) {
        width=frame.getWidth();
        height=frame.getHeight();
        this.bands=bands;
    }

    static OfferFingerprint capture(Text text,DriverOffer.Addresses offer,Bitmap preview,Bitmap frame) {
        if (offer==null) return null;
        String pickup=DestinationContext.normalize(offer.pickup);
        String destination=DestinationContext.normalize(offer.destination);
        if (pickup.isEmpty() || destination.isEmpty() || pickup.equals(destination)) return null;
        boolean[] from=new boolean[pickup.length()], to=new boolean[destination.length()];
        List<Rect> exact=new ArrayList<>(), endpoints=new ArrayList<>();
        Rect action=null;
        for (Text.TextBlock block : text.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect bounds=line.getBoundingBox();
                if (bounds==null || bounds.isEmpty()) continue;
                String words=DestinationContext.normalize(line.getText());
                boolean accept=words.equals("aceitar") || words.equals("selecionar");
                boolean endpoint=cover(pickup,words,from);
                endpoint=cover(destination,words,to) || endpoint;
                boolean exactIdentity=DriverOffer.CATEGORY.matcher(line.getText()).find()
                        || DriverOffer.PRICE.matcher(line.getText().trim()).matches()
                        || (endpoint && words.codePoints().anyMatch(Character::isDigit));
                if (!endpoint && !accept && !exactIdentity) continue;
                Rect area=regionInFrame(bounds,preview,frame);
                if (area.isEmpty()) continue;
                if (accept) {
                    if (action!=null) return null;
                    action=area;
                } else if (exactIdentity) {
                    exact.add(area);
                } else {
                    endpoints.add(area);
                }
            }
        }
        if (action==null || !complete(pickup,from) || !complete(destination,to)) return null;
        return fromRegions(frame,exact,endpoints,action);
    }

    static OfferFingerprint fromAction(Rect bounds,Bitmap preview,Bitmap frame) {
        Rect action=regionInFrame(bounds,preview,frame);
        return action.isEmpty() ? null : fromRegions(frame,Collections.emptyList(),Collections.emptyList(),action);
    }

    private static Rect regionInFrame(Rect bounds,Bitmap preview,Bitmap frame) {
        float sx=frame.getWidth()/(float)preview.getWidth(), sy=frame.getHeight()/(float)preview.getHeight();
        // Include space on either side for a suffix, another digit, or the destination warning icon.
        int pad=bounds.height();
        return new Rect(Math.max(0,(int)((bounds.left-pad)*sx)),Math.max(0,(int)(bounds.top*sy)),
                Math.min(frame.getWidth(),(int)Math.ceil((bounds.right+pad)*sx)),
                Math.min(frame.getHeight(),(int)Math.ceil(bounds.bottom*sy)));
    }

    private static boolean cover(String endpoint,String words,boolean[] covered) {
        if (words.length()<2) return false;
        int i=(" "+endpoint+" ").indexOf(" "+words+" ");
        if (i<0) return false;
        for (int j=i;j<i+words.length();j++) covered[j]=true;
        return true;
    }

    private static boolean complete(String text,boolean[] covered) {
        for (int i=0;i<covered.length;i++) if (text.charAt(i)!=' ' && !covered[i]) return false;
        return true;
    }

    static OfferFingerprint fromRegions(Bitmap frame,List<Rect> regions) {
        return fromRegions(frame,regions,Collections.emptyList(),null);
    }

    static OfferFingerprint fromRegions(Bitmap frame,List<Rect> exact,List<Rect> endpoints,Rect action) {
        List<Band> bands=new ArrayList<>();
        for (Rect area : exact) bands.add(new Band(area,Role.EXACT));
        for (Rect area : endpoints) bands.add(new Band(area,Role.UNNUMBERED_ENDPOINT));
        if (action!=null) bands.add(new Band(action,Role.ACTION));
        for (Band band : bands) if (!band.check(frame,true)) return null;
        return bands.isEmpty() ? null : new OfferFingerprint(frame,bands);
    }

    boolean matches(Bitmap frame) {
        if (frame.getWidth()!=width || frame.getHeight()!=height) return false;
        for (Band band : bands) if (!band.check(frame,false)) return false;
        return true;
    }

    private enum Role { EXACT, UNNUMBERED_ENDPOINT, ACTION }

    /** Compare the strong ink and background pixels relative to each row's current contrast. */
    private static final class Band {
        final Rect area;
        final Role role;
        final byte[] shapes;
        final boolean[] usedRows;
        int learnedLow, learnedHigh;
        Band(Rect area,Role role) {
            this.area=area;
            this.role=role;
            shapes=new byte[area.width()*area.height()];
            usedRows=new boolean[area.height()];
        }
        boolean check(Bitmap frame,boolean learn) {
            int w=area.width(),h=area.height();
            int[] pixels=new int[w*h];
            frame.getPixels(pixels,0,w,area.left,area.top,w,h);
            int count=0, supportedLow=0, supportedHigh=0;
            boolean ambiguousEndpointPixel=false;
            for (int y=0;y<h;y+=2) {
                if (!learn && !usedRows[y]) continue;
                int lo=255,hi=0;
                int base=y*w;
                for (int x=0;x<w;x++) {
                    int rgb=pixels[base+x];
                    int luma=(77*((rgb>>16)&255)+150*((rgb>>8)&255)+29*(rgb&255))>>8;
                    pixels[base+x]=luma;
                    lo=Math.min(lo,luma);
                    hi=Math.max(hi,luma);
                }
                int range=hi-lo;
                if (learn && range<50) continue;
                if (!learn && range<3) return false;
                int mid=(hi+lo)/2, low=lo+range/5, high=hi-range/5;
                for (int x=0;x<w;x++) {
                    int i=base+x, value=pixels[i];
                    if (learn) {
                        if (value<=low) { shapes[i]=-1; learnedLow++; }
                        else if (value>=high) { shapes[i]=1; learnedHigh++; }
                        continue;
                    }
                    int shape=shapes[i];
                    if (shape==0) continue;
                    boolean opposite=shape<0 ? value>=high : value<=low;
                    if (role==Role.ACTION) {
                        // Shimmer can move isolated pixels into the ambiguous middle.
                        // Keep both ink and background and reject a strong change of polarity.
                        if (opposite) return false;
                        if (shape<0 && value<=mid) supportedLow++;
                        if (shape>0 && value>mid) supportedHigh++;
                    } else if (shape<0 ? value>mid : value<=mid) {
                        if (role!=Role.UNNUMBERED_ENDPOINT || opposite || ambiguousEndpointPixel) return false;
                        ambiguousEndpointPixel=true;
                    }
                }
                if (learn) usedRows[y]=true;
                count++;
            }
            if (count<3) return false;
            if (role!=Role.ACTION) return true;
            if (learn) return learnedLow>0 && learnedHigh>0;
            return supportedLow>=learnedLow-learnedLow/2 && supportedHigh>=learnedHigh-learnedHigh/2;
        }
    }
}
