package com.kitaha.framework.id;

import com.kitaha.framework.id.contract.IdGeneratorOptions;
import com.kitaha.framework.id.idgen.DefaultIdGenerator;

/** 业务手工发号与 MyBatis-Plus 主键分配共用的生成器。 */
public class IdGenerator extends DefaultIdGenerator {

    public IdGenerator(IdGeneratorOptions options) {
        super(options);
    }

    public long next() {
        return newLong();
    }
}
