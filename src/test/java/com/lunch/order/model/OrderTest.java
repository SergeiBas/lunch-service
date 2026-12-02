package com.lunch.order.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTest {

    private OrderItem item(String allergens, String wishes) {
        OrderItem item = new OrderItem();
        item.setParticipantAllergens(allergens);
        item.setParticipantWishes(wishes);
        return item;
    }

    @Test
    void hasNotes_isFalseWithoutCommentWishesAndAllergens() {
        Order order = new Order();
        order.getItems().add(item(null, null));

        assertThat(order.hasNotes()).isFalse();
    }

    @Test
    void hasNotes_ignoresBlankValues() {
        Order order = new Order();
        order.setComment("   ");
        order.getItems().add(item(" ", ""));

        assertThat(order.hasNotes()).isFalse();
    }

    @Test
    void hasNotes_isTrueForClientComment() {
        Order order = new Order();
        order.setComment("Без цибулі");

        assertThat(order.hasNotes()).isTrue();
    }

    @Test
    void hasNotes_isTrueForParticipantWishesOrAllergens() {
        Order withWish = new Order();
        withWish.getItems().add(item(null, "без сметани"));
        Order withAllergen = new Order();
        withAllergen.getItems().add(item("Глютен", null));

        assertThat(withWish.hasNotes()).isTrue();
        assertThat(withAllergen.hasNotes()).isTrue();
    }

    @Test
    void statusSteps_followDeliveryFlow() {
        assertThat(OrderStatus.NEW.getStep()).isEqualTo(1);
        assertThat(OrderStatus.ACCEPTED.getStep()).isEqualTo(2);
        assertThat(OrderStatus.PREPARING.getStep()).isEqualTo(3);
        assertThat(OrderStatus.ON_THE_WAY.getStep()).isEqualTo(4);
        assertThat(OrderStatus.ARRIVED.getStep()).isEqualTo(5);
        assertThat(OrderStatus.COMPLETED.getStep()).isEqualTo(6);
        assertThat(OrderStatus.REJECTED.getStep()).isZero();
        assertThat(OrderStatus.COLLECTING.getStep()).isZero();
    }
}