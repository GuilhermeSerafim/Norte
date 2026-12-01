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
            if (match!=null && match.point!=null && !match.reason.isEmpty()) detail+="\n"+match.reason;
        } else if (match!=null) {
            summary=DestinationContext.unknownSummary(address);
            detail=match.reason;
            if (AddressGeocoder.INCOMPLETE.equals(detail) && CapitalAddress.indicatesOtherCityOrState(address)) {
                summary="Cobertura apenas na capital";
                detail="O piloto cobre apenas a cidade de São Paulo. A oferta indica outra localidade.";
            } else if (AddressGeocoder.UNAVAILABLE.equals(detail)) summary="Consulta indisponível";
            else if (AddressGeocoder.AMBIGUOUS.equals(detail)) summary="Mais de um destino possível";
            else if (AddressGeocoder.NO_MATCH.equals(detail)) {
                summary="Endereço não confirmado";
                CapitalAddress place=CapitalAddress.read(address);
                if (place!=null && place.number.isEmpty() && !place.district.isEmpty()) {
                    detail="O mapa não confirmou um local com esse nome no bairro indicado.";
                }
            }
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
