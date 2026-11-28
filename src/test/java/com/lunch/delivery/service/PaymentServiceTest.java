package com.lunch.delivery.service;

import com.lunch.delivery.model.CardForm;
import com.lunch.delivery.model.GatewayResult;
import com.lunch.delivery.model.Payment;
import com.lunch.delivery.model.PaymentMethod;
import com.lunch.delivery.model.PaymentStatus;
import com.lunch.delivery.repository.PaymentRepository;
import com.lunch.order.model.Order;
import com.lunch.order.model.OrderStatus;
import com.lunch.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private PaymentGateway gateway;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(paymentRepository, orderRepository, gateway);
    }

    private Order order(long id, OrderStatus status, double total) {
        Order o = new Order();
        ReflectionTestUtils.setField(o, "id", id);
        o.setStatus(status);
        o.setTotal(total);
        return o;
    }

    private Payment payment(PaymentMethod method, PaymentStatus status) {
        Payment p = new Payment();
        p.setOrderId(1L);
        p.setMethod(method);
        p.setStatus(status);
        p.setAmount(100);
        return p;
    }

    private CardForm card() {
        CardForm form = new CardForm();
        form.setCardNumber("4242 4242 4242 4242");
        form.setExpiry("12/30");
        form.setCvv("123");
        return form;
    }

    // ---------- створення ----------

    @Test
    void createPayment_isPendingForPositiveAmount() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        Payment p = service.createPayment(order(1, OrderStatus.NEW, 250.0), PaymentMethod.CARD);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(p.getAmount()).isEqualTo(250.0);
        assertThat(p.getMethod()).isEqualTo(PaymentMethod.CARD);
    }

    @Test
    void createPayment_isPaidWhenBonusesCoverEverything() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        Payment p = service.createPayment(order(1, OrderStatus.NEW, 0.0), PaymentMethod.CARD);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(p.getTransactionRef()).isEqualTo("BONUS");
    }

    // ---------- оплата карткою ----------

    @Test
    void payByCard_marksPaymentPaidAndStoresTransactionReference() {
        Payment p = payment(PaymentMethod.CARD, PaymentStatus.PENDING);
        when(paymentRepository.findByOrderId(1L)).thenReturn(Optional.of(p));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.NEW, 100)));
        when(gateway.charge(anyString(), anyString(), anyString(), anyDouble()))
                .thenReturn(new GatewayResult(true, "TX-ABC", "ok"));

        GatewayResult result = service.payByCard(1L, card());

        assertThat(result.approved()).isTrue();
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(p.getTransactionRef()).isEqualTo("TX-ABC");
        verify(paymentRepository).save(p);
    }

    @Test
    void payByCard_declineMarksPaymentFailedAndAllowsRetry() {
        Payment p = payment(PaymentMethod.CARD, PaymentStatus.PENDING);
        when(paymentRepository.findByOrderId(1L)).thenReturn(Optional.of(p));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.NEW, 100)));
        when(gateway.charge(anyString(), anyString(), anyString(), anyDouble()))
                .thenReturn(new GatewayResult(false, null, "Недостатньо коштів"));

        GatewayResult result = service.payByCard(1L, card());

        assertThat(result.approved()).isFalse();
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(p.getTransactionRef()).isNull();
        assertThat(p.isAwaitingCardPayment()).isTrue();
    }

    @Test
    void payByCard_rejectsCashPayment() {
        when(paymentRepository.findByOrderId(1L))
                .thenReturn(Optional.of(payment(PaymentMethod.CASH, PaymentStatus.PENDING)));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.NEW, 100)));

        assertThatThrownBy(() -> service.payByCard(1L, card())).isInstanceOf(IllegalStateException.class);

        verify(gateway, never()).charge(any(), any(), any(), anyDouble());
    }

    @Test
    void payByCard_rejectsAlreadyPaidPayment() {
        when(paymentRepository.findByOrderId(1L))
                .thenReturn(Optional.of(payment(PaymentMethod.CARD, PaymentStatus.PAID)));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.NEW, 100)));

        assertThatThrownBy(() -> service.payByCard(1L, card())).isInstanceOf(IllegalStateException.class);

        verify(gateway, never()).charge(any(), any(), any(), anyDouble());
    }

    @Test
    void payByCard_rejectsOrderThatIsNoLongerNew() {
        when(paymentRepository.findByOrderId(1L))
                .thenReturn(Optional.of(payment(PaymentMethod.CARD, PaymentStatus.PENDING)));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.REJECTED, 100)));

        assertThatThrownBy(() -> service.payByCard(1L, card())).isInstanceOf(IllegalStateException.class);

        verify(gateway, never()).charge(any(), any(), any(), anyDouble());
    }

    // ---------- готівка ----------

    @Test
    void switchToCash_changesUnpaidCardPaymentToPendingCash() {
        Payment p = payment(PaymentMethod.CARD, PaymentStatus.FAILED);
        when(paymentRepository.findByOrderId(1L)).thenReturn(Optional.of(p));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.NEW, 100)));

        service.switchToCash(1L);

        assertThat(p.getMethod()).isEqualTo(PaymentMethod.CASH);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentRepository).save(p);
    }

    @Test
    void switchToCash_isNotAllowedAfterCardPaymentSucceeded() {
        Payment p = payment(PaymentMethod.CARD, PaymentStatus.PAID);
        when(paymentRepository.findByOrderId(1L)).thenReturn(Optional.of(p));
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1, OrderStatus.NEW, 100)));

        assertThatThrownBy(() -> service.switchToCash(1L)).isInstanceOf(IllegalStateException.class);

        assertThat(p.getMethod()).isEqualTo(PaymentMethod.CARD);
    }

    @Test
    void markPaidOnDelivery_paysPendingCashPayment() {
        Payment p = payment(PaymentMethod.CASH, PaymentStatus.PENDING);
        when(paymentRepository.findByOrderId(1L)).thenReturn(Optional.of(p));

        service.markPaidOnDelivery(1L);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PAID);
        verify(paymentRepository).save(p);
    }

    @Test
    void markPaidOnDelivery_doesNotTouchCardPayments() {
        Payment p = payment(PaymentMethod.CARD, PaymentStatus.PENDING);
        when(paymentRepository.findByOrderId(1L)).thenReturn(Optional.of(p));

        service.markPaidOnDelivery(1L);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentRepository, never()).save(any());
    }
}