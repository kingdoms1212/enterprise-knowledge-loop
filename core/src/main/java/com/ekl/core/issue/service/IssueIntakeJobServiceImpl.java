package com.ekl.core.issue.service;

import com.ekl.core.issue.blo.IssueIntakeJobBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueIntakeJobServiceImpl implements IssueIntakeJobService {
    private final IssueIntakeJobBlo blo;

    IssueIntakeJobServiceImpl(IssueIntakeJobBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public boolean processNext() {
        return blo.processNext();
    }
}
