package com.example.miaoshadao.mapper;

import com.example.miaoshadao.dao.Stock;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface StockMapper {

    int deleteByPrimaryKey(Integer id);

    int insert(Stock record);

    int insertSelective(Stock record);

    Stock selectByPrimaryKey(Integer id);

    Stock selectByPrimaryKeyForUpdate(Integer id);

    int updateByPrimaryKeySelective(Stock record);

    int updateByPrimaryKey(Stock record);

    int updateByOptimistic(@Param("id") Integer id,
                           @Param("sale") Integer sale,
                           @Param("num") Integer num);

    int updateByPessimistic(@Param("id") Integer id,
                            @Param("sale") Integer sale,
                            @Param("num") Integer num);

    List<Stock> selectAll();
    // 乐观锁改变库存
    int updateSaleWithLimit(@Param("id") Integer id,
                            @Param("num") Integer num,
                            @Param("version") Integer version);
}