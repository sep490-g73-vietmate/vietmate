package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryRatingForm;
import com.vietmate.ai.dto.AiPlaceReviewForm;
import com.vietmate.ai.entity.AiCoinTransaction;
import com.vietmate.ai.entity.AiCoinTxType;
import com.vietmate.ai.entity.AiWallet;
import com.vietmate.ai.repository.AiCoinTransactionRepository;
import com.vietmate.ai.repository.AiItineraryRatingRepository;
import com.vietmate.ai.repository.AiPlaceReviewRepository;
import com.vietmate.ai.repository.AiWalletRepository;
import com.vietmate.ai.service.impl.AiCoinServiceImpl;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.FeasibilityCheck;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.place.entity.Place;
import com.vietmate.place.repository.PlaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.vietmate.ai.repository.AiCoinRewardQuery;
import com.vietmate.member.service.TripPermissionService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiCoinServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long TRIP_ID = 88L;

    @Mock AiWalletRepository walletRepository;
    @Mock AiCoinTransactionRepository txRepository;
    @Mock AiItineraryRatingRepository ratingRepository;
    @Mock AiPlaceReviewRepository placeReviewRepository;
    @Mock TripRepository tripRepository;
    @Mock FeasibilityCheckRepository checkRepository;
    @Mock PlaceRepository placeRepository;
    @Mock AiCoinRewardQuery rewardQuery;
    @Mock TripPermissionService permissionService;

    private AiCoinServiceImpl coinService;

    @BeforeEach
    void setUp() {
        coinService = new AiCoinServiceImpl(
                walletRepository, txRepository, ratingRepository, placeReviewRepository,
                tripRepository, checkRepository, placeRepository, rewardQuery, permissionService);
    }

    @Test
    void initialWalletGrants15CoinsFirstLoginAnd30CoinsUponAccountVerification() {
        AtomicReference<AiWallet> stored = new AtomicReference<>();
        when(walletRepository.findByUserId(USER_ID)).thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(walletRepository.findByUserIdForUpdate(USER_ID)).thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(walletRepository.saveAndFlush(any(AiWallet.class))).thenAnswer(inv -> {
            AiWallet w = inv.getArgument(0);
            w.setId(1L);
            stored.set(w);
            return w;
        });
        when(walletRepository.save(any(AiWallet.class))).thenAnswer(inv -> {
            AiWallet w = inv.getArgument(0);
            stored.set(w);
            return w;
        });

        // 1. Unverified new user gets +15 Xu SIGNUP_BONUS
        int initial = coinService.getBalance(USER_ID);
        assertThat(initial).isEqualTo(15);
        assertThat(stored.get().getLifetimeEarned()).isEqualTo(15);

        // 2. Spend 10 Xu for 3-day AI itinerary -> balance becomes 5 Xu
        coinService.requireBalance(USER_ID, 10);
        coinService.spend(USER_ID, 10, AiCoinTxType.AI_GENERATE, TRIP_ID, "GEN:88", "Tạo lịch trình AI 3 ngày");
        assertThat(stored.get().getBalance()).isEqualTo(5);
        assertThat(stored.get().getLifetimeSpent()).isEqualTo(10);

        // 3. Account identity verification succeeds -> automatically credits +30 Xu (REWARD_ID_VERIFY) once!
        when(rewardQuery.isAccountVerified(USER_ID)).thenReturn(true);
        int afterVerified = coinService.getBalance(USER_ID);
        assertThat(afterVerified).isEqualTo(35);
        assertThat(stored.get().getLifetimeEarned()).isEqualTo(45);

        ArgumentCaptor<AiCoinTransaction> txCaptor = ArgumentCaptor.forClass(AiCoinTransaction.class);
        verify(txRepository, times(3)).save(txCaptor.capture());
        List<AiCoinTransaction> txs = txCaptor.getAllValues();
        assertThat(txs.get(0).getType()).isEqualTo(AiCoinTxType.SIGNUP_BONUS);
        assertThat(txs.get(0).getAmount()).isEqualTo(15);
        assertThat(txs.get(1).getType()).isEqualTo(AiCoinTxType.AI_GENERATE);
        assertThat(txs.get(1).getAmount()).isEqualTo(-10);
        assertThat(txs.get(1).getBalanceAfter()).isEqualTo(5);
        assertThat(txs.get(2).getType()).isEqualTo(AiCoinTxType.REWARD_ID_VERIFY);
        assertThat(txs.get(2).getAmount()).isEqualTo(30);
        assertThat(txs.get(2).getBalanceAfter()).isEqualTo(35);
    }

    @Test
    void requireBalanceAndSpendThrowInsufficientCoinsWhenBalanceBelowCost() {
        AiWallet lowWallet = new AiWallet();
        lowWallet.setId(1L);
        lowWallet.setUserId(USER_ID);
        lowWallet.setBalance(4);
        when(walletRepository.findByUserId(USER_ID)).thenReturn(Optional.of(lowWallet));
        when(walletRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(lowWallet));

        assertThatThrownBy(() -> coinService.requireBalance(USER_ID, 10))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("cần 10 Xu")
                .hasMessageContaining("hiện có 4 Xu");

        assertThatThrownBy(() -> coinService.spend(USER_ID, 5, AiCoinTxType.AI_REGENERATE, TRIP_ID, "REGEN:1", "Regen"))
                .isInstanceOf(AiRuleException.class);
        verify(txRepository, never()).save(any());
    }

    @Test
    void dailyCheckinGrants2CoinsOncePerDayAndRejectsDuplicate() {
        AiWallet wallet = new AiWallet();
        wallet.setId(1L);
        wallet.setUserId(USER_ID);
        wallet.setBalance(30);
        wallet.setLifetimeEarned(30);
        when(walletRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(wallet));

        int earned = coinService.claimDailyCheckin(USER_ID);
        assertThat(earned).isEqualTo(2);
        assertThat(wallet.getBalance()).isEqualTo(32);
        assertThat(wallet.getLastCheckinOn()).isNotNull();

        // Second check-in on the same day must be rejected
        assertThatThrownBy(() -> coinService.claimDailyCheckin(USER_ID))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("hôm nay rồi");
    }

    @Test
    void rateAiItineraryValidatesAntiSpamAndCredits5Coins() {
        Trip aiTrip = new Trip();
        aiTrip.setId(TRIP_ID);
        aiTrip.setOwnerId(USER_ID);
        aiTrip.setTitle("Khám phá Hà Giang 3N2Đ");
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(aiTrip));

        FeasibilityCheck aiCheck = new FeasibilityCheck();
        aiCheck.setTripId(TRIP_ID);
        aiCheck.setTriggerType(FeasibilityTriggerType.AI_GENERATE);
        lenient().when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID))
                .thenReturn(Optional.of(aiCheck));
        when(checkRepository.existsByTripIdAndTriggerTypeIn(eq(TRIP_ID), any())).thenReturn(true);

        AiWallet wallet = new AiWallet();
        wallet.setId(1L);
        wallet.setUserId(USER_ID);
        wallet.setBalance(20);
        wallet.setLifetimeEarned(30);
        lenient().when(walletRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(wallet));

        // 1. Short comment (< 30 chars) rejected
        AiItineraryRatingForm shortForm = new AiItineraryRatingForm();
        shortForm.setComment("Rất hay và hợp lý!");
        assertThatThrownBy(() -> coinService.rateAiItinerary(USER_ID, TRIP_ID, shortForm))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("tối thiểu 30 ký tự");

        // 2. Repeated-word spam rejected
        AiItineraryRatingForm spamForm = new AiItineraryRatingForm();
        spamForm.setComment("tốt tốt tốt tốt tốt tốt tốt tốt tốt tốt");
        assertThatThrownBy(() -> coinService.rateAiItinerary(USER_ID, TRIP_ID, spamForm))
                .isInstanceOf(AiRuleException.class);

        // 3. Meaningful feedback accepted -> +5 Xu
        AiItineraryRatingForm validForm = new AiItineraryRatingForm();
        validForm.setOverallStars(5);
        validForm.setRouteStars(4);
        validForm.setBudgetStars(5);
        validForm.setInterestStars(5);
        validForm.setFeedbackTags("Hợp lý, Ăn ngon");
        validForm.setComment("Lộ trình sắp xếp các điểm Quản Bạ và Đồng Văn rất thuận đường, quán ăn ngon và sát ngân sách.");

        int reward = coinService.rateAiItinerary(USER_ID, TRIP_ID, validForm);
        assertThat(reward).isEqualTo(5);
        assertThat(wallet.getBalance()).isEqualTo(25);
        verify(ratingRepository).save(any());
    }

    @Test
    void reviewCompletedTripPlaceRejectsDraftTripsEnrichesTicketPriceAndCredits8CoinsWithBonus() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setOwnerId(USER_ID);
        trip.setStatus(TripStatus.DRAFT);
        ItineraryDay day1 = new ItineraryDay(1, LocalDate.of(2026, 11, 1));
        day1.setId(101L);
        Activity act = new Activity();
        act.setId(501L);
        act.setSequence((short) 1);
        act.setPlaceId("gp_dinh_vuong");
        act.setPlaceName("Dinh thự họ Vương");
        act.setStartTime(LocalTime.of(9, 0));
        act.setEndTime(LocalTime.of(10, 30));
        day1.addActivity(act);
        trip.addDay(day1);

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

        AiPlaceReviewForm form = new AiPlaceReviewForm();
        form.setTripId(TRIP_ID);
        form.setActivityId(501L);
        form.setStars(5);
        form.setActualCostPerHead(new BigDecimal("30000"));
        form.setActualVisitMinutes(75);
        form.setComment("Kiến trúc đá xanh và gỗ sa mộc rất ấn tượng, vé vào cổng 30k/người, nên đi buổi sáng sớm để vắng khách.");

        // Reject when trip is still DRAFT
        assertThatThrownBy(() -> coinService.reviewCompletedTripPlace(USER_ID, form))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("COMPLETED");

        // Complete trip -> should award 5 + 3 = 8 Xu and enrich Place.ticketPrice
        trip.setStatus(TripStatus.COMPLETED);
        Place dbPlace = new Place();
        dbPlace.setGooglePlaceId("gp_dinh_vuong");
        dbPlace.setName("Dinh thự họ Vương");
        dbPlace.setTicketPrice(null);
        when(placeRepository.findByGooglePlaceId("gp_dinh_vuong")).thenReturn(Optional.of(dbPlace));

        AiWallet wallet = new AiWallet();
        wallet.setId(1L);
        wallet.setUserId(USER_ID);
        wallet.setBalance(25);
        wallet.setLifetimeEarned(35);
        when(walletRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(wallet));

        int reward = coinService.reviewCompletedTripPlace(USER_ID, form);
        assertThat(reward).isEqualTo(8);
        assertThat(wallet.getBalance()).isEqualTo(33);
        assertThat(dbPlace.getTicketPrice()).isEqualByComparingTo("30000");
        verify(placeRepository).save(dbPlace);
        verify(placeReviewRepository).save(any());
    }

    @Test
    void claimPendingCommunityRewardsCreditsCompanionAndSharedTripCoins() {
        AiWallet wallet = new AiWallet();
        wallet.setId(1L);
        wallet.setUserId(USER_ID);
        wallet.setBalance(10);
        wallet.setLifetimeEarned(30);
        when(walletRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(wallet));

        when(rewardQuery.companionRatingsOnCompletedTrips(USER_ID))
                .thenReturn(List.of(new AiCoinRewardQuery.CompanionRating(11L, TRIP_ID)));
        when(rewardQuery.sharedCompletedTrips(USER_ID))
                .thenReturn(List.of(new AiCoinRewardQuery.SharedTrip(TRIP_ID, "Hà Giang mùa hoa", 3)));

        FeasibilityCheck goodCheck = new FeasibilityCheck();
        goodCheck.setScore((byte) 90);
        when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID)).thenReturn(Optional.of(goodCheck));
        when(txRepository.existsByIdempotencyKey(anyString())).thenReturn(false);

        int claimed = coinService.claimPendingCommunityRewards(USER_ID);
        assertThat(claimed).isEqualTo(20); // +5 companion + 15 share trip
        assertThat(wallet.getBalance()).isEqualTo(30);
    }

    @Test
    void walletPreviewShowsExactlyTheRewardsThatClaimingCredits() {
        AiWallet wallet = new AiWallet();
        wallet.setId(1L);
        wallet.setUserId(USER_ID);
        wallet.setBalance(10);
        wallet.setLifetimeEarned(30);
        lenient().when(walletRepository.findByUserId(USER_ID)).thenReturn(Optional.of(wallet));
        when(walletRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(wallet));

        // Two ratings on trip 88 (5 + 5), a shared 3-day trip 88 scored 90 (+15),
        // a shared trip 89 whose latest check scored 60 (no reward) and a 1-day shared trip 90 (no reward).
        when(rewardQuery.companionRatingsOnCompletedTrips(USER_ID)).thenReturn(List.of(
                new AiCoinRewardQuery.CompanionRating(11L, TRIP_ID), new AiCoinRewardQuery.CompanionRating(12L, TRIP_ID)));
        when(rewardQuery.sharedCompletedTrips(USER_ID)).thenReturn(List.of(
                new AiCoinRewardQuery.SharedTrip(TRIP_ID, "Hà Giang mùa hoa", 3),
                new AiCoinRewardQuery.SharedTrip(89L, "Sapa", 3),
                new AiCoinRewardQuery.SharedTrip(90L, "Hội An trong ngày", 1)));
        FeasibilityCheck good = new FeasibilityCheck();
        good.setScore((byte) 90);
        FeasibilityCheck weak = new FeasibilityCheck();
        weak.setScore((byte) 60);
        when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID)).thenReturn(Optional.of(good));
        when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(89L)).thenReturn(Optional.of(weak));

        int preview = coinService.walletSummary(USER_ID).claimableCommunityCoins();
        int claimed = coinService.claimPendingCommunityRewards(USER_ID);

        assertThat(preview).isEqualTo(25);
        assertThat(claimed).isEqualTo(preview);
        assertThat(wallet.getBalance()).isEqualTo(35);
    }
}
