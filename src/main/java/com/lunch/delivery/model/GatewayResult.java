package com.lunch.delivery.model;

public record GatewayResult(boolean approved, String reference, String message) {
}