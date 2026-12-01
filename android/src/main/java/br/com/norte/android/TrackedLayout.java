package br.com.norte.android;

/** Fixed validity window while a whole-layout read checks a visually tracked offer. */
final class TrackedLayout {
    static final long ANCHOR_VALIDITY_MS=1250;
    static final long FRAME_ABSENCE_MS=7000;
    private long deadline, presentationDeadline;
    private boolean pickupDetail,bodyProven;

    boolean needsRead(long now,long lastLayoutCheck,boolean sameScreen) {
        return !running() && !sameScreen && now-lastLayoutCheck>=2500;
    }

    boolean running() { return deadline!=0; }

    void start(long now) { start(now,false); }

    void start(long now,boolean pickupDetail) {
        if (!running()) {
            deadline=now+OfferSession.LIMIT_MS;
            this.pickupDetail=pickupDetail;
        }
        matched(now);
    }

    void matched(long now) { matched(now,false); }

    void matched(long now,boolean bodyProven) {
        if (running()) {
            presentationDeadline=now+(bodyProven ? FRAME_ABSENCE_MS : ANCHOR_VALIDITY_MS);
            this.bodyProven=bodyProven;
        }
    }

    boolean mayPresent(long now) { return remaining(now)>0; }

    boolean expired(long now) { return running() && now>=deadline; }

    boolean optional() { return pickupDetail; }
    String presentationWatchdogMode() {
        if (!running()) return "CONFIRMED";
        return bodyProven ? "BODY" : "EXTERIOR";
    }

    boolean acceptsResult(long now,boolean sameScreen,boolean sameCard,boolean sameExterior) {
        return running() && !expired(now) && (sameScreen || (sameCard && sameExterior));
    }

    long remaining(long now) {
        if (!running()) return FRAME_ABSENCE_MS;
        return Math.max(0,(bodyProven ? presentationDeadline : Math.min(deadline,presentationDeadline))-now);
    }

    void clear() { deadline=presentationDeadline=0; pickupDetail=bodyProven=false; }
}
