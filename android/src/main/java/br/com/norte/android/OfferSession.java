package br.com.norte.android;

import java.util.function.Consumer;

/** Main-thread state for one continuously visible offer. Times use elapsedRealtime. */
final class OfferSession {
    static final long LIMIT_MS = 7000;
    static final long VERIFICATION_MS = 750;
    private long token, deadline;
    private long verificationDeadline;
    private String from, to;
    private int fare;
    CapitalAddress pickupPlace, destinationPlace;
    private String candidateFrom, candidateTo;
    private int candidateFare;
    private boolean improvedPickupWhileFetching;
    private boolean attemptedPickupDetail;
    private boolean requested, presentable, retryingUncertainFrame;
    private final Consumer<String> replacementTrace;
    AddressGeocoder.Match destinationMatch;
    RoutePavementClient.Result pavement;

    OfferSession() { this(null); }
    OfferSession(Consumer<String> replacementTrace) { this.replacementTrace=replacementTrace; }

    enum Decision { SAME, VERIFY, REFINE, NEW }

    Decision assess(String pickup,String destination,int cents) {
        return assess(pickup,destination,cents,false);
    }

    /** Called once per captured frame. A second OCR pass on the same pixels is not a second observation. */
    Decision assess(String pickup,String destination,int cents,boolean singleCard) {
        if (from==null) return Decision.NEW;
        String p=DestinationContext.normalize(pickup),d=DestinationContext.normalize(destination);
        CapitalAddress newFrom=CapitalAddress.read(pickup),newTo=CapitalAddress.read(destination);
        boolean sameFrom=from.equals(p) || samePlace(pickupPlace,newFrom);
        boolean sameResolvedDestination=samePlace(destinationPlace,newTo);
        boolean sameTo=to.equals(d) || sameResolvedDestination;
        boolean sameFare=fare==0 || cents==0 || fare==cents;
        // With neither pickup resolved, a single card can confirm the destination alone.
        boolean destinationOnly=singleCard && sameResolvedDestination && pickupPlace==null && newFrom==null;
        if (sameFare && ((sameFrom && sameTo) || destinationOnly)) {
            discardCandidate();
            if (fare==0) fare=cents;
            return Decision.SAME;
        }
        // A repeated unreadable pickup needs separate evidence before it can replace the offer.
        boolean uncertainPickup=sameTo && newFrom==null && (pickupPlace!=null || sameFare);
        if ((destinationPlace!=null && newTo==null) || uncertainPickup || (newFrom==null && newTo==null)) {
            discardCandidate();
            return Decision.VERIFY;
        }
        boolean corroborated=p.equals(candidateFrom) && d.equals(candidateTo)
                && (candidateFare==0 || cents==0 || candidateFare==cents);
        candidateFrom=p;candidateTo=d;candidateFare=cents;
        if (!corroborated) return Decision.VERIFY;
        boolean betterFrom=pickupPlace==null && completesPartial(from,newFrom);
        boolean betterTo=destinationPlace==null && completesPartial(to,newTo);
        return sameFare && (betterFrom || betterTo) && (sameFrom || betterFrom) && (sameTo || betterTo)
                ? Decision.REFINE : Decision.NEW;
    }

    private static boolean samePlace(CapitalAddress a,CapitalAddress b) {
        return a!=null && b!=null && CapitalAddress.key(a.term).equals(CapitalAddress.key(b.term))
                && a.district.equals(b.district);
    }

    private static boolean completesPartial(String partial,CapitalAddress resolved) {
        if (resolved==null) return false;
        if (partial.isEmpty()) return true;
        String streetOrLandmark=resolved.street.isEmpty() ? CapitalAddress.key(resolved.term) : resolved.street;
        if (partial.equals(streetOrLandmark)) return true;
        if (!partial.startsWith(streetOrLandmark+" ")) return false;

        String suffix=partial.substring(streetOrLandmark.length()+1)
                .replaceFirst("(?:^| )sao paulo(?: sp)?(?: brasil)?$", "");
        if (!suffix.isEmpty() && Character.isDigit(suffix.charAt(0))) {
            String[] numberAndDistrict=suffix.split(" ",2);
            if (!numberAndDistrict[0].equals(resolved.number)) return false;
            suffix=numberAndDistrict.length==2 ? numberAndDistrict[1] : "";
        }
        return suffix.isEmpty() || suffix.equals(resolved.district);
    }

    void discardCandidate() { candidateFrom=candidateTo=null; candidateFare=0; }
    boolean hasCandidate() { return candidateTo!=null; }

    void refine(String pickup,String destination,int cents) {
        boolean gainedDestination=destinationPlace==null && CapitalAddress.read(destination)!=null;
        boolean gainedPickup=pickupPlace==null && CapitalAddress.read(pickup)!=null;
        from=DestinationContext.normalize(pickup);to=DestinationContext.normalize(destination);
        pickupPlace=CapitalAddress.read(pickup);destinationPlace=CapitalAddress.read(destination);
        if (cents>0) fare=cents;
        if (gainedDestination) {
            destinationMatch=null;pavement=null;requested=false;
        } else if (gainedPickup && requested) {
            improvedPickupWhileFetching=true;
            if (pavement!=null) retryWithPickup();
        }
        confirmFrame();
    }

