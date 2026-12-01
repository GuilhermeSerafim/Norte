package br.com.norte.android;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A precise place that a single offer identifies in the municipality of São Paulo. */
final class CapitalAddress {
    private static final Pattern CITY = Pattern.compile(
            "(?iu)([,–—-]\\s*|\\s+)s[ãa]o\\s+paulo(?:\\s*[,–—-]?\\s*sp)?(?:\\s*[,–—-]?\\s*brasil)?[ .]*$");
    private static final Pattern HOUSE = Pattern.compile(
            "(?iu)^(.+?)[ ,]+(\\d{1,6}[a-z]?)(?:\\s*[,–—-]\\s*(.+))?$");
    private static final Pattern DISTRICT_LINE = Pattern.compile(
            "(?iu)(?<=[ ,])(\\d{1,6}[a-z]?)\\.?[^\\S\\r\\n]*\\R\\s*(?=\\p{L}[^\\d\\r\\n]*[,–—-]\\s*s[ãa]o\\s+paulo\\b)");
    private static final Pattern STREET = Pattern.compile(
            "^(?:avenida|rua|alameda|travessa|estrada|rodovia|praca|largo|viela|vila|ladeira|via|marginal|viaduto) .+");
    private static final Pattern LANDMARK = Pattern.compile(
            "\\b(?:shopping|museu|parque|estacao|terminal|aeroporto|hospital|universidade|faculdade|estadio|teatro|hotel|escola|rodoviaria)\\b");
    private static final Pattern DISTRICT = Pattern.compile("[\\p{L}][\\p{L}\\p{M} .’'–—-]*");
    private static final Pattern CITY_AND_STATE = Pattern.compile(
            "(?iu),\\s*([\\p{L}][\\p{L}\\p{M} .'’–—-]*?)\\s*[,–—-]\\s*"
                    +"(AC|AL|AP|AM|BA|CE|DF|ES|GO|MA|MT|MS|MG|PA|PB|PR|PE|PI|RJ|RN|RS|RO|RR|SC|SP|SE|TO)"
                    +"(?:\\s*,\\s*Brasil)?[ .]*$");
    final String term, street, number, district;

    private CapitalAddress(String term, String street, String number, String district) {
        this.term=term;
        this.street=street;
        this.number=number;
        this.district=district;
    }

    static CapitalAddress read(String visible) {
        // OCR can drop the dash at the end of a street-number line or read it as a period.
        String line=DISTRICT_LINE.matcher(visible.trim()).replaceFirst("$1 - ");
        Matcher city=CITY.matcher(line);
        if (!city.find()) return null;
        String place=line.substring(0,city.start()).trim().replaceAll("\\s+", " ").replaceFirst("[,–— -]+$", "");
        if (place.length()<3 || place.length()>120) return null;
        Matcher house=HOUSE.matcher(place);
        if (house.matches()) {
            String street=house.group(1).trim(), number=house.group(2);
            street=street.replaceFirst("(?iu)^av\\.?\\s+","Avenida ").replaceFirst("(?iu)^r\\.?\\s+","Rua ");
            if (!STREET.matcher(key(street)).matches()) return null;
            return new CapitalAddress(street+" "+number,key(street),key(number),
                    house.group(3)==null ? "" : key(house.group(3)));
        }
        String district="";
        int comma=place.indexOf(',');
        if (comma>=0) {
            // A district name ending in "São Paulo" is not a separate municipality field.
            if (city.group(1).matches("[ \\t]+")) return null;
            String locality=place.substring(comma+1).trim();
            if (!DISTRICT.matcher(locality).matches()) return null;
            district=key(locality);
            place=place.substring(0,comma).trim();
        }
        if (STREET.matcher(key(place)).matches() || place.matches(".*\\d.*")) return null;
        // Search by the museum's full name. The acronym alone also finds unrelated businesses.
        if (key(place).equals("masp")) place="Museu de Arte de São Paulo";
        if (key(place).equals("parque lbirapuera")) place="Parque Ibirapuera";
        if (!key(place).contains(" ") || !LANDMARK.matcher(key(place)).find()) return null;
        return new CapitalAddress(place,"","",district);
    }

    boolean matches(String name,String address,String city,String candidateStreet,String candidateDistrict,String accuracy) {
        if (!key(city).equals("sao paulo") || (!district.isEmpty() && !district.equals(key(candidateDistrict)))) return false;
        if (number.isEmpty()) {
            return !candidateStreet.trim().isEmpty() && !accuracy.startsWith("Trecho de via")
                    && !key(name).equals(key(candidateDistrict)) && key(name).equals(key(term));
        }
        String[] parts=address.split(",\\s*");
        return street.equals(key(candidateStreet)) && parts.length>=2 && street.equals(key(parts[0]))
                && number.equals(key(parts[1]));
    }

    static boolean unnumberedStreetInCapital(String visible) {
        String line=visible.trim();
        Matcher city=CITY.matcher(line);
        if (!city.find() || city.group(1).matches("[ \\t]+")) return false;
        String[] parts=line.substring(0,city.start()).replaceAll("\\s+", " ").split(",",-1);
        if (parts.length>2 || (parts.length==2 && !DISTRICT.matcher(parts[1].trim()).matches())) return false;
        String street=key(parts[0]);
        return STREET.matcher(street).matches() && !street.startsWith("vila ") && !street.matches(".*\\d.*");
    }

    static boolean indicatesOtherCityOrState(String visible) {
        Matcher locality=CITY_AND_STATE.matcher(visible.trim().replaceAll("\\s+", " "));
        return locality.find() && (!key(locality.group(1)).equals("sao paulo") || !"SP".equalsIgnoreCase(locality.group(2)));
    }

    static String key(String value) { return DestinationContext.normalize(value); }
}
