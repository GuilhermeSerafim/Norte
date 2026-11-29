package br.com.norte.fixtures;

/** Public locations with street numbers confirmed in the map used by the reader. */
public enum SaoPauloTestAddress {
    SESC("Av. Paulista, 119", "Paraíso"),
    MASP("Av. Paulista, 1578", "Bela Vista"),
    IBIRAPUERA("Av. Brigadeiro Luís Antônio, 4131", "Moema"),
    BANDEIRANTES("Av. Morumbi, 4500", "Morumbi"),
    CONSOLACAO("Rua da Consolação, 1600", "Consolação");

    public final String streetLine, cityLine;

    SaoPauloTestAddress(String street,String district) {
        streetLine=street+" -";
        cityLine=district+", São Paulo - SP";
    }

    public String display() {
        return streetLine+"\n"+cityLine;
    }
}
