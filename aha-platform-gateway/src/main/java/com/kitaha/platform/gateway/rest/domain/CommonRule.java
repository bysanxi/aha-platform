package com.kitaha.platform.gateway.rest.domain;

import java.time.Instant;

public interface CommonRule {
    String getId();
    String getMethod();
    String getPath();
    Boolean getStatus();
    Instant getStartTime();
    Instant getEndTime();
    Instant getCreateTime();
    void setId(String id);
    void setCreateTime(Instant time);
    void setVisits(Long visits);
}
