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
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate jdbc;

    public AiCoinServiceImpl(
            AiWalletRepository walletRepository,
            AiCoinTransactionRepository txRepository,
            AiItineraryRatingRepository ratingRepository,
            AiPlaceReviewRepository placeReviewRepository,
            TripRepository tripRepository,
            FeasibilityCheckRepository checkRepository,
            PlaceRepository placeRepository,
            JdbcTemplate jdbc) {
        this.walletRepository = walletRepository;
        this.txRepository = txRepository;
        this.ratingRepository = ratingRepository;
        this.placeReviewRepository = placeReviewRepository;
        this.tripRepository = tripRepository;
        this.checkRepository = checkRepository;
        this.placeRepository = placeRepository;
        this.jdbc = jdbc;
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
            throw new AiRuleException("MSG_AI_INSUFFICIENT_COINS",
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
            throw new AiRuleException("MSG_AI_INSUFFICIENT_COINS",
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
            throw new AiRuleException("Bạn đã điểm danh nhận Xu hôm nay rồi. Hẹn gặp lại vào ngày mai nhé!");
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
            throw new AiRuleException("Bạn đã đánh giá lịch trình này rồi.");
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
            throw new AiRuleException("Bạn đã gửi review cho địa điểm này trong chuyến đi rồi.");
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

        // 1. Companion review rewards (+5 Xu each, max 15 Xu / completed trip)
        try {
            List<Map<String, Object>> compRows = jdbc.queryForList(
                    "SELECT cr.id, cr.trip_id FROM companion_reviews cr "
                  + "JOIN trips t ON t.id = cr.trip_id "
                  + "WHERE cr.reviewer_id = ? AND t.status = 'COMPLETED' ORDER BY cr.id",
                    userId);
            Map<Long, Integer> perTripCredited = new LinkedHashMap<>();
            for (Map<String, Object> row : compRows) {
                Long crId = ((Number) row.get("id")).longValue();
                Long tripId = ((Number) row.get("trip_id")).longValue();
                String idemKey = "COMP_RATE:" + crId;
                if (txRepository.existsByIdempotencyKey(idemKey)) {
                    continue;
                }
                int soFar = perTripCredited.computeIfAbsent(tripId, tid ->
                        txRepository.sumAmountByUserTripAndType(userId, tid, AiCoinTxType.REWARD_COMPANION_RATE));
                int grant = Math.min(AiCoinPricing.REWARD_COMPANION_RATE,
                        Math.max(0, AiCoinPricing.MAX_COMPANION_COINS_PER_TRIP - soFar));
                if (grant > 0) {
                    creditInternal(userId, grant, AiCoinTxType.REWARD_COMPANION_RATE, tripId, idemKey,
                            "Thưởng đánh giá bạn đồng hành sau chuyến đi #" + tripId);
                    perTripCredited.put(tripId, soFar + grant);
                    totalClaimed += grant;
                }
            }
        } catch (Exception ignored) {
            // Safe when running in unit tests without full relational schema
        }

        // 2. Shared recommended trip rewards (+15 Xu once per COMPLETED trip >= 2 days)
        try {
            List<Map<String, Object>> shareRows = jdbc.queryForList(
                    "SELECT rt.trip_id, rt.title, t.day_count FROM recommended_trips rt "
                  + "JOIN trips t ON t.id = rt.trip_id "
                  + "WHERE rt.shared_by = ? AND rt.status = 'VISIBLE' AND t.status = 'COMPLETED'",
                    userId);
            for (Map<String, Object> row : shareRows) {
                Long tripId = ((Number) row.get("trip_id")).longValue();
                int days = row.get("day_count") != null ? ((Number) row.get("day_count")).intValue() : 2;
                if (days < 2) {
                    continue;
                }
                Optional<FeasibilityCheck> latest = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId);
                if (latest.isPresent() && latest.get().getScore() != null && latest.get().getScore() < 80) {
                    continue;
                }
                String idemKey = "SHARE_TRIP:" + tripId;
                if (!txRepository.existsByIdempotencyKey(idemKey)) {
                    String title = row.get("title") != null ? row.get("title").toString() : ("#" + tripId);
                    creditInternal(userId, AiCoinPricing.REWARD_SHARE_TRIP, AiCoinTxType.REWARD_SHARE_TRIP,
                            tripId, idemKey, "Thưởng chia sẻ lịch trình mẫu \"" + limit(title, 120) + "\"");
                    totalClaimed += AiCoinPricing.REWARD_SHARE_TRIP;
                }
            }
        } catch (Exception ignored) {
        }

        return totalClaimed;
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

        try {
            // Unrated AI trips owned by user
            List<Map<String, Object>> aiTrips = jdbc.queryForList(
                    "SELECT DISTINCT t.id, t.title, t.destination, t.day_count FROM trips t "
                  + "JOIN feasibility_checks fc ON fc.trip_id = t.id "
                  + "WHERE t.owner_id = ? AND fc.trigger_type IN ('AI_GENERATE', 'AI_REGENERATE') "
                  + "AND NOT EXISTS (SELECT 1 FROM ai_itinerary_ratings r WHERE r.trip_id = t.id AND r.user_id = ?) "
                  + "ORDER BY t.id DESC LIMIT 8",
                    userId, userId);
            for (Map<String, Object> r : aiTrips) {
                unrated.add(new AiWalletSummaryView.UnratedAiTrip(
                        ((Number) r.get("id")).longValue(),
                        String.valueOf(r.get("title")),
                        String.valueOf(r.get("destination")),
                        r.get("day_count") != null ? ((Number) r.get("day_count")).intValue() : 1
                ));
            }

            // Places from COMPLETED trips where user is an ACTIVE member
            List<Map<String, Object>> completedActs = jdbc.queryForList(
                    "SELECT t.id AS trip_id, t.title AS trip_title, a.id AS act_id, "
                  + "COALESCE(NULLIF(a.place_id, ''), CONCAT('ACT_', a.id)) AS pkey, a.place_name, a.address "
                  + "FROM trips t "
                  + "JOIN trip_members tm ON tm.trip_id = t.id AND tm.user_id = ? AND tm.status = 'ACTIVE' "
                  + "JOIN itinerary_days d ON d.trip_id = t.id "
                  + "JOIN activities a ON a.day_id = d.id "
                  + "WHERE t.status = 'COMPLETED' "
                  + "AND NOT EXISTS (SELECT 1 FROM ai_place_reviews pr WHERE pr.trip_id = t.id AND pr.google_place_id = COALESCE(NULLIF(a.place_id, ''), CONCAT('ACT_', a.id)) AND pr.user_id = ?) "
                  + "ORDER BY t.id DESC, d.day_number ASC, a.sequence ASC LIMIT 12",
                    userId, userId);
            for (Map<String, Object> r : completedActs) {
                reviewablePlaces.add(new AiWalletSummaryView.ReviewablePlace(
                        ((Number) r.get("trip_id")).longValue(),
                        String.valueOf(r.get("trip_title")),
                        ((Number) r.get("act_id")).longValue(),
                        String.valueOf(r.get("pkey")),
                        String.valueOf(r.get("place_name")),
                        r.get("address") != null ? String.valueOf(r.get("address")) : null
                ));
            }

            // Preview claimable companion & share rewards
            List<Map<String, Object>> compRows = jdbc.queryForList(
                    "SELECT cr.id, cr.trip_id FROM companion_reviews cr "
                  + "JOIN trips t ON t.id = cr.trip_id WHERE cr.reviewer_id = ? AND t.status = 'COMPLETED'",
                    userId);
            Map<Long, Integer> perTripSim = new LinkedHashMap<>();
            for (Map<String, Object> r : compRows) {
                Long crId = ((Number) r.get("id")).longValue();
                Long tripId = ((Number) r.get("trip_id")).longValue();
                if (!txRepository.existsByIdempotencyKey("COMP_RATE:" + crId)) {
                    int soFar = perTripSim.computeIfAbsent(tripId, tid ->
                            txRepository.sumAmountByUserTripAndType(userId, tid, AiCoinTxType.REWARD_COMPANION_RATE));
                    int grant = Math.min(AiCoinPricing.REWARD_COMPANION_RATE,
                            Math.max(0, AiCoinPricing.MAX_COMPANION_COINS_PER_TRIP - soFar));
                    if (grant > 0) {
                        claimableCoins += grant;
                        claimableCount++;
                        perTripSim.put(tripId, soFar + grant);
                    }
                }
            }

            List<Map<String, Object>> shareRows = jdbc.queryForList(
                    "SELECT rt.trip_id, t.day_count FROM recommended_trips rt "
                  + "JOIN trips t ON t.id = rt.trip_id WHERE rt.shared_by = ? AND rt.status = 'VISIBLE' AND t.status = 'COMPLETED'",
                    userId);
            for (Map<String, Object> r : shareRows) {
                Long tripId = ((Number) r.get("trip_id")).longValue();
                int days = r.get("day_count") != null ? ((Number) r.get("day_count")).intValue() : 2;
                if (days >= 2 && !txRepository.existsByIdempotencyKey("SHARE_TRIP:" + tripId)) {
                    claimableCoins += AiCoinPricing.REWARD_SHARE_TRIP;
                    claimableCount++;
                }
            }
        } catch (Exception ignored) {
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
            Integer cnt = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE id = ? AND is_verified = TRUE",
                    Integer.class, userId);
            if (cnt != null && cnt > 0) {
                return true;
            }
            Integer approvedCnt = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM id_verifications WHERE user_id = ? AND status = 'APPROVED'",
                    Integer.class, userId);
            return approvedCnt != null && approvedCnt > 0;
        } catch (Exception e) {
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

    private boolean isAiGeneratedTrip(Long tripId) {
        try {
            Integer cnt = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM feasibility_checks WHERE trip_id = ? AND trigger_type IN ('AI_GENERATE', 'AI_REGENERATE')",
                    Integer.class, tripId);
            if (cnt != null && cnt > 0) {
                return true;
            }
        } catch (Exception ignored) {
        }
        return checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId)
                .map(fc -> fc.getTriggerType() == FeasibilityTriggerType.AI_GENERATE
                        || fc.getTriggerType() == FeasibilityTriggerType.AI_REGENERATE)
                .orElse(false);
    }

    private boolean isActiveMember(Long tripId, Long userId) {
        try {
            Integer cnt = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM trip_members WHERE trip_id = ? AND user_id = ? AND status = 'ACTIVE'",
                    Integer.class, tripId, userId);
            return cnt != null && cnt > 0;
        } catch (Exception e) {
            return false;
        }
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
