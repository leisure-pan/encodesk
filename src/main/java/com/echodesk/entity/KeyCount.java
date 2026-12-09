package com.echodesk.entity;

/** 分组计数的通用行：key_value 为分组键（状态码/分类码），total 为条数。 */
public class KeyCount {

    private String keyValue;
    private long total;

    public String getKeyValue() {
        return keyValue;
    }

    public void setKeyValue(String keyValue) {
        this.keyValue = keyValue;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }
}
