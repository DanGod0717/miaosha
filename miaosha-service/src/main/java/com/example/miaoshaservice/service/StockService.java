package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;

import java.util.List;

public interface StockService {
    public Stock getStockById(int sid);
    public Stock getStockByIdPes(int sid);
    public int updateStock(Stock stock);

    int updateStockByOptimistic(Stock stock, int num);

    int updateStockByPessimistic(Stock stock, int num);


    int preDeductStock(int sid, int num);

    int updateStockCount(int sid,int count,int opt);

    List<Stock> getListStock();
}
