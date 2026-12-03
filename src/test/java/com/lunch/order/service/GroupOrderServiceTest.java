package com.lunch.order.service;

import com.lunch.auth.repository.UserRepository;
import com.lunch.delivery.service.PaymentService;
import com.lunch.menu.model.Allergen;
import com.lunch.menu.model.Dish;
import com.lunch.menu.repository.AllergenRepository;
import com.lunch.menu.repository.DishRepository;
import com.lunch.notification.service.NotificationService;
import com.lunch.order.model.GroupOrder;
import com.lunch.order.model.GroupOrderStatus;
import com.lunch.order.model.Order;
import com.lunch.order.model.OrderItem;
import com.lunch.order.model.OrderStatus;
import com.lunch.order.model.ParticipantItemForm;
import com.lunch.order.repository.GroupOrderRepository;
import com.lunch.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupOrderServiceTest {

    private static final String CODE = "ABC123";

    @Mock
    private GroupOrderRepository groupOrderRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private DishRepository dishRepository;
    @Mock
    private AllergenRepository allergenRepository;
    @Mock
    private PaymentService paymentService;
    @Mock
    private NotificationService notificationService;

    private GroupOrderService service;
    private GroupOrder group;
    private Order order;
    private Dish borscht;
    private Dish broth;
    private Allergen lactose;

    @BeforeEach
    void setUp() {
        service = new GroupOrderService(groupOrderRepository, orderRepository, userRepository,
                dishRepository, allergenRepository, new PriceCalculationService(),
                paymentService, notificationService);

        group = new GroupOrder();
        ReflectionTestUtils.setField(group, "id", 1L);
        group.setRoomCode(CODE);
        group.setStatus(GroupOrderStatus.OPEN);

        order = new Order();
        ReflectionTestUtils.setField(order, "id", 10L);
        order.setStatus(OrderStatus.COLLECTING);

        lactose = new Allergen();
        ReflectionTestUtils.setField(lactose, "id", 5L);
        lactose.setName("Лактоза");

        borscht = dish(1, "Борщ", 100, lactose);
        broth = dish(2, "Бульйон", 50);

        lenient().when(groupOrderRepository.findByRoomCode(CODE)).thenReturn(Optional.of(group));
        lenient().when(orderRepository.findByGroupOrderId(1L)).thenReturn(Optional.of(order));
        lenient().when(dishRepository.findById(1L)).thenReturn(Optional.of(borscht));
        lenient().when(dishRepository.findById(2L)).thenReturn(Optional.of(broth));
    }

    // ---------- допоміжні методи ----------

    private Dish dish(long id, String name, double price, Allergen... allergens) {
        Dish d = new Dish();
        ReflectionTestUtils.setField(d, "id", id);
        d.setName(name);
        d.setPrice(price);
        d.setAllergens(new HashSet<>(List.of(allergens)));
        return d;
    }

    private ParticipantItemForm form(String name, long dishId, int quantity, String wishes) {
        ParticipantItemForm form = new ParticipantItemForm();
        form.setParticipantName(name);
        form.setDishId(dishId);
        form.setQuantity(quantity);
        form.setWishes(wishes);
        return form;
    }

    private OrderItem existingItem(long id, Dish dish, int quantity, String participant, String wishes) {
        OrderItem item = new OrderItem();
        ReflectionTestUtils.setField(item, "id", id);
        item.setOrder(order);
        item.setDish(dish);
        item.setQuantity(quantity);
        item.setUnitPrice(dish.getPrice());
        item.setParticipantName(participant);
        item.setParticipantWishes(wishes);
        order.getItems().add(item);
        return item;
    }

    // ---------- додавання ----------

    @Test
    void addItem_createsItemWithParticipantDataAndRecalculatesTotal() {
        service.addItem(CODE, form("  Олена ", 1, 2, "  без сметани "));

        assertThat(order.getItems()).hasSize(1);
        OrderItem item = order.getItems().get(0);
        assertThat(item.getParticipantName()).isEqualTo("Олена");
        assertThat(item.getParticipantWishes()).isEqualTo("без сметани");
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(item.getUnitPrice()).isEqualTo(100.0);
        assertThat(order.getSubtotal()).isEqualTo(200.0);
        assertThat(order.getTotal()).isEqualTo(200.0);
        verify(orderRepository).save(order);
    }

    @Test
    void addItem_mergesSameDishWithSameWishesOfSameParticipant() {
        service.addItem(CODE, form("Олена", 1, 1, "без сметани"));
        service.addItem(CODE, form(" олена ", 1, 2, "без сметани"));

        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().get(0).getQuantity()).isEqualTo(3);
    }

    @Test
    void addItem_keepsSeparateRowsForDifferentWishes() {
        service.addItem(CODE, form("Олена", 1, 1, null));
        service.addItem(CODE, form("Олена", 1, 1, "без сметани"));

        assertThat(order.getItems()).hasSize(2);
    }

    @Test
    void addItem_doesNotMergeItemsOfDifferentParticipants() {
        service.addItem(CODE, form("Олена", 1, 1, null));
        service.addItem(CODE, form("Андрій", 1, 1, null));

        assertThat(order.getItems()).hasSize(2);
    }

    @Test
    void addItem_capsQuantityAtTwenty() {
        service.addItem(CODE, form("Олена", 1, 15, null));
        service.addItem(CODE, form("Олена", 1, 10, null));

        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().get(0).getQuantity()).isEqualTo(20);
    }

    @Test
    void addItem_returnsAllergenConflictsOfParticipant() {
        ParticipantItemForm form = form("Олена", 1, 1, null);
        form.setAllergenIds(List.of(5L));
        when(allergenRepository.findAllById(List.of(5L))).thenReturn(List.of(lactose));

        List<String> conflicts = service.addItem(CODE, form);

        assertThat(conflicts).containsExactly("Лактоза");
        assertThat(order.getItems().get(0).getParticipantAllergens()).isEqualTo("Лактоза");
    }

    @Test
    void addItem_returnsNoConflictsWhenDishHasNoParticipantAllergens() {
        ParticipantItemForm form = form("Олена", 2, 1, null);
        form.setAllergenIds(List.of(5L));
        when(allergenRepository.findAllById(List.of(5L))).thenReturn(List.of(lactose));

        assertThat(service.addItem(CODE, form)).isEmpty();
    }

    @Test
    void addItem_appliesGroupDiscountFromFivePortions() {
        service.addItem(CODE, form("Олена", 1, 5, null));

        assertThat(order.getSubtotal()).isEqualTo(500.0);
        assertThat(order.getDiscount()).isEqualTo(25.0);
        assertThat(order.getTotal()).isEqualTo(475.0);
    }

    @Test
    void addItem_isRejectedWhenRoomIsClosed() {
        group.setStatus(GroupOrderStatus.CLOSED);

        assertThatThrownBy(() -> service.addItem(CODE, form("Олена", 1, 1, null)))
                .isInstanceOf(RoomClosedException.class);

        verify(orderRepository, never()).save(any());
    }

    @Test
    void addItem_rejectsUnavailableDish() {
        borscht.setAvailable(false);

        assertThatThrownBy(() -> service.addItem(CODE, form("Олена", 1, 1, null)))
                .isInstanceOf(DishUnavailableException.class);

        assertThat(order.getItems()).isEmpty();
    }

    // ---------- зміна й видалення ----------

    @Test
    void updateItem_changesQuantityAndWishesOfOwnItem() {
        OrderItem item = existingItem(100, borscht, 1, "Олена", null);

        service.updateItem(CODE, 100L, "олена", 3, "  без цибулі ");

        assertThat(item.getQuantity()).isEqualTo(3);
        assertThat(item.getParticipantWishes()).isEqualTo("без цибулі");
        assertThat(order.getSubtotal()).isEqualTo(300.0);
    }

    @Test
    void updateItem_withZeroQuantityRemovesItem() {
        existingItem(100, borscht, 2, "Олена", null);

        service.updateItem(CODE, 100L, "Олена", 0, null);

        assertThat(order.getItems()).isEmpty();
        assertThat(order.getTotal()).isZero();
    }

    @Test
    void updateItem_ignoresItemOfAnotherParticipant() {
        OrderItem item = existingItem(100, borscht, 1, "Андрій", null);

        service.updateItem(CODE, 100L, "Олена", 5, "щось");

        assertThat(item.getQuantity()).isEqualTo(1);
        assertThat(item.getParticipantWishes()).isNull();
        verify(orderRepository, never()).save(any());
    }

    @Test
    void updateItem_isRejectedWhenRoomIsClosed() {
        existingItem(100, borscht, 1, "Олена", null);
        group.setStatus(GroupOrderStatus.CLOSED);

        assertThatThrownBy(() -> service.updateItem(CODE, 100L, "Олена", 2, null))
                .isInstanceOf(RoomClosedException.class);
    }

    @Test
    void removeItem_removesOnlyOwnItem() {
        existingItem(100, borscht, 1, "Олена", null);
        existingItem(101, broth, 1, "Андрій", null);

        service.removeItem(CODE, 101L, "Олена");
        assertThat(order.getItems()).hasSize(2);

        service.removeItem(CODE, 100L, "Олена");
        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().get(0).getParticipantName()).isEqualTo("Андрій");
    }
}