    boolean retryWithPickup() {
        if (!improvedPickupWhileFetching) return false;
        improvedPickupWhileFetching=false;
        if (destinationMatch==null || destinationMatch.point==null) return false;
        requested=false;
        pavement=null;
        return true;
    }

    // Spend the optional full pass only after the destination result can be shown.
    boolean beginPickupDetail(long now) {
        if (!presentable || attemptedPickupDetail || pickupPlace!=null || destinationMatch==null
                || destinationMatch.point==null || remaining(now)==0) return false;
        attemptedPickupDetail=true;
        return true;
    }

    // Caller has revalidated the detailed pixels against the currently captured card.
    boolean recoverPickup(DriverOffer.Addresses detail,int cents,long now) {
        if (!attemptedPickupDetail || !presentable || remaining(now)==0 || pickupPlace!=null
                || (fare>0 && cents>0 && fare!=cents)
                || !samePlace(destinationPlace,CapitalAddress.read(detail.destination))
                || !completesPartial(from,CapitalAddress.read(detail.pickup))) return false;
        refine(detail.pickup,detail.destination,cents);
        return true;
    }

    long observe(String pickup, String destination, int cents, long firstRead) {
        String p = DestinationContext.normalize(pickup), d = DestinationContext.normalize(destination);
        boolean fareChanged=fare>0 && cents>0 && fare!=cents;
        if (!p.equals(from) || !d.equals(to) || fareChanged) {
            if (from!=null && replacementTrace!=null) replacementTrace.accept(
                    "pickup="+CaptureTrace.fieldChange(from,p)+" destination="+CaptureTrace.fieldChange(to,d)
                    +" fare="+(fare<=0 || cents<=0 ? "UNAVAILABLE" : fareChanged ? "CHANGED" : "SAME"));
            token++;
            from = p;
            to = d;
            pickupPlace=CapitalAddress.read(pickup);
            destinationPlace=CapitalAddress.read(destination);
            improvedPickupWhileFetching=false;
            attemptedPickupDetail=false;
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
    boolean confirmVisibleCard(boolean matchesPixels,boolean singleCard) {
        if (!matchesPixels || !singleCard || from==null) return false;
        // Keep a possible address refinement for the next independent read.
        retryingUncertainFrame=false;
        verificationDeadline=0;
        presentable=true;
        return true;
    }
    void confirmFrame() {
        discardCandidate();
        retryingUncertainFrame=false;
        verificationDeadline=0;
        presentable=from!=null;
    }

    /** Freeze fresh results while the previously rendered offer is briefly held on screen. */
    boolean beginVerification(long now) {
        return beginVerification(now,VERIFICATION_MS);
    }

    boolean beginVerification(long now,long window) {
        if (!presentable && (verificationDeadline==0 || now+window>=verificationDeadline)) return false;
        presentable=false;
        verificationDeadline=now+window;
        return true;
    }

    boolean expireVerification(long now) {
        if (verificationDeadline==0 || now<verificationDeadline) return false;
        verificationDeadline=0;
        return true;
    }

    boolean retryUncertainFrame(String text,long now) {
        return retryUncertainFrame(text,DriverOffer.readAddresses(text),now,false);
    }

    boolean retryUncertainFrame(String text,DriverOffer.AddressRead read,long now,boolean hasFingerprint) {
        if (verificationDeadline==0 || now>=verificationDeadline) return false;
        if (text.trim().isEmpty()) {
            if (retryingUncertainFrame && !hasFingerprint) return false;
        } else {
            if (!DriverOffer.PRODUCT.matcher(text).find()) return false;
            DriverOffer.Rejection reason=read.rejection;
            if (reason==DriverOffer.Rejection.OFFER_MULTIPLE_CARDS || reason==DriverOffer.Rejection.OFFER_MULTIPLE_FARES
                    || reason==DriverOffer.Rejection.OFFER_MULTIPLE_TRIP_LINES) return false;
        }
        retryingUncertainFrame=true;
        return true;
    }

    boolean isRetryingUncertainFrame() { return retryingUncertainFrame; }

    void suspendPresentation() {
        presentable=false;
        retryingUncertainFrame=false;
        verificationDeadline=0;
    }

    long remaining(long now) { return Math.max(0, deadline-now); }
    boolean start(long id,long now) {
        if (id!=token || from==null || requested || now>=deadline) return false;
        requested=true;
        return true;
    }
    boolean accepts(long id,long now) { return requested && token==id && now<deadline; }
    void clear() {
        token++;
        discardCandidate();
        from=to=null;
        pickupPlace=destinationPlace=null;
        improvedPickupWhileFetching=false;
        requested=false;
        suspendPresentation();
        fare=0;
        deadline=0;
        destinationMatch=null;
        pavement=null;
    }
}
