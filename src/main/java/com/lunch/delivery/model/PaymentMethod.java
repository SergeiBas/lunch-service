package com.lunch.delivery.model;

public enum PaymentMethod {
    CARD("Картка онлайн"),
    CASH("Готівка кур'єру");

    private final String label;

    PaymentMethod(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}