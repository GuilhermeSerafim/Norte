package br.com.norte.android;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.Toast;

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
import java.util.function.Supplier;

public final class CaptureService extends Service {
    private static final String CHANNEL = "leitura";
    private static final String STOP = "encerrar";
    private static final byte[] PIXEL_ZEROES = new byte[16 * 1024];
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CaptureTrace trace = BuildConfig.DEBUG
            ? new CaptureTrace(stage -> android.util.Log.i("NortePilot", "OCR " + stage.name())) : null;
    private WindowManager windows;
    private WindowManager panelWindows;
    private OfferPanelLayout card;
    private WindowManager.LayoutParams cardLayout;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private TextRecognizer recognizer;
    private ByteBuffer packedPixels;
    private byte[] lastDigest;
    private byte[] currentDigest;
    private final CaptureResolution resolution=new CaptureResolution();
    private final TrackedLayout layout=new TrackedLayout();
    private CardRead layoutResult;
    private byte[] layoutDigest;
    private boolean layoutFailed, previewNeedsPickup;
    private boolean pendingRecognition;
    private Runnable verifiedRead;
    private byte[] digestToVerify;
    private OfferBody heldBodyToVerify;
    private long heldBodyToken=-1;
    private boolean consecutiveSingleReads;
    private OfferFingerprint activeFingerprint, fingerprintToVerify;
    private OfferBody activeBody;
    private LayoutEvidence lastExterior, exteriorToVerify;
    private long lastLayoutCheck;
    private int diagnosticPairs;
    private long nextDiagnosticPair;
    private int width, height, density;
    private boolean closed, sharedVisible = true, reading;
    private int generation;
    private final OfferSession offerSession=new OfferSession(BuildConfig.DEBUG
            ? fields -> android.util.Log.i("NortePilot","IDENTITY "+fields) : null);
    private final RoutePavementClient routes=new RoutePavementClient(main);
    private OfferNotification offerNotice;
    private final Publication<PublishedOffer> publication=new Publication<>();
    private boolean loggedDestination,loggedRoute;
    private boolean markerVisible, retriedAddress;
    private DriverOffer.Addresses visibleAddresses=new DriverOffer.Addresses("","");
    private final Runnable routeTimeout=()->{
        if(offerSession.currentToken()<0 || offerSession.pavement!=null) return;
        routes.cancel();
        if (offerSession.destinationMatch==null)
            offerSession.destinationMatch=new AddressGeocoder.Match(null,AddressGeocoder.UNAVAILABLE);
        offerSession.pavement=RoutePavementClient.Result.unavailable();
        offerDataReceived(offerSession.currentToken());
    };
    private final Runnable nextRead = this::startRead;
    private long lastFrameAt, watchdogArmedAt, watchdogDelay;
    private String watchdogMode;
    private final Runnable expireResult = () -> {
        if (BuildConfig.DEBUG) {
            long now=SystemClock.elapsedRealtime();
            android.util.Log.i("NortePilot","PRESENTATION_WATCHDOG_EXPIRED");
            android.util.Log.i("NorteFrame","watchdog="+watchdogMode+" delayMs="+watchdogDelay
                    +" armedAgeMs="+(now-watchdogArmedAt)+" frameAgeMs="+(now-lastFrameAt)
                    +" reading="+reading+" pending="+pendingRecognition+" layout="+layout.running());
        }
        suspendUnconfirmedResult();
    };
    private void armPresentationWatchdog(long delay,String mode) {
        main.removeCallbacks(expireResult);
        if (BuildConfig.DEBUG) {
            watchdogArmedAt=SystemClock.elapsedRealtime();
            watchdogDelay=delay;
            watchdogMode=mode;
        }
        main.postDelayed(expireResult,delay);
    }
    private void suspendUnconfirmedResult() {
        // With no evidence of a new card, hide the old result and keep its original lookup deadline.
        suspendOfferPresentation();
        card.showWaiting(getString(R.string.norte_panel_waiting));
    }
    private final Runnable expireVerification = () -> {
        if (offerSession.expireVerification(SystemClock.elapsedRealtime())) {
            if (trace!=null) trace.report(CaptureTrace.Stage.OFFER_VERIFICATION_EXPIRED);
            suspendUnconfirmedResult();
        }
    };
    private final Runnable frameTimeout = () -> {
        if (BuildConfig.DEBUG) android.util.Log.i("NortePilot","CAPTURE_FRAME_TIMEOUT");
        finishRead("Sem imagem. Confira o compartilhamento e tente novamente.");
    };
    private final MediaProjection.Callback events = new MediaProjection.Callback() {
        @Override public void onStop() {
            if (closed) return;
            sharedVisible=false;
            invalidateRead("Compartilhamento encerrado.");
            stopSelf();
        }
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
        diagnosticPairs=BuildConfig.DEBUG && intent.getBooleanExtra("diagnoseResolution",false) ? 6 : 0;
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
            if (trace != null) trace.report(CaptureTrace.Stage.CAPTURE_STARTED);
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

    private void showCard() {
        Context panelContext = this;
        panelWindows = windows;
        if (Build.VERSION.SDK_INT >= 30) {
            panelContext = createDisplayContext(windows.getDefaultDisplay())
                    .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
            panelWindows = panelContext.getSystemService(WindowManager.class);
        }
        card = new OfferPanelLayout(panelContext, this::stopSelf);
        card.setOnApplyWindowInsetsListener((view, insets) -> {
            view.post(this::updateCardBounds);
            return view.onApplyWindowInsets(insets);
        });
        cardLayout = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        cardLayout.gravity = Gravity.TOP | Gravity.END;
        updateCardBounds();
        panelWindows.addView(card, cardLayout);
    }

    private void updateCardBounds() {
        if (closed) return;
        int usableWidth;
        int usableHeight;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics metrics = panelWindows.getCurrentWindowMetrics();
            Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Rect bounds = metrics.getBounds();
            usableWidth = bounds.width() - insets.left - insets.right;
            usableHeight = bounds.height() - insets.top - insets.bottom;
        } else {
            Configuration config = getResources().getConfiguration();
            float density = getResources().getDisplayMetrics().density;
            usableWidth = Math.round(config.screenWidthDp * density);
            usableHeight = Math.round(config.screenHeightDp * density);
        }
        int previousWidth = cardLayout.width;
        int previousOffset = cardLayout.y;
        card.fitWindow(cardLayout, usableWidth, usableHeight);
        if (card.isAttachedToWindow() && (previousWidth != cardLayout.width || previousOffset != cardLayout.y)) {
            panelWindows.updateViewLayout(card, cardLayout);
        }
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (card != null) card.post(this::updateCardBounds);
    }

