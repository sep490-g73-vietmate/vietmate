package com.vietmate.ai.service.impl;

import com.vietmate.ai.dto.AiItineraryRatingForm;
import com.vietmate.ai.dto.AiPlaceReviewForm;
import com.vietmate.ai.dto.AiWalletSummaryView;
import com.vietmate.ai.entity.AiCoinTransaction;
import com.vietmate.ai.entity.AiCoinTxType;
import com.vietmate.ai.entity.AiItineraryRating;
import com.vietmate.ai.entity.AiPlaceReview;
import com.vietmate.ai.entity.AiWallet;
import com.vietmate.ai.repository.AiCoinTransactionRepository;
import com.vietmate.ai.repository.AiItineraryRatingRepository;
import com.vietmate.ai.repository.AiPlaceReviewRepository;
import com.vietmate.ai.repository.AiWalletRepository;
import com.vietmate.ai.service.AiCoinPricing;
import com.vietmate.ai.service.AiCoinService;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.ai.service.ReviewQualityValidator;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.FeasibilityCheck;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.place.repository.PlaceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import com.vietmate.ai.repository.AiCoinRewardQuery;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

@Service
public class AiCoinServiceImpl implements AiCoinService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final AiWalletRepository walletRepository;
    private final AiCoinTransactionRepository txRepository;
    private final AiItineraryRatingRepository ratingRepository;
    private final AiPlaceReviewRepository placeReviewRepository;
    private final TripRepository tripRepository;
    private final FeasibilityCheckRepository checkRepository;
    private final PlaceRepository placeRepository;
    private final AiCoinRewardQuery rewardQuery;
    private final TripPermissionService permissionService;

    public AiCoinServiceImpl(
            AiWalletRepository walletRepository,
            AiCoinTransactionRepository txRepository,
            AiItineraryRatingRepository ratingRepository,
            AiPlaceReviewRepository placeReviewRepository,
            TripRepository tripRepository,
            FeasibilityCheckRepository checkRepository,
            PlaceRepository placeRepository,
            AiCoinRewardQuery rewardQuery,
            TripPermissionService permissionService) {
        this.walletRepository = walletRepository;
        this.txRepository = txRepository;
        this.ratingRepository = ratingRepository;
        this.placeReviewRepository = placeReviewRepository;
        this.tripRepository = tripRepository;
        this.checkRepository = checkRepository;
        this.placeRepository = placeRepository;
        this.rewardQuery = rewardQuery;
        this.permissionService = permissionService;
    }

    @Override
    @Transactional
    public int getBalance(Long userId) {
        return getOrCreateWallet(userId).getBalance();
    }

    @Override
    @Transactional
    public void requireBalance(Long userId, int requiredCoins) {
        if (requiredCoins <= 0) {
            return;
        }
        AiWallet wallet = getOrCreateWallet(userId);
        if (wallet.getBalance() < requiredCoins) {
            throw new AiRuleException("MSG119",
                    "Số dư Xu AI chưa đủ (cần " + requiredCoins + " Xu, hiện có " + wallet.getBalance()
                            + " Xu). Hãy mở mục Ví Xu AI để điểm danh (+2 Xu) hoặc đánh giá chuyến đi nhận thêm Xu miễn phí!");
        }
    }

    @Override
    @Transactional
    public void spend(Long userId, int coins, AiCoinTxType type, Long tripId, String idempotencyKey, String note) {
        if (coins <= 0) {
            return;
        }
        if (txRepository.existsByIdempotencyKey(idempotencyKey)) {
            return;
        }
        AiWallet wallet = lockOrCreateWallet(userId);
        if (wallet.getBalance() < coins) {
            throw new AiRuleException("MSG119",
                    "Số dư Xu AI chưa đủ (cần " + coins + " Xu, hiện có " + wallet.getBalance() + " Xu).");
        }
        int after = wallet.getBalance() - coins;
        wallet.setBalance(after);
        wallet.setLifetimeSpent(wallet.getLifetimeSpent() + coins);
        walletRepository.save(wallet);

        recordTx(wallet.getId(), userId, type, -coins, after, tripId, idempotencyKey, note);
    }

    @Override
    @Transactional
    public void refund(Long userId, int coins, Long tripId, String idempotencyKey, String note) {
        if (coins <= 0 || txRepository.existsByIdempotencyKey(idempotencyKey)) {
            return;
        }
        creditInternal(userId, coins, AiCoinTxType.AI_REFUND, tripId, idempotencyKey, note);
    }

    @Override
    @Transactional
    public int claimDailyCheckin(Long userId) {
        LocalDate today = LocalDate.now(VN_ZONE);
        String idemKey = "CHECKIN:" + userId + ":" + today;
        AiWallet wallet = lockOrCreateWallet(userId);
        if (today.equals(wallet.getLastCheckinOn()) || txRepository.existsByIdempotencyKey(idemKey)) {
            throw new AiRuleException("MSG120", "Bạn đã điểm danh nhận Xu hôm nay rồi. Hẹn gặp lại vào ngày mai nhé!");
        }
        wallet.setLastCheckinOn(today);
        int after = wallet.getBalance() + AiCoinPricing.DAILY_CHECKIN;
        wallet.setBalance(after);
        wallet.setLifetimeEarned(wallet.getLifetimeEarned() + AiCoinPricing.DAILY_CHECKIN);
        walletRepository.save(wallet);

        recordTx(wallet.getId(), userId, AiCoinTxType.DAILY_CHECKIN, AiCoinPricing.DAILY_CHECKIN,
                after, null, idemKey, "Điểm danh ngày " + today);
        return AiCoinPricing.DAILY_CHECKIN;
    }

    @Override
    @Transactional
    public int rateAiItinerary(Long userId, Long tripId, AiItineraryRatingForm form) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NoSuchElementException("Trip not found: " + tripId));
        if (!userId.equals(trip.getOwnerId())) {
            throw new AiRuleException("Chỉ chủ chuyến đi mới được đánh giá lịch trình AI này.");
        }
        if (ratingRepository.existsByTripIdAndUserId(tripId, userId)) {
            throw new AiRuleException("MSG121", "Bạn đã đánh giá lịch trình này rồi.");
        }
        if (!isAiGeneratedTrip(tripId)) {
            throw new AiRuleException("Chỉ các lịch trình tạo bởi AI mới thuộc diện nhận thưởng đánh giá AI.");
        }

        validateStars(form.getOverallStars(), "Tổng thể");
        validateStars(form.getRouteStars(), "Lộ trình di chuyển");
        validateStars(form.getBudgetStars(), "Ngân sách");
        validateStars(form.getInterestStars(), "Đúng sở thích");
        String cleanedComment = ReviewQualityValidator.validateAndClean(
                form.getComment(), AiCoinPricing.MIN_ITINERARY_COMMENT_LEN, 5);

        LocalDate today = LocalDate.now(VN_ZONE);
        long todayCount = txRepository.countByUserIdAndTypeAndCreatedAtBetween(
                userId, AiCoinTxType.REWARD_ITINERARY_RATE,
                today.atStartOfDay(), today.plusDays(1).atStartOfDay().minusNanos(1));
        int reward = todayCount < AiCoinPricing.MAX_ITINERARY_RATE_PER_DAY ? AiCoinPricing.REWARD_ITINERARY_RATE : 0;

        AiItineraryRating rating = new AiItineraryRating();
        rating.setTripId(tripId);
        rating.setUserId(userId);
        rating.setOverallStars((byte) form.getOverallStars());
        rating.setRouteStars((byte) form.getRouteStars());
        rating.setBudgetStars((byte) form.getBudgetStars());
        rating.setInterestStars((byte) form.getInterestStars());
        if (StringUtils.hasText(form.getFeedbackTags())) {
            String tags = form.getFeedbackTags().trim();
            rating.setFeedbackTags(tags.length() > 200 ? tags.substring(0, 200) : tags);
        }
        rating.setComment(cleanedComment);
        rating.setRewardedCoins(reward);
        ratingRepository.save(rating);

        if (reward > 0) {
            String idemKey = "RATE_ITIN:" + tripId + ":" + userId;
            creditInternal(userId, reward, AiCoinTxType.REWARD_ITINERARY_RATE, tripId, idemKey,
                    "Đánh giá chất lượng lịch trình AI \"" + limit(trip.getTitle(), 120) + "\"");
        }
        return reward;
    }

    @Override
    @Transactional
    public int reviewCompletedTripPlace(Long userId, AiPlaceReviewForm form) {
        if (form.getTripId() == null) {
            throw new AiRuleException("Thiếu thông tin chuyến đi.");
        }
        Trip trip = tripRepository.findById(form.getTripId())
                .orElseThrow(() -> new NoSuchElementException("Trip not found: " + form.getTripId()));
        if (trip.getStatus() != TripStatus.COMPLETED) {
            throw new AiRuleException("Chỉ các chuyến đi đã hoàn thành (COMPLETED) mới được review địa điểm thực tế nhận Xu.");
        }
        if (!isActiveMember(trip.getId(), userId) && !userId.equals(trip.getOwnerId())) {
            throw new AiRuleException("Bạn phải là thành viên tham gia chuyến đi này để đánh giá địa điểm thực tế.");
        }

        Activity matchedAct = findMatchingActivity(trip, form.getActivityId(), form.getGooglePlaceId(), form.getPlaceName());
        if (matchedAct == null) {
            throw new AiRuleException("Địa điểm này không nằm trong lịch trình chuyến đi.");
        }

        String placeKey = StringUtils.hasText(matchedAct.getPlaceId())
                ? matchedAct.getPlaceId().trim()
                : ("ACT_" + matchedAct.getId());
        if (placeKey.length() > 100) {
            placeKey = placeKey.substring(0, 100);
        }
        if (placeReviewRepository.existsByTripIdAndGooglePlaceIdAndUserId(trip.getId(), placeKey, userId)) {
            throw new AiRuleException("MSG121", "Bạn đã gửi đánh giá cho địa điểm này trong chuyến đi rồi.");
        }

        validateStars(form.getStars(), "Điểm đánh giá");
        String cleanedComment = ReviewQualityValidator.validateAndClean(
                form.getComment(), AiCoinPricing.MIN_PLACE_REVIEW_COMMENT_LEN, 6);

        BigDecimal actualCost = form.getActualCostPerHead();
        if (actualCost != null && actualCost.signum() < 0) {
            throw new AiRuleException("Chi phí thực tế không được âm.");
        }
        Short visitMins = null;
        if (form.getActualVisitMinutes() != null) {
            int m = form.getActualVisitMinutes();
            if (m < 10 || m > 720) {
                throw new AiRuleException("Thời lượng tham quan thực tế phải từ 10 đến 720 phút.");
            }
            visitMins = (short) m;
        }

        boolean hasVerifiedFacts = actualCost != null && visitMins != null;
        int rawReward = AiCoinPricing.REWARD_PLACE_REVIEW_BASE
                + (hasVerifiedFacts ? AiCoinPricing.REWARD_PLACE_REVIEW_BONUS : 0);

        int earnedForTripSoFar = txRepository.sumAmountByUserTripAndType(
                userId, trip.getId(), AiCoinTxType.REWARD_PLACE_REVIEW);
        int remainingCap = Math.max(0, AiCoinPricing.MAX_PLACE_REVIEW_COINS_PER_TRIP - earnedForTripSoFar);
        int reward = Math.min(rawReward, remainingCap);

        AiPlaceReview rev = new AiPlaceReview();
        rev.setTripId(trip.getId());
        rev.setActivityId(matchedAct.getId());
        rev.setGooglePlaceId(placeKey);
        rev.setPlaceName(matchedAct.getPlaceName());
        rev.setUserId(userId);
        rev.setStars((byte) form.getStars());
        rev.setActualCostPerHead(actualCost);
        rev.setActualVisitMinutes(visitMins);
        rev.setComment(cleanedComment);
        rev.setRewardedCoins(reward);
        placeReviewRepository.save(rev);

        // Enrich Place DB ticketPrice if missing and user supplied verified spend
        if (actualCost != null && StringUtils.hasText(matchedAct.getPlaceId())) {
            placeRepository.findByGooglePlaceId(matchedAct.getPlaceId()).ifPresent(p -> {
                if (p.getTicketPrice() == null) {
                    p.setTicketPrice(actualCost);
                    placeRepository.save(p);
                }
            });
        }

        if (reward > 0) {
            String idemKey = "REV_PLACE:" + trip.getId() + ":" + placeKey + ":" + userId;
            creditInternal(userId, reward, AiCoinTxType.REWARD_PLACE_REVIEW, trip.getId(), idemKey,
                    "Review thực tế địa điểm \"" + limit(matchedAct.getPlaceName(), 120) + "\"");
        }
        return reward;
    }

    @Override
    @Transactional
    public int claimPendingCommunityRewards(Long userId) {
        int totalClaimed = 0;
        for (PendingReward r : pendingCommunityRewards(userId)) {
            creditInternal(userId, r.coins(), r.type(), r.tripId(), r.idempotencyKey(), r.note());
            totalClaimed += r.coins();
        }
        return totalClaimed;
    }

    /** A reward of BR-37 the user has earned but not received yet. */
    private record PendingReward(AiCoinTxType type, int coins, Long tripId, String idempotencyKey, String note) { }

    /**
     * Companion ratings (+5 coins each, at most 15 per COMPLETED trip) and shared recommended trips
     * (+15 coins once for a COMPLETED trip of at least 2 days whose latest check scored 80 or more).
     * The wallet page shows exactly these rewards and claiming credits exactly these, so both always agree.
     */
    private List<PendingReward> pendingCommunityRewards(Long userId) {
        List<PendingReward> pending = new ArrayList<>();
        Map<Long, Integer> creditedPerTrip = new LinkedHashMap<>();
        for (AiCoinRewardQuery.CompanionRating cr : rewardQuery.companionRatingsOnCompletedTrips(userId)) {
            String idemKey = "COMP_RATE:" + cr.id();
            if (txRepository.existsByIdempotencyKey(idemKey)) {
                continue;
            }
            int soFar = creditedPerTrip.computeIfAbsent(cr.tripId(), tid ->
                    txRepository.sumAmountByUserTripAndType(userId, tid, AiCoinTxType.REWARD_COMPANION_RATE));
            int grant = Math.min(AiCoinPricing.REWARD_COMPANION_RATE,
                    Math.max(0, AiCoinPricing.MAX_COMPANION_COINS_PER_TRIP - soFar));
            if (grant > 0) {
                pending.add(new PendingReward(AiCoinTxType.REWARD_COMPANION_RATE, grant, cr.tripId(), idemKey,
                        "Thưởng đánh giá bạn đồng hành sau chuyến đi #" + cr.tripId()));
                creditedPerTrip.put(cr.tripId(), soFar + grant);
            }
        }
        for (AiCoinRewardQuery.SharedTrip st : rewardQuery.sharedCompletedTrips(userId)) {
            String idemKey = "SHARE_TRIP:" + st.tripId();
            if (st.dayCount() < 2 || txRepository.existsByIdempotencyKey(idemKey)) {
                continue;
            }
            Optional<FeasibilityCheck> latest = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(st.tripId());
            if (latest.isPresent() && latest.get().getScore() != null && latest.get().getScore() < 80) {
                continue;
            }
            String title = st.title() != null ? st.title() : ("#" + st.tripId());
            pending.add(new PendingReward(AiCoinTxType.REWARD_SHARE_TRIP, AiCoinPricing.REWARD_SHARE_TRIP, st.tripId(),
                    idemKey, "Thưởng chia sẻ lịch trình mẫu \"" + limit(title, 120) + "\""));
        }
        return pending;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canRateAiTrip(Long userId, Long tripId) {
        if (userId == null || tripId == null) {
            return false;
        }
        return tripRepository.findById(tripId)
                .filter(t -> userId.equals(t.getOwnerId()))
                .filter(t -> !ratingRepository.existsByTripIdAndUserId(tripId, userId))
                .map(t -> isAiGeneratedTrip(tripId))
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AiItineraryRating> findItineraryRating(Long userId, Long tripId) {
        if (userId == null || tripId == null) {
            return Optional.empty();
        }
        return ratingRepository.findByTripIdAndUserId(tripId, userId);
    }

    @Override
    @Transactional
    public AiWalletSummaryView walletSummary(Long userId) {
        AiWallet wallet = getOrCreateWallet(userId);
        LocalDate today = LocalDate.now(VN_ZONE);
        boolean checkedInToday = today.equals(wallet.getLastCheckinOn())
                || txRepository.existsByIdempotencyKey("CHECKIN:" + userId + ":" + today);

        List<AiWalletSummaryView.UnratedAiTrip> unrated = new ArrayList<>();
        List<AiWalletSummaryView.ReviewablePlace> reviewablePlaces = new ArrayList<>();
        int claimableCoins = 0;
        int claimableCount = 0;

        for (AiCoinRewardQuery.UnratedAiTrip t : rewardQuery.unratedAiTrips(userId)) {
            unrated.add(new AiWalletSummaryView.UnratedAiTrip(t.tripId(), t.title(), t.destination(), t.dayCount()));
        }
        for (AiCoinRewardQuery.VisitedPlace p : rewardQuery.unreviewedPlacesOfCompletedTrips(userId)) {
            reviewablePlaces.add(new AiWalletSummaryView.ReviewablePlace(p.tripId(), p.tripTitle(), p.activityId(),
                    p.placeKey(), p.placeName(), p.address()));
        }
        for (PendingReward r : pendingCommunityRewards(userId)) {
            claimableCoins += r.coins();
            claimableCount++;
        }

        List<AiWalletSummaryView.TxItem> txs = txRepository.findTop50ByUserIdOrderByCreatedAtDescIdDesc(userId)
                .stream()
                .map(t -> new AiWalletSummaryView.TxItem(
                        t.getId(), t.getType(), t.getAmount(), t.getBalanceAfter(),
                        t.getTripId(), t.getNote(), t.getCreatedAt()))
                .toList();

        return new AiWalletSummaryView(
                wallet.getBalance(),
                wallet.getLifetimeEarned(),
                wallet.getLifetimeSpent(),
                checkedInToday,
                isUserAccountVerified(userId) || txRepository.existsByIdempotencyKey("ID_VERIFY:" + userId),
                unrated,
                reviewablePlaces,
                claimableCoins,
                claimableCount,
                txs
        );
    }

    @Override
    @Transactional
    public int grantVerificationBonusIfEligible(Long userId) {
        if (userId == null) {
            return 0;
        }
        String idemKey = "ID_VERIFY:" + userId;
        if (txRepository.existsByIdempotencyKey(idemKey) || !isUserAccountVerified(userId)) {
            return 0;
        }
        creditInternal(userId, AiCoinPricing.REWARD_ID_VERIFY, AiCoinTxType.REWARD_ID_VERIFY,
                null, idemKey, "Tặng 30 Xu AI xác minh danh tính tài khoản thành công");
        return AiCoinPricing.REWARD_ID_VERIFY;
    }

    private AiWallet getOrCreateWallet(Long userId) {
        AiWallet wallet = walletRepository.findByUserId(userId).orElseGet(() -> createInitialWallet(userId));
        if (grantVerificationBonusIfEligible(userId) > 0) {
            return walletRepository.findByUserId(userId).orElse(wallet);
        }
        return wallet;
    }

    private AiWallet lockOrCreateWallet(Long userId) {
        return walletRepository.findByUserIdForUpdate(userId).orElseGet(() -> {
            createInitialWallet(userId);
            return walletRepository.findByUserIdForUpdate(userId)
                    .orElseThrow(() -> new IllegalStateException("Wallet missing after creation for user " + userId));
        });
    }

    private AiWallet createInitialWallet(Long userId) {
        try {
            AiWallet w = new AiWallet();
            w.setUserId(userId);
            w.setBalance(AiCoinPricing.SIGNUP_BONUS);
            w.setLifetimeEarned(AiCoinPricing.SIGNUP_BONUS);
            w.setLifetimeSpent(0);
            AiWallet saved = walletRepository.saveAndFlush(w);

            String idemKey = "SIGNUP:" + userId;
            if (!txRepository.existsByIdempotencyKey(idemKey)) {
                recordTx(saved.getId(), userId, AiCoinTxType.SIGNUP_BONUS, AiCoinPricing.SIGNUP_BONUS,
                        saved.getBalance(), null, idemKey, "Tặng 15 Xu AI đăng nhập lần đầu tại VietMate");
            }
            return saved;
        } catch (DataIntegrityViolationException e) {
            return walletRepository.findByUserId(userId)
                    .orElseThrow(() -> e);
        }
    }

    private boolean isUserAccountVerified(Long userId) {
        try {
            return rewardQuery.isAccountVerified(userId);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void creditInternal(Long userId, int coins, AiCoinTxType type, Long tripId, String idempotencyKey, String note) {
        if (coins <= 0 || txRepository.existsByIdempotencyKey(idempotencyKey)) {
            return;
        }
        AiWallet wallet = lockOrCreateWallet(userId);
        int after = wallet.getBalance() + coins;
        wallet.setBalance(after);
        wallet.setLifetimeEarned(wallet.getLifetimeEarned() + coins);
        walletRepository.save(wallet);

        recordTx(wallet.getId(), userId, type, coins, after, tripId, idempotencyKey, note);
    }

    private void recordTx(Long walletId, Long userId, AiCoinTxType type, int amount, int balanceAfter,
                          Long tripId, String idempotencyKey, String note) {
        AiCoinTransaction tx = new AiCoinTransaction();
        tx.setWalletId(walletId);
        tx.setUserId(userId);
        tx.setType(type);
        tx.setAmount(amount);
        tx.setBalanceAfter(balanceAfter);
        tx.setTripId(tripId);
        tx.setIdempotencyKey(idempotencyKey);
        tx.setNote(note != null && note.length() > 300 ? note.substring(0, 300) : note);
        txRepository.save(tx);
    }

    /** An itinerary counts as made by AI when the AI generated or regenerated it at least once (UC041, UC042). */
    private boolean isAiGeneratedTrip(Long tripId) {
        return checkRepository.existsByTripIdAndTriggerTypeIn(tripId,
                List.of(FeasibilityTriggerType.AI_GENERATE, FeasibilityTriggerType.AI_REGENERATE));
    }

    private boolean isActiveMember(Long tripId, Long userId) {
        return permissionService.isActiveMember(tripId, userId);
    }

    private Activity findMatchingActivity(Trip trip, Long activityId, String googlePlaceId, String placeName) {
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (activityId != null && activityId.equals(a.getId())) {
                    return a;
                }
                if (StringUtils.hasText(googlePlaceId) && googlePlaceId.equalsIgnoreCase(a.getPlaceId())) {
                    return a;
                }
                if (StringUtils.hasText(googlePlaceId) && ("ACT_" + a.getId()).equalsIgnoreCase(googlePlaceId)) {
                    return a;
                }
                if (StringUtils.hasText(placeName) && placeName.trim().equalsIgnoreCase(a.getPlaceName())) {
                    return a;
                }
            }
        }
        return null;
    }

    private static void validateStars(int stars, String label) {
        if (stars < 1 || stars > 5) {
            throw new AiRuleException(label + " phải từ 1 đến 5 sao.");
        }
    }

    private static String limit(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
