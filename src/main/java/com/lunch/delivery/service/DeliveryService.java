package com.lunch.delivery.service;

import com.lunch.auth.model.User;
import com.lunch.auth.repository.UserRepository;
import com.lunch.delivery.model.CourierCabinet;
import com.lunch.delivery.model.Delivery;
import com.lunch.delivery.model.DeliveryView;
import com.lunch.delivery.model.Payment;
import com.lunch.delivery.model.PaymentMethod;
import com.lunch.delivery.model.PaymentStatus;
import com.lunch.delivery.repository.DeliveryRepository;
import com.lunch.notification.service.NotificationService;
import com.lunch.order.model.Order;
import com.lunch.order.model.OrderStatus;
import com.lunch.order.repository.OrderRepository;
import com.lunch.order.service.OrderService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class DeliveryService {

    private static final String COURIER_ROLE = "COURIER";
    private static final List<OrderStatus> ACTIVE =
            List.of(OrderStatus.PREPARING, OrderStatus.ON_THE_WAY, OrderStatus.ARRIVED);
    private static final List<OrderStatus> ON_ROUTE =
            List.of(OrderStatus.PREPARING, OrderStatus.ON_THE_WAY);
    private static final int MAX_ROUTE_STOPS = 10;
    private static final int HISTORY_LIMIT = 10;
    private static final DateTimeFormatter DB_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DeliveryRepository deliveryRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final PaymentService paymentService;
    private final OrderService orderService;
    private final NotificationService notificationService;

    public DeliveryService(DeliveryRepository deliveryRepository, OrderRepository orderRepository,
                           UserRepository userRepository, PaymentService paymentService,
                           OrderService orderService, NotificationService notificationService) {
        this.deliveryRepository = deliveryRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.paymentService = paymentService;
        this.orderService = orderService;
        this.notificationService = notificationService;
    }

    // ---------- менеджер прийому ----------

    @Transactional(readOnly = true)
    public Optional<Delivery> findByOrderId(Long orderId) {
        return deliveryRepository.findByOrderId(orderId);
    }

    @Transactional(readOnly = true)
    public List<User> getCouriers() {
        return userRepository.findByRole_NameOrderByFullNameAsc(COURIER_ROLE);
    }

    @Transactional(readOnly = true)
    public String courierName(Long courierId) {
        return userRepository.findById(courierId).map(User::getFullName).orElse("—");
    }

    /** Призначає або змінює кур'єра. Можливо лише доки замовлення має статус «Готується». */
    @Transactional
    public Delivery assign(Long orderId, Long courierId) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        if (order.getStatus() != OrderStatus.PREPARING) {
            throw new IllegalStateException("Кур'єра можна призначити лише замовленню зі статусом «Готується»");
        }
        User courier = userRepository.findById(courierId).orElseThrow();
        if (!COURIER_ROLE.equals(courier.getRole().getName())) {
            throw new IllegalStateException("Обраний користувач не є кур'єром");
        }

        Delivery delivery = deliveryRepository.findByOrderId(orderId).orElseGet(Delivery::new);
        delivery.setOrder(order);
        delivery.setCourierId(courierId);
        delivery.setRouteOrder(nextRouteOrder(courierId, delivery));
        Delivery saved = deliveryRepository.save(delivery);
        notificationService.notifyCourierAssigned(order, courierId);
        return saved;
    }

    // ---------- кур'єр ----------

    /** Переводить замовлення на наступний статус: В дорозі → Прибув → Виконано. */
    @Transactional
    public Order advance(Long deliveryId, String courierEmail) {
        User courier = userRepository.findByEmail(courierEmail).orElseThrow();
        Delivery delivery = ownedDelivery(deliveryId, courier);
        Order order = delivery.getOrder();

        OrderStatus next = switch (order.getStatus()) {
            case PREPARING -> OrderStatus.ON_THE_WAY;
            case ON_THE_WAY -> OrderStatus.ARRIVED;
            case ARRIVED -> OrderStatus.COMPLETED;
            default -> throw new IllegalStateException(
                    "Статус «" + order.getStatus().getLabel() + "» змінити неможливо");
        };
        order.setStatus(next);
        orderRepository.save(order);
        notificationService.notifyStatusChange(order);

        if (next == OrderStatus.COMPLETED) {
            delivery.setDeliveredAt(LocalDateTime.now().format(DB_TIME));
            deliveryRepository.save(delivery);
            paymentService.markPaidOnDelivery(order.getId());
            orderService.awardBonuses(order.getId());
            renumber(activeDeliveries(courier.getId()));
        }
        return order;
    }

    @Transactional
    public void moveUp(Long deliveryId, String courierEmail) {
        move(deliveryId, courierEmail, -1);
    }

    @Transactional
    public void moveDown(Long deliveryId, String courierEmail) {
        move(deliveryId, courierEmail, 1);
    }

    @Transactional(readOnly = true)
    public CourierCabinet getCabinet(String courierEmail) {
        User courier = userRepository.findByEmail(courierEmail).orElseThrow();
        List<Delivery> mine = deliveryRepository.findByCourierId(courier.getId());

        List<Delivery> active = mine.stream()
                .filter(d -> ACTIVE.contains(d.getOrder().getStatus()))
                .sorted(routeComparator())
                .toList();
        List<DeliveryView> history = mine.stream()
                .filter(d -> d.getOrder().getStatus() == OrderStatus.COMPLETED)
                .sorted(Comparator.comparing(Delivery::getId).reversed())
                .limit(HISTORY_LIMIT)
                .map(this::toView)
                .toList();

        List<String> addresses = active.stream()
                .filter(d -> ON_ROUTE.contains(d.getOrder().getStatus()))
                .map(d -> d.getOrder().getDeliveryAddress())
                .toList();

        return new CourierCabinet(active.stream().map(this::toView).toList(), history,
                buildRouteUrl(addresses));
    }

    /** Посилання на маршрут у Google Maps: усі зупинки одним маршрутом (до 10 адрес). */
    public String buildRouteUrl(List<String> addresses) {
        List<String> stops = addresses.stream()
                .filter(a -> a != null && !a.isBlank())
                .limit(MAX_ROUTE_STOPS)
                .toList();
        if (stops.isEmpty()) {
            return null;
        }
        StringBuilder url = new StringBuilder("https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=")
                .append(encode(stops.get(stops.size() - 1)));
        if (stops.size() > 1) {
            url.append("&waypoints=").append(stops.subList(0, stops.size() - 1).stream()
                    .map(this::encode)
                    .collect(Collectors.joining("%7C")));
        }
        return url.toString();
    }

    // ---------- допоміжні ----------

    private Delivery ownedDelivery(Long deliveryId, User courier) {
        Delivery delivery = deliveryRepository.findById(deliveryId).orElseThrow();
        if (!delivery.getCourierId().equals(courier.getId())) {
            throw new AccessDeniedException("Це не ваша доставка");
        }
        return delivery;
    }

    private void move(Long deliveryId, String courierEmail, int direction) {
        User courier = userRepository.findByEmail(courierEmail).orElseThrow();
        Delivery target = ownedDelivery(deliveryId, courier);

        List<Delivery> route = new ArrayList<>(activeDeliveries(courier.getId()));
        int index = route.indexOf(target);
        int other = index + direction;
        if (index < 0 || other < 0 || other >= route.size()) {
            return;
        }
        route.set(index, route.get(other));
        route.set(other, target);
        renumber(route);
    }

    private List<Delivery> activeDeliveries(Long courierId) {
        return deliveryRepository.findByCourierId(courierId).stream()
                .filter(d -> ACTIVE.contains(d.getOrder().getStatus()))
                .sorted(routeComparator())
                .toList();
    }

    private void renumber(List<Delivery> route) {
        for (int i = 0; i < route.size(); i++) {
            route.get(i).setRouteOrder(i + 1);
            deliveryRepository.save(route.get(i));
        }
    }

    private int nextRouteOrder(Long courierId, Delivery exclude) {
        return deliveryRepository.findByCourierId(courierId).stream()
                .filter(d -> d != exclude && ACTIVE.contains(d.getOrder().getStatus()))
                .map(Delivery::getRouteOrder)
                .filter(Objects::nonNull)
                .max(Integer::compare)
                .orElse(0) + 1;
    }

    private Comparator<Delivery> routeComparator() {
        return Comparator
                .comparing((Delivery d) -> d.getRouteOrder() == null ? Integer.MAX_VALUE : d.getRouteOrder())
                .thenComparing(Delivery::getId, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private DeliveryView toView(Delivery delivery) {
        Order order = delivery.getOrder();
        String name;
        String phone;
        if (order.getUserId() != null) {
            User user = userRepository.findById(order.getUserId()).orElse(null);
            name = user != null ? user.getFullName() : "Клієнт";
            phone = user != null ? user.getPhone() : null;
        } else {
            name = order.getGuestName();
            phone = order.getGuestPhone();
        }
        Payment payment = paymentService.findByOrderId(order.getId()).orElse(null);
        boolean cashDue = payment != null && payment.getMethod() == PaymentMethod.CASH
                && payment.getStatus() == PaymentStatus.PENDING;
        return new DeliveryView(delivery, name, phone, payment, cashDue,
                nextActionLabel(order.getStatus(), cashDue));
    }

    private String nextActionLabel(OrderStatus status, boolean cashDue) {
        return switch (status) {
            case PREPARING -> "Виїхав: в дорозі";
            case ON_THE_WAY -> "Прибув на місце";
            case ARRIVED -> cashDue ? "Отримав готівку: виконано" : "Доставлено: виконано";
            default -> null;
        };
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}