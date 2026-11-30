package br.com.norte.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import br.com.norte.fixtures.SaoPauloOfferPrint;
import android.os.Bundle;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.concurrent.TimeUnit;

/** Exercises the bundled recognizer on synthetic offer images without capturing the device screen. */
public final class PublicCardCheck extends Instrumentation {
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
                else if ("route-shortcut".equals(mode)) RouteShortcutCheck.run(getTargetContext());
                else CapturePixelsCheck.run();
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
            }
        } catch (Exception e) {
            results.putString("error",e.toString());
            passed = false;
        }
        if (passed) results.putString("result","OK prints");
        finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, results);
    }

    private boolean check(TextRecognizer ocr, Bundle results, String fixture, Bitmap card, int width,
                          String expectedPickup, String expectedPlace) throws Exception {
        Bitmap view=Bitmap.createScaledBitmap(card,width,Math.round(width*card.getHeight()/(float)card.getWidth()),true);
        card.recycle();
        try {
            Text text=Tasks.await(ocr.process(InputImage.fromBitmap(view,0)),60,TimeUnit.SECONDS);
            String visible=CaptureService.visualText(text);
            DriverOffer.Addresses parsed=DriverOffer.addresses(visible);
            String address=parsed==null ? "" : parsed.destination;
            String key=DestinationContext.normalize(address);
            String pickup=parsed==null ? "" : DestinationContext.normalize(parsed.pickup);
            boolean destinationMatches=key.equals(expectedPlace) && CapitalAddress.read(address)!=null;
            boolean pickupMatches=expectedPickup.equals(pickup) && CapitalAddress.read(parsed.pickup)!=null;
            boolean matches=destinationMatches && pickupMatches;
            results.putString(fixture+"_"+width, (matches ? "OK" : "FAIL")
                    + " · embarque "+(pickupMatches ? "reconhecido" : "divergente")
                    + " · destino "+(destinationMatches ? "reconhecido" : "divergente"));
            return matches;
        } finally {
            view.recycle();
        }
    }
}
