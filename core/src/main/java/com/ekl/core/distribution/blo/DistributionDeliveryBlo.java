package com.ekl.core.distribution.blo;

import java.util.Optional;

import com.ekl.core.distribution.dao.DistributionDeliveryDao.Work;

public interface DistributionDeliveryBlo {
    Optional<Work> next();
    boolean deliver(Work work);
    void fail(Work work, String code);
}
