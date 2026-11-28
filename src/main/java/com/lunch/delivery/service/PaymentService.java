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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final PaymentGateway gateway;

    public PaymentService(PaymentRepository paymentRepository, OrderRepository orderRepository,
                          PaymentGateway gateway) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.gateway = gateway;
    }

    /** Створює оплату для щойно оформленого замовлення. Нульова сума (все покрито бонусами) вважається сплаченою. */
    @Transactional
    public Payment createPayment(Order order, PaymentMethod method) {
        Payment payment = new Payment();
        payment.setOrderId(order.getId());
        payment.setMethod(method);
        payment.setAmount(order.getTotal());
        if (order.getTotal() <= 0) {
            payment.setStatus(PaymentStatus.PAID);
            payment.setTransactionRef("BONUS");
        } else {
            payment.setStatus(PaymentStatus.PENDING);
        }
        return paymentRepository.save(payment);
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findByOrderId(Long orderId) {
        return paymentRepository.findByOrderId(orderId);
    }

    @Transactional(readOnly = true)
    public boolean requiresCardPayment(Long orderId) {
        return paymentRepository.findByOrderId(orderId)
                .map(Payment::isAwaitingCardPayment)
                .orElse(false);
    }

    /** Оплата карткою через шлюз. Відмова шлюзу позначає оплату як відхилену, повторна спроба дозволена. */
    @Transactional
    public GatewayResult payByCard(Long orderId, CardForm form) {
        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow();
        Order order = orderRepository.findById(orderId).orElseThrow();

        if (payment.getMethod() != PaymentMethod.CARD || payment.getStatus() == PaymentStatus.PAID) {
            throw new IllegalStateException("Оплата цього замовлення не потрібна");
        }
        if (order.getStatus() != OrderStatus.NEW) {
            throw new IllegalStateException("Це замовлення вже не можна оплатити");
        }

        GatewayResult result = gateway.charge(form.getCardNumber(), form.getExpiry(),
                form.getCvv(), payment.getAmount());
        if (result.approved()) {
            payment.setStatus(PaymentStatus.PAID);
            payment.setTransactionRef(result.reference());
        } else {
            payment.setStatus(PaymentStatus.FAILED);
        }
        paymentRepository.save(payment);
        return result;
    }

    /** Клієнт передумав платити карткою й обирає готівку. */
    @Transactional
    public void switchToCash(Long orderId) {
        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow();
        Order order = orderRepository.findById(orderId).orElseThrow();
        if (!payment.isAwaitingCardPayment() || order.getStatus() != OrderStatus.NEW) {
            throw new IllegalStateException("Спосіб оплати вже не можна змінити");
        }
        payment.setMethod(PaymentMethod.CASH);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTransactionRef(null);
        paymentRepository.save(payment);
    }

    /** Кур'єр отримав готівку під час доставки (викличемо в SCRUM-18). */
    @Transactional
    public void markPaidOnDelivery(Long orderId) {
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
            if (payment.getMethod() == PaymentMethod.CASH && payment.getStatus() == PaymentStatus.PENDING) {
                payment.setStatus(PaymentStatus.PAID);
                payment.setTransactionRef("CASH");
                paymentRepository.save(payment);
            }
        });
    }
}