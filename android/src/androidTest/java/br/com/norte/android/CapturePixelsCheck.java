package br.com.norte.android;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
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
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

final class CapturePixelsCheck {
    static void run() throws Exception {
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
}
