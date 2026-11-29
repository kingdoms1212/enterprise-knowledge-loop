package com.ekl.core.distribution.service;

public interface DistributionDeliveryService {
    /**
     * Delivers the oldest ready distribution. A failure of the whole run is recorded on its outbox event with a retry
     * delay so later distributions are not blocked behind it.
     */
    boolean deliverNext();
}
