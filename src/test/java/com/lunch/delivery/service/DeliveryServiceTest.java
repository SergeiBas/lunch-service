package com.lunch.delivery.service;

import com.lunch.auth.model.Role;
import com.lunch.auth.model.User;
import com.lunch.auth.repository.UserRepository;
import com.lunch.delivery.model.Delivery;
import com.lunch.delivery.repository.DeliveryRepository;
import com.lunch.notification.service.NotificationService;
import com.lunch.order.model.Order;
import com.lunch.order.model.OrderStatus;
import com.lunch.order.repository.OrderRepository;
import com.lunch.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    private static final String EMAIL = "courier@lunch.test";

    @Mock
    private DeliveryRepository deliveryRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PaymentService paymentService;
    @Mock
    private OrderService orderService;
    @Mock
    private NotificationService notificationService;

    private DeliveryService service;

    @BeforeEach
    void setUp() {
        service = new DeliveryService(deliveryRepository, orderRepository, userRepository,
                paymentService, orderService, notificationService);
    }

    // ---------- допоміжні методи ----------

    private Order order(long id, OrderStatus status) {
        Order o = new Order();
        ReflectionTestUtils.setField(o, "id", id);
        o.setStatus(status);
        return o;
    }

    private User user(long id, String roleName) {
        User u = new User();
        ReflectionTestUtils.setField(u, "id", id);
        Role role = new Role();
        role.setName(roleName);
        u.setRole(role);
        return u;
    }

    private Delivery delivery(long id, Order order, long courierId, Integer routeOrder) {
        Delivery d = new Delivery();
        ReflectionTestUtils.setField(d, "id", id);
        d.setOrder(order);
        d.setCourierId(courierId);
        d.setRouteOrder(routeOrder);
        return d;
    }

    // ---------- призначення ----------

    @Test
    void assign_createsDeliveryAtStartOfEmptyRoute() {
        Order o = order(10, OrderStatus.PREPARING);
        when(orderRepository.findById(10L)).thenReturn(Optional.of(o));
        when(userRepository.findById(7L)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findByOrderId(10L)).thenReturn(Optional.empty());
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(inv -> inv.getArgument(0));

        Delivery d = service.assign(10L, 7L);

        assertThat(d.getCourierId()).isEqualTo(7L);
        assertThat(d.getOrder()).isSameAs(o);
        assertThat(d.getRouteOrder()).isEqualTo(1);
        verify(notificationService).notifyCourierAssigned(o, 7L);
    }

    @Test
    void assign_appendsToEndOfCouriersActiveRoute() {
        Order o = order(10, OrderStatus.PREPARING);
        when(orderRepository.findById(10L)).thenReturn(Optional.of(o));
        when(userRepository.findById(7L)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findByOrderId(10L)).thenReturn(Optional.empty());
        when(deliveryRepository.findByCourierId(7L)).thenReturn(List.of(
                delivery(1, order(11, OrderStatus.ON_THE_WAY), 7, 3),
                delivery(2, order(12, OrderStatus.COMPLETED), 7, 9)));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(inv -> inv.getArgument(0));

        Delivery d = service.assign(10L, 7L);

        assertThat(d.getRouteOrder()).isEqualTo(4); // виконана доставка маршрут не впливає
    }

    @Test
    void assign_isAllowedOnlyForPreparingOrders() {
        when(orderRepository.findById(10L)).thenReturn(Optional.of(order(10, OrderStatus.NEW)));

        assertThatThrownBy(() -> service.assign(10L, 7L)).isInstanceOf(IllegalStateException.class);

        verify(deliveryRepository, never()).save(any());
    }

    @Test
    void assign_rejectsUserWhoIsNotCourier() {
        when(orderRepository.findById(10L)).thenReturn(Optional.of(order(10, OrderStatus.PREPARING)));
        when(userRepository.findById(7L)).thenReturn(Optional.of(user(7, "CLIENT")));

        assertThatThrownBy(() -> service.assign(10L, 7L)).isInstanceOf(IllegalStateException.class);

        verify(deliveryRepository, never()).save(any());
    }

    @Test
    void assign_reassignsExistingDeliveryInsteadOfCreatingSecondOne() {
        Order o = order(10, OrderStatus.PREPARING);
        Delivery existing = delivery(1, o, 5, 2);
        when(orderRepository.findById(10L)).thenReturn(Optional.of(o));
        when(userRepository.findById(7L)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findByOrderId(10L)).thenReturn(Optional.of(existing));
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(inv -> inv.getArgument(0));

        Delivery d = service.assign(10L, 7L);

        assertThat(d).isSameAs(existing);
        assertThat(d.getCourierId()).isEqualTo(7L);
        assertThat(d.getRouteOrder()).isEqualTo(1);
    }

    // ---------- зміна статусів ----------

    @Test
    void advance_walksThroughAllStatusesAndCompletesDelivery() {
        Order o = order(10, OrderStatus.PREPARING);
        Delivery d = delivery(1, o, 7, 1);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d));

        service.advance(1L, EMAIL);
        assertThat(o.getStatus()).isEqualTo(OrderStatus.ON_THE_WAY);

        service.advance(1L, EMAIL);
        assertThat(o.getStatus()).isEqualTo(OrderStatus.ARRIVED);
        verify(paymentService, never()).markPaidOnDelivery(any());

        service.advance(1L, EMAIL);
        assertThat(o.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(d.getDeliveredAt()).isNotNull();
        verify(paymentService).markPaidOnDelivery(10L);
        verify(orderService).awardBonuses(10L);
        verify(notificationService, times(3)).notifyStatusChange(o);
    }

    @Test
    void advance_isDeniedForForeignCourier() {
        Order o = order(10, OrderStatus.PREPARING);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(8, "COURIER")));
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(delivery(1, o, 7, 1)));

        assertThatThrownBy(() -> service.advance(1L, EMAIL)).isInstanceOf(AccessDeniedException.class);

        assertThat(o.getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void advance_cannotChangeStatusOfCompletedOrder() {
        Order o = order(10, OrderStatus.COMPLETED);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(delivery(1, o, 7, 1)));

        assertThatThrownBy(() -> service.advance(1L, EMAIL)).isInstanceOf(IllegalStateException.class);

        verify(orderService, never()).awardBonuses(any());
    }

    // ---------- порядок маршруту ----------

    @Test
    void moveUp_swapsStopWithPreviousOne() {
        Delivery d1 = delivery(1, order(10, OrderStatus.PREPARING), 7, 1);
        Delivery d2 = delivery(2, order(11, OrderStatus.PREPARING), 7, 2);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findById(2L)).thenReturn(Optional.of(d2));
        when(deliveryRepository.findByCourierId(7L)).thenReturn(new ArrayList<>(List.of(d1, d2)));

        service.moveUp(2L, EMAIL);

        assertThat(d2.getRouteOrder()).isEqualTo(1);
        assertThat(d1.getRouteOrder()).isEqualTo(2);
    }

    @Test
    void moveUp_doesNothingForFirstStop() {
        Delivery d1 = delivery(1, order(10, OrderStatus.PREPARING), 7, 1);
        Delivery d2 = delivery(2, order(11, OrderStatus.PREPARING), 7, 2);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user(7, "COURIER")));
        when(deliveryRepository.findById(1L)).thenReturn(Optional.of(d1));
        when(deliveryRepository.findByCourierId(7L)).thenReturn(new ArrayList<>(List.of(d1, d2)));

        service.moveUp(1L, EMAIL);

        assertThat(d1.getRouteOrder()).isEqualTo(1);
        assertThat(d2.getRouteOrder()).isEqualTo(2);
    }

    // ---------- маршрут на карті ----------

    @Test
    void buildRouteUrl_returnsNullWithoutAddresses() {
        assertThat(service.buildRouteUrl(List.of())).isNull();
        assertThat(service.buildRouteUrl(List.of(" ", ""))).isNull();
    }

    @Test
    void buildRouteUrl_singleStopHasOnlyDestination() {
        String url = service.buildRouteUrl(List.of("вул. Шевченка, 5"));

        assertThat(url).startsWith("https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=");
        assertThat(url).doesNotContain("waypoints");
    }

    @Test
    void buildRouteUrl_lastStopIsDestinationAndOthersAreWaypoints() {
        String url = service.buildRouteUrl(List.of("A 1", "B 2", "C 3"));

        assertThat(url).contains("destination=C+3");
        assertThat(url).contains("waypoints=A+1%7CB+2");
    }

    @Test
    void buildRouteUrl_limitsRouteToTenStops() {
        List<String> stops = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            stops.add("S" + i);
        }

        String url = service.buildRouteUrl(stops);

        assertThat(url).contains("destination=S10");
        assertThat(url).doesNotContain("S11");
    }
}