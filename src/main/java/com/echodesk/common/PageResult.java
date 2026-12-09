package com.echodesk.common;

import java.util.List;

/** 页码分页结果，字段命名遵循接口文档 2.5。 */
public record PageResult<T>(List<T> items, int page, int pageSize, long total, boolean hasNext) {

    public static <T> PageResult<T> of(List<T> items, int page, int pageSize, long total) {
        boolean hasNext = (long) page * pageSize < total;
        return new PageResult<>(items, page, pageSize, total, hasNext);
    }
}
