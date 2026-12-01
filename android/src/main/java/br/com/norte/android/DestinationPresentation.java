package br.com.norte.android;

final class DestinationPresentation {
    private static final String PLATFORM_WARNING = "O app de corridas sinalizou o destino";

    final String summary, detail;
    final boolean hasHistory, hasVehicleRecords, hasWarning, unavailable;

    private DestinationPresentation(String summary,String detail,boolean hasHistory,boolean hasVehicleRecords,
                                    boolean hasWarning,boolean unavailable) {
        this.summary=summary;
        this.detail=detail;
        this.hasHistory=hasHistory;
        this.hasVehicleRecords=hasVehicleRecords;
        this.hasWarning=hasWarning;
        this.unavailable=unavailable;
    }

    static DestinationPresentation from(DestinationContext.Safety safety,AddressGeocoder.Match match,
                                        String address,boolean markerVisible,boolean localAvailable) {
        String summary="Localizando destino…";
        String detail=localAvailable ? "Buscando o endereço no mapa." : "Carregando dados locais…";
        boolean hasVehicleRecords=safety!=null && safety.hasVehicleRecords();
        boolean unavailable=safety==null && match!=null;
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
            } else if (AddressGeocoder.UNAVAILABLE.equals(detail)) {
                summary=DestinationContext.UNKNOWN;
            } else if (AddressGeocoder.AMBIGUOUS.equals(detail) || AddressGeocoder.NO_MATCH.equals(detail)) {
                summary="Endereço do destino não confirmado";
                if (AddressGeocoder.NO_MATCH.equals(detail)) {
                    CapitalAddress place=CapitalAddress.read(address);
                    if (place!=null && place.number.isEmpty() && !place.district.isEmpty())
                        detail="O mapa não confirmou um local com esse nome no bairro indicado.";
                }
            }
        }
        detail=address.trim().replaceAll("\\s+"," ")+"\n"+detail;
        if (markerVisible) {
            if (!hasVehicleRecords) summary=PLATFORM_WARNING;
            detail=PLATFORM_WARNING+"\n"+detail;
        }
        return new DestinationPresentation(summary,detail,safety!=null,hasVehicleRecords,
                markerVisible || hasVehicleRecords,unavailable);
    }
}
