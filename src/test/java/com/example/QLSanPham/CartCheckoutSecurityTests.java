package com.example.QLSanPham;

import com.example.QLSanPham.dto.request.CreateOrderRequest;
import com.example.QLSanPham.entity.CartItem;
import com.example.QLSanPham.entity.Category;
import com.example.QLSanPham.entity.Product;
import com.example.QLSanPham.entity.User;
import com.example.QLSanPham.repository.CartItemRepository;
import com.example.QLSanPham.repository.OrderRepository;
import com.example.QLSanPham.repository.UserRepository;
import com.example.QLSanPham.service.impl.CartServiceImpl;
import com.example.QLSanPham.service.impl.OrderService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CartCheckoutSecurityTests {

    @Test
    void selectedCartRejectsPartialOwnership() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        CartItem owned = cartItem(10L, user(1L), null, product(true, new BigDecimal("100.00")), 2);

        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of(owned));

        CartServiceImpl service = new CartServiceImpl(cartRepository, mock(com.example.QLSanPham.repository.ProductRepository.class), mock(UserRepository.class));

        assertThrows(IllegalArgumentException.class,
                () -> service.getSelectedCartItems(1L, "guest-session", List.of(10L, 11L)));
    }

    @Test
    void guestSelectedCartRejectsDifferentSession() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        when(cartRepository.findByIdInAndSessionId(anyList(), org.mockito.ArgumentMatchers.eq("session-A")))
                .thenReturn(List.of());

        CartServiceImpl service = new CartServiceImpl(cartRepository, mock(com.example.QLSanPham.repository.ProductRepository.class), mock(UserRepository.class));

        assertThrows(IllegalArgumentException.class,
                () -> service.getSelectedCartItems(null, "session-A", List.of(99L)));
    }

    @Test
    void checkoutUsesDatabaseCartQuantityAndSnapshotPrice() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        User user = user(1L);
        CartItem cartItem = cartItem(10L, user, null,
                product(true, new BigDecimal("120.00")), 3);
        cartItem.setPriceSnapshot(new BigDecimal("90.00"));

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of(cartItem));
        when(orderRepository.save(any())).thenAnswer(invocation -> {
            com.example.QLSanPham.entity.Order order = invocation.getArgument(0);
            order.setId(500L);
            return order;
        });

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Test")
                .phone("0900000000")
                .shippingAddress("Test address")
                .paymentMethod("cod")
                .shippingMethod("standard")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        var response = service.createOrder(request, 1L, "session-A");

        ArgumentCaptor<com.example.QLSanPham.entity.Order> orderCaptor = ArgumentCaptor.forClass(com.example.QLSanPham.entity.Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        com.example.QLSanPham.entity.Order savedOrder = orderCaptor.getValue();

        assertEquals(new BigDecimal("30270.00"), savedOrder.getTotalAmount());
        assertEquals(1, savedOrder.getOrderDetails().size());
        assertEquals(3, savedOrder.getOrderDetails().get(0).getQuantity());
        assertEquals(new BigDecimal("90.00"), savedOrder.getOrderDetails().get(0).getPriceAtPurchase());

        verify(cartRepository).deleteAll(List.of(cartItem));
        assertEquals(500L, response.getOrderId());
    }

    @Test
    void checkoutRejectsCartItemOwnedByAnotherIdentity() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of());

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Test")
                .phone("0900000000")
                .shippingAddress("Test address")
                .paymentMethod("cod")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        assertThrows(IllegalArgumentException.class, () -> service.createOrder(request, 1L, "session-A"));
        verify(orderRepository, never()).save(any());
        verify(cartRepository, never()).deleteAll(anyList());
    }

    @Test
    void checkoutRejectsInactiveProductAndDoesNotDeleteCart() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        User user = user(1L);
        CartItem cartItem = cartItem(10L, user, null,
                product(false, new BigDecimal("120.00")), 1);
        cartItem.setPriceSnapshot(new BigDecimal("120.00"));

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of(cartItem));

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Test")
                .phone("0900000000")
                .shippingAddress("Test address")
                .paymentMethod("cod")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        assertThrows(IllegalArgumentException.class, () -> service.createOrder(request, 1L, "session-A"));
        verify(orderRepository, never()).save(any());
        verify(cartRepository, never()).deleteAll(anyList());
    }

    @Test
    void checkoutFailureDoesNotDeleteCartItems() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        User user = user(1L);
        CartItem cartItem = cartItem(10L, user, null,
                product(true, new BigDecimal("120.00")), 1);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of(cartItem));
        when(orderRepository.save(any())).thenThrow(new RuntimeException("simulate failure"));

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Test")
                .phone("0900000000")
                .shippingAddress("Test address")
                .paymentMethod("cod")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        assertThrows(RuntimeException.class, () -> service.createOrder(request, 1L, "session-A"));
        verify(cartRepository, never()).deleteAll(anyList());
    }

    @Test
    void updateRejectsCartItemOwnedByAnotherUser() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        CartItem foreign = cartItem(10L, user(2L), null, product(true, new BigDecimal("100.00")), 1);
        when(cartRepository.findById(10L)).thenReturn(Optional.of(foreign));

        CartServiceImpl service = new CartServiceImpl(cartRepository,
                mock(com.example.QLSanPham.repository.ProductRepository.class), mock(UserRepository.class));

        com.example.QLSanPham.dto.request.UpdateCartItemRequest request =
                com.example.QLSanPham.dto.request.UpdateCartItemRequest.builder()
                        .cartItemId(10L)
                        .quantity(2)
                        .build();

        assertThrows(IllegalStateException.class,
                () -> service.updateCartItem(request, 1L, "session-A"));
        verify(cartRepository, never()).save(any());
    }

    @Test
    void removeRejectsGuestCartItemFromDifferentSession() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        CartItem foreign = cartItem(10L, null, "session-B", product(true, new BigDecimal("100.00")), 1);
        when(cartRepository.findById(10L)).thenReturn(Optional.of(foreign));

        CartServiceImpl service = new CartServiceImpl(cartRepository,
                mock(com.example.QLSanPham.repository.ProductRepository.class), mock(UserRepository.class));

        assertThrows(IllegalStateException.class,
                () -> service.removeCartItem(10L, null, "session-A"));
        verify(cartRepository, never()).delete(any());
    }

    @Test
    void selectedCartRejectsDuplicateIdsBeforeRepositoryLookup() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        CartServiceImpl service = new CartServiceImpl(cartRepository,
                mock(com.example.QLSanPham.repository.ProductRepository.class), mock(UserRepository.class));

        assertThrows(IllegalArgumentException.class,
                () -> service.getSelectedCartItems(1L, "session-A", List.of(10L, 10L)));
        verify(cartRepository, never()).findByIdInAndUserId(anyList(), any());
    }

    @Test
    void guestCheckoutUsesGuestOwnedCartItemAndDeletesOnlySelectedItems() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        CartItem selected = cartItem(10L, null, "session-A",
                product(true, new BigDecimal("80.00")), 2);
        selected.setPriceSnapshot(new BigDecimal("75.00"));

        when(cartRepository.findByIdInAndSessionId(anyList(), org.mockito.ArgumentMatchers.eq("session-A")))
                .thenReturn(List.of(selected));
        when(orderRepository.save(any())).thenAnswer(invocation -> {
            com.example.QLSanPham.entity.Order order = invocation.getArgument(0);
            order.setId(501L);
            return order;
        });

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Guest")
                .phone("0900000000")
                .shippingAddress("Guest address")
                .paymentMethod("cod")
                .shippingMethod("standard")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        var response = service.createOrder(request, null, "session-A");

        ArgumentCaptor<com.example.QLSanPham.entity.Order> orderCaptor = ArgumentCaptor.forClass(com.example.QLSanPham.entity.Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        assertEquals(new BigDecimal("30150.00"), orderCaptor.getValue().getTotalAmount());
        assertEquals(new BigDecimal("75.00"), orderCaptor.getValue().getOrderDetails().get(0).getPriceAtPurchase());
        verify(cartRepository).deleteAll(List.of(selected));
        assertEquals(501L, response.getOrderId());
    }

    @Test
    void checkoutRejectsCartItemWithMissingProduct() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        CartItem cartItem = cartItem(10L, user(1L), null, product(true, new BigDecimal("100.00")), 1);
        cartItem.setProduct(null);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L)));
        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of(cartItem));

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Test")
                .phone("0900000000")
                .shippingAddress("Test address")
                .paymentMethod("cod")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        assertThrows(IllegalArgumentException.class, () -> service.createOrder(request, 1L, "session-A"));
        verify(orderRepository, never()).save(any());
        verify(cartRepository, never()).deleteAll(anyList());
    }

    @Test
    void checkoutRejectsZeroQuantityWithoutDeletingCart() {
        CartItemRepository cartRepository = mock(CartItemRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        UserRepository userRepository = mock(UserRepository.class);

        CartItem cartItem = cartItem(10L, user(1L), null, product(true, new BigDecimal("100.00")), 0);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L)));
        when(cartRepository.findByIdInAndUserId(anyList(), org.mockito.ArgumentMatchers.eq(1L)))
                .thenReturn(List.of(cartItem));

        OrderService service = new OrderService(orderRepository, userRepository, cartRepository);
        CreateOrderRequest request = CreateOrderRequest.builder()
                .fullName("Test")
                .phone("0900000000")
                .shippingAddress("Test address")
                .paymentMethod("cod")
                .cartItems(List.of(CreateOrderRequest.OrderItemRequest.builder().cartItemId(10L).build()))
                .build();

        assertThrows(IllegalArgumentException.class, () -> service.createOrder(request, 1L, "session-A"));
        verify(orderRepository, never()).save(any());
        verify(cartRepository, never()).deleteAll(anyList());
    }

    private static User user(Long id) {
        return User.builder().id(id).username("user" + id).role("USER").isActive(true).build();
    }

    private static Product product(boolean active, BigDecimal price) {
        return Product.builder()
                .id(20L)
                .name("Product")
                .price(price)
                .stockQuantity(100)
                .isActive(active)
                .category(Category.builder().name("Category").build())
                .build();
    }

    private static CartItem cartItem(Long id, User user, String sessionId, Product product, int quantity) {
        return CartItem.builder()
                .id(id)
                .user(user)
                .sessionId(sessionId)
                .product(product)
                .quantity(quantity)
                .priceSnapshot(product.getPrice())
                .build();
    }
}
