package com.wallet.goldpay.repository;

import com.wallet.goldpay.entity.UserInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;

@Repository
public interface UserRepository extends JpaRepository<UserInfo, String> {
    
    // Custom SQL query to find user by username
    @Query(value = "SELECT * FROM USER_INFO WHERE USER_NAME = :username", nativeQuery = true)
    List<UserInfo> findByUsernameCustom(@Param("username") String username);
    
    // Custom SQL query to find user by username and password
    @Query(value = "SELECT * FROM USER_INFO WHERE USER_NAME = :username AND PASSWORD = :password", nativeQuery = true)
    List<UserInfo> findByUsernameAndPasswordCustom(@Param("username") String username, @Param("password") String password);
    // sqlLogger.logResult(users.size() + " line" + (users.size() != 1 ? "s" : "") + " selected");
    
    // Custom SQL query to delete user
    @Modifying
    @Transactional
    @Query(value = "DELETE FROM USER_INFO WHERE USER_NAME = :username", nativeQuery = true)
    int deleteByUsername(@Param("username") String username);

    @Query(value = "SELECT * FROM USER_INFO WHERE USER_ID = :userId", nativeQuery = true)
    List<UserInfo> findByUserIdCustom(@Param("userId") String userId);

    @Modifying
    @Transactional
    @Query(value = "UPDATE USER_INFO SET BALANCE = :balance WHERE USER_ID = :userId", nativeQuery = true)
    int updateBalance(@Param("userId") String userId, @Param("balance") BigDecimal balance);
}