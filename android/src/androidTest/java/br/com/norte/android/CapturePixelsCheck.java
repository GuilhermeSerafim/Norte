package br.com.norte.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.ImageReader;
import android.media.ImageWriter;
import android.os.Handler;
import android.os.Looper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

final class CapturePixelsCheck {
    static void run() throws Exception {
        checkOfferFingerprint();
        checkFingerprintNoiseAndIdentityChanges();
        CaptureService service=new CaptureService();
        Method copy=CaptureService.class.getDeclaredMethod("copyPixels",Image.class);
        copy.setAccessible(true);
        Field storage=CaptureService.class.getDeclaredField("packedPixels");
        storage.setAccessible(true);
        Field digest=CaptureService.class.getDeclaredField("currentDigest");
        digest.setAccessible(true);

        Semaphore available=new Semaphore(0);
        int width=73, height=61;
        try (ImageReader reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2);
             ImageWriter writer=ImageWriter.newInstance(reader.getSurface(),1)) {
            reader.setOnImageAvailableListener(ignored->available.release(),new Handler(Looper.getMainLooper()));
            ByteBuffer reused=null;
            for (int red : new int[]{17,68}) {
                byte[] pixel={(byte)red,34,51,(byte)255};
                Image input=writer.dequeueInputImage();
                Image.Plane plane=input.getPlanes()[0];
                ByteBuffer rgba=plane.getBuffer();
                byte[] expected=new byte[width*height*4];
                for (int y=0;y<height;y++) {
                    for (int x=0;x<width;x++) {
                        rgba.position(y*plane.getRowStride()+x*plane.getPixelStride());
                        rgba.put(pixel);
                        System.arraycopy(pixel,0,expected,(width*y+x)*4,4);
                    }
                }
                writer.queueInputImage(input);
                if (!available.tryAcquire(5,TimeUnit.SECONDS)) throw new AssertionError("No image produced");
                try (Image image=reader.acquireNextImage()) {
                    Bitmap bitmap=(Bitmap)copy.invoke(service,image);
                    try {
                        if (bitmap.getPixel(width-1,height-1)!=Color.rgb(red,34,51))
                            throw new AssertionError("Bitmap pixels changed");
                        if (!Arrays.equals(MessageDigest.getInstance("SHA-256").digest(expected),(byte[])digest.get(service)))
                            throw new AssertionError("Pixel digest changed");
                        ByteBuffer packed=(ByteBuffer)storage.get(service);
                        if (reused!=null && reused!=packed) throw new AssertionError("Packed buffer was reallocated");
                        reused=packed;
                        ByteBuffer bytes=packed.duplicate();
                        bytes.clear();
                        while (bytes.hasRemaining()) {
                            if (bytes.get()!=0) throw new AssertionError("Packed buffer retained raw pixels");
                        }
                    } finally { bitmap.recycle(); }
                }
            }
        }
    }

    private static void checkOfferFingerprint() {
        Bitmap reference=Bitmap.createBitmap(460,180,Bitmap.Config.ARGB_8888);
        Bitmap current=reference.copy(Bitmap.Config.ARGB_8888,true);
        try {
            Canvas canvas=new Canvas(reference);
            canvas.drawColor(Color.WHITE);
            Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
            ink.setColor(Color.BLACK);
            ink.setTextSize(26);
            canvas.drawText("Av. Paulista, 1578",20,100,ink);
            canvas.drawText("Aceitar",20,150,ink);
            OfferFingerprint fingerprint=OfferFingerprint.fromRegions(reference, Arrays.asList(
                    new Rect(10,70,270,110),new Rect(10,120,145,155)));
            if (fingerprint==null) throw new AssertionError("reference has no legible identity");
            canvas=new Canvas(current);
            canvas.drawBitmap(reference,0,0,null);
            ink.setColor(Color.BLUE);
            canvas.drawRect(0,0,460,30,ink);
            ink.setColor(Color.argb(225,54,112,190));
            canvas.drawRect(0,82,460,104,ink);
            if (!fingerprint.matches(current)) throw new AssertionError("tint and map movement changed the offer");
            canvas.drawColor(Color.WHITE);
            ink.setColor(Color.BLACK);
            canvas.drawText("Av. Paulista, 1573",20,100,ink);
            canvas.drawText("Aceitar",20,150,ink);
            if (fingerprint.matches(current)) throw new AssertionError("different street number matched");
            canvas.drawColor(Color.WHITE);
            if (fingerprint.matches(current)) throw new AssertionError("empty map matched");
        } finally {
            reference.recycle();
            current.recycle();
        }
    }

    private static void checkFingerprintNoiseAndIdentityChanges() {
        Bitmap reference=Bitmap.createBitmap(460,180,Bitmap.Config.ARGB_8888);
        Bitmap current=reference.copy(Bitmap.Config.ARGB_8888,true);
        Rect fare=new Rect(10,10,160,50), pickup=new Rect(10,62,270,105);
        Rect destination=new Rect(10,102,300,140), action=new Rect(10,140,160,178);
        try {
            renderFingerprintCard(reference,"R$ 24,00","Av. Paulista, 1578","Aceitar");
            OfferFingerprint fingerprint=OfferFingerprint.fromRegions(reference,Arrays.asList(fare,destination),
                    Collections.singletonList(pickup),action);
            if (fingerprint==null) throw new AssertionError("reference has no legible identity");

            new Canvas(current).drawBitmap(reference,0,0,null);
            int gray=Color.rgb(120,120,120);
            int actionRow=inkRow(reference,action);
            for (int x=145;x<153;x++) current.setPixel(x,actionRow,gray);
            current.setPixel(265,inkRow(reference,pickup),gray);
            if (!fingerprint.matches(current)) throw new AssertionError("weak noise masked the same offer");

            renderFingerprintCard(current,"R$ 25,00","Av. Paulista, 1578","Aceitar");
            if (fingerprint.matches(current)) throw new AssertionError("changed fare matched");
            renderFingerprintCard(current,"R$ 24,00","Av. Paulista, 1573","Aceitar");
            if (fingerprint.matches(current)) throw new AssertionError("different destination number matched");
            renderFingerprintCard(current,"R$ 24,00","Rua Augusta, 1578","Aceitar");
            if (fingerprint.matches(current)) throw new AssertionError("different destination street matched");
            renderFingerprintCard(current,"R$ 24,00","Av. Paulista, 1578","");
            if (fingerprint.matches(current)) throw new AssertionError("missing action matched");
            renderFingerprintCard(current,"R$ 24,00","Av. Paulista, 1578","Cancelar");
            if (fingerprint.matches(current)) throw new AssertionError("different action matched");
        } finally {
            reference.recycle();
            current.recycle();
        }
    }

    private static int inkRow(Bitmap frame,Rect band) {
        for (int y=band.top;y<band.bottom;y+=2)
            for (int x=band.left;x<band.right;x++)
                if (frame.getPixel(x,y)==Color.BLACK) return y;
        throw new AssertionError("fixture has no dark ink");
    }

    private static void renderFingerprintCard(Bitmap frame,String fare,String destination,String action) {
        Canvas canvas=new Canvas(frame);
        canvas.drawColor(Color.WHITE);
        Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Color.BLACK);
        ink.setTextSize(24);
        canvas.drawText(fare,20,36,ink);
        canvas.drawText("Rua Piloto, São Paulo",20,86,ink);
        canvas.drawText(destination,20,126,ink);
        canvas.drawText(action,20,166,ink);
    }
}
