package com.ekl.core.distribution.service;

import com.ekl.core.distribution.blo.DistributionDeliveryBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class DistributionDeliveryServiceImpl implements DistributionDeliveryService {
    private final DistributionDeliveryBlo delivery;
    private final TransactionTemplate transaction;

    DistributionDeliveryServiceImpl(DistributionDeliveryBlo delivery, PlatformTransactionManager transactions) {
        this.delivery = delivery;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public boolean deliverNext() {
        var work = transaction.execute(status -> delivery.next().orElse(null));
        if (work == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(transaction.execute(status -> delivery.deliver(work)));
        } catch (RuntimeException failure) {
            var code = failure instanceof ResponseStatusException status
                    ? "HTTP_" + status.getStatusCode().value() : failure.getClass().getSimpleName();
            transaction.executeWithoutResult(status -> delivery.fail(work, code));
            return true;
        }
    }
}
