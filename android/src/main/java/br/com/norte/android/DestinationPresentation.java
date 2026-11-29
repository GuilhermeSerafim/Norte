package br.com.norte.android;

final class DestinationPresentation {
    private static final String PLATFORM_WARNING = "⚠ Alerta da Uber no destino";

    final String summary, detail;
    final boolean hasHistory, hasWarning;

    private DestinationPresentation(String summary,String detail,boolean hasHistory,boolean hasWarning) {
        this.summary=summary;
        this.detail=detail;
        this.hasHistory=hasHistory;
        this.hasWarning=hasWarning;
    }

    static DestinationPresentation from(DestinationContext.Safety safety,AddressGeocoder.Match match,
                                        String address,boolean markerVisible,boolean localAvailable) {
        String summary="Localizando destino…";
        String detail=localAvailable ? "Buscando o endereço no mapa." : "Carregando dados locais…";
        if (safety!=null) {
            summary=safety.summary();
            detail=safety.detail();
        } else if (match!=null) {
            summary=DestinationContext.unknownSummary(address);
            detail=match.reason;
            if (AddressGeocoder.UNAVAILABLE.equals(detail)) summary="Consulta indisponível";
            else if (AddressGeocoder.AMBIGUOUS.equals(detail) || AddressGeocoder.NO_MATCH.equals(detail)) summary="Endereço não confirmado";
        }
        detail=address.trim().replaceAll("\\s+"," ")+"\n"+detail;
        if (markerVisible) {
            if (safety==null) summary=PLATFORM_WARNING;
            detail=PLATFORM_WARNING+"\n"+detail;
        }
        boolean hasWarning=markerVisible || (safety!=null && (safety.robberies>0 || safety.thefts>0));
        return new DestinationPresentation(summary,detail,safety!=null,hasWarning);
    }
}
