package com.vigo_be.modules.itinerary.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.vigo_be.modules.place.model.MealSlot;
import com.vigo_be.modules.place.model.Place;
import org.springframework.stereotype.Component;

/**
 * Logic thuần cho suy luận khung giờ ăn (mealSlot), chuẩn hóa destinationKey,
 * tính khoảng cách Haversine và chấm điểm 60% khoảng cách + 40% khung giờ.
 */
@Component
public class FoodSuggestionScorer {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;
    private static final Pattern TIME_PATTERN = Pattern.compile("^(\\d{1,2}):(\\d{2})$");

    private static final List<String> PROVINCE_KEYS = List.of(
            "an-giang", "bac-ninh", "ca-mau", "can-tho", "cao-bang", "dak-lak", "da-nang",
            "dien-bien", "dong-nai", "dong-thap", "gia-lai", "hai-phong", "ha-noi", "ha-tinh",
            "ho-chi-minh", "hung-yen", "khanh-hoa", "lai-chau", "lam-dong", "lang-son",
            "lao-cai", "nghe-an", "ninh-binh", "phu-tho", "quang-ngai", "quang-ninh",
            "quang-tri", "son-la", "tay-ninh", "thai-nguyen", "thanh-hoa", "tuyen-quang",
            "vinh-long", "hue"
    );

    private static final Map<String, String> DESTINATION_ALIASES = Map.ofEntries(
            Map.entry("da lat", "lam-dong"),
            Map.entry("dalat", "lam-dong"),
            Map.entry("bao loc", "lam-dong"),
            Map.entry("mui ne", "lam-dong"),
            Map.entry("phan thiet", "lam-dong"),
            Map.entry("binh thuan", "lam-dong"),
            Map.entry("dak nong", "lam-dong"),
            Map.entry("nha trang", "khanh-hoa"),
            Map.entry("nhatrang", "khanh-hoa"),
            Map.entry("cam ranh", "khanh-hoa"),
            Map.entry("ninh thuan", "khanh-hoa"),
            Map.entry("phan rang", "khanh-hoa"),
            Map.entry("quy nhon", "gia-lai"),
            Map.entry("quynhon", "gia-lai"),
            Map.entry("binh dinh", "gia-lai"),
            Map.entry("pleiku", "gia-lai"),
            Map.entry("hoi an", "da-nang"),
            Map.entry("quang nam", "da-nang"),
            Map.entry("tam ky", "da-nang"),
            Map.entry("danang", "da-nang"),
            Map.entry("phu quoc", "an-giang"),
            Map.entry("rach gia", "an-giang"),
            Map.entry("ha tien", "an-giang"),
            Map.entry("kien giang", "an-giang"),
            Map.entry("sai gon", "ho-chi-minh"),
            Map.entry("saigon", "ho-chi-minh"),
            Map.entry("tphcm", "ho-chi-minh"),
            Map.entry("hcm", "ho-chi-minh"),
            Map.entry("vung tau", "ho-chi-minh"),
            Map.entry("ba ria", "ho-chi-minh"),
            Map.entry("binh duong", "ho-chi-minh"),
            Map.entry("sapa", "lao-cai"),
            Map.entry("sa pa", "lao-cai"),
            Map.entry("yen bai", "lao-cai"),
            Map.entry("ha long", "quang-ninh"),
            Map.entry("halong", "quang-ninh"),
            Map.entry("ha giang", "tuyen-quang"),
            Map.entry("phu yen", "dak-lak"),
            Map.entry("tuy hoa", "dak-lak"),
            Map.entry("kon tum", "quang-ngai"),
            Map.entry("mang den", "quang-ngai"),
            Map.entry("quang binh", "quang-tri"),
            Map.entry("phong nha", "quang-tri"),
            Map.entry("dong hoi", "quang-tri"),
            Map.entry("vinh phuc", "phu-tho"),
            Map.entry("hoa binh", "phu-tho"),
            Map.entry("bac giang", "bac-ninh"),
            Map.entry("hai duong", "hai-phong"),
            Map.entry("thai binh", "hung-yen"),
            Map.entry("ha nam", "ninh-binh"),
            Map.entry("nam dinh", "ninh-binh"),
            Map.entry("bac kan", "thai-nguyen"),
            Map.entry("binh phuoc", "dong-nai"),
            Map.entry("long an", "tay-ninh"),
            Map.entry("tien giang", "dong-thap"),
            Map.entry("my tho", "dong-thap"),
            Map.entry("ben tre", "vinh-long"),
            Map.entry("tra vinh", "vinh-long"),
            Map.entry("soc trang", "can-tho"),
            Map.entry("hau giang", "can-tho"),
            Map.entry("bac lieu", "ca-mau"),
            Map.entry("thua thien hue", "hue"),
            Map.entry("hanoi", "ha-noi"),
            Map.entry("haiphong", "hai-phong"),
            Map.entry("cantho", "can-tho")
    );

