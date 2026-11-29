package br.com.norte.simulador;

import android.app.Activity;
import android.os.*;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import br.com.norte.fixtures.SaoPauloOfferPrint;
import br.com.norte.fixtures.SaoPauloTestAddress;
import static br.com.norte.fixtures.SaoPauloTestAddress.*;
import java.util.Locale;

public final class OffersActivity extends Activity {
    private static final Locale BR = new Locale("pt", "BR");
    private static final int INK = 0xff152c2a, PAPER = 0xfffafcf9;
    private enum Trip {
        MORUMBI(MASP,BANDEIRANTES,27,10.2), PARQUE(MASP,IBIRAPUERA,16,4.6),
        PAULISTA(SESC,MASP,10,2.4), CENTRO(SESC,CONSOLACAO,19,4.4),
        INCOMPLETA(MASP,null,15,5.2);

        final SaoPauloTestAddress pickup, destination;
        final int minutes;
        final double km;

        Trip(SaoPauloTestAddress pickup,SaoPauloTestAddress destination,int minutes,double km) {
            this.pickup=pickup;
            this.destination=destination;
            this.minutes=minutes;
            this.km=km;
        }
    }
    private static final Trip[] TRIPS=Trip.values();
    private static final SaoPauloOfferPrint[] PRINTS=SaoPauloOfferPrint.values();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int index, reference;
    private boolean paused, waiting, visible;
    private final Runnable advance = () -> { if (waiting) next(); else { waiting = true; render(); } };
    private LinearLayout page;
    private FrameLayout stage;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            index = state.getInt("index"); reference = Math.min(state.getInt("reference"),PRINTS.length);
            paused = state.getBoolean("paused"); waiting = state.getBoolean("waiting");
        }
        page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(PAPER);
        page.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        setContentView(page);
        render();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("index", index); out.putInt("reference", reference);
        out.putBoolean("paused", paused); out.putBoolean("waiting", waiting);
    }
    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (reference == 0 && !waiting) logOfferVisible();
        schedule();
    }
    private void logOfferVisible() {
        stage.post(() -> android.util.Log.i("NortePilot", "Oferta simulada visível"));
    }
    @Override protected void onPause() { visible = false; handler.removeCallbacks(advance); super.onPause(); }
    private void schedule() {
        handler.removeCallbacks(advance);
        if (visible && !paused && reference == 0) handler.postDelayed(advance, waiting ? 2600 : 12000);
    }
    private void next() { index = (index + 1) % 100; waiting = false; reference = 0; render(); }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size, int ink, boolean bold) {
        TextView v = new TextView(this); v.setText(value); v.setTextColor(ink); v.setTextSize(size);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable s = new GradientDrawable(); s.setColor(color); s.setCornerRadius(dp(radius)); return s;
    }
    private void action(LinearLayout row, String name, Runnable run) {
        Button b = new Button(this); b.setAllCaps(false); b.setTextSize(14); b.setText(name);
        b.setOnClickListener(v -> run.run());
        row.addView(b, new LinearLayout.LayoutParams(0, dp(50), 1));
    }
    private void render() {
        page.removeAllViews();
        TextView title = text(reference == 0 ? "Norte  /  Simulador de ofertas"
                : "Print de teste · São Paulo · "+PRINTS[reference-1].label, 17, INK, true);
        title.setPadding(dp(18),dp(12),dp(12),dp(12)); page.addView(title);
        stage = new FrameLayout(this); page.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        if (reference > 0) showReference();
        else {
            stage.addView(new MapBackdrop(this, index));
            if (waiting) {
                TextView empty = text("Buscando próxima oferta…", 20, INK, true);
                empty.setGravity(Gravity.CENTER); empty.setBackgroundColor(PAPER);
                stage.addView(empty, new FrameLayout.LayoutParams(-1, dp(82), Gravity.BOTTOM));
            } else showOffer();
        }
        LinearLayout buttons = new LinearLayout(this); page.addView(buttons);
        if (reference == 0) {
            action(buttons, paused ? "Continuar" : "Pausar", () -> {paused = !paused; render();});
            action(buttons, "Próxima", this::next);
            action(buttons, "Prints", () -> {reference = 1; render();});
        } else {
            action(buttons, "Outro print", () -> {reference = reference % PRINTS.length+1; render();});
            action(buttons, "Voltar às ofertas", () -> {reference = 0; render();});
        }
        schedule();
    }
    private void showOffer() {
        if (visible) logOfferVisible();
        boolean dark = index % 2 == 1;
        int ink = dark ? 0xfff9faf8 : INK, secondary = dark ? 0xffc5d0cb : 0xff4c5d58;
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(dark ? 0xff192220 : 0xffffffff,20)); card.setPadding(dp(20),dp(12),dp(20),dp(13));
        FrameLayout.LayoutParams box = new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        box.setMargins(dp(12),0,dp(12),dp(8)); stage.addView(card,box);
        String category = index % 3 == 0 ? "UberX" : index % 3 == 1 ? "Comfort" : "Uber Black";
        card.addView(text(category + "   ·   Oferta fictícia",15,secondary,true));
        double fare = index == 0 ? 24.0 : 10.80 + ((index*819)%4950)/100.;
        card.addView(text(String.format(BR,"R$ %.2f",fare),34,ink,true));
        if (index % 3 == 1) card.addView(text("+ R$ 2,50 incluído",14,secondary,false));
        Trip trip=TRIPS[index%TRIPS.length];
        int pickupMin = 2 + index % 8;
        double pickupKm = 1 + (index*7%24)/10.;
        card.addView(text(String.format(BR,"A %d min (%.1f km) de distância",pickupMin,pickupKm),17,ink,true));
        card.addView(text(trip.pickup.display(),15,secondary,false));
        TextView tripTime=text(String.format(BR,"Viagem de %d minutos (%.1f km)",trip.minutes,trip.km),17,ink,true);
        tripTime.setPadding(0,dp(8),0,0);
        card.addView(tripTime);
        String destination=trip.destination==null ? "Endereço incompleto, São Paulo - SP" : trip.destination.display();
        card.addView(text(destination,15,secondary,false));
        if (index % 6 == 5) {
            View divider = new View(this); divider.setBackgroundColor(secondary);
            card.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
            card.addView(text("UberX  ·  R$ 19,80",20,ink,true));
            card.addView(text("A 3 min (1,4 km)\n"+SESC.display()+"\nViagem de 10 min (2,4 km)\n"+MASP.display(),15,secondary,false));
        }
        Button accept = new Button(this); accept.setText("Aceitar"); accept.setAllCaps(false);
        accept.setOnClickListener(v -> { waiting=true; render(); }); card.addView(accept);
    }
    private void showReference() {
        ImageView img = new ImageView(this); img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try {
            img.setImageBitmap(PRINTS[reference-1].draw(getAssets()));
            stage.addView(img);
        } catch (java.io.IOException e) { stage.addView(text("Imagem indisponível",18,INK,false)); }
    }
    private static final class MapBackdrop extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int step;
        MapBackdrop(Context context, int step) { super(context); this.step = step; }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c); c.save(); c.scale(getWidth()/400f,getHeight()/620f); c.drawColor(0xffe0e8df);
            p.setColor(0xffbdd9c0); c.drawRoundRect(228,25,358,142,18,18,p);
            p.setColor(0xffb9dce1); p.setStrokeWidth(18); c.drawLine(0,260,400,15,p);
            p.setColor(0xfffbfcf8); p.setStrokeWidth(7);
            for(int i=-3;i<14;i++) {c.drawLine(i*51,0,i*51+150,620,p); c.drawLine(0,i*67,400,i*67-96,p);}
            p.setStrokeWidth(5); p.setColor(0xff156650); Path line = new Path();
            int x = 80 + step%5*19; line.moveTo(x,210); line.lineTo(x+32,202); line.lineTo(x+14,116); line.lineTo(265,81);
            p.setStyle(Paint.Style.STROKE); c.drawPath(line,p); p.setStyle(Paint.Style.FILL);
            c.drawCircle(x,210,7,p); c.drawCircle(265,81,7,p); c.restore();
        }
    }
}
