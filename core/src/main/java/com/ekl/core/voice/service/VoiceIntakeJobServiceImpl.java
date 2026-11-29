package com.ekl.core.voice.service;

import com.ekl.core.voice.blo.VoiceIntakeJobBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class VoiceIntakeJobServiceImpl implements VoiceIntakeJobService {
    private final VoiceIntakeJobBlo blo;

    VoiceIntakeJobServiceImpl(VoiceIntakeJobBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public boolean processNext() {
        return blo.processNext();
    }
}
