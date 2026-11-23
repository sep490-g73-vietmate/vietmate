package com.vietmate.discovery.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.dto.DiscoveryViews.Filter;
import com.vietmate.discovery.dto.DiscoveryViews.TripCard;
import com.vietmate.discovery.entity.FavoriteTrip;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.*;
import com.vietmate.discovery.service.impl.JoinEligibility;
import com.vietmate.discovery.service.impl.MatchScoreServiceImpl;
import com.vietmate.discovery.service.impl.PublicTripServiceImpl;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static com.vietmate.discovery.service.DiscoveryMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** W9 4.4 – FE-05 public trips: UC006 search, UC007 details, UC052 – UC054 favourites (DR-12, DR-36, GBR-21). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PublicTripServiceImplTest {

    private static final Long VIEWER = 2L;
    private static final Long OWNER = 1L;

    @Mock PublicTripQuery tripQuery;
    @Mock TripCriteriaViewRepository criteriaRepository;
    @Mock MatchProfileRepository profileRepository;
    @Mock FavoriteTripRepository favoriteRepository;
    @Mock JoinRequestRepository requestRepository;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;
    @Mock CompanionReviewRepository reviewRepository;
    @Mock TripMemberRepository memberRepository;

    private PublicTripServiceImpl service;
    private Trip adventure;
    private Trip relaxed;

    @BeforeEach
    void setUp() {
        JoinEligibility eligibility = new JoinEligibility(memberRepository, permissionService, requestRepository);
        service = new PublicTripServiceImpl(tripQuery, criteriaRepository, profileRepository, favoriteRepository, requestRepository,
                permissionService, userRepository, reviewRepository, new MatchScoreServiceImpl(), eligibility,
                org.springframework.transaction.support.TransactionOperations.withoutTransaction());
        adventure = trip(10L, "Hà Giang", TripTravelStyle.ADVENTUROUS);
        relaxed = trip(11L, "Phú Quốc", TripTravelStyle.RELAXED);
        when(criteriaRepository.findByTripIdIn(any())).thenReturn(List.of(
                new TripCriteriaView(10L, null, null, "ANY", null, null, null, "ADVENTUROUS", 2),
                new TripCriteriaView(11L, null, null, "ANY", null, null, null, "RELAXED", 2)));
        User owner = new User("o@vm.vn", "owner", "Chủ chuyến", "x");
        owner.setId(OWNER);
        when(userRepository.findAllById(any())).thenReturn(List.of(owner));
        when(profileRepository.findByUserId(VIEWER)).thenReturn(Optional.of(
                new MatchProfile(VIEWER, null, null, null, null, null, "ADVENTUROUS")));
        when(favoriteRepository.findTripIds(anyLong())).thenReturn(List.of());
        when(tripQuery.search(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> new PageImpl<>(List.of(relaxed, adventure)));
    }

    private static Trip trip(Long id, String title, TripTravelStyle style) {
        Trip t = new Trip();
        t.setId(id);
        t.setOwnerId(OWNER);
        t.setTitle(title);
        t.setDestination(title);
        t.setTravelStyle(style);
        t.setStatus(TripStatus.UPCOMING);
        t.setPublished(true);
        t.setPartySize((byte) 4);
        t.setStartDate(LocalDate.now().plusDays(20));
        t.setEndDate(LocalDate.now().plusDays(22));
        return t;
    }

    private static Filter filter(LocalDate from, LocalDate to, Long minBudget, Long maxBudget, Double minRating, String sort) {
        return new Filter(null, from, to, null, minBudget == null ? null : BigDecimal.valueOf(minBudget),
                maxBudget == null ? null : BigDecimal.valueOf(maxBudget), minRating, sort);
    }

    // ------------------------------------------------------------------ UC006

    @Nested
    @DisplayName("UC006 search public trips")
    class Search {

        @Test
        @DisplayName("a guest sees the cards without %, a signed-in traveler with % (GBR-21)")
        void guestHasNoMatch() {
            Page<TripCard> guest = service.search(Filter.none(), 0, null);
            assertThat(guest.getContent()).allMatch(c -> c.match() == null);

            Page<TripCard> signedIn = service.search(Filter.none(), 0, VIEWER);
            assertThat(signedIn.getContent()).extracting(c -> c.match().percent()).containsExactly(0, 100);
        }

        @Test
        @DisplayName("sort by % (signed in): highest first")
        void sortByMatch() {
            Page<TripCard> page = service.search(filter(null, null, null, null, null, "match"), 0, VIEWER);
            assertThat(page.getContent()).extracting(TripCard::id).containsExactly(10L, 11L);
            assertThat(page.getTotalElements()).isEqualTo(2);
        }

        @Test
        @DisplayName("all filters reach the query: today, min and max budget, minimum owner rating")
        void filtersPassed() {
            service.search(new Filter("Hà Giang", null, null, TripTravelStyle.ADVENTUROUS, BigDecimal.ONE, BigDecimal.TEN, 4.0, "soon"), 0, null);
            verify(tripQuery).search(eq(LocalDate.now()), eq("%hà giang%"), isNull(), isNull(), eq(TripTravelStyle.ADVENTUROUS),
                    eq(BigDecimal.ONE), eq(BigDecimal.TEN), eq(4.0), any());
        }

        @Test
        @DisplayName("invalid filters get MSG04 and no search: dates reversed, min budget above max, negative, rating above 5")
        void invalidFilters() {
            LocalDate d = LocalDate.of(2026, 12, 1);
            assertThatThrownBy(() -> service.search(filter(d, d.minusDays(1), null, null, null, null), 0, null)).hasMessage(MSG04_DATES);
            assertThatThrownBy(() -> service.search(filter(null, null, 5L, 1L, null, null), 0, null)).hasMessage(MSG04_BUDGET);
            assertThatThrownBy(() -> service.search(filter(null, null, -1L, null, null, null), 0, null)).hasMessage(MSG04_BUDGET);
            assertThatThrownBy(() -> service.search(filter(null, null, null, null, 6.0, null), 0, null)).hasMessage(MSG04_RATING);
            verify(tripQuery, never()).search(any(), any(), any(), any(), any(), any(), any(), any(), any());
        }
    }

    // ------------------------------------------------------------------ UC007

    @Nested
    @DisplayName("UC007 public trip details")
    class Detail {

        @Test
        @DisplayName("a signed-in traveler sees the % with criteria matched and not matched; a guest sees no % and cannot request")
        void matchAndGuest() {
            when(tripQuery.findPublic(10L, LocalDate.now())).thenReturn(Optional.of(adventure));
            when(criteriaRepository.findByTripId(10L)).thenReturn(Optional.of(
                    new TripCriteriaView(10L, null, null, "ANY", null, null, null, "ADVENTUROUS", 2)));

            DiscoveryViews.TripDetail mine = service.detail(10L, VIEWER);
            assertThat(mine.card().match().percent()).isEqualTo(100);
            assertThat(mine.card().match().criteria()).isNotEmpty();
            assertThat(mine.canRequest()).isTrue();

            DiscoveryViews.TripDetail guest = service.detail(10L, null);
            assertThat(guest.card().match()).isNull();
            assertThat(guest.canRequest()).isFalse();
        }

        @Test
        @DisplayName("a trip that is not public (started, full, unpublished or missing) is not found")
        void notPublic() {
            when(tripQuery.findPublic(99L, LocalDate.now())).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.detail(99L, VIEWER)).isInstanceOf(NotFoundException.class);
        }
    }

    // ------------------------------------------------------------------ UC052 – UC054

    @Nested
    @DisplayName("UC052 – UC054 favourites")
    class Favourites {

        @Test
        @DisplayName("UC052: a public trip is saved once (DR-36); UC053: pressing again removes it")
        void addAndRemove() {
            when(tripQuery.findPublic(10L, LocalDate.now())).thenReturn(Optional.of(adventure));
            when(favoriteRepository.findByUserIdAndTripId(VIEWER, 10L)).thenReturn(Optional.empty());
            assertThat(service.toggleFavorite(10L, VIEWER)).isTrue();
            verify(favoriteRepository).saveAndFlush(any(FavoriteTrip.class));

            FavoriteTrip saved = new FavoriteTrip(VIEWER, 10L);
            when(favoriteRepository.findByUserIdAndTripId(VIEWER, 10L)).thenReturn(Optional.of(saved));
            assertThat(service.toggleFavorite(10L, VIEWER)).isFalse();
            verify(favoriteRepository).delete(saved);
        }

        @Test
        @DisplayName("UC052: a trip that is no longer public gets MSG87 and is not saved")
        void notPublicCannotBeSaved() {
            when(tripQuery.findPublic(10L, LocalDate.now())).thenReturn(Optional.empty());
            when(favoriteRepository.findByUserIdAndTripId(VIEWER, 10L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.toggleFavorite(10L, VIEWER)).hasMessage(MSG87_NOT_ACCEPTING);
            verify(favoriteRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("UC054: newest first; a started or full trip stays in the list marked as no longer accepting")
        void listMarksClosedTrips() {
            adventure.setStartDate(LocalDate.now());                  // started today
            when(favoriteRepository.findByUserIdOrderByCreatedAtDesc(VIEWER)).thenReturn(List.of(
                    new FavoriteTrip(VIEWER, 10L), new FavoriteTrip(VIEWER, 11L)));
            when(tripQuery.findAllById(any())).thenReturn(List.of(adventure, relaxed));

            List<TripCard> list = service.favorites(VIEWER);

            assertThat(list).extracting(TripCard::id).containsExactly(10L, 11L);
            assertThat(list).extracting(TripCard::stillPublic).containsExactly(false, true);
            assertThat(list.get(0).match()).isNotNull();
        }

        @Test
        @DisplayName("UC054: no favourites gives an empty list (MSG95 on the page)")
        void emptyFavourites() {
            when(favoriteRepository.findByUserIdOrderByCreatedAtDesc(VIEWER)).thenReturn(List.of());
            assertThat(service.favorites(VIEWER)).isEmpty();
        }
    }
}
