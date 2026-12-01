package br.com.norte.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import br.com.norte.fixtures.SaoPauloOfferPrint;
import android.os.Bundle;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Exercises the bundled recognizer on synthetic offer images without capturing the device screen. */
public final class PublicCardCheck extends Instrumentation {
    private static final Pattern OFFER_FARE = Pattern.compile("(?i)\\bR\\s*[$S]\\s*24\\s*[,.]\\s*00\\b");
    private static final Pattern HOURLY_ESTIMATE = Pattern.compile(
            "(?i)\\bR\\s*[$S]\\s*48\\s*[,.]\\s*00\\s*/\\s*h\\s*est\\b");
    private static final Pattern TRIP_ESTIMATE = Pattern.compile(
            "(?i)\\b12\\s*min\\s*\\(\\s*3\\s*[,.]\\s*4\\s*km\\s*\\)\\s*est\\b");
    private static final Pattern PER_KM = Pattern.compile("(?i)\\bR\\s*[$S]\\s*3\\s*[,.]\\s*20\\s*/\\s*km\\b");
    private static final Pattern INCLUDED_BONUS = Pattern.compile("(?iu)\\bR\\s*[$S]\\s*2\\s*[,.]\\s*50\\s+inclu[ií]do\\b");
    private String mode;
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode=args==null ? "prints" : args.getString("mode","prints");
        start();
    }

    @Override public void onStart() {
        Bundle results = new Bundle();
        boolean passed = true;
        if ("home-ui".equals(mode) || "overlay-ui".equals(mode) || "route-shortcut".equals(mode) || "capture-pixels".equals(mode)) {
            try {
                if ("home-ui".equals(mode)) HomeUiCheck.run(this);
                else if ("overlay-ui".equals(mode)) OverlayUiCheck.run(this);
                else if ("route-shortcut".equals(mode)) {
                    RouteShortcutCheck.run(getTargetContext());
                    OfficialDistrictCheck.run(getTargetContext());
                } else CapturePixelsCheck.run();
                results.putString("result","OK "+mode);
            } catch (Exception | AssertionError error) { passed=false; results.putString("error",error.toString()); }
            finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED,results);
            return;
        }
        if ("capital".equals(mode)) {
            try { CapitalOfferCheck.run(getTargetContext(),results); }
            catch (Exception | AssertionError error) { passed=false; results.putString("error",error.toString()); }
            finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED,results);
            return;
        }
        if ("notifications".equals(mode) || "denied".equals(mode)) {
            try {
                OfferNotificationCheck.run(getTargetContext(), "denied".equals(mode));
                results.putString("result", "OK "+mode);
            } catch (Exception | AssertionError e) {
                passed=false;
                results.putString("error",e.toString());
            }
            finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED,results);
            return;
        }
        try (TextRecognizer ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)) {
            int[] widths = {432, 810};
            for (int width : widths) {
                passed &= check(ocr, results, "paulista", SaoPauloOfferPrint.PAULISTA.draw(getContext().getAssets()),
                        width, "avenida paulista 119 paraiso sao paulo sp", "avenida paulista 1578 bela vista sao paulo sp");
                passed &= check(ocr, results, "morumbi", SaoPauloOfferPrint.MORUMBI.draw(getContext().getAssets()),
                        width, "avenida paulista 1578 bela vista sao paulo sp", "avenida morumbi 4500 morumbi sao paulo sp");
                passed &= check(ocr, results, "ibirapuera", SaoPauloOfferPrint.IBIRAPUERA.draw(getContext().getAssets()),
                        width, "avenida paulista 1578 bela vista sao paulo sp", "avenida brigadeiro luis antonio 4131 moema sao paulo sp");
                passed &= check(ocr, results, "paulista_hora", paulistaWithRate(false), width,
                        "avenida paulista 119 paraiso sao paulo sp", "avenida paulista 1578 bela vista sao paulo sp",
                        OFFER_FARE, HOURLY_ESTIMATE);
                passed &= check(ocr, results, "paulista_km_bonus", paulistaWithRate(true), width,
                        "avenida paulista 119 paraiso sao paulo sp", "avenida paulista 1578 bela vista sao paulo sp",
                        OFFER_FARE, TRIP_ESTIMATE, PER_KM, INCLUDED_BONUS);
            }
        } catch (Exception | AssertionError e) {
            results.putString("error",e.toString());
            passed = false;
        }
        if (passed) results.putString("result","OK prints");
        finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, results);
    }

    private Bitmap paulistaWithRate(boolean perKilometer) throws IOException {
        Bitmap card=SaoPauloOfferPrint.PAULISTA.draw(getContext().getAssets());
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(0xff152c2a);
        ink.setTextSize(36);
        if (!perKilometer) {
            new Canvas(card).drawText("R$ 48,00 / h est.",420,570,ink);
            return card;
        }
        // Insert two rows between the fare and the original pickup/trip details.
        int width=card.getWidth(), height=card.getHeight(), cut=604, band=118;
        Bitmap extended=Bitmap.createBitmap(width,height+band,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(extended);
        Rect above=new Rect(0,0,width,cut);
        canvas.drawBitmap(card,above,above,null);
        canvas.drawBitmap(card,new Rect(0,cut,width,cut+1),new Rect(0,cut,width,cut+band),null);
        canvas.drawBitmap(card,new Rect(0,cut,width,height),new Rect(0,cut+band,width,height+band),null);
        card.recycle();
        canvas.drawText("12 min (3,4 km) est. de R$ 3,20/km",89,cut+42,ink);
        canvas.drawText("+ R$ 2,50 incluído",89,cut+94,ink);
        return extended;
    }

    private boolean check(TextRecognizer ocr, Bundle results, String fixture, Bitmap card, int width,
                          String expectedPickup, String expectedPlace, Pattern... requiredText) throws Exception {
        Bitmap view=Bitmap.createScaledBitmap(card,width,Math.round(width*card.getHeight()/(float)card.getWidth()),true);
        card.recycle();
        try {
            Text text=Tasks.await(ocr.process(InputImage.fromBitmap(view,0)),60,TimeUnit.SECONDS);
            String visible=CaptureService.visualText(text);
            for (Pattern required : requiredText) {
                if (!required.matcher(visible).find()) {
                    results.putString(fixture+"_"+width,"FAIL · OCR não leu todos os valores e rótulos do teste");
                    return false;
                }
            }
            DriverOffer.Addresses parsed=DriverOffer.addresses(visible);
            String address=parsed==null ? "" : parsed.destination;
            String key=DestinationContext.normalize(address);
            String pickup=parsed==null ? "" : DestinationContext.normalize(parsed.pickup);
            boolean destinationMatches=key.equals(expectedPlace) && CapitalAddress.read(address)!=null;
            boolean pickupMatches=expectedPickup.equals(pickup) && CapitalAddress.read(parsed.pickup)!=null;
            boolean matches=destinationMatches && pickupMatches;
            if (matches && fixture.equals("paulista_km_bonus")) {
                OfferBody body=OfferBody.capture(text,view,view);
                if (body==null || !body.matches(view))
                    throw new AssertionError("Card body did not match its reference");
                Bitmap changed=view.copy(Bitmap.Config.ARGB_8888,true);
                try {
                    changed.setPixel(0,0,~changed.getPixel(0,0));
                    if (!body.matches(changed)) throw new AssertionError("Map corner changed offer identity");
                    Rect addressLine=null;
                    for (Text.TextBlock block:text.getTextBlocks()) for (Text.Line line:block.getLines())
                        if (line.getText().contains("1578")) addressLine=line.getBoundingBox();
                    if (addressLine==null) throw new AssertionError("Missing destination number in fixture");
                    int x=addressLine.centerX(),y=addressLine.centerY();
                    changed.setPixel(x,y,changed.getPixel(x,y)^0x00ffffff);
                    if (body.matches(changed)) throw new AssertionError("Destination edit retained offer identity");
                } finally { changed.recycle(); }
                OfferFingerprint snapshot=OfferFingerprint.capture(text,parsed,view,view);
                if (snapshot==null || !snapshot.matches(view)) {
                    results.putString(fixture+"_"+width,"FAIL · não foi possível acompanhar os endereços do cartão");
                    return false;
                }
            }
            results.putString(fixture+"_"+width, (matches ? "OK" : "FAIL")
                    + " · embarque "+(pickupMatches ? "reconhecido" : "divergente")
                    + " · destino "+(destinationMatches ? "reconhecido" : "divergente"));
            return matches;
        } finally {
            view.recycle();
        }
    }
}
