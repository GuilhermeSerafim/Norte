package br.com.norte.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoutePavementTest {
    final ObjectMapper json = new ObjectMapper();
    final CityBoundary city;
    RoutePavementTest() throws Exception {
        city = new CityBoundary(json.readTree("""
          {"type":"Polygon","coordinates":[[[-47,-24],[-46,-24],[-46,-23],[-47,-23],[-47,-24]],
          [[-46.52,-23.6],[-46.50,-23.6],[-46.50,-23.5],[-46.52,-23.5],[-46.52,-23.6]]]}
          """));
    }
    ObjectNode route(String street, double end) {
        var r = json.createObjectNode();
        var coords = r.putObject("geometry").put("type","LineString").putArray("coordinates");
        coords.addArray().add(-46.68).add(-23.55);
        coords.addArray().add(end).add(-23.55);
        var s = r.putArray("legs").addObject().putArray("steps").addObject().put("name", street);
        s.set("geometry",r.get("geometry"));
        return r;
    }
    void request(ArrayNode records, String name, String status, int distance) {
        records.addObject().put("street",name).put("status",status)
               .put("latitude",-23.55 + distance/111320.0).put("longitude",-46.65);
    }
    @Test void matchesPendingStreetOnItsSegment() {
        var data=json.createObjectNode().put("sourceUpdatedAt","2026-10-13");
        var rows=data.putArray("records");
        request(rows,"Rua A","Aberto",299);
        request(rows,"Rua B","Aberto",20);
        request(rows,"Rua A","Finalizada",5);
        var result=RoutePavement.inspect(route("Rua A",-46.60),data,city);
        assertEquals("full",result.coverage());
        assertEquals(List.of("Rua A"),result.streets());
        rows.removeAll();
        request(rows,"Rua A","Aberto",301);
        request(rows,"Rua A","Finalizada",5);
        assertTrue(RoutePavement.inspect(route("Rua A",-46.60),data,city).streets().isEmpty());
    }
    @Test void distinguishesCrossingUnnamedMissingAndOutside() {
        var data=json.createObjectNode().put("sourceUpdatedAt","2026-10-13");
        data.putArray("records");
        assertEquals("partial",RoutePavement.inspect(route("Rua A",-46.48),data,city).coverage());
        assertEquals("partial",RoutePavement.inspect(route("",-46.60),data,city).coverage());
        assertEquals("unavailable",RoutePavement.inspect(route("Rua A",-46.60),null,city).coverage());
        assertEquals("unavailable",RoutePavement.inspect(json.createObjectNode(),data,city).coverage());
        var outside=route("Rua A",-46.51);
        ((ArrayNode)outside.path("geometry").path("coordinates").get(0)).set(0,json.getNodeFactory().numberNode(-46.515));
        assertEquals("unavailable",RoutePavement.inspect(outside,data,city).coverage());
    }
    @Test void ordersDistinctStreetsByTravelEvenWithDuplicateRequests() {
        var route=route("Rua B",-46.64);
        var later=route("Rua A",-46.60);
        ((ArrayNode)later.path("geometry").path("coordinates").get(0)).set(0,json.getNodeFactory().numberNode(-46.64));
        ((ArrayNode)route.path("legs").get(0).path("steps")).add(later.path("legs").get(0).path("steps").get(0));
        var data=json.createObjectNode().put("sourceUpdatedAt","2026-10-13");
        var rows=data.putArray("records");
        request(rows,"Rua A","Aberto",10);
        ((ObjectNode)rows.get(0)).put("longitude",-46.62);
        request(rows,"Rua B","Aberto",4); request(rows,"Rua B","Aberto",6);
        assertEquals(List.of("Rua B","Rua A"),RoutePavement.inspect(route,data,city).streets());
    }
}
