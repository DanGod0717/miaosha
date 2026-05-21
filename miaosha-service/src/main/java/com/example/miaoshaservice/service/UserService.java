package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.User;

public interface UserService {
    User getUserById(Integer id);
    String getVerifyHash(Integer sid, Integer userId) throws Exception;

    boolean parseHash(int sid, int userId, String verifyHash);
    String generateHash(Integer sid, Integer userId);

    int addUserCount(Integer userId);

    boolean getUserIsBanned(Integer userId);
}
