package br.com.norte.fixtures;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import java.io.IOException;
import java.io.InputStream;

/** Static, fictional offers rendered into the same bitmap for the simulator and its OCR tests. */
public enum SaoPauloOfferPrint {
    PAULISTA("Paulista", "UberX", "R$ 24,00", "A 3 min (1,4 km)", SaoPauloTestAddress.SESC,
            "Viagem de 10 min (2,4 km)", SaoPauloTestAddress.MASP, false),
    MORUMBI("Morumbi", "Comfort", "R$ 36,80", "A 5 min (1,8 km)", SaoPauloTestAddress.MASP,
            "Viagem de 27 min (10,2 km)", SaoPauloTestAddress.BANDEIRANTES, true),
    IBIRAPUERA("Ibirapuera", "Comfort", "R$ 28,80", "A 3 min (1,7 km)", SaoPauloTestAddress.MASP,
            "Viagem de 16 min (4,6 km)", SaoPauloTestAddress.IBIRAPUERA, true);

    private static final int WIDTH=840, HEIGHT=1120;
    public final String label;
    private final String category, fare, pickupTime, tripTime;
    private final SaoPauloTestAddress pickup, destination;
    private final boolean dark;

    SaoPauloOfferPrint(String label,String category,String fare,String pickupTime,SaoPauloTestAddress pickup,
                       String tripTime,SaoPauloTestAddress destination,boolean dark) {
        this.label=label;
        this.category=category;
        this.fare=fare;
        this.pickupTime=pickupTime;
        this.pickup=pickup;
        this.tripTime=tripTime;
        this.destination=destination;
        this.dark=dark;
    }

    public Bitmap draw(AssetManager assets) throws IOException {
        Bitmap map;
        try (InputStream input=assets.open("fundo-mapa-sp.png")) {
            map=BitmapFactory.decodeStream(input);
        }
        if (map==null) throw new IOException("Fundo do mapa indisponível");
        Bitmap image=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(map,null,new Rect(0,0,WIDTH,HEIGHT),paint);
        map.recycle();

        int paper=dark ? 0xff182626 : 0xfffbfffc;
        int ink=dark ? 0xffeffaf5 : 0xff152c2a;
        int accent=dark ? 0xff7ce3c9 : 0xff00634e;
        paint.setColor(paper);
        canvas.drawRoundRect(32,405,808,1090,36,36,paint);
        line(canvas,paint,category+" · Oferta fictícia",89,483,36,accent,true);
        line(canvas,paint,fare,89,576,68,ink,true);
        paint.setColor(dark ? 0xff446258 : 0xffc7ded2);
        canvas.drawRect(89,612,751,615,paint);
        line(canvas,paint,pickupTime,89,672,37,ink,true);
        line(canvas,paint,pickup.streetLine,89,726,37,ink,false);
        line(canvas,paint,pickup.cityLine,89,770,37,ink,false);
        line(canvas,paint,tripTime,89,839,37,ink,true);
        line(canvas,paint,destination.streetLine,89,891,37,ink,false);
        line(canvas,paint,destination.cityLine,89,935,37,ink,false);
        paint.setColor(accent);
        canvas.drawRoundRect(89,969,751,1053,22,22,paint);
        paint.setTextAlign(Paint.Align.CENTER);
        line(canvas,paint,"Aceitar",420,1024,37,dark ? paper : 0xffffffff,true);
        return image;
    }

    private static void line(Canvas canvas,Paint paint,String text,int x,int y,int size,int color,boolean bold) {
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        canvas.drawText(text,x,y,paint);
    }
}
