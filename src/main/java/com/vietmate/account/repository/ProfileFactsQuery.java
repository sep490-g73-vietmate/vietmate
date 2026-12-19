package com.vietmate.account.repository;

import com.vietmate.account.entity.User;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Profile data that UC019 needs but the account entities do not map yet (phone number, date of birth), and the
 * trips two people share. Read-only.
 * TODO(Long): move phone_number / date_of_birth into User / TravelProfile with task 2.3 and read them from there.
 */
public interface ProfileFactsQuery extends Repository<User, Long> {

    interface Facts {
        Long getId();
        String getStatus();
        String getRole();
        String getPhoneNumber();
        LocalDate getDateOfBirth();
        Integer getAge();
    }

    interface PastTrip {
        Long getId();
        String getTitle();
        String getDestination();
        LocalDate getStartDate();
        LocalDate getEndDate();
    }

    @Query(value = "SELECT u.id, u.status, u.role, u.phone_number AS phoneNumber, tp.date_of_birth AS dateOfBirth, tp.age "
            + "FROM users u LEFT JOIN travel_profiles tp ON tp.user_id = u.id WHERE u.id = :id", nativeQuery = true)
    Optional<Facts> facts(@Param("id") Long userId);

    /** Number of trips in which both people are or were members (removed members do not count). */
    @Query(value = "SELECT COUNT(*) FROM trip_members a JOIN trip_members b ON a.trip_id = b.trip_id "
            + "WHERE a.user_id = :a AND b.user_id = :b AND a.status <> 'REMOVED' AND b.status <> 'REMOVED'", nativeQuery = true)
    long sharedTrips(@Param("a") Long userA, @Param("b") Long userB);

    /** COMPLETED trips the user took part in until the end, newest first (UC019 "past trips"). */
    @Query(value = "SELECT t.id, t.title, t.destination, t.start_date AS startDate, t.end_date AS endDate "
            + "FROM trips t JOIN trip_members m ON m.trip_id = t.id "
            + "WHERE m.user_id = :id AND m.status = 'ACTIVE' AND t.status = 'COMPLETED' ORDER BY t.end_date DESC LIMIT 10",
            nativeQuery = true)
    List<PastTrip> pastTrips(@Param("id") Long userId);
}
