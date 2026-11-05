package com.vietmate.member.service.impl;

import com.vietmate.member.entity.TripCriteria;
import com.vietmate.member.repository.TripCriteriaRepository;
import com.vietmate.member.service.TripCriteriaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class TripCriteriaServiceImpl implements TripCriteriaService {

    private final TripCriteriaRepository repository;

    public TripCriteriaServiceImpl(TripCriteriaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TripCriteria> find(Long tripId) {
        return repository.findByTripId(tripId);
    }

    @Override
    @Transactional(readOnly = true)
    public TripCriteria findOrNew(Long tripId) {
        return repository.findByTripId(tripId).orElseGet(() -> new TripCriteria(tripId));
    }

    @Override
    @Transactional
    public TripCriteria save(TripCriteria criteria) {
        return repository.save(criteria);
    }
}
