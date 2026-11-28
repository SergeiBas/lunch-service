package com.lunch.delivery.model;

public enum PaymentStatus {
    PENDING("Очікує оплати"),
    PAID("Оплачено"),
    FAILED("Оплата відхилена");

    private final String label;

    PaymentStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}