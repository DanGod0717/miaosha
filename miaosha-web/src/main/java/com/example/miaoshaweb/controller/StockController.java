package com.example.miaoshaweb.controller;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.tool.ApiResponse;
import com.example.miaoshaservice.service.StockService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/stocks")
public class StockController {
    private final StockService stockService;

    public StockController(StockService stockService) {
        this.stockService = stockService;
    }

    @GetMapping
    public ApiResponse<List<Stock>> list() {
        return ApiResponse.ok(stockService.getListStock());
    }

    @GetMapping("/{sid}")
    public ApiResponse<Stock> detail(@PathVariable int sid) {
        Stock stock = stockService.getStockById(sid);
        if (stock == null) {
            throw new IllegalArgumentException("商品不存在");
        }
        return ApiResponse.ok(stock);
    }

    @PostMapping("/{sid}/inventory")
    public ApiResponse<Integer> updateInventory(@PathVariable int sid,
                                                @RequestParam int count,
                                                @RequestParam int operation) {
        if (count <= 0) {
            throw new IllegalArgumentException("调整数量必须大于 0");
        }
        return ApiResponse.ok(stockService.updateStockCount(sid, count, operation));
    }
}
