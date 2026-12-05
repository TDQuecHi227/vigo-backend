package com.vigo_be.modules.place.model;

/**
 * Khung giờ ẩm thực dùng cho phân loại và gợi ý quán ăn theo ngữ cảnh lịch trình.
 */
public enum MealSlot {
    BREAKFAST("Bữa sáng", "05:00–10:00", "ăn sáng phở bún bánh mì cà phê"),
    LUNCH("Bữa trưa", "10:00–14:00", "cơm trưa quán ăn nhà hàng"),
    SNACK("Ăn vặt & Cà phê", "14:00–17:00", "cà phê trà sữa ăn vặt bánh ngọt"),
    DINNER("Bữa tối", "17:00–22:00", "quán ăn tối lẩu nướng hải sản");

    private final String label;
    private final String timeRangeLabel;
    private final String goongKeyword;

    MealSlot(String label, String timeRangeLabel, String goongKeyword) {
        this.label = label;
        this.timeRangeLabel = timeRangeLabel;
        this.goongKeyword = goongKeyword;
    }

    public String label() {
        return label;
    }

    public String timeRangeLabel() {
        return timeRangeLabel;
    }

    public String goongKeyword() {
        return goongKeyword;
    }
}
