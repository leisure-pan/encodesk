package com.echodesk.mapper;

import com.echodesk.entity.TicketEventEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 变更记录数据访问。SQL 见 resources/mapper/TicketEventMapper.xml。 */
@Mapper
public interface TicketEventMapper {

    int insert(TicketEventEntity event);

    /** includeInternal=false 时在 SQL 层过滤掉 internal 记录，不靠上层裁剪。 */
    List<TicketEventEntity> findByTicketId(@Param("ticketId") long ticketId,
                                           @Param("includeInternal") boolean includeInternal,
                                           @Param("offset") int offset,
                                           @Param("size") int size);

    long countByTicketId(@Param("ticketId") long ticketId,
                         @Param("includeInternal") boolean includeInternal);

    List<TicketEventEntity> findAllByTicketId(@Param("ticketId") long ticketId,
                                              @Param("includeInternal") boolean includeInternal);
}
