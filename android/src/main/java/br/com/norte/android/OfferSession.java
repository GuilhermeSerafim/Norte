package br.com.norte.android;

/** Main-thread state for one continuously visible offer. Times use elapsedRealtime. */
final class OfferSession {
    static final long LIMIT_MS = 7000;
    private long token, deadline;
    private String from, to;
    private int fare;
    private boolean requested, presentable;
    AddressGeocoder.Match destinationMatch;
    RoutePavementClient.Result pavement;

    long observe(String pickup, String destination, int cents, long firstRead) {
        String p = DestinationContext.normalize(pickup), d = DestinationContext.normalize(destination);
        if (!p.equals(from) || !d.equals(to) || (fare > 0 && cents > 0 && fare != cents)) {
            token++;
            from = p;
            to = d;
            requested = false;
            deadline = firstRead + LIMIT_MS;
            fare = cents;
            destinationMatch = null;
            pavement = null;
        } else if (cents > 0) fare = cents;
        confirmFrame();
        return token;
    }
    long currentToken() { return from==null ? -1 : token; }
    boolean isPresentable() { return presentable; }
    void confirmFrame() { presentable=from!=null; }
    void suspendPresentation() { presentable=false; }

    long remaining(long now) { return Math.max(0, deadline-now); }
    boolean start(long id,long now) {
        if (id!=token || from==null || requested || now>=deadline) return false;
        requested=true;
        return true;
    }
    boolean accepts(long id,long now) { return requested && token==id && now<deadline; }
    void clear() {
        token++;
        from=to=null;
        requested=false;
        presentable=false;
        fare=0;
        deadline=0;
        destinationMatch=null;
        pavement=null;
    }
}
