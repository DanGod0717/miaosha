package com.example.miaoshaweb.controller;


import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.tool.ApiResponse;
import com.example.miaoshaservice.service.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.io.Serializable;

@Controller("/stock")
public class StockController {

    private static final Logger LOGGER = LoggerFactory.getLogger(StockController.class);
    @Autowired
    private StockService stockService;

    @PostMapping("/updateStockCount")
    @ResponseBody
    @Transactional
    public ApiResponse<?> updateStockCount( @RequestParam int sid,
                                    @RequestParam int count,
                                    @RequestParam int opt) {
        LOGGER.info("更新库存");
        try{
            int newCount = stockService.updateStockCount(sid,count,opt);
            LOGGER.info("更新商品后的库存={}",newCount);
            return ApiResponse.ok(newCount);
        }catch (Exception e){
            LOGGER.error("更新商品信息失败", e);

            return ApiResponse.error(400, "更新商品信息失败");
        }

    }
}
