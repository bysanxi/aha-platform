package com.kitaha.framework.id.contract;

public interface ISnowWorker {
    long nextId() throws IdGeneratorException;
}
