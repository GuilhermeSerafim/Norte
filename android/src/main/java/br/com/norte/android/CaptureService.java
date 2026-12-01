package br.com.norte.android;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.hardware.input.InputManager;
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

public final class CaptureService extends Service {
    private static final String CHANNEL = "leitura";
    private static final String STOP = "encerrar";
    private static final long PANEL_HIDE_DELAY_MS = 50;
    static final String CAPTURE_STATE_CHANGED = "br.com.norte.android.CAPTURE_STATE_CHANGED";
    private static boolean captureActive;
    private static final byte[] PIXEL_ZEROES = new byte[16 * 1024];
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private OfferPanelLayout card;
    private WindowManager.LayoutParams cardLayout;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private TextRecognizer recognizer;
    private ByteBuffer packedPixels;
    private byte[] lastDigest;
    private byte[] currentDigest;
    private byte[] lastVisibleDigest;
    private byte[] visibleDigestToVerify;
    private long lastCleanCheck;
    private boolean retryFullFrame;
    private boolean pendingRecognition;
    private Runnable verifiedRead;
    private byte[] digestToVerify;
    private int width, height, density;
    private boolean closed, sharedVisible = true, reading;
    private int generation;
    private final OfferSession offerSession=new OfferSession();
    private final RoutePavementClient routes=new RoutePavementClient(main);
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
    private final Runnable nextRead = this::startRead;
    private final Runnable readCleanFrame = this::attachReader;
    private final Runnable expireResult = () -> {
        // A second OCR pass can outlive the displayed result without the card changing.
        // Withdraw stale UI, but keep the identity until a different or empty card is confirmed.
        offerSession.suspendPresentation();
        card.suspendOffer();
    };
    private final Runnable frameTimeout = () -> finishRead(R.string.norte_panel_no_image);
    private final MediaProjection.Callback events = new MediaProjection.Callback() {
        @Override public void onStop() { stopSelf(); }
        @Override public void onCapturedContentVisibilityChanged(boolean visible) {
            sharedVisible = visible;
            if (!visible) invalidateRead();
            else scheduleNext();
        }
        @Override public void onCapturedContentResize(int w, int h) {
            if (closed || w <= 0 || h <= 0) return;
            int oldW = width, oldH = height;
            setSize(w, h);
            if (display == null || (oldW == width && oldH == height)) return;
            invalidateRead();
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
            DestinationContext.warm(getApplicationContext().getAssets()::open);
            scheduleNext();
            setCaptureActive(true);
        } catch (RuntimeException error) {
            Toast.makeText(this, R.string.norte_capture_start_error, Toast.LENGTH_LONG).show();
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
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.norte_capture_channel),
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, CaptureService.class).setAction(STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle(getString(R.string.norte_capture_notice_title))
                .setContentText(getString(R.string.norte_capture_notice_text))
                .setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.norte_capture_stop), stop).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1, notice);
    }

    private void showCard() {
        Context panelContext = this;
        if (Build.VERSION.SDK_INT >= 30) {
            panelContext = createDisplayContext(windows.getDefaultDisplay())
                    .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
            windows = panelContext.getSystemService(WindowManager.class);
        }
        card = new OfferPanelLayout(panelContext);
        card.suspendOffer();
        card.setOnApplyWindowInsetsListener((view, insets) -> {
            view.post(this::updateCardBounds);
            return view.onApplyWindowInsets(insets);
        });
        cardLayout = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            cardLayout.alpha = getSystemService(InputManager.class).getMaximumObscuringOpacityForTouch();
        }
        cardLayout.gravity = Gravity.TOP | Gravity.END;
        updateCardBounds();
        windows.addView(card, cardLayout);
    }

    private void updateCardBounds() {
        if (closed) return;
        int usableWidth;
        int usableHeight;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics metrics = windows.getCurrentWindowMetrics();
            Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Rect bounds = metrics.getBounds();
            usableWidth = bounds.width() - insets.left - insets.right;
            usableHeight = bounds.height() - insets.top - insets.bottom;
        } else {
            // Before WindowMetrics, these resource dimensions exclude the system bars.
            Configuration config = getResources().getConfiguration();
            float density = getResources().getDisplayMetrics().density;
            usableWidth = Math.round(config.screenWidthDp * density);
            usableHeight = Math.round(config.screenHeightDp * density);
        }
        int previousWidth = cardLayout.width;
        int previousOffset = cardLayout.y;
        card.fitWindow(cardLayout, usableWidth, usableHeight);
        if (card.isAttachedToWindow() && (previousWidth != cardLayout.width || previousOffset != cardLayout.y)) {
            windows.updateViewLayout(card, cardLayout);
        }
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (card != null) card.post(this::updateCardBounds);
    }

    private void startRead() {
        if (closed || !sharedVisible || reading) return;
        reading = true;
        attachReader();
    }

    private void attachReader() {
        if (closed || !sharedVisible || !reading) return;
        try {
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            reader.setOnImageAvailableListener(this::onFrame, main);
            display.setSurface(reader.getSurface());
            main.postDelayed(frameTimeout, 4500);
        } catch (RuntimeException error) {
            finishRead(R.string.norte_panel_capture_unavailable);
        }
    }

    private void scheduleNext() {
        main.removeCallbacks(nextRead);
        if (!closed && sharedVisible && !reading) main.postDelayed(nextRead, 450);
    }

    private void invalidateRead() {
        generation++;
        retryFullFrame = false;
        if (card != null) finishRead(0);
    }

    private void onFrame(ImageReader source) {
        if (source != reader || closed) return;
        Bitmap frame;
        try (Image image = source.acquireLatestImage()) {
            if (image == null) return;
            frame = copyPixels(image);
        } catch (RuntimeException error) {
            finishRead(R.string.norte_panel_image_error);
            return;
        }
        releaseFrame();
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
        boolean panelVisible = card.getVisibility() == View.VISIBLE;
        boolean sameCleanFrame = Arrays.equals(lastDigest, currentDigest);
        boolean sameVisibleFrame = panelVisible && Arrays.equals(lastVisibleDigest, currentDigest)
                && SystemClock.elapsedRealtime() - lastCleanCheck < OfferSession.LIMIT_MS;
        if (offerSession.currentToken() >= 0 && lastDigest != null && (sameCleanFrame || sameVisibleFrame)) {
            if (!panelVisible) {
                lastVisibleDigest = visibleDigestToVerify;
                lastCleanCheck = SystemClock.elapsedRealtime();
            }
            visibleDigestToVerify = null;
            frame.recycle();
            pendingRecognition = false;
            offerSession.confirmFrame();
            finishConfirmedFrame();
            return;
        }
        offerSession.suspendPresentation();
        pendingRecognition = true;
        card.suspendOffer();
        if (panelVisible) {
            // Full-screen capture can replace the secure panel with a black rectangle. Check the
            // whole frame with the panel hidden before treating its shadow as a new offer.
            visibleDigestToVerify = currentDigest;
            frame.recycle();
            main.postDelayed(readCleanFrame, PANEL_HIDE_DELAY_MS);
            return;
        }
        visibleDigestToVerify = null;
        lastVisibleDigest = null;
        recognize(frame, generation);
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
                        finishRead(R.string.norte_panel_read_error);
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
            finishRead(R.string.norte_panel_read_error);
        }
    }

    private void clearOffer() {
        offerSession.clear();
        lastDigest=null;
        lastVisibleDigest = null;
        routes.cancel();
        main.removeCallbacks(routeTimeout);
        card.suspendOffer();
    }

    private void renderOffer() {
        if(!offerSession.isPresentable() || closed || !sharedVisible || pendingRecognition) return;
        DestinationContext local=DestinationContext.cached;
        AddressGeocoder.Match match=offerSession.destinationMatch;
        DestinationContext.Safety safety=local==null || match==null ? null : local.safetyAt(match.point);
        DestinationPresentation destination=DestinationPresentation.from(safety,match,destinationAddress,markerVisible,local!=null);
        RoutePavementClient.Result pavement=offerSession.pavement;
        if(BuildConfig.DEBUG && !loggedDestination && destination.hasHistory) {
            android.util.Log.i("NortePilot","Destino exibido");
            loggedDestination=true;
        }
        if(BuildConfig.DEBUG && !loggedRoute && pavement!=null) {
            android.util.Log.i("NortePilot",pavement.unavailable ?
                    "Percurso indisponível":"Percurso exibido");
            loggedRoute=true;
        }
        card.renderOffer(destination, pavement);
    }

    private void showSafety(String visible,DriverOffer.Addresses addresses,boolean marker,long parsedAt,boolean fullResolution) {
        DriverOffer offer = DriverOffer.parse(visible);
        if (addresses==null || addresses.destination.isEmpty()) {
            retryFullFrame=!retryFullFrame;
            int message=DriverOffer.multipleCards(visible) ? R.string.norte_panel_multiple_offers
                    : offer!=null ? R.string.norte_panel_unreadable_destination : 0;
            finishRead(message);
            return;
        }
        retryFullFrame=false;
        long now=SystemClock.elapsedRealtime();
        long previousToken=offerSession.currentToken();
        long token=offerSession.observe(addresses.pickup,addresses.destination,
                offer==null ? 0 : (int)Math.round(offer.fare*100),parsedAt);
        if(token!=previousToken) {
            routes.cancel(); main.removeCallbacks(routeTimeout);
            loggedDestination=false; loggedRoute=false;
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
        reading=false;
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
        main.removeCallbacks(readCleanFrame);
        main.removeCallbacks(frameTimeout);
        if (reader != null) {
            if (display != null) {
                try { display.setSurface(null); } catch (RuntimeException ignored) { /* Session ended. */ }
            }
            reader.close();
            reader = null;
        }
    }

    private void finishRead(int guidance) {
        verifiedRead=null;
        digestToVerify=null;
        visibleDigestToVerify = null;
        pendingRecognition=false;
        releaseFrame();
        if (closed) return;
        clearOffer();
        main.removeCallbacks(expireResult);
        reading = false;
        if (guidance != 0 && sharedVisible) card.showWaiting(getString(guidance));
        scheduleNext();
    }

    @Override public void onDestroy() {
        closed = true;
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
        setCaptureActive(false);
        super.onDestroy();
    }

    static boolean isCaptureActive() {
        return captureActive;
    }

    private void setCaptureActive(boolean active) {
        if (captureActive == active) return;
        captureActive = active;
        sendBroadcast(new Intent(CAPTURE_STATE_CHANGED).setPackage(getPackageName()));
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
