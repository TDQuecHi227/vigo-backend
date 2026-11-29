package com.vigo_be.infrastructure.integration.maps;

import java.util.ArrayList;
import java.util.List;

/** Decodes Google/Goong encoded polyline strings into latitude/longitude points. */
public final class PolylineDecoder {
    private PolylineDecoder() {
    }

    public record Point(double latitude, double longitude) {
    }

    public static List<Point> decode(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return List.of();
        }
        List<Point> points = new ArrayList<>();
        int index = 0;
        int len = encoded.length();
        int lat = 0;
        int lng = 0;

        while (index < len) {
            int shift = 0;
            int result = 0;
            int b;
            do {
                if (index >= len) {
                    return List.copyOf(points);
                }
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            int dlat = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
            lat += dlat;

            shift = 0;
            result = 0;
            do {
                if (index >= len) {
                    return List.copyOf(points);
                }
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            int dlng = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
            lng += dlng;

            points.add(new Point(lat / 1e5, lng / 1e5));
        }
        return List.copyOf(points);
    }
}
