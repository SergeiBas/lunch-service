package com.lunch.delivery.model;

import java.util.List;

public class CourierCabinet {

    private final List<DeliveryView> active;
    private final List<DeliveryView> history;
    private final String routeUrl;

    public CourierCabinet(List<DeliveryView> active, List<DeliveryView> history, String routeUrl) {
        this.active = active;
        this.history = history;
        this.routeUrl = routeUrl;
    }

    public List<DeliveryView> getActive() { return active; }
    public List<DeliveryView> getHistory() { return history; }
    public String getRouteUrl() { return routeUrl; }
}