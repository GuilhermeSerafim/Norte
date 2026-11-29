package br.com.norte.android;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.Text;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class CaptureService extends Service {
    private static final String CHANNEL = "leitura";
    private static final String STOP = "encerrar";
    private static final byte[] PIXEL_ZEROES = new byte[16 * 1024];
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private LinearLayout card;
    private TextView status;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private TextRecognizer recognizer;
    private ByteBuffer packedPixels;
    private byte[] lastDigest;
    private byte[] currentDigest;
    private boolean retryFullFrame;
    private boolean pendingRecognition;
    private Runnable verifiedRead;
    private byte[] digestToVerify;
    private int width, height, density;
    private boolean closed, sharedVisible = true, reading;
    private int generation;
    private final OfferSession offerSession=new OfferSession();
    private final RoutePavementClient routes=new RoutePavementClient(main);
    private OfferNotification offerNotice;
    private TextView destinationRow,routeRow,extra;
    private Button details;
    private boolean expanded;
    private boolean loggedDestination,loggedRoute;
    private boolean markerVisible, retriedAddress;
    private String destinationAddress="";
    private final Runnable routeTimeout=()->{
        if(offerSession.currentToken()<0 || offerSession.pavement!=null) return;
        routes.cancel();
        if (offerSession.destinationMatch==null)
            offerSession.destinationMatch=new AddressGeocoder.Match(null,AddressGeocoder.UNAVAILABLE);
        offerSession.pavement=RoutePavementClient.Result.unavailable();
        renderOffer();
    };
    private static final String WAITING = "Norte · aguardando uma oferta completa";
    private final Runnable nextRead = this::startRead;
    private final Runnable expireResult = () -> {
        // A second OCR pass can outlive the displayed result without the card changing.
        // Withdraw stale UI, but keep the identity until a different or empty card is confirmed.
        suspendOfferPresentation();
        hideOfferViews();
        status.setText(WAITING);
    };
    private final Runnable frameTimeout = () -> finishRead("Sem imagem. Confira o compartilhamento e tente novamente.");
    private final MediaProjection.Callback events = new MediaProjection.Callback() {
        @Override public void onStop() { stopSelf(); }
        @Override public void onCapturedContentVisibilityChanged(boolean visible) {
            sharedVisible = visible;
            if (!visible) invalidateRead("App compartilhado fora de vista.");
            else scheduleNext();
        }
        @Override public void onCapturedContentResize(int w, int h) {
            if (closed || w <= 0 || h <= 0) return;
            int oldW = width, oldH = height;
            setSize(w, h);
            if (display == null || (oldW == width && oldH == height)) return;
            invalidateRead("Tamanho da tela atualizado.");
            display.resize(width, height, density);
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (projection != null) return START_NOT_STICKY;
        try {
            startNotice();
            if (!Settings.canDrawOverlays(this)) throw new IllegalStateException();
            Intent grant = intent.getParcelableExtra("grant");
            projection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(intent.getIntExtra("result", Activity.RESULT_CANCELED), grant);
            if (projection == null) throw new IllegalStateException();
            projection.registerCallback(events, main);
            windows = getSystemService(WindowManager.class);
            DisplayMetrics metrics = new DisplayMetrics();
            windows.getDefaultDisplay().getRealMetrics(metrics);
            density = metrics.densityDpi;
            setSize(metrics.widthPixels, metrics.heightPixels);
            display = projection.createVirtualDisplay("Leitura de ofertas", width, height, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, main);
            if (display == null) throw new IllegalStateException();
            recognizer = PilotOcr.get();
            showCard();
            offerNotice=new OfferNotification(this);
            DestinationContext.warm(getApplicationContext().getAssets()::open);
            scheduleNext();
            main.postDelayed(this::stopSelf, 300_000L);
        } catch (RuntimeException error) {
            Toast.makeText(this, "Leitura indisponível. Confira as permissões e inicie outra sessão.", Toast.LENGTH_LONG).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void setSize(int w, int h) {
        double scale = Math.min(1.0, 1800.0 / Math.max(w, h));
        width = Math.max(1, (int)Math.round(w * scale));
        height = Math.max(1, (int)Math.round(h * scale));
    }

    private void startNotice() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Sessão de OCR", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, CaptureService.class).setAction(STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("Norte · leitura de ofertas")
                .setContentText("Leitura do app compartilhado.")
                .setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel, "Parar", stop).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1, notice);
    }

    private int dp(int n) { return Math.round(getResources().getDisplayMetrics().density * n); }

    private void showCard() {
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(5), dp(10), dp(4));
        card.setBackgroundColor(Color.rgb(35, 42, 47));
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setText(WAITING);
        card.addView(status);
        destinationRow = panelRow(R.drawable.ic_destination);
        routeRow = panelRow(R.drawable.ic_pavement);
        extra = panelRow(0);
        extra.setMaxLines(5);
        extra.setVerticalScrollBarEnabled(true);
        extra.setMovementMethod(android.text.method.ScrollingMovementMethod.getInstance());
        LinearLayout actions = new LinearLayout(this);
        card.addView(actions);
        details = new Button(this);
        details.setText("Detalhes"); details.setAllCaps(false);
        details.setVisibility(View.GONE);
        details.setOnClickListener(v->{ expanded=!expanded; extra.scrollTo(0,0); renderOffer(); });
        actions.addView(details);
        Button stop = new Button(this);
        stop.setText("Parar");
        stop.setAllCaps(false);
        stop.setOnClickListener(v -> stopSelf());
        actions.addView(stop);
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(dp(235), -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.END;
        layout.y = dp(8);
        windows.addView(card, layout);
    }

    private void startRead() {
        if (closed || reading) return;
        if (!sharedVisible) {
            status.setText("Traga o app compartilhado para a frente.");
            return;
        }
        reading = true;
        attachReader();
    }

    private void attachReader() {
        if (closed || !reading) return;
        try {
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            reader.setOnImageAvailableListener(this::onFrame, main);
            display.setSurface(reader.getSurface());
            main.postDelayed(frameTimeout, 4500);
        } catch (RuntimeException error) {
            finishRead("Captura indisponível. Reinicie a leitura.");
        }
    }

    private void scheduleNext() {
        main.removeCallbacks(nextRead);
        if (!closed && sharedVisible && !reading) main.postDelayed(nextRead, 450);
    }

    private void invalidateRead(String message) {
        generation++;
        main.removeCallbacks(expireResult);
        if (card != null) finishRead(message);
    }

    private void onFrame(ImageReader source) {
        if (source != reader || closed) return;
        Bitmap frame;
        try (Image image = source.acquireLatestImage()) {
            if (image == null) return;
            frame = copyPixels(image);
        } catch (RuntimeException error) {
            finishRead("Falha ao ler a imagem. Tente novamente.");
            return;
        }
        releaseFrame();
        card.setVisibility(View.VISIBLE);
        if (verifiedRead!=null) {
            Runnable result=verifiedRead;
            verifiedRead=null;
            boolean same=Arrays.equals(digestToVerify,currentDigest);
            digestToVerify=null;
            if (same) {
                frame.recycle();
                pendingRecognition=false;
                result.run();
                return;
            }
            // This read no longer describes the frame. Keep the previous context until
            // the current frame confirms its own offer identity.
        }
        if (offerSession.currentToken()>=0 && lastDigest!=null && Arrays.equals(lastDigest,currentDigest)) {
            frame.recycle();
            pendingRecognition=false;
            offerSession.confirmFrame();
            finishConfirmedFrame();
            return;
        }
        suspendOfferPresentation();
        int epoch = generation;
        pendingRecognition=true;
        if (offerSession.currentToken()>=0) {
            // Keep the overlay footprint stable while checking a changed frame.
            if (!expanded) {
                destinationRow.setVisibility(View.INVISIBLE);
                routeRow.setVisibility(View.INVISIBLE);
            }
            details.setVisibility(View.INVISIBLE);
            if (extra.getVisibility()==View.VISIBLE) extra.setVisibility(View.INVISIBLE);
        }
        recognize(frame,epoch);
    }

    private static final class CardRead {
        final String visible;
        final DriverOffer.Addresses addresses;
        final boolean marker, fullResolution;
        final long parsedAt;

        CardRead(Text text,Bitmap bitmap,boolean fullResolution,long parsedAt) {
            visible=visualText(text);
            addresses=DriverOffer.addresses(visible);
            marker=addresses!=null && DestinationWarning.visible(bitmap,text,addresses.destination);
            this.fullResolution=fullResolution;
            this.parsedAt=parsedAt;
        }
    }

    private void recognize(Bitmap frame,int epoch) {
        long started=SystemClock.elapsedRealtime();
        int longest=Math.max(frame.getWidth(),frame.getHeight());
        float scale=retryFullFrame ? 1f : Math.min(1f,960f/longest);
        Bitmap preview=scale==1f ? frame : Bitmap.createScaledBitmap(frame,
                Math.max(1,Math.round(frame.getWidth()*scale)),Math.max(1,Math.round(frame.getHeight()*scale)),true);
        try {
            Task<CardRead> read=recognizer.process(InputImage.fromBitmap(preview,0)).continueWith(task ->
                    new CardRead(task.getResult(),preview,preview==frame,SystemClock.elapsedRealtime()));
            if (preview!=frame) {
                // Inspect the same pixels before starting a lookup. A later frame may contain another offer.
                read=read.onSuccessTask(first -> {
                    if (closed || epoch!=generation || first.addresses==null || !first.addresses.needsSharperPickup()) {
                        return Tasks.forResult(first);
                    }
                    return recognizer.process(InputImage.fromBitmap(frame,0)).continueWith(task -> {
                        if (!task.isSuccessful()) return first;
                        CardRead detailed=new CardRead(task.getResult(),frame,true,first.parsedAt);
                        if (DriverOffer.multipleCards(detailed.visible)) return detailed;
                        return detailed.addresses!=null && detailed.addresses.recoversPickupFor(first.addresses) ? detailed : first;
                    });
                });
            }
            read.addOnCompleteListener(task -> {
                try {
                    if (closed || epoch != generation) return;
                    pendingRecognition=false;
                    if (!task.isSuccessful()) {
                        finishRead("O leitor de texto falhou. Tente novamente.");
                        return;
                    }
                    CardRead selected=task.getResult();
                    Runnable result=()->showSafety(selected.visible,selected.addresses,selected.marker,selected.parsedAt,selected.fullResolution);
                    if (SystemClock.elapsedRealtime()-started>1000) {
                        // A slow recognition can finish after the driver has received another offer.
                        digestToVerify=currentDigest;
                        verifiedRead=result;
                        pendingRecognition=true;
                        attachReader();
                    } else result.run();
                } finally {
                    if (preview!=frame) preview.recycle();
                    frame.recycle();
                }
            });
        } catch (RuntimeException error) {
            if (preview!=frame) preview.recycle();
            frame.recycle();
            finishRead("Falha ao iniciar o leitor de texto.");
        }
    }

    private TextView panelRow(int icon) {
        TextView row=new TextView(this);
        row.setTextColor(Color.WHITE); row.setTextSize(icon==0 ? 13 : 15);
        row.setPadding(0,dp(3),0,dp(3));
        if(icon!=0) {
            row.setCompoundDrawablesWithIntrinsicBounds(icon,0,0,0);
            row.setCompoundDrawablePadding(dp(6));
        }
        row.setVisibility(View.GONE);
        card.addView(row);
        return row;
    }

    private void clearOffer() {
        offerSession.clear();
        if(offerNotice!=null) offerNotice.clear();
        expanded=false;
        lastDigest=null;
        routes.cancel();
        main.removeCallbacks(routeTimeout);
        hideOfferViews();
    }

    private void suspendOfferPresentation() {
        offerSession.suspendPresentation();
        if (offerNotice!=null) offerNotice.suspend();
    }

    private void hideOfferViews() {
        if(destinationRow!=null) {
            destinationRow.setVisibility(View.GONE); routeRow.setVisibility(View.GONE);
            details.setVisibility(View.GONE); extra.setVisibility(View.GONE); status.setVisibility(View.VISIBLE);
        }
    }

    private void renderOffer() {
        if(!offerSession.isPresentable() || closed || pendingRecognition) return;
        DestinationContext local=DestinationContext.cached;
        AddressGeocoder.Match match=offerSession.destinationMatch;
        DestinationContext.Safety safety=local==null || match==null ? null : local.safetyAt(match.point);
        DestinationPresentation destination=DestinationPresentation.from(safety,match,destinationAddress,markerVisible,local!=null);
        RoutePavementClient.Result pavement=offerSession.pavement;
        String routeSummary=pavement==null ? "Calculando rota…" : pavement.summary;
        if (offerNotice!=null && (markerVisible || match!=null)) {
            offerNotice.show(offerSession.currentToken(),destination.summary,routeSummary);
        }
        if(BuildConfig.DEBUG && !loggedDestination && destination.hasHistory) {
            android.util.Log.i("NortePilot","Destino exibido");
            loggedDestination=true;
        }
        if(BuildConfig.DEBUG && !loggedRoute && pavement!=null) {
            android.util.Log.i("NortePilot",pavement.summary.equals(RoutePavementClient.UNAVAILABLE) ?
                    "Percurso indisponível":"Percurso exibido");
            loggedRoute=true;
        }
        status.setVisibility(View.GONE);
        int summaryVisibility=expanded ? View.GONE : View.VISIBLE;
        destinationRow.setVisibility(summaryVisibility); routeRow.setVisibility(summaryVisibility);
        destinationRow.setText(destination.summary);
        destinationRow.setContentDescription("No destino. "+destination.summary);
        routeRow.setText(routeSummary);
        tintIcon(destinationRow, destination.hasWarning);
        tintIcon(routeRow, pavement!=null && pavement.hasRepair);
        details.setVisibility(View.VISIBLE); details.setText(expanded ? "Recolher":"Detalhes");
        CharSequence detail="";
        if (expanded) {
            SpannableStringBuilder sections=new SpannableStringBuilder();
            appendSection(sections,"Até 1 km do destino",destination.detail);
            sections.append("\n\n");
            appendSection(sections,"No caminho estimado",pavement==null ? routeSummary : pavement.detail);
            detail=sections;
        }
        int halfScreen=getResources().getDisplayMetrics().heightPixels/2;
        int maxLines=expanded ? Math.max(2,Math.min(14,halfScreen/extra.getLineHeight())) : 5;
        if (extra.getMaxLines()!=maxLines) extra.setMaxLines(maxLines);
        if (!TextUtils.equals(extra.getText(),detail)) extra.setText(detail);
        extra.setVisibility(detail.length()==0 ? View.GONE : View.VISIBLE);
    }

    private static void appendSection(SpannableStringBuilder text,String title,String body) {
        text.append(title,new StyleSpan(Typeface.BOLD),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append("\n").append(body);
    }

    private void tintIcon(TextView row, boolean notice) {
        row.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(
                notice ? Color.rgb(255,190,87) : Color.LTGRAY));
    }

    private void showSafety(String visible,DriverOffer.Addresses addresses,boolean marker,long parsedAt,boolean fullResolution) {
        DriverOffer offer = DriverOffer.parse(visible);
        if (addresses==null || addresses.destination.isEmpty()) {
            retryFullFrame=!retryFullFrame;
            String message=DriverOffer.multipleCards(visible) ? "Mais de uma oferta na tela."
                    : offer!=null ? "Oferta lida · destino ilegível" : WAITING;
            finishRead(message);
            return;
        }
        retryFullFrame=false;
        long now=SystemClock.elapsedRealtime();
        long previousToken=offerSession.currentToken();
        long token=offerSession.observe(addresses.pickup,addresses.destination,
                offer==null ? 0 : (int)Math.round(offer.fare*100),parsedAt);
        if(token!=previousToken) {
            if(offerNotice!=null) offerNotice.clear();
            routes.cancel(); main.removeCallbacks(routeTimeout);
            expanded=false; loggedDestination=false; loggedRoute=false;
            retriedAddress=false;
            main.postDelayed(routeTimeout,offerSession.remaining(now));
        }
        markerVisible=marker;
        destinationAddress=addresses.destination;
        DestinationContext local=DestinationContext.cached;
        lastDigest=(local!=null || DestinationContext.loadFailed) ? currentDigest : null;
        CapitalAddress to=CapitalAddress.read(addresses.destination);
        if (to==null && offerSession.destinationMatch==null)
            offerSession.destinationMatch=new AddressGeocoder.Match(null,AddressGeocoder.INCOMPLETE);
        if (DestinationContext.loadFailed && local==null)
            offerSession.destinationMatch=new AddressGeocoder.Match(null,"Não foi possível abrir os dados locais.");
        if (to==null && !retriedAddress && !fullResolution && Math.max(width,height)>960) {
            retriedAddress=true;
            retryFullFrame=true;
            lastDigest=null;
        }
        if (offerSession.pavement==null && (local!=null || DestinationContext.loadFailed) && offerSession.start(token,now)) {
            if (local==null || to==null) {
                offerSession.pavement=RoutePavementClient.Result.unavailable();
                main.removeCallbacks(routeTimeout);
            } else routes.fetch(CapitalAddress.read(addresses.pickup),to,local,(int)offerSession.remaining(now),new RoutePavementClient.Listener() {
                public void destination(AddressGeocoder.Match match) {
                    if (!offerSession.accepts(token,SystemClock.elapsedRealtime())) return;
                    offerSession.destinationMatch=match;
                    if (match.point==null && !retriedAddress && !fullResolution && Math.max(width,height)>960) {
                        retriedAddress=true;
                        retryFullFrame=true;
                        lastDigest=null;
                    }
                    renderOffer();
                }
                public void received(RoutePavementClient.Result result) {
                    if (!offerSession.accepts(token,SystemClock.elapsedRealtime())) return;
                    main.removeCallbacks(routeTimeout);
                    offerSession.pavement=result;
                    renderOffer();
                }
            });
        }
        finishConfirmedFrame();
    }

    private void finishConfirmedFrame() {
        main.removeCallbacks(expireResult);
        reading=false; card.setVisibility(View.VISIBLE);
        renderOffer(); scheduleNext();
        main.postDelayed(expireResult,OfferSession.LIMIT_MS);
    }

    static String visualText(Text text) {
        List<Text.Line> lines = new ArrayList<>();
        for (Text.TextBlock block : text.getTextBlocks()) for (Text.Line line : block.getLines()) {
            if (line.getBoundingBox() == null) return text.getText();
            lines.add(line);
        }
        lines.sort(Comparator.comparingInt(line -> line.getBoundingBox().centerY()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size();) {
            Rect first = lines.get(i).getBoundingBox();
            int end = i + 1;
            while (end < lines.size()) {
                Rect other = lines.get(end).getBoundingBox();
                if (other.centerY() - first.centerY() > Math.min(first.height(),other.height()) / 2) break;
                end++;
            }
            List<Text.Line> row = lines.subList(i, end);
            row.sort(Comparator.comparingInt(line -> line.getBoundingBox().left));
            for (Text.Line line : row) out.append(line.getText()).append(' ');
            out.append('\n'); i = end;
        }
        return out.toString();
    }

    private Bitmap copyPixels(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        if (plane.getPixelStride() != 4) throw new IllegalStateException("Formato de pixel");
        int w = image.getWidth(), h = image.getHeight(), stride = plane.getRowStride();
        ByteBuffer input = plane.getBuffer();
        int size = w * h * 4;
        if (packedPixels == null || packedPixels.capacity() < size) packedPixels = ByteBuffer.allocateDirect(size);
        ByteBuffer packed = packedPixels;
        packed.clear();
        try {
            for (int y = 0; y < h; y++) {
                input.limit(y * stride + w * 4);
                input.position(y * stride);
                packed.put(input);
            }
            packed.flip();
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            digest.update(packed.asReadOnlyBuffer());
            currentDigest=digest.digest();
            Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            try {
                bitmap.copyPixelsFromBuffer(packed);
                return bitmap;
            } catch (RuntimeException | Error failure) {
                bitmap.recycle();
                throw failure;
            }
        } catch(NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        } finally {
            // clear() resets the cursor without erasing the direct buffer.
            packed.clear();
            while (packed.position() < size) {
                packed.put(PIXEL_ZEROES, 0, Math.min(PIXEL_ZEROES.length, size - packed.position()));
            }
            packed.clear();
        }
    }

    private void releaseFrame() {
        main.removeCallbacks(frameTimeout);
        if (reader != null) {
            if (display != null) {
                try { display.setSurface(null); } catch (RuntimeException ignored) { /* Session ended. */ }
            }
            reader.close();
            reader = null;
        }
    }

    private void finishRead(String message) {
        verifiedRead=null;
        digestToVerify=null;
        pendingRecognition=false;
        releaseFrame();
        if (closed) return;
        clearOffer();
        main.removeCallbacks(expireResult);
        reading = false;
        card.setVisibility(View.VISIBLE);
        status.setText(message);
        scheduleNext();
    }

    @Override public void onDestroy() {
        closed = true;
        if(offerNotice!=null) offerNotice.clear();
        routes.close();
        main.removeCallbacksAndMessages(null);
        releaseFrame();
        if (card != null && card.isAttachedToWindow()) windows.removeViewImmediate(card);
        if (display != null) display.release();
        if (projection != null) {
            projection.unregisterCallback(events);
            projection.stop();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
