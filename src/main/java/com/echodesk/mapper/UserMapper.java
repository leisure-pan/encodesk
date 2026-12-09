package com.echodesk.mapper;

import com.echodesk.entity.UserEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 使用者查询。SQL 见 resources/mapper/UserMapper.xml。 */
@Mapper
public interface UserMapper {

    UserEntity findById(@Param("userId") String userId);

    List<UserEntity> findByRoles(@Param("roles") List<String> roles);

    List<UserEntity> findByIds(@Param("ids") List<String> ids);

    long countAll();
}
