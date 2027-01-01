package jp.mapsintentbridge;

import org.junit.Test;

import java.io.IOException;
import java.net.URL;
import java.util.EnumMap;
import java.util.Collections;

import static org.junit.Assert.*;

public class OsrmTest {
    private String coordinates(String suffix) throws Exception {
        return Osrm.coordinates(new URL("https://www.google.com/maps/dir/" + suffix));
    }

    @Test public void mixedStopsAndNestedBlocks() throws Exception {
        assertEquals("139,35;140,36", coordinates("35,139/Station/@38,141,9z/"
                + "data=!4m12!4m11!1m1!4e1!1m5!1m4!1splace!8m2!3d36!4d140!2m1!11b1!3e0"));
    }

    @Test public void orderedWaypoints() throws Exception {
        assertEquals("139,35;140,36;141,37;142,38", coordinates(
                "?api=1&origin=35%2C139&waypoints=36,140%7C37,141&destination=38,142"));
    }

    @Test public void noGuessingMissingStops() throws Exception {
        assertNull(coordinates("35,139/Unknown/37,141/"));
        assertNull(coordinates("35,139/91,141/"));
        assertNull(coordinates("35,139/Station/data=!1m1!4e1!1m9!3d36!4d140"));
        assertNull(coordinates("?destination=35,139"));
    }

    @Test public void geoJsonUsesLongitudeFirst() throws Exception {
        String json = "{\"code\":\"Ok\",\"routes\":[{\"duration\":120,\"distance\":1500,"
                + "\"geometry\":{\"coordinates\":[[139,35],[140,36]]}}]}";
        MapsRoutes.Route route = Osrm.parse(json, Osrm.Mode.BIKE).routes().get(0);
        assertEquals(new MapsRoutes.Point(35, 139), route.points().get(0));
        assertEquals("1.5 km", route.distance());
        assertEquals("2 分", route.duration());
    }

    @Test(expected = IOException.class) public void noRoute() throws Exception {
        Osrm.parse("{\"code\":\"NoRoute\"}", Osrm.Mode.CAR);
    }

    @Test public void automaticResultsKeepStableOrderAndSurvivePartialFailure() {
        EnumMap<Osrm.Mode, MapsRoutes.Result> responses = new EnumMap<>(Osrm.Mode.class);
        MapsRoutes.Route route = new MapsRoutes.Route("経路 1", "2 km", "5 分", Collections.emptyList());
        MapsRoutes.Result response = new MapsRoutes.Result("OSRM", Collections.singletonList(route));
        assertTrue(Osrm.combine(responses).routes().isEmpty());
        responses.put(Osrm.Mode.CAR, response);
        responses.put(Osrm.Mode.BIKE, null);
        assertEquals("自動車", Osrm.combine(responses).routes().get(0).road());
        responses.put(Osrm.Mode.BIKE, response);
        MapsRoutes.Result both = Osrm.combine(responses);
        assertEquals(2, both.routes().size());
        assertEquals("自転車", both.routes().get(0).road());
        assertEquals("自動車", both.routes().get(1).road());
    }
}
