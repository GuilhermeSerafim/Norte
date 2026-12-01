package br.com.norte.android;

import org.junit.Test;
import static org.junit.Assert.*;

public class CapitalAddressTest {
    private static final String NAME="Shopping Horizonte de Papel";
    private static final String DISTRICT="Bairro das Nuvens";
    private static final String CITY="São Paulo";
    private static final String STREET="Rua do Lápis Azul";
    private static final String CARD_DESTINATION=NAME+",\n"+DISTRICT+", "+CITY;

    @Test public void namedLandmarkKeepsItsDistrictSeparateFromItsSearchTerm() {
        CapitalAddress place=CapitalAddress.read(CARD_DESTINATION);
        assertNotNull("named shopping center with a district and explicit municipality",place);
        assertEquals(NAME,place.term);
        assertEquals("bairro das nuvens",place.district);
        assertTrue(place.matches(NAME,STREET,CITY,STREET,DISTRICT,"Local sem número informado"));
        assertFalse(place.matches(NAME,STREET,CITY,STREET,"Centro","Local sem número informado"));
        assertFalse(place.matches(NAME,STREET,CITY,STREET,"","Local sem número informado"));
        assertFalse(place.matches(NAME,STREET,"Outro Município",STREET,DISTRICT,"Local sem número informado"));
        assertFalse(place.matches(NAME+" Loja",STREET,CITY,STREET,DISTRICT,"Local sem número informado"));
        assertFalse(place.matches(NAME,STREET,CITY,STREET,DISTRICT,"Trecho de via"));
    }

    @Test public void localityAndLandmarkCannotSupplyMissingPickupPrecision() {
        assertNull(CapitalAddress.read("R. do Lápis Azul,\n"+DISTRICT+", "+CITY));
        assertNull(CapitalAddress.read("R. do Shopping, "+DISTRICT+", "+CITY));
        assertNull(CapitalAddress.read("Av. do Teatro, "+DISTRICT+", "+CITY));
        assertEquals(NAME,CapitalAddress.read(NAME+", "+DISTRICT+", São\nPaulo").term);
        CapitalAddress numbered=CapitalAddress.read("R. do Lápis Azul, 514,\n"+DISTRICT+", "+CITY);
        assertNotNull(numbered);
        assertTrue(numbered.matches(STREET,STREET+", 514",CITY,STREET,DISTRICT,"Número encontrado na base"));
        assertNull(CapitalAddress.read(NAME+", "+DISTRICT));
        assertNull(CapitalAddress.read(NAME+", Jardim São Paulo"));
        assertEquals(NAME,CapitalAddress.read(NAME+", "+DISTRICT+"\nSão Paulo").term);
        assertNull(CapitalAddress.read(NAME+", "+DISTRICT+", Outro Município - SP"));
        assertNull(CapitalAddress.read("Shopping, "+DISTRICT+", "+CITY));
        assertNull(CapitalAddress.read(STREET+", "+NAME+", "+CITY));
        assertNull(CapitalAddress.read(NAME+", Bloco A, "+DISTRICT+", "+CITY));
    }
}
