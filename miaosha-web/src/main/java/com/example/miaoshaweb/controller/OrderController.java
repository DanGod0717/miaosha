package com.example.miaoshaweb.controller;

import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.tool.ApiResponse;
import com.example.miaoshaservice.service.OrderService;
import com.example.miaoshaservice.service.UserService;
import com.example.miaoshaweb.dto.CreateOrderRequest;
import com.example.miaoshaweb.dto.OrderStatusView;
import com.example.miaoshaweb.dto.RecentOrderView;
import com.google.common.util.concurrent.RateLimiter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/seckill")
public class OrderController {
    private final OrderService orderService;
    private final UserService userService;
    private final StringRedisTemplate redisTemplate;
    private final RateLimiter orderLimiter = RateLimiter.create(100.0);
    private final RateLimiter queryLimiter = RateLimiter.create(200.0);

    public OrderController(OrderService orderService,
                           UserService userService,
                           StringRedisTemplate redisTemplate) {
        this.orderService = orderService;
        this.userService = userService;
        this.redisTemplate = redisTemplate;
    }

    @PostMapping("/tokens")
    public ApiResponse<String> createToken(@RequestParam Integer sid,
                                           @RequestParam Integer userId) throws Exception {
        return ApiResponse.ok(userService.getVerifyHash(sid, userId));
    }

    @PostMapping("/orders")
    public ApiResponse<String> createOrder(@RequestBody CreateOrderRequest request) throws Exception {
        validate(request);
        if (!orderLimiter.tryAcquire()) {
            throw new IllegalStateException("请求过于频繁，请稍后重试");
        }
        userService.addUserCount(request.getUserId());
        if (userService.getUserIsBanned(request.getUserId())) {
            throw new IllegalStateException("该用户请求次数已超过限制");
        }
        long requestId = orderService.createOrderByRedisMg(
                request.getSid(), request.getNum(), request.getUserId(), request.getVerifyHash());
        return ApiResponse.ok(String.valueOf(requestId));
    }

    @GetMapping("/orders/recent")
    public ApiResponse<List<RecentOrderView>> getRecentOrders(
            @RequestParam(defaultValue = "30") int limit) {
        List<RecentOrderView> orders = orderService.selectRecentOrders(limit).stream()
                .map(RecentOrderView::new)
                .collect(Collectors.toList());
        return ApiResponse.ok(orders);
    }

    @GetMapping("/orders/{requestId}")
    public ApiResponse<OrderStatusView> getOrderStatus(@PathVariable Long requestId,
                                                       @RequestParam Integer userId) {
        if (!queryLimiter.tryAcquire()) {
            throw new IllegalStateException("查询过于频繁，请稍后重试");
        }
        try {
            StockOrder order = orderService.selectOrder(requestId, userId);
            return ApiResponse.ok(new OrderStatusView("SUCCESS", String.valueOf(requestId), order));
        } catch (RuntimeException exception) {
            String status = redisTemplate.opsForValue().get("order:status:" + requestId);
            if (status == null) {
                throw new IllegalArgumentException("订单不存在或状态已过期");
            }
            return ApiResponse.ok(new OrderStatusView(status, String.valueOf(requestId), null));
        }
    }

    private void validate(CreateOrderRequest request) {
        if (request.getSid() == null || request.getUserId() == null) {
            throw new IllegalArgumentException("商品和用户不能为空");
        }
        if (request.getNum() == null || request.getNum() <= 0) {
            throw new IllegalArgumentException("购买数量必须大于 0");
        }
        if (request.getVerifyHash() == null || request.getVerifyHash().isEmpty()) {
            throw new IllegalArgumentException("请先获取抢购凭证");
        }
    }
}