    public MealSlot inferMealSlot(String startTime) {
        if (startTime == null || startTime.isBlank()) {
            return MealSlot.LUNCH;
        }
        Matcher matcher = TIME_PATTERN.matcher(startTime.strip());
        if (!matcher.matches()) {
            return MealSlot.LUNCH;
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return MealSlot.LUNCH;
        }
        int totalMinutes = hour * 60 + minute;
        if (totalMinutes >= 5 * 60 && totalMinutes < 10 * 60) {
            return MealSlot.BREAKFAST;
        }
        if (totalMinutes >= 10 * 60 && totalMinutes < 14 * 60) {
            return MealSlot.LUNCH;
        }
        if (totalMinutes >= 14 * 60 && totalMinutes < 17 * 60) {
            return MealSlot.SNACK;
        }
        return MealSlot.DINNER;
    }

    public String normalizeDestinationKey(String destination) {
        if (destination == null || destination.isBlank()) {
            return "";
        }
        String lower = destination.strip().toLowerCase(Locale.ROOT)
                .replace('đ', 'd');
        String ascii = Normalizer.normalize(lower, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .strip();

        for (String prefix : List.of("chuyen di ", "du lich ", "kham pha ", "tour ", "di ", "thanh pho ", "tp ", "tinh ")) {
            if (ascii.startsWith(prefix)) {
                ascii = ascii.substring(prefix.length()).strip();
            }
        }
        String hyphenated = ascii.replace(' ', '-').replaceAll("-+", "-");
        if (PROVINCE_KEYS.contains(hyphenated)) {
            return hyphenated;
        }
        String paddedAscii = " " + ascii + " ";
        for (Map.Entry<String, String> entry : DESTINATION_ALIASES.entrySet()) {
            if (paddedAscii.contains(" " + entry.getKey() + " ")) {
                return entry.getValue();
            }
        }
        String paddedHyphenated = "-" + hyphenated + "-";
        for (String key : PROVINCE_KEYS) {
            if (paddedHyphenated.contains("-" + key + "-")) {
                return key;
            }
        }
        return hyphenated;
    }

    public long haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(rLat1) * Math.cos(rLat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return Math.round(EARTH_RADIUS_METERS * c);
    }

    public double distanceScore(Long distanceMeters, int radiusMeters) {
        if (distanceMeters == null) {
            return 0.5;
        }
        double r = Math.max(radiusMeters, 1000);
        if (distanceMeters <= r) {
            return 1.0 - (distanceMeters / r) * 0.85;
        }
        return 0.15 * Math.exp(-(distanceMeters - r) / r);
    }

    public double mealSlotScore(Place place, MealSlot targetSlot, boolean matchedByGoongKeyword) {
        if (matchedByGoongKeyword
                || (place.getMealSlots() != null && place.getMealSlots().contains(targetSlot))) {
            return 1.0;
        }
        if (place.getMealSlots() != null) {
            boolean adjacent = (targetSlot == MealSlot.LUNCH && place.getMealSlots().contains(MealSlot.DINNER))
                    || (targetSlot == MealSlot.DINNER && place.getMealSlots().contains(MealSlot.LUNCH))
                    || (targetSlot == MealSlot.BREAKFAST && place.getMealSlots().contains(MealSlot.SNACK))
                    || (targetSlot == MealSlot.SNACK && place.getMealSlots().contains(MealSlot.BREAKFAST));
            if (adjacent) {
                return 0.5;
            }
        }
        return 0.2;
    }

    public double computeScore(
            Long distanceMeters,
            int radiusMeters,
            Place place,
            MealSlot targetSlot,
            boolean matchedByGoongKeyword) {
        double raw = (0.60 * distanceScore(distanceMeters, radiusMeters)
                + 0.40 * mealSlotScore(place, targetSlot, matchedByGoongKeyword)) * 100.0;
        return Math.round(raw * 10.0) / 10.0;
    }

    public List<String> buildMatchReasons(
            Long distanceMeters,
            String anchorSource,
            MealSlot targetSlot,
            Place place,
            boolean matchedByGoongKeyword) {
        List<String> reasons = new ArrayList<>();
        if (distanceMeters != null) {
            String prefix = "PREVIOUS_ITEM".equals(anchorSource)
                    ? "Cách điểm trước "
                    : "Cách trung tâm ";
            reasons.add(prefix + formatDistance(distanceMeters));
        }
        if (place.getMealSlots() != null && place.getMealSlots().contains(targetSlot)) {
            reasons.add("Phù hợp " + targetSlot.label().toLowerCase(Locale.ROOT)
                    + " (" + targetSlot.timeRangeLabel() + ")");
        } else if (matchedByGoongKeyword) {
            reasons.add("Tìm theo từ khóa " + targetSlot.label().toLowerCase(Locale.ROOT));
        }
        if (place.getSpecialties() != null && !place.getSpecialties().isEmpty()) {
            List<String> top = place.getSpecialties().stream().limit(2).toList();
            reasons.add("Đặc sản: " + String.join(", ", top));
        }
        if (place.getRating() != null && place.getRating() >= 4.5) {
            reasons.add("Đánh giá cao " + String.format(Locale.US, "%.1f", place.getRating()) + "★");
        }
        return reasons;
    }

    private String formatDistance(long meters) {
        if (meters < 1000) {
            return meters + "m";
        }
        return String.format(Locale.forLanguageTag("vi-VN"), "%.1f km", meters / 1000.0);
    }
}
