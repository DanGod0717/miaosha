package com.example.miaoshadao.mapper;


import com.example.miaoshadao.dao.User;

public interface UserMapper {
    User selectByPrimaryKey(Integer id);
}
