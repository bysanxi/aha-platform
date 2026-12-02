package com.kitaha.framework.id.contract;

public interface IIdGenerator {
    long newLong() throws IdGeneratorException;
}
