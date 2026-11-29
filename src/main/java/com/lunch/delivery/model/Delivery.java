package com.lunch.delivery.model;

import com.lunch.order.model.Order;
import jakarta.persistence.*;

@Entity
@Table(name = "deliveries")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @Column(name = "courier_id", nullable = false)
    private Long courierId;

    @Column(name = "route_order")
    private Integer routeOrder;

    // заповнюється самою БД (DEFAULT CURRENT_TIMESTAMP)
    @Column(name = "assigned_at", insertable = false, updatable = false)
    private String assignedAt;

    @Column(name = "delivered_at")
    private String deliveredAt;

    public Long getId() { return id; }
    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }
    public Long getCourierId() { return courierId; }
    public void setCourierId(Long courierId) { this.courierId = courierId; }
    public Integer getRouteOrder() { return routeOrder; }
    public void setRouteOrder(Integer routeOrder) { this.routeOrder = routeOrder; }
    public String getAssignedAt() { return assignedAt; }
    public String getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(String deliveredAt) { this.deliveredAt = deliveredAt; }
}