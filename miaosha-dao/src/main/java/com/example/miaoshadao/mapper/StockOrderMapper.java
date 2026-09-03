package com.example.miaoshadao.mapper;

import com.example.miaoshadao.dao.StockOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface StockOrderMapper {
    int deleteByPrimaryKey(Long id);

    int insert(StockOrder record);

    int insertSelective(StockOrder record);

    StockOrder selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(StockOrder record);

    int updateByPrimaryKey(StockOrder record);
    int countByReqId(Long reqId);

    List<StockOrder> selectRecent(@Param("limit") int limit);
}
