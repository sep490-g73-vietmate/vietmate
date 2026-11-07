package com.vietmate.community.repository;

import com.vietmate.community.entity.Message;
import com.vietmate.community.entity.MessageStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {

    /**
     * Retrieves visible messages for a trip in chronological order (GBR-09).
     */
    List<Message> findByTripIdAndStatusOrderByCreatedAtAsc(Long tripId, MessageStatus status);

    /**
     * Retrieves all messages for a trip in chronological order.
     */
    List<Message> findByTripIdOrderByCreatedAtAsc(Long tripId);
}

