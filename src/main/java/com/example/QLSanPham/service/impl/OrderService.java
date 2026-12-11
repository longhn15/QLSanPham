package com.example.QLSanPham.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.QLSanPham.dto.request.CreateOrderRequest;
import com.example.QLSanPham.dto.response.OrderResponse;
import com.example.QLSanPham.entity.Order;
import com.example.QLSanPham.entity.OrderDetail;
import com.example.QLSanPham.entity.OrderStatus;
import com.example.QLSanPham.entity.Product;
import com.example.QLSanPham.entity.User;
import com.example.QLSanPham.repository.CartItemRepository;
import com.example.QLSanPham.repository.OrderRepository;
import com.example.QLSanPham.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final CartItemRepository cartItemRepository;

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request, Long userId, String sessionId) {
        if (request.getCartItems() == null || request.getCartItems().isEmpty()) {
            throw new IllegalArgumentException("Giỏ hàng không được trống");
        }

        User user = null;
        if (userId != null) {
            user = userRepository.findById(userId)
                    .orElseThrow(() -> new IllegalArgumentException("Người dùng không tồn tại"));
        }

        java.util.LinkedHashSet<Long> cartItemIds = new java.util.LinkedHashSet<>();
        for (CreateOrderRequest.OrderItemRequest item : request.getCartItems()) {
            Long cartItemId = item.getCartItemId() != null ? item.getCartItemId() : item.getId();
            if (cartItemId == null) {
                throw new IllegalArgumentException("Sản phẩm trong giỏ hàng không hợp lệ");
            }
            if (!cartItemIds.add(cartItemId)) {
                throw new IllegalArgumentException("Danh sách sản phẩm được chọn bị trùng");
            }
        }

        java.util.List<com.example.QLSanPham.entity.CartItem> cartItems = userId != null
                ? cartItemRepository.findByIdInAndUserId(new java.util.ArrayList<>(cartItemIds), userId)
                : cartItemRepository.findByIdInAndSessionId(new java.util.ArrayList<>(cartItemIds), sessionId);

        if (cartItems.size() != cartItemIds.size()) {
            throw new IllegalArgumentException("Một hoặc nhiều sản phẩm không thuộc giỏ hàng hiện tại");
        }

        java.util.Set<Long> returnedIds = new java.util.HashSet<>();
        for (com.example.QLSanPham.entity.CartItem cartItem : cartItems) {
            if (cartItem.getId() == null || !cartItemIds.contains(cartItem.getId()) || !returnedIds.add(cartItem.getId())) {
                throw new IllegalArgumentException("Danh sách sản phẩm không hợp lệ");
            }
            if (userId != null) {
                if (cartItem.getUser() == null || !userId.equals(cartItem.getUser().getId())) {
                    throw new IllegalArgumentException("Một hoặc nhiều sản phẩm không thuộc giỏ hàng hiện tại");
                }
            } else if (sessionId == null
                    || cartItem.getUser() != null
                    || !sessionId.equals(cartItem.getSessionId())) {
                throw new IllegalArgumentException("Một hoặc nhiều sản phẩm không thuộc giỏ hàng hiện tại");
            }
        }

        if (returnedIds.size() != cartItemIds.size()) {
            throw new IllegalArgumentException("Một hoặc nhiều sản phẩm không thuộc giỏ hàng hiện tại");
        }

        BigDecimal subtotal = BigDecimal.ZERO.setScale(2);
        Order order = Order.builder()
                .user(user)
                .status(OrderStatus.PENDING)
                .paymentMethod(request.getPaymentMethod())
                .shippingAddress(request.getShippingAddress())
                .note(request.getNote())
                .orderDate(LocalDateTime.now())
                .build();

        for (com.example.QLSanPham.entity.CartItem cartItem : cartItems) {
            if (cartItem.getProduct() == null) {
                throw new IllegalArgumentException("Sản phẩm trong giỏ hàng không tồn tại");
            }
            Product product = cartItem.getProduct();
            if (!product.isActive()) {
                throw new IllegalArgumentException("Sản phẩm không còn được bán");
            }
            if (cartItem.getQuantity() == null || cartItem.getQuantity() <= 0) {
                throw new IllegalArgumentException("Số lượng sản phẩm không hợp lệ");
            }

            BigDecimal purchasePrice = cartItem.getPriceSnapshot() != null
                    ? cartItem.getPriceSnapshot()
                    : product.getPrice();
            if (purchasePrice == null) {
                throw new IllegalArgumentException("Giá sản phẩm không hợp lệ");
            }
            purchasePrice = purchasePrice.setScale(2, RoundingMode.HALF_UP);

            OrderDetail detail = OrderDetail.builder()
                    .product(product)
                    .quantity(cartItem.getQuantity())
                    .priceAtPurchase(purchasePrice)
                    .build();
            order.addDetail(detail);
            subtotal = subtotal.add(purchasePrice.multiply(BigDecimal.valueOf(cartItem.getQuantity()))).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal shippingFee = ("express".equals(request.getShippingMethod())
                ? new BigDecimal("60000")
                : new BigDecimal("30000")).setScale(2, RoundingMode.HALF_UP);
        order.setTotalAmount(subtotal.add(shippingFee).setScale(2, RoundingMode.HALF_UP));

        Order savedOrder = orderRepository.save(order);
        cartItemRepository.deleteAll(cartItems);

        return OrderResponse.from(savedOrder);
    }

    @Transactional(readOnly = true)
    public Page<Order> getUserOrders(Long userId, Pageable pageable) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable);
    }

    @Transactional(readOnly = true)
    public Order getOrderById(Long orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Đơn hàng không tồn tại"));
    }

    @Transactional
    public void cancelOrder(Long orderId, Long userId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Đơn hàng không tồn tại"));
        
        // Check if order belongs to user
        if (!order.getUser().getId().equals(userId)) {
            throw new IllegalArgumentException("Bạn không có quyền hủy đơn hàng này");
        }
        
        // Only allow cancellation if order is PENDING
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new IllegalArgumentException("Chỉ có thể hủy đơn hàng đang chờ xác nhận");
        }
        
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);
    }

    @Transactional(readOnly = true)
    public Page<Order> searchOrdersForAdmin(OrderStatus status, Boolean isFlashSale, String keyword, Pageable pageable) {
        String safeKeyword = (keyword != null && !keyword.isBlank()) ? keyword.trim() : null;
        return orderRepository.searchOrders(status, isFlashSale, safeKeyword, pageable);
    }

    @Transactional
    public void updateStatus(Long orderId, OrderStatus targetStatus) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Đơn hàng không tồn tại"));

        OrderStatus current = order.getStatus();

        if (targetStatus == OrderStatus.CANCELLED) {
            if (current == OrderStatus.DELIVERED) {
                throw new IllegalStateException("Không thể hủy đơn đã giao");
            }
            order.setStatus(OrderStatus.CANCELLED);
            orderRepository.save(order);
            return;
        }

        switch (targetStatus) {
            case CONFIRMED -> {
                if (current != OrderStatus.PENDING) {
                    throw new IllegalStateException("Chỉ đơn đang chờ xác nhận mới được duyệt");
                }
                order.setStatus(OrderStatus.CONFIRMED);
            }
            case SHIPPED -> {
                if (current != OrderStatus.CONFIRMED) {
                    throw new IllegalStateException("Chỉ đơn đã xác nhận mới được chuyển sang đang giao");
                }
                order.setStatus(OrderStatus.SHIPPED);
            }
            case DELIVERED -> {
                if (current != OrderStatus.SHIPPED) {
                    throw new IllegalStateException("Chỉ đơn đang giao mới đánh dấu đã giao");
                }
                order.setStatus(OrderStatus.DELIVERED);
            }
            default -> throw new IllegalArgumentException("Trạng thái không hợp lệ");
        }

        orderRepository.save(order);
    }

    @Transactional(readOnly = true)
    public Order getOrderWithDetails(Long orderId) {
        Order order = getOrderById(orderId);
        // Trigger lazy associations for view rendering
        order.getOrderDetails().forEach(detail -> {
            if (detail.getProduct() != null) {
                detail.getProduct().getName();
            }
            if (detail.getFlashSaleItem() != null && detail.getFlashSaleItem().getFlashSaleSession() != null) {
                detail.getFlashSaleItem().getFlashSaleSession().getName();
            }
        });
        return order;
    }

    @Transactional(readOnly = true)
    public long countPendingOrders() {
        return orderRepository.countByStatus(OrderStatus.PENDING);
    }

}
