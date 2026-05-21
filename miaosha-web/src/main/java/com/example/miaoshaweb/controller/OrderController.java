package com.example.miaoshaweb.controller;

import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.tool.ApiResponse;
import com.example.miaoshaservice.service.OrderService;
import com.example.miaoshaservice.service.UserService;
import com.google.common.util.concurrent.RateLimiter;
import org.checkerframework.checker.units.qual.A;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
public class OrderController {
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderController.class);
    @Autowired
    private OrderService orderService;
    @Autowired
    private UserService userService;


    private RateLimiter rateLimiter = RateLimiter.create(100.0); // 每秒允许10个请求

    private RateLimiter orderStatusLimiter = RateLimiter.create(100.0); // 每秒允许10个请求
    @Autowired
    private RedisTemplate<Object, Object> redisTemplate;

    // 没有乐观锁
//    @RequestMapping("/createWrongOrder/{sid}")
//
//    public ApiResponse<Integer> createWrongOrder(@PathVariable int sid){
//
//        LOGGER.info("购买物品编号sid=[{}]",sid);
//        int id = 0;
//        try{
//            id = orderService.createWrongOrder(sid);
//            LOGGER.info("创建订单id: [{}]", id);
//        }catch (Exception e){
//            LOGGER.error("创建订单失败", e);
//        }
//        return ApiResponse.ok(id);
//    }
    //乐观锁
    @RequestMapping("/createOptimisticOrder/{sid}")
    @ResponseBody
    public ApiResponse<?> createOptimisticOrder(@PathVariable int sid,
                                        @RequestParam("num") int num){
        //阻塞式获取令牌
        LOGGER.info("阻塞式获取令牌");
        rateLimiter.acquire();


        LOGGER.info("乐观锁：购买物品编号sid=[{}],购买数量 num=[{}]",sid,num);
        int id = 0;
        try{
            id = orderService.createOptimisticOrder(sid,num);
            LOGGER.info("乐观锁：创建订单id: [{}]", id);
        }catch (Exception e){
            LOGGER.error("创建订单失败", e);
        }
        return ApiResponse.ok(id);
    }
    //悲观锁
    @RequestMapping("/createPessimisticOrder/{sid}")
    public ApiResponse<?> createPessimisticOrder(@PathVariable int sid,
                                                @RequestParam("num") int num){
        //阻塞式获取令牌
        LOGGER.info("阻塞式获取令牌");
        rateLimiter.acquire();

        LOGGER.info("悲观锁：购买物品编号sid=[{}],购买数量 num=[{}]",sid,num);
        int id = 0;
        try{
            id = orderService.createPessimisticOrder(sid,num);
            LOGGER.info("悲观锁：创建订单id: [{}]", id);
        }catch (Exception e){
            LOGGER.error("创建订单失败", e);
        }
        return ApiResponse.ok(id);
    }
    // redis + kafka + 消息队列 + 预扣库存 + 异步下单 + 乐观锁 + salt加盐
    @RequestMapping("/redisMg/{sid}")
    @ResponseBody
    public ApiResponse<?> createOrderByRedisMg(@PathVariable Integer sid,
                                               @RequestParam(value = "num") Integer num,
                                               @RequestParam(value = "userId") Integer userId,
                                               @RequestParam(value = "verifyHash") String verifyHash) {
        //阻塞式获取令牌
        LOGGER.info("阻塞式获取令牌");
        rateLimiter.acquire();

        LOGGER.info("预扣库存+消息队列：购买物品编号sid=[{}],购买数量 num=[{}]", sid, num);
        long id = 0;
        try {
            int count = userService.addUserCount(userId);
            LOGGER.info("用户截至该次的访问次数为: [{}]", count);
            boolean isBanned = userService.getUserIsBanned(userId);
            if (isBanned) {
                LOGGER.error("购买失败，超过频率限制");
                return ApiResponse.error(400,"购买失败，超过频率限制");
            }
            id = orderService.createOrderByRedisMg(sid, num,userId,verifyHash);
            LOGGER.info("预扣库存+消息队列：创建订单id: [{}]", id);
            return ApiResponse.ok(id);
        } catch (Exception e) {
            LOGGER.error("创建订单失败", e);
            return ApiResponse.error(400,"hash值与Redis中不符合");
        }

    }
    // 请求接口 先获取salt，才可以进入秒杀
    @GetMapping("/getVerifyHash")
    @ResponseBody
    public String getVerifyHash(@RequestParam(value = "sid") Integer sid,
                                @RequestParam(value = "userId") Integer userId) {
        String hash;
        try {
            hash = userService.getVerifyHash(sid, userId);
        } catch (Exception e) {
            LOGGER.error("获取验证hash失败，原因：[{}]", e.getMessage());
            return "获取验证hash失败";
        }
        return String.format("请求抢购验证hash值为：%s", hash);
    }
    // 结果查询接口
    @GetMapping("/getOrderStatus/{sid}")
    @ResponseBody
    public ApiResponse<?> getOrderStatus(@PathVariable Integer sid,
                                                @RequestParam(value = "reqId") Long reqId,
                                               @RequestParam(value = "userId") Integer userId){
        LOGGER.info("用户 {} 查询订单 {} 状态",userId,sid);
        orderStatusLimiter.acquire();
        try{
            StockOrder order = orderService.selectOrder(reqId,userId);
            LOGGER.info("查询成功订单信息=[{}]",order);
            return ApiResponse.ok(order);
        }catch (Exception e){
            LOGGER.error("订单未创建成功，查询目前状态", e);
            String status = redisTemplate.opsForValue().get("order:status:" + reqId).toString();
            return ApiResponse.error(400,status);
        }
    }


}
