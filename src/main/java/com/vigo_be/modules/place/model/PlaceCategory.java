package com.vigo_be.modules.place.model;

/**
 * Standard activity/place categories used by ViGo when querying Goong Autocomplete.
 */
public enum PlaceCategory {
    FOOD("nhà hàng quán ăn"),
    SIGHTSEEING("địa điểm du lịch"),
    ACCOMMODATION("khách sạn homestay"),
    ENTERTAINMENT("khu vui chơi giải trí"),
    SHOPPING("trung tâm thương mại chợ"),
    TRANSPORT("bến xe sân bay nhà ga"),
    OTHER("địa điểm");

    private final String defaultKeyword;

    PlaceCategory(String defaultKeyword) {
        this.defaultKeyword = defaultKeyword;
    }

    public String defaultKeyword() {
        return defaultKeyword;
    }
}
