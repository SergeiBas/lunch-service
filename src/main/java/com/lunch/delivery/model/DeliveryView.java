package com.lunch.delivery.model;

public class DeliveryView {

    private final Delivery delivery;
    private final String customerName;
    private final String customerPhone;
    private final Payment payment;
    private final boolean cashDue;
    private final String nextActionLabel;

    public DeliveryView(Delivery delivery, String customerName, String customerPhone,
                        Payment payment, boolean cashDue, String nextActionLabel) {
        this.delivery = delivery;
        this.customerName = customerName;
        this.customerPhone = customerPhone;
        this.payment = payment;
        this.cashDue = cashDue;
        this.nextActionLabel = nextActionLabel;
    }

    public Delivery getDelivery() { return delivery; }
    public String getCustomerName() { return customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public Payment getPayment() { return payment; }
    public boolean isCashDue() { return cashDue; }
    public String getNextActionLabel() { return nextActionLabel; }
}