    private void startRead() {
        if (closed || reading) return;
        if (!sharedVisible) {
            card.showWaiting("Traga o app compartilhado para a frente.");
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
            publication.sampled();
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
        if (BuildConfig.DEBUG) lastFrameAt=SystemClock.elapsedRealtime();
        if (trace != null) trace.frameReceived();
        boolean repeatSingleRead=false;
        if (verifiedRead!=null) {
            Runnable result=verifiedRead;
            verifiedRead=null;
            boolean same=confirmsSlowRead(frame);
            boolean printStillVisible=!same && heldBodyToVerify!=null && heldBodyToVerify.matches(frame);
            boolean held=printStillVisible && heldBodyToken>=0 && heldBodyToken==offerSession.currentToken();
            // Two independent whole-screen reads saw one offer. Revalidate its printed content
            // on this third capture even when the map has moved during both OCR passes.
            same|=printStillVisible && consecutiveSingleReads;
            repeatSingleRead=printStillVisible;
            consecutiveSingleReads=false;
            digestToVerify=null;
            heldBodyToVerify=null;
            heldBodyToken=-1;
            fingerprintToVerify=null;
            exteriorToVerify=null;
            if (same) {
                frame.recycle();
                pendingRecognition=false;
                result.run();
                return;
            }
            if (held && publication.displayed()!=null) {
                // A fresh whole-screen OCR saw one offer and its print still matches. Keep the
                // existing snapshot while reading THIS frame for a potential second card.
                offerSession.confirmVisibleCard(true,true);
                if (offerNotice!=null) offerNotice.retain(offerSession.currentToken());
                main.removeCallbacks(expireVerification);
                armPresentationWatchdog(TrackedLayout.FRAME_ABSENCE_MS,"PRINT");
            }
            if (trace != null) trace.report(CaptureTrace.Stage.CHANGED_DURING_OCR);
            // This read no longer describes the frame. Keep the previous context until
            // the current frame confirms its own offer identity.
        }
        boolean fullRetry=resolution.takeRetry(currentDigest);
        if (resolution.skipRejected(currentDigest) && offerSession.currentToken()<0) {
            frame.recycle();
            pendingRecognition=false;
            reading=false;
            scheduleNext();
            return;
        }
        boolean sameScreen=lastDigest!=null && Arrays.equals(lastDigest,currentDigest);
        boolean sameCard=!sameScreen && lastDigest!=null
                && activeFingerprint!=null && activeFingerprint.matches(frame);
        long now=SystemClock.elapsedRealtime();
        if (!repeatSingleRead && !fullRetry && lastLayoutCheck!=0 && lastDigest!=null
                && !offerSession.hasCandidate() && offerSession.currentToken()>=0) {
            LayoutEvidence.Match visual=sameScreen ? LayoutEvidence.Match.BODY
                    : compareCardLayout(lastExterior,activeBody,frame,sameCard);
            if (trackFrame(frame,sameScreen,visual,now)) return;
        }
        cancelLayout();
        int epoch = generation;
        pendingRecognition=true;
        boolean printedCardMatches=sameScreen || sameCard || (activeBody!=null && activeBody.matches(frame));
        beginVerification(now,printedCardMatches);
        recognize(frame,epoch,fullRetry,false,printedCardMatches,repeatSingleRead);
    }

    private void beginVerification(long now,boolean printedCardMatches) {
        long window=printedCardMatches ? TrackedLayout.FRAME_ABSENCE_MS
                : activeFingerprint==null ? OfferSession.VERIFICATION_MS : TrackedLayout.ANCHOR_VALIDITY_MS;
        if (offerSession.beginVerification(now,window)) {
            // This capture has arrived. Its bounded identity check now owns withdrawal;
            // the watchdog for a missing frame belongs to the preceding confirmation.
            main.removeCallbacks(expireResult);
            main.removeCallbacks(expireVerification);
            main.postDelayed(expireVerification,window);
        }
    }

    // Keep sampling the identity while OCR checks the rest of the screen for a second card.
    // A failed or stale layout read returns the current bitmap to foreground verification.
    private boolean trackFrame(Bitmap frame,boolean sameScreen,LayoutEvidence.Match visual,long now) {
        boolean bodyProven=visual==LayoutEvidence.Match.BODY;
        if (visual==LayoutEvidence.Match.DIFFERENT) {
            // A moving map or Android banner also changes the exterior. Read the entire frame
            // to detect a second card while holding the previous snapshot for a bounded interval.
            return false;
        }
        if (!bodyProven && layout.optional()) cancelLayout();
        if (layoutFailed || layout.expired(now)) {
            cancelLayout();
            if (!bodyProven) return false;
        }
        if (layoutResult!=null) {
            CardRead result=layoutResult;
            byte[] digest=layoutDigest;
            if (currentLayoutResult(frame,result,digest,now)) {
                applyLayoutResult(frame,result,digest,now,bodyProven);
                return true;
            }
            cancelLayout();
            if (!bodyProven) return false;
        }
        if (!sameScreen && trace!=null) trace.report(CaptureTrace.Stage.OFFER_TRACKED);
        pendingRecognition=!bodyProven;
        if (bodyProven) offerSession.confirmFrame();
        boolean pickup=bodyProven && !layout.running() && previewNeedsPickup && offerSession.beginPickupDetail(now);
        if (pickup || (!bodyProven && !layout.running()) || layout.needsRead(now,lastLayoutCheck,sameScreen)) {
            layout.start(now,pickup);
            layout.matched(now,bodyProven);
            recognize(frame,generation,pickup,true,bodyProven,false);
        } else {
            layout.matched(now,bodyProven);
            frame.recycle();
        }
        finishConfirmedFrame();
        return true;
    }

    private void applyLayoutResult(Bitmap frame,CardRead result,byte[] digest,long now,boolean bodyProven) {
        pendingRecognition=false;
        cancelLayout();
        frame.recycle();
        if (result.fullResolution && result.addresses!=null
                && offerSession.recoverPickup(result.addresses,fareCents(DriverOffer.parse(result.visible)),now)) {
            visibleAddresses=result.addresses;
            activeFingerprint=result.fingerprint;
        }
        showSafety(result,digest,bodyProven);
    }

    private boolean currentLayoutResult(Bitmap frame,CardRead result,byte[] digest,long now) {
        boolean exact=Arrays.equals(currentDigest,digest);
        boolean anchors=!exact && result.fingerprint!=null && result.fingerprint.matches(frame);
        boolean confirmed=!exact && compareCardLayout(result.exterior,result.body,frame,anchors)==LayoutEvidence.Match.BODY;
        return layout.acceptsResult(now,exact,confirmed,confirmed);
    }

    private LayoutEvidence.Match compareCardLayout(LayoutEvidence evidence,OfferBody print,Bitmap frame,boolean anchors) {
        if (evidence==null) return LayoutEvidence.Match.DIFFERENT;
        DisplayMetrics screen=new DisplayMetrics();
        int top=layoutStatusInset(frame,screen);
        LayoutEvidence.Match scene=evidence.compare(frame,top,screen.heightPixels);
        if (scene==LayoutEvidence.Match.DIFFERENT) return scene;
        if (scene==LayoutEvidence.Match.BODY) {
            return anchors || (print!=null && print.matchesPrint(frame)) ? scene : LayoutEvidence.Match.DIFFERENT;
        }
        // A changing button background may be ignored only when its label, the
        // printed offer and the rest of the viewport still match this frame.
        if (print!=null && (anchors || print.matchesAction(frame))
                && evidence.matchesOutsideAction(frame,top,screen.heightPixels) && print.matchesPrint(frame))
            return LayoutEvidence.Match.BODY;
        return anchors ? LayoutEvidence.Match.EXTERIOR : LayoutEvidence.Match.DIFFERENT;
    }

    private boolean confirmsSlowRead(Bitmap frame) {
        if (Arrays.equals(digestToVerify,currentDigest)) return true;
        if (exteriorToVerify==null) return false;
        boolean anchors=fingerprintToVerify!=null && fingerprintToVerify.matches(frame);
        LayoutEvidence.Match scene=compareCardLayout(exteriorToVerify,heldBodyToVerify,frame,anchors);
        if (BuildConfig.DEBUG) android.util.Log.i("NorteFrame","slowRead anchors="+anchors
                +" verifiedLayout="+scene+" print="+(heldBodyToVerify!=null));
        return scene==LayoutEvidence.Match.BODY;
    }

    private int layoutStatusInset(Bitmap frame,DisplayMetrics screen) {
        windows.getDefaultDisplay().getRealMetrics(screen);
        if (card!=null && screen.widthPixels>0 && screen.heightPixels>0) {
            float x=frame.getWidth()/(float)screen.widthPixels, y=frame.getHeight()/(float)screen.heightPixels;
            if (Math.abs(x-y)<=0.01f) return statusBarInset(screen);
        }
        // All pixels remain available to OCR, including the mapped status area.
        return 0;
    }

    private int statusBarInset(DisplayMetrics screen) {
        if (Build.VERSION.SDK_INT>=30) {
            WindowMetrics metrics=windows.getMaximumWindowMetrics();
            Rect bounds=metrics.getBounds();
            if (bounds.left==0 && bounds.top==0 && bounds.width()==screen.widthPixels
                    && bounds.height()==screen.heightPixels) {
                int top=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
                return LayoutEvidence.displayStatusInset(screen.heightPixels,true,top,0,-1);
            }
        }
        WindowInsets root=card.getRootWindowInsets();
        if (root==null || !card.isAttachedToWindow() || card.getRootView()!=card) return 0;
        int rootTop=Build.VERSION.SDK_INT>=30
                ? root.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top : root.getStableInsetTop();
        int[] location=new int[2];
        card.getLocationOnScreen(location);
        return LayoutEvidence.displayStatusInset(screen.heightPixels,false,0,rootTop,location[1]);
    }

    private void cancelLayout() {
        if (layout.running()) generation++;
        layout.clear();
        layoutResult=null;
        layoutDigest=null;
        layoutFailed=false;
    }

    private static final class CardRead {
        final String visible;
        final DriverOffer.Addresses addresses;
        final DriverOffer.AddressRead addressRead;
        final boolean marker, fullResolution;
        final OfferFingerprint fingerprint;
        final OfferBody body;
        final LayoutEvidence exterior;
        final long parsedAt;

        CardRead(Text text,Bitmap bitmap,Bitmap frame,long parsedAt) {
            visible=visualText(text);
            addressRead=DriverOffer.readAddresses(visible);
            addresses=addressRead.addresses;
            marker=addresses!=null && DestinationWarning.visible(bitmap,text,addresses.destination);
            fingerprint=OfferFingerprint.capture(text,addresses,bitmap,frame);
            body=addresses==null ? null : OfferBody.capture(text,bitmap,frame);
            exterior=(fingerprint!=null || body!=null) ? LayoutEvidence.capture(frame,bitmap,text) : null;
            this.fullResolution=bitmap==frame;
            this.parsedAt=parsedAt;
        }
    }

    private void recognize(Bitmap frame,int epoch,boolean fullRetry,boolean tracked,boolean printedCardMatches,
                           boolean repeatSingleRead) {
        long started=SystemClock.elapsedRealtime();
        byte[] capturedDigest=currentDigest;
        int longest=Math.max(frame.getWidth(),frame.getHeight());
        float scale=fullRetry ? 1f : Math.min(1f,960f/longest);
        Bitmap preview=scale==1f ? frame : Bitmap.createScaledBitmap(frame,
                Math.max(1,Math.round(frame.getWidth()*scale)),Math.max(1,Math.round(frame.getHeight()*scale)),true);
        try {
            Task<CardRead> read=recognizer.process(InputImage.fromBitmap(preview,0)).continueWith(task ->
                    new CardRead(task.getResult(),preview,frame,SystemClock.elapsedRealtime()));
            if (preview!=frame && diagnosticPairs>0) {
                read=read.onSuccessTask(first -> {
                    if (closed || epoch!=generation) return Tasks.forResult(first);
                    boolean sharpen=first.addresses!=null && first.addresses.needsSharperPickup();
                    long now=SystemClock.elapsedRealtime();
                    boolean compare=diagnosticPairs>0 && now>=nextDiagnosticPair && (first.addresses!=null
                            || first.addressRead.rejection==DriverOffer.Rejection.OFFER_EXTRA_LEGS);
                    if (!compare) return Tasks.forResult(first);
                    diagnosticPairs--;nextDiagnosticPair=now+4000;
                    return recognizer.process(InputImage.fromBitmap(frame,0)).continueWith(task -> {
                        if (!task.isSuccessful()) return first;
                        CardRead detailed=new CardRead(task.getResult(),frame,frame,first.parsedAt);
                        android.util.Log.i("NortePilot","PAIR "+CaptureTrace.pair(first.visible,first.addressRead,
                                detailed.visible,detailed.addressRead));
                        if (!sharpen) return first;
                        if (DriverOffer.multipleCards(detailed.visible)) return detailed;
                        return detailed.addresses!=null && detailed.addresses.recoversPickupFor(first.addresses) ? detailed : first;
                    });
                });
            }
            read.addOnCompleteListener(task -> {
                try {
                    if (closed || epoch != generation) return;
                    if (tracked) {
                        layoutFailed=!task.isSuccessful();
                        if (!layoutFailed) {
                            layoutResult=task.getResult();
                            layoutDigest=capturedDigest;
                            // Even if the next sample changes, this observation ends continuity.
                            if (CaptureResolution.multipleOffers(layoutResult.addressRead.rejection))
                                finishRead("Mais de uma oferta na tela.");
                        }
                        return;
                    }
                    pendingRecognition=false;
                    if (!task.isSuccessful()) {
                        finishRead("O leitor de texto falhou. Tente novamente.");
                        return;
                    }
                    CardRead selected=task.getResult();
                    if (CaptureResolution.multipleOffers(selected.addressRead.rejection)) {
                        showSafety(selected,capturedDigest,false);
                        return;
                    }
                    Runnable result=()->showSafety(selected,capturedDigest,printedCardMatches);
                    if (SystemClock.elapsedRealtime()-started>1000) {
                        // A slow recognition can finish after the driver has received another offer.
                        boolean singleCard=DriverOffer.singleCardControls(selected.visible);
                        if (BuildConfig.DEBUG) android.util.Log.i("NorteFrame","slowResult ms="
                                +(SystemClock.elapsedRealtime()-started)+" rejection="+selected.addressRead.rejection
                                +" addresses="+(selected.addresses!=null)+" single="+singleCard
                                +" anchors="+(selected.fingerprint!=null)+" print="+(selected.body!=null));
                        digestToVerify=capturedDigest;
                        fingerprintToVerify=selected.fingerprint;
                        exteriorToVerify=selected.exterior;
                        if (selected.addresses!=null && !selected.addresses.destination.isEmpty() && singleCard) {
                            heldBodyToVerify=selected.body;
                            heldBodyToken=printedCardMatches ? offerSession.currentToken() : -1;
                            consecutiveSingleReads=repeatSingleRead;
                        }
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
            if (tracked) layoutFailed=true;
            else finishRead("Falha ao iniciar o leitor de texto.");
        }
    }

    private void clearOffer() {
        main.removeCallbacks(expireVerification);
        offerSession.clear();
        publication.begin(-1);
        resolution.clear();
        cancelLayout();
        previewNeedsPickup=false;
        lastLayoutCheck=0;
        if(offerNotice!=null) offerNotice.clear();
        lastDigest=null;
        lastExterior=null;
        activeFingerprint=null;
        activeBody=null;
        routes.cancel();
        main.removeCallbacks(routeTimeout);
        card.clearOffer();
    }

    private void suspendOfferPresentation() {
        offerSession.suspendPresentation();
        publication.suspend();
        if (offerNotice!=null) offerNotice.suspend();
    }

    private static final class PublishedOffer {
        final DestinationPresentation destination;
        final RoutePavementClient.Result pavement;
        final String routeSummary;
        PublishedOffer(DestinationPresentation destination,RoutePavementClient.Result pavement,String routeSummary) {
            this.destination=destination; this.pavement=pavement; this.routeSummary=routeSummary;
        }
    }

    static final class Publication<T> {
        private long token=-1, sample, resultSample=-1;
        private T displayed;

        void begin(long offer) {
            token=offer;
            resultSample=-1;
            displayed=null;
        }
        // Count reader attachments so an already requested frame cannot expose a later result.
        void sampled() { sample++; }
        void dataReceived(long offer) { if (offer==token) resultSample=sample; }
        boolean needsAnotherSample() { return token>=0 && sample<=resultSample; }
        void suspend() { displayed=null; }
        T displayed() { return displayed; }
        T publish(long confirmed,Supplier<T> snapshot) {
            if (token<0 || confirmed!=token || needsAnotherSample()) return null;
            displayed=snapshot.get();
            return displayed;
        }
    }

    private PublishedOffer snapshotOffer() {
        DestinationContext local=DestinationContext.cached;
        AddressGeocoder.Match match=offerSession.destinationMatch;
        DestinationContext.Safety safety=local==null || match==null ? null : local.safetyAt(match.point);
        DestinationPresentation destination=DestinationPresentation.from(safety,match,visibleAddresses.destination,markerVisible,local!=null);
        RoutePavementClient.Result pavement=offerSession.pavement;
        String routeSummary=pavement==null ? "Calculando rota…" : pavement.summaryForPickup(visibleAddresses.pickup,safety!=null);
        if (pavement!=null) {
            String routeDetail=pavement.detailForPickup(visibleAddresses.pickup);
            if (!routeDetail.equals(pavement.detail))
                pavement=new RoutePavementClient.Result(pavement.summary,routeDetail,pavement.hasRepair);
        }
        return new PublishedOffer(destination,pavement,routeSummary);
    }

    private void renderOffer() {
        if(!offerSession.isPresentable() || closed || pendingRecognition || !layout.mayPresent(SystemClock.elapsedRealtime())) return;
        long token=offerSession.currentToken();
        PublishedOffer snapshot=publication.publish(token,this::snapshotOffer);
        if (snapshot==null) return;
        if (offerNotice!=null && (markerVisible || offerSession.destinationMatch!=null)) {
            offerNotice.show(token,snapshot.destination.summary,snapshot.routeSummary);
        }
        DestinationPresentation destination=snapshot.destination;
        RoutePavementClient.Result pavement=snapshot.pavement;
        if(BuildConfig.DEBUG && !loggedDestination && destination.hasHistory) {
            android.util.Log.i("NortePilot","Destino exibido");
            loggedDestination=true;
        }
        if(BuildConfig.DEBUG && !loggedRoute && pavement!=null) {
            android.util.Log.i("NortePilot",pavement.summary.equals(RoutePavementClient.UNAVAILABLE) ?
                    "Percurso indisponível":"Percurso exibido");
            loggedRoute=true;
        }
        card.renderOffer(token,destination,snapshot.routeSummary,pavement);
    }

    private void showSafety(CardRead cardRead,byte[] capturedDigest,boolean printedCardMatches) {
        String visible=cardRead.visible;
        DriverOffer.AddressRead read=cardRead.addressRead;
        boolean marker=cardRead.marker,fullResolution=cardRead.fullResolution;
        long parsedAt=cardRead.parsedAt;
        if (trace != null) trace.read(visible, read);
        DriverOffer.Addresses addresses=read.addresses;
        DriverOffer offer = DriverOffer.parse(visible);
        if (addresses==null || addresses.destination.isEmpty()) {
            offerSession.discardCandidate();
            if (offerSession.currentToken()>=0 && uncertainCard(cardRead)) {
                recheck(cardRead,printedCardMatches);
                return;
            }
            String message=CaptureResolution.multipleOffers(read.rejection) ? "Mais de uma oferta na tela."
                    : offer!=null ? "Oferta lida · destino ilegível" : getString(R.string.norte_panel_waiting);
            finishRead(message);
            resolution.rejected(capturedDigest,fullResolution,read.rejection,visible);
            return;
        }
        long now=SystemClock.elapsedRealtime();
        long previousToken=offerSession.currentToken();
        int cents=fareCents(offer);
        OfferSession.Decision decision=offerSession.assess(addresses.pickup,addresses.destination,cents,DriverOffer.singleCardControls(visible));
        if (decision==OfferSession.Decision.VERIFY) {
            recheck(cardRead,printedCardMatches);
            return;
        }
        if (decision==OfferSession.Decision.NEW)
            offerSession.observe(addresses.pickup,addresses.destination,cents,parsedAt);
        else if (decision==OfferSession.Decision.REFINE)
            offerSession.refine(addresses.pickup,addresses.destination,cents);
        else offerSession.confirmFrame();
        lastLayoutCheck=now;
        lastExterior=cardRead.exterior;
        long token=offerSession.currentToken();
        if (trace!=null) {
            String evidence=trace.sample(capturedDigest,fullResolution,previousToken<0,token!=previousToken,
                    cardRead.fingerprint!=null,addresses);
            if (evidence!=null) android.util.Log.i("NortePilot","READ "+evidence);
        }
        if(token!=previousToken) {
            publication.begin(token);
            if (previousToken>=0 && trace!=null) trace.report(CaptureTrace.Stage.OFFER_REPLACED);
            if(offerNotice!=null) offerNotice.clear();
            routes.cancel(); main.removeCallbacks(routeTimeout);
            if (previousToken>=0) {
                card.clearOffer();
                card.showWaiting(getString(R.string.norte_panel_waiting));
            }
            loggedDestination=false; loggedRoute=false;
            retriedAddress=false;
            main.postDelayed(routeTimeout,offerSession.remaining(now));
        }
        markerVisible=marker;
        if (decision!=OfferSession.Decision.SAME) visibleAddresses=addresses;
        previewNeedsPickup=!fullResolution && offerSession.pickupPlace==null && Math.max(width,height)>960;
        if (decision!=OfferSession.Decision.SAME || activeFingerprint==null) activeFingerprint=cardRead.fingerprint;
        if (decision!=OfferSession.Decision.SAME || activeBody==null) activeBody=cardRead.body;
        DestinationContext local=DestinationContext.cached;
        lastDigest=(local!=null || DestinationContext.loadFailed) ? capturedDigest : null;
        CapitalAddress to=offerSession.destinationPlace;
        if (to==null && offerSession.destinationMatch==null)
            offerSession.destinationMatch=new AddressGeocoder.Match(null,AddressGeocoder.INCOMPLETE);
        if (DestinationContext.loadFailed && local==null)
            offerSession.destinationMatch=new AddressGeocoder.Match(null,"Não foi possível abrir os dados locais.");
        if (to==null && !retriedAddress && !fullResolution && Math.max(width,height)>960) {
            retriedAddress=true;
            resolution.retry(capturedDigest);
        }
        fetchRoute(token,local,fullResolution);
        finishConfirmedFrame();
    }

    private void fetchRoute(long token,DestinationContext local,boolean fullResolution) {
        if (offerSession.currentToken()!=token || offerSession.pavement!=null) return;
        long now=SystemClock.elapsedRealtime();
        long remaining=offerSession.remaining(now);
        if (remaining==0) {
            main.removeCallbacks(routeTimeout);
            routeTimeout.run();
            return;
        }
        if ((local==null && !DestinationContext.loadFailed) || !offerSession.start(token,now)) return;

        main.removeCallbacks(routeTimeout);
        CapitalAddress destination=offerSession.destinationPlace;
        if (local==null || destination==null) {
            offerSession.pavement=RoutePavementClient.Result.unavailable();
            return;
        }

        loggedRoute=false;
        main.postDelayed(routeTimeout,remaining);
        routes.fetch(offerSession.pickupPlace,destination,local,(int)remaining,offerSession.destinationMatch,
                new RoutePavementClient.Listener() {
            public void destination(AddressGeocoder.Match match) {
                if (!offerSession.accepts(token,SystemClock.elapsedRealtime())) return;
                offerSession.destinationMatch=match;
                if (match.point==null && !retriedAddress && !fullResolution && Math.max(width,height)>960) {
                    retriedAddress=true;
                    resolution.retry(lastDigest);
                }
                offerDataReceived(token);
            }
            public void received(RoutePavementClient.Result result) {
                if (!offerSession.accepts(token,SystemClock.elapsedRealtime())) return;
                main.removeCallbacks(routeTimeout);
                offerSession.pavement=result;
                if (offerSession.retryWithPickup()) fetchRoute(token,local,fullResolution);
                offerDataReceived(token);
            }
        });
    }

    private void offerDataReceived(long token) {
        publication.dataReceived(token);
        schedulePublicationFrame();
    }

    private void schedulePublicationFrame() {
        if (closed || !sharedVisible || reading) return;
        main.removeCallbacks(nextRead);
        main.post(nextRead);
    }

    private void finishConfirmedFrame() {
        main.removeCallbacks(expireVerification);
        reading=false; card.setVisibility(View.VISIBLE);
        renderOffer();
        if (publication.needsAnotherSample()) schedulePublicationFrame();
        else scheduleNext();
        armPresentationWatchdog(layout.remaining(SystemClock.elapsedRealtime()),layout.presentationWatchdogMode());
    }

    private static boolean uncertainCard(CardRead card) {
        DriverOffer.Rejection reason=card.addressRead.rejection;
        if (CaptureResolution.multipleOffers(reason)) return false;
        return card.visible.trim().isEmpty() || DriverOffer.PRODUCT.matcher(card.visible).find();
    }

    private static int fareCents(DriverOffer offer) {
        return offer==null ? 0 : (int)Math.round(offer.fare*100);
    }

    private void recheck(CardRead cardRead,boolean printedCardMatches) {
        // Only a successful read can enable the fast path for changed pixels again.
        lastLayoutCheck=0;
        if (offerSession.confirmVisibleCard(printedCardMatches,DriverOffer.singleCardControls(cardRead.visible))) {
            pendingRecognition=false;
            finishConfirmedFrame();
            return;
        }
        if (trace!=null) trace.report(CaptureTrace.Stage.OFFER_RECHECK);
        long now=SystemClock.elapsedRealtime();
        beginVerification(now,false);
        boolean retry=offerSession.retryUncertainFrame(cardRead.visible,cardRead.addressRead,now,activeFingerprint!=null);
        if (!retry && cardRead.addresses==null) {
            finishRead(getString(R.string.norte_panel_waiting));
            resolution.rejected(currentDigest,cardRead.fullResolution,cardRead.addressRead.rejection,cardRead.visible);
            return;
        }
        resolution.retry(currentDigest);
        if (retry) {
            pendingRecognition=true;
            attachReader();
        } else {
            reading=false;
            scheduleNext();
        }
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
        heldBodyToVerify=null;
        heldBodyToken=-1;
        consecutiveSingleReads=false;
        fingerprintToVerify=null;
        exteriorToVerify=null;
        pendingRecognition=false;
        releaseFrame();
        if (closed) return;
        clearOffer();
        main.removeCallbacks(expireResult);
        reading = false;
        card.setVisibility(View.VISIBLE);
        card.showWaiting(message);
        scheduleNext();
    }

    @Override public void onDestroy() {
        closed = true;
        if(offerNotice!=null) offerNotice.clear();
        routes.close();
        main.removeCallbacksAndMessages(null);
        releaseFrame();
        if (card != null && card.isAttachedToWindow()) panelWindows.removeViewImmediate(card);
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
