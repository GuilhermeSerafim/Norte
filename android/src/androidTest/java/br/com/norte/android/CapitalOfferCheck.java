package br.com.norte.android;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Runs on demand against the configured pilot API, with a generated card and two public addresses. */
final class CapitalOfferCheck {
    static void run(Context context,Bundle report) throws Exception {
        DestinationContext local=new DestinationContext(context.getAssets()::open);
        CapitalAddress place=CapitalAddress.read("Estação Socorro, São Paulo");
        JSONObject station=new JSONObject().put("name","Estação Socorro").put("city","São Paulo").put("street","Avenida das Nações Unidas")
                .put("latitude",-23.6628).put("longitude",-46.7112);
        JSONArray multiple=new JSONArray().put(station).put(new JSONObject(station.toString()).put("latitude",-23.57));
        if (!AddressGeocoder.AMBIGUOUS.equals(AddressGeocoder.select(place,local,multiple).reason)) throw new AssertionError("Ambiguidade");
        JSONArray outside=new JSONArray().put(new JSONObject(station.toString()).put("latitude",-23.46).put("longitude",-46.53));
        if (AddressGeocoder.select(place,local,outside).point!=null) throw new AssertionError("Fora do limite municipal");

        Bitmap bitmap=Bitmap.createBitmap(950,475,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(35);
        String[] lines={"UberX","R$ 24,00","A 3 min (1,4 km)","Av. Brigadeiro Luís Antônio, 4131, São Paulo - SP",
                "Viagem de 10 min (4,1 km)","Av. Paulista, 119, São Paulo - SP","Aceitar"};
        int y=48;
        for (String line:lines) { canvas.drawText(line,24,y,paint); y+=61; }
        DriverOffer.Addresses parsed;
        try (TextRecognizer reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)) {
            Text recognized=Tasks.await(reader.process(InputImage.fromBitmap(bitmap,0)),30,TimeUnit.SECONDS);
            parsed=DriverOffer.addresses(CaptureService.visualText(recognized));
            checkAction(bitmap,recognized,y-61);
        } finally { bitmap.recycle(); }
        if (parsed==null) throw new AssertionError("OCR não reconheceu a oferta");
        CapitalAddress from=CapitalAddress.read(parsed.pickup), to=CapitalAddress.read(parsed.destination);
        if (from==null || to==null || !from.street.equals("avenida brigadeiro luis antonio") || !from.number.equals("4131")
                || !to.street.equals("avenida paulista") || !to.number.equals("119"))
            throw new AssertionError("OCR não reconheceu os endereços da Brigadeiro Luís Antônio e da Paulista");
        checkRoute(from,to,local,report,"",false);

        CapitalAddress outsidePickup=CapitalAddress.read("Av. Guarulhos, 3810, Guarulhos - SP");
        if (outsidePickup!=null) throw new AssertionError("Embarque de Guarulhos aceito como endereço da capital");
        checkRoute(outsidePickup,to,local,report,"_embarque_fora",true);
    }

    private static void checkAction(Bitmap original,Text recognized,int baseline) {
        OfferBody body=OfferBody.capture(recognized,original,original);
        if (body==null || !body.matchesAction(original)) throw new AssertionError("Cannot learn the original action");
        Bitmap animation=original.copy(Bitmap.Config.ARGB_8888,true);
        Bitmap differentSize=Bitmap.createBitmap(original.getWidth()+1,original.getHeight(),Bitmap.Config.ARGB_8888);
        try {
            Canvas changed=new Canvas(animation);
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(35);
            paint.setColor(Color.rgb(208,220,245));
            changed.drawRect(0,baseline-35,190,baseline+9,paint);
            paint.setColor(Color.rgb(22,39,68));
            changed.drawText("Aceitar",24,baseline,paint);
            if (!body.matchesAction(animation)) throw new AssertionError("Action shading changed its identity");
            paint.setColor(Color.rgb(208,220,245));
            changed.drawRect(0,baseline-35,190,baseline+9,paint);
            if (body.matchesAction(animation)) throw new AssertionError("Missing action matched");
            paint.setColor(Color.rgb(22,39,68));
            changed.drawText("Cancelar",24,baseline,paint);
            if (body.matchesAction(animation)) throw new AssertionError("Different action matched");
            new Canvas(differentSize).drawBitmap(original,0,0,null);
            if (body.matchesAction(differentSize)) throw new AssertionError("Wrong frame size matched");
        } finally {
            animation.recycle();
            differentSize.recycle();
        }
    }

    private static void checkRoute(CapitalAddress from,CapitalAddress to,DestinationContext local,
                                   Bundle report,String suffix,boolean unavailable) throws InterruptedException {
        Handler main=new Handler(Looper.getMainLooper());
        RoutePavementClient client=new RoutePavementClient(main);
        CountDownLatch done=new CountDownLatch(1);
        AddressGeocoder.Match[] match=new AddressGeocoder.Match[1];
        RoutePavementClient.Result[] route=new RoutePavementClient.Result[1];
        long start=SystemClock.elapsedRealtime();
        main.post(()->client.fetch(from,to,local,(int)OfferSession.LIMIT_MS,new RoutePavementClient.Listener() {
            public void destination(AddressGeocoder.Match found) {
                match[0]=found;
                report.putLong("destino_ms_apos_ocr"+suffix,SystemClock.elapsedRealtime()-start);
            }
            public void received(RoutePavementClient.Result found) { route[0]=found; done.countDown(); }
        }));
        try {
            if (!done.await(9,TimeUnit.SECONDS)) throw new AssertionError("Prazo de consulta excedido");
            if (match[0]==null || match[0].point==null) throw new AssertionError(match[0]==null ? "Sem retorno" : match[0].reason);
            // Public Sesc Avenida Paulista address: https://portal.sescsp.org.br/unidades/9_AVENIDA%2BPAULISTA
            if (DestinationContext.meters(match[0].point,new DestinationContext.Point(-23.5705252,-46.6455290))>80)
                throw new AssertionError("Ponto do destino divergente");
            DestinationPresentation destination=DestinationPresentation.from(local.safetyAt(match[0].point),match[0],
                    to.term,false,true);
            if (destination.unavailable || !destination.hasHistory)
                throw new AssertionError("Histórico do destino confirmado indisponível");
            report.putString("destino"+suffix,destination.summary);
            report.putString("rota"+suffix,route[0].summary);
            report.putBoolean("rota_cobertura_parcial"+suffix,route[0].partialCoverage);
            report.putLong("rota_ms_apos_ocr"+suffix,SystemClock.elapsedRealtime()-start);
            if (unavailable && (!route[0].unavailable || route[0].partialCoverage))
                throw new AssertionError("Percurso exibido com embarque fora da capital");
            if (!unavailable && route[0].unavailable)
                throw new AssertionError(route[0].detail);
        } finally { main.post(client::close); }
    }
}
