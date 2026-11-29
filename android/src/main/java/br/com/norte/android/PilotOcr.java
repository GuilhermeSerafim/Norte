package br.com.norte.android;

import android.graphics.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

/** Keep the bundled model ready while the driver switches to the shared app. */
final class PilotOcr {
    private static TextRecognizer engine;
    static synchronized TextRecognizer get() {
        if (engine==null) engine=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        return engine;
    }
    private static boolean warmed;
    static volatile boolean initialized;
    static synchronized void warm() {
        if(warmed) return;
        warmed=true;
        Bitmap sample=Bitmap.createBitmap(180,48,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(sample); c.drawColor(Color.WHITE);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); p.setTextSize(22); p.setColor(Color.BLACK);
        c.drawText("Norte 10 min",5,32,p);
        get().process(InputImage.fromBitmap(sample,0)).addOnCompleteListener(t->{
            sample.recycle();
            initialized=true;
        });
    }
}
