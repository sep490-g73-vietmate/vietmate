package com.vietmate.itinerary;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.entity.VehicleType;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.TripPermissionService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** UC12 / UC13 against the real MySQL schema (database/vietmate.sql); every test is rolled back. */
@SpringBootTest
@Transactional
class ItineraryPersistenceIT {

    @Autowired ItineraryService itineraryService;
    @Autowired TripPermissionService permissionService;
    @Autowired TripRepository tripRepository;
    @Autowired UserRepository userRepository;
    @Autowired EntityManager em;

    private Long newUser() {
        String tag = Long.toString(System.nanoTime(), 36);
        User u = new User("it-" + tag + "@vietmate.local", "it" + tag, "IT User", "$2a$10$abcdefghijklmnopqrstuuabcdefghijklmnopqrstuvwxyzABCDE");
        u.setEmailVerified(true);
        return userRepository.saveAndFlush(u).getId();
    }

    private static ActivityForm stop(String name, String start, String end) {
        ActivityForm f = new ActivityForm();
        f.setPlaceName(name);
        f.setStartTime(LocalTime.parse(start));
        f.setEndTime(LocalTime.parse(end));
        return f;
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    @Test
    void fullItineraryLifecycle() {
        Long owner = newUser();
        ItineraryForm form = new ItineraryForm();
        form.setTitle("Đà Lạt cuối tuần");
        form.setDescription("Cuối tuần cùng gia đình");
        form.setDestination("Đà Lạt");
        form.setStartDate(LocalDate.of(2026, 11, 6));
        form.setEndDate(LocalDate.of(2026, 11, 7));
        form.setPartySize(4);

        Long tripId = itineraryService.create(owner, form);
        flushAndClear();
        assertThat(permissionService.isOwner(tripId, owner)).isTrue();

        ItineraryView v = itineraryService.view(tripId, owner);
        assertThat(v.days()).hasSize(2);
        assertThat(v.description()).isEqualTo("Cuối tuần cùng gia đình");
        Long day1 = v.days().get(0).id();

        Long a = itineraryService.addActivity(tripId, day1, owner, stop("Hồ Xuân Hương", "08:00", "09:00"));
        Long b = itineraryService.addActivity(tripId, day1, owner, stop("Chợ Đà Lạt", "09:30", "11:30"));
        flushAndClear();

        itineraryService.moveActivity(tripId, b, owner, ItineraryService.Direction.UP);
        TransportForm t = new TransportForm();
        t.setVehicleType(VehicleType.MOTORBIKE);
        itineraryService.saveTransport(tripId, b, owner, t);
        flushAndClear();

        v = itineraryService.view(tripId, owner);
        var items = v.days().get(0).activities();
        assertThat(items).extracting(ItineraryView.Item::placeName).containsExactly("Chợ Đà Lạt", "Hồ Xuân Hương");
        assertThat(items.get(0).startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(items.get(1).startTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(items.get(0).transport().vehicleType()).isEqualTo(VehicleType.MOTORBIKE);

        form.setEndDate(LocalDate.of(2026, 11, 9));
        itineraryService.update(tripId, owner, form);
        flushAndClear();
        assertThat(itineraryService.view(tripId, owner).days()).hasSize(4);

        itineraryService.deleteActivity(tripId, a, owner);
        flushAndClear();
        assertThat(itineraryService.view(tripId, owner).days().get(0).activities()).hasSize(1);

        itineraryService.delete(tripId, owner);
        flushAndClear();
        assertThat(tripRepository.findById(tripId)).isEmpty();
        assertThat(itineraryService.listMine(owner)).isEmpty();
    }
